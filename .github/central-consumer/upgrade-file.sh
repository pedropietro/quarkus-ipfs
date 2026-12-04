#!/usr/bin/env bash
set -euo pipefail

mode=${1:?Usage: upgrade-file.sh jvm|native candidate-artifact}
candidate=${2:?Pass the packaged candidate application}
if (( $# != 2 )); then
    printf 'Expected exactly one candidate artifact.\n' >&2
    exit 1
fi
fixture=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
root=$(cd -- "$fixture/../.." && pwd -P)
source "$root/integration-tests/src/test/scripts/kubo-test-lib.sh"
source "$root/integration-tests/src/test/scripts/kubo-hamt-fixture.sh"
check_artifact "$mode" "$candidate"

network="quarkus-nabu-upgrade-$$-$RANDOM"
writer="$network-writer"
reader="$network-reader"
volume="$network-file"
work=$(mktemp -d)
QUARKUS_URL=http://127.0.0.1:8080
baseline=0.18.0
cleanup() {
    local status=$?
    cleanup_network "$status" "$network" "$writer" "$reader"
    docker volume rm "$volume" >/dev/null 2>&1 || true
    rm -rf -- "$work"
}
trap cleanup EXIT

mkdir -p "$work/source/src/main/java/org/acme" "$work/source/src/main/resources" "$work/repository"
cp -- "$fixture/pom.xml" "$work/source/"
cp -- "$fixture/upgrade/FileUpgradeWriter.java" "$work/source/src/main/java/org/acme/"
printf 'quarkus.ipfs.storage-type=FILE\n' >"$work/source/src/main/resources/application.properties"
printf '<settings/>\n' >"$work/settings.xml"
package_args=()
if [[ "$mode" == native ]]; then
    package_args=(-Dquarkus.native.enabled=true -Dquarkus.package.jar.enabled=false)
fi
(
    cd -- "$work/source"
    printf 'Resolving source quarkus-ipfs %s from Maven Central with an empty Maven cache (%s).\n' "$baseline" "$mode"
    python3 -B "$root/.github/scripts/maven_verify.py" --package "$root/mvnw" \
        -s "$work/settings.xml" -gs "$work/settings.xml" "-Dmaven.repo.local=$work/repository" \
        -Plegacy-ipfs "-Dipfs.version=$baseline" -Dquarkus.version=4.0.0 "${package_args[@]}"
)
artifact_path="io/github/pedropietro/quarkus-ipfs/$baseline/quarkus-ipfs-$baseline.jar"
curl --fail --silent --show-error --retry 2 --max-time 30 \
    "https://repo.maven.apache.org/maven2/$artifact_path" -o "$work/published.jar"
cmp "$work/published.jar" "$work/repository/$artifact_path"
if [[ "$mode" == native ]]; then
    shopt -s nullglob
    runners=("$work"/source/target/*-runner)
    if (( ${#runners[@]} != 1 )); then
        printf 'Expected exactly one native writer built against v%s.\n' "$baseline" >&2
        exit 1
    fi
    source_artifact=${runners[0]}
else
    source_artifact="$work/source/target/quarkus-app"
fi
check_artifact "$mode" "$source_artifact"

# Generate one disposable seed. The prefix encodes the Ed25519 key type and 32-byte seed length.
python3 -B - "$work/identity.env" <<'PY'
from base64 import b64encode
from pathlib import Path
from secrets import token_bytes
import sys

seed = b64encode(bytes.fromhex("08011220") + token_bytes(32)).decode("ascii")
Path(sys.argv[1]).write_text("QUARKUS_IPFS_IDENTITY_PRIVATE_KEY=" + seed + "\n", encoding="ascii")
PY
docker network create --internal "$network" >/dev/null
docker volume create "$volume" >/dev/null
file_config=(
    --network "$network"
    --mount "type=volume,src=$volume,dst=/ipfs-storage"
    --env-file "$work/identity.env"
    -e QUARKUS_IPFS_STORAGE_TYPE=FILE -e QUARKUS_IPFS_STORAGE_PATH=/ipfs-storage
    -e QUARKUS_IPFS_RUN_BITSWAP=false
)

start_app "$writer" "$mode" "$source_artifact" "${file_config[@]}"
status=$(timeout --kill-after=10s 90s docker wait "$writer")
docker logs "$writer"
test "$status" = 0
docker cp "$writer:/tmp/upgrade-manifest" "$work/manifest"
docker rm "$writer" >/dev/null

request() {
    docker exec -i "$reader" curl --fail --silent --show-error --max-time 20 "$@"
}

start_app "$reader" "$mode" "$candidate" "${file_config[@]}"
await_ready request "$QUARKUS_URL/ipfs/node/peer-id"
peer_id=$(<"$work/manifest/peer-id")
test -n "$peer_id"
test "$(request "$QUARKUS_URL/ipfs/node/peer-id")" = "$peer_id"
printf '%s FILE upgrade from v%s preserved the Peer ID with the same key.\n' "$mode" "$baseline"

snapshot_cids() {
    request "$QUARKUS_URL/ipfs/block/list" | tr -d '[] ' | tr ',' '\n' | sed '/^$/d' | LC_ALL=C sort
}

verify_bytes() {
    local path=$1 cid=$2 expected=$3 actual
    actual=$(request "$QUARKUS_URL/$path/$cid" </dev/null | sha256sum)
    if [[ "${actual%% *}" != "$expected" ]]; then
        printf 'Changed bytes for %s/%s (expected SHA-256 %s, got %s).\n' "$path" "$cid" "$expected" "${actual%% *}" >&2
        return 1
    fi
}

cut -f1 "$work/manifest/blocks.tsv" | LC_ALL=C sort >"$work/expected-cids"
test -s "$work/expected-cids"
snapshot_cids >"$work/reopened"
diff -u "$work/expected-cids" "$work/reopened"
while IFS=$'\t' read -r cid digest; do
    verify_bytes ipfs/block "$cid" "$digest"
done <"$work/manifest/blocks.tsv"
while IFS=$'\t' read -r cid digest; do
    verify_bytes unixfs/file "$cid" "$digest"
done <"$work/manifest/files.tsv"

shopt -s nullglob
dirs=("$work"/manifest/*.entries)
test "${#dirs[@]}" -eq 3
for listing in "${dirs[@]}"; do
    cid=${listing##*/}
    cid=${cid%.entries}
    LC_ALL=C sort "$listing" >"$work/expected"
    request "$QUARKUS_URL/unixfs/directory/$cid/entries" | LC_ALL=C sort >"$work/actual"
    diff -u "$work/expected" "$work/actual"
    cut -d' ' -f2- "$listing" | LC_ALL=C sort >"$work/expected"
    request "$QUARKUS_URL/unixfs/directory/$cid" | LC_ALL=C sort >"$work/actual"
    diff -u "$work/expected" "$work/actual"
    while IFS=' ' read -r entry name; do
        test "$(lookup_name "$cid" "$name")" = "/ipfs/$entry"
    done <"$listing"
done
snapshot_cids >"$work/after-reads"
diff -u "$work/expected-cids" "$work/after-reads"
printf '%s FILE upgrade preserved the CID and SHA-256 of each of %s blocks, three files and flat, nested and sharded directory listings and lookups without Bitswap.\n' \
    "$mode" "$(wc -l <"$work/expected-cids")"
