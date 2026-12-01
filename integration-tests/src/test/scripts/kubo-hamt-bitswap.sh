#!/usr/bin/env bash
set -euo pipefail

mode=${1:?Usage: kubo-hamt-bitswap.sh jvm|native path-to-app}
artifact=${2:?Pass the packaged application}
scripts=$(dirname "${BASH_SOURCE[0]}")
source "$scripts/kubo-test-lib.sh"
source "$scripts/kubo-hamt-fixture.sh"
check_artifact "$mode" "$artifact"

network=quarkus-hamt-bitswap-$$-$RANDOM
app="$network-app"
KUBO_CONTAINER="$network-kubo"
volume="$network-file"
QUARKUS_URL=http://127.0.0.1:8080
work=$(mktemp -d)
cleanup() {
    local status=$?
    cleanup_network "$status" "$network" "$app" "$KUBO_CONTAINER"
    docker volume rm "$volume" >/dev/null 2>&1 || true
    rm -rf -- "$work"
}
trap cleanup EXIT

docker network create --internal "$network" >/dev/null
docker volume create "$volume" >/dev/null
docker run -d --name "$KUBO_CONTAINER" --network "$network" --entrypoint sh "$kubo_image" -ec '
    ipfs init --profile=server
    ipfs bootstrap rm --all
    ipfs config --json DNS.Resolvers '{}'
    ipfs config --json Routing.DelegatedRouters '[]'
    ipfs config --json Ipns.DelegatedPublishers '[]'
    ipfs config --json AutoConf.Enabled false
    ipfs config Routing.Type none
    ipfs config --json Discovery.MDNS.Enabled false
    # The server profile rejects private addresses, including the reader on this isolated bridge.
    ipfs config --json Swarm.AddrFilters '[]'
    ipfs config --json Addresses.Swarm "[\"/ip4/0.0.0.0/tcp/4001\"]"
    exec ipfs daemon
' >/dev/null
await_ready kubo_ready "$KUBO_CONTAINER"

kubo() {
    docker exec -i "$KUBO_CONTAINER" ipfs --timeout=70s "$@"
}

request() {
    docker exec -i "$app" curl --fail --silent --show-error --max-time 35 "$@"
}

start_reader() {
    start_app "$app" "$mode" "$artifact" --network "$network" \
        --mount "type=volume,src=$volume,dst=/ipfs-storage" \
        -e QUARKUS_IPFS_STORAGE_TYPE=FILE -e QUARKUS_IPFS_STORAGE_PATH=/ipfs-storage \
        -e "QUARKUS_IPFS_RUN_BITSWAP=$1"
    await_ready request "$QUARKUS_URL/ipfs/node/peer-id"
}

record_shard() {
    local cid=$1 depth=$2
    printf '%s\n' "$cid"
    if (( depth > deepest_shard )); then
        deepest_shard=$depth
        deepest_cid=$cid
    fi
}

local_cids() {
    request "$QUARKUS_URL/ipfs/block/list" | tr -d '[] ' | tr ',' '\n' | sed '/^$/d' | LC_ALL=C sort
}

verify_listing() {
    request "$QUARKUS_URL/unixfs/directory/$root/entries" | LC_ALL=C sort >"$work/entries"
    diff -u "$work/ipfs-ls" "$work/entries"
    request "$QUARKUS_URL/unixfs/directory/$root" | LC_ALL=C sort >"$work/names"
    diff -u "$work/expected-names" "$work/names"
}

prepare_hamt_directory "$KUBO_CONTAINER"
root=$(kubo add -Q --recursive --pin=false --cid-version=1 --max-directory-links=4 --max-hamt-fanout=8 /tmp/hamt)
kubo ls --size=false --resolve-type=false "/ipfs/$root" | LC_ALL=C sort >"$work/ipfs-ls"
expected_hamt_names | LC_ALL=C sort >"$work/expected-names"
test "$(wc -l <"$work/ipfs-ls")" -eq 81
deepest_shard=0
walk_hamt_shards "$root" 1 record_shard 1 >"$work/shards-unsorted"
test "$deepest_shard" -ge 3
LC_ALL=C sort -u "$work/shards-unsorted" >"$work/shards"
shards=$(wc -l <"$work/shards")
kubo ls --size=false --resolve-type=false "/ipfs/$deepest_cid" | LC_ALL=C sort >"$work/deepest"
name=$(sed -n '1{s/^[^ ]* //;p;}' "$work/deepest")
test -n "$name"
expected_cid=$(resolve_name "$root" "$name")

start_reader true
local_cids >"$work/before"
test ! -s "$work/before"
printf '%s fresh FILE store is empty before any Bitswap read.\n' "$mode"

provider_ip=$(docker inspect --format '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' "$KUBO_CONTAINER")
provider_id=$(kubo id -f='<id>')
request -H 'Content-Type: text/plain' --data-binary "/ip4/$provider_ip/tcp/4001/p2p/$provider_id" \
    "$QUARKUS_URL/ipfs/node/peers" >/dev/null

# Start with the root CID alone. Lookup fetches a single path including the root.
test "$(lookup_name "$root" "$name")" = "$expected_cid"
local_cids >"$work/after-lookup"
test "$(wc -l <"$work/after-lookup")" -eq "$deepest_shard"
test "$(LC_ALL=C comm -23 "$work/after-lookup" "$work/shards" | wc -l)" -eq 0
printf '%s Bitswap lookup matched ipfs resolve with exactly %s shards on the selected path.\n' "$mode" "$deepest_shard"

verify_listing
local_cids >"$work/after-listing"
diff -u "$work/shards" "$work/after-listing"
printf '%s Bitswap listing matched 81 name/CID pairs and persisted all %s HAMT shards.\n' "$mode" "$shards"

docker stop --time 15 "$app" "$KUBO_CONTAINER" >/dev/null
test "$(docker inspect --format '{{.State.Running}}' "$KUBO_CONTAINER")" = false
docker rm -v "$app" >/dev/null
start_reader false
local_cids >"$work/after-restart"
diff -u "$work/shards" "$work/after-restart"
verify_listing
test "$(lookup_name "$root" "$name")" = "$expected_cid"
test "$(lookup_name "$root" 'inexistente 世界 🐘.txt' --no-fail --output /dev/null --write-out '%{http_code}')" = 404
printf '%s fresh process reopened FILE with the Kubo peer stopped and Bitswap disabled. Listing and Unicode lookup matched Kubo; absent name returned 404.\n' "$mode"
