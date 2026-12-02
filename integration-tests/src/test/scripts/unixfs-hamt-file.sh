#!/usr/bin/env bash
set -euo pipefail

mode=${1:?Usage: unixfs-hamt-file.sh jvm|native path-to-app}
artifact=${2:?Pass the packaged integration-test application}
scripts=$(dirname "${BASH_SOURCE[0]}")
source "$scripts/kubo-test-lib.sh"
source "$scripts/kubo-hamt-fixture.sh"
check_artifact "$mode" "$artifact"

fixture="$scripts/../resources/unixfs-hamt"
network="quarkus-hamt-file-$$-$RANDOM"
app="$network-app"
clean="$network-clean"
recovery="$network-recovery"
QUARKUS_URL=http://127.0.0.1:8080
work=$(mktemp -d)
cleanup() {
    local status=$?
    cleanup_network "$status" "$network" "$app"
    docker volume rm "$clean" "$recovery" >/dev/null 2>&1 || true
    rm -rf -- "$work"
}
trap cleanup EXIT
docker network create --internal "$network" >/dev/null

start_file_app() {
    start_app "$app" "$mode" "$artifact" --network "$network" \
        --mount "type=volume,src=$1,dst=/ipfs-storage" \
        -e QUARKUS_IPFS_STORAGE_TYPE=FILE -e QUARKUS_IPFS_STORAGE_PATH=/ipfs-storage \
        -e QUARKUS_IPFS_RUN_BITSWAP=false
    await_ready request "$QUARKUS_URL/ipfs/node/peer-id"
}

request() {
    docker exec -i "$app" curl --fail --silent --show-error --max-time 20 "$@"
}

make_hamt() {
    request -H 'Content-Type: text/plain; charset=UTF-8' --data-binary @- "$@" \
        "$QUARKUS_URL/unixfs/directory/hamt?fanout=8&withSize=true"
}

has_block() {
    request "$QUARKUS_URL/ipfs/block/$1/has"
}

local_cids() {
    request "$QUARKUS_URL/ipfs/block/list" | tr -d '[] ' | tr ',' '\n' | sed '/^$/d' | LC_ALL=C sort
}

seed_targets() {
    local sample cid hex stored
    while IFS=$'\t' read -r sample cid hex; do
        [[ "$sample" == unicode ]] || continue
        [[ "$cid" == bafkrei* || "$cid" == "$file" ]] || continue
        stored=$(
            if [[ "$hex" != - ]]; then printf '%b' "$(sed 's/../\\x&/g' <<<"$hex")"; fi |
                request -H 'Content-Type: application/octet-stream' --data-binary @- \
                    "$QUARKUS_URL/unixfs/block/$cid"
        )
        test "$stored" = "$cid"
    done <"$fixture/blocks.tsv"
}

make_parent() {
    local nested_result=$1
    printf '%s\t%s\tsubdiretório\n' "${nested_result#* }" "${nested_result%% *}" | make_hamt
}

# Use the pinned multilevel shard graph and check that the obstruction targets a structural child.
nested=$(awk -F '\t' '$1 == "unicode" {print $3}' "$fixture/roots.tsv")
file=$(awk -F '\t' '$1 == "unicode" && $2 == "árvore.txt" {print $3}' "$fixture/entries.tsv")
blocked_shard=bafybeiayl544enttvvs5cwks4kupzz6kmfgvgahmqeeqg4twfzy2niwaiu
descendant=bafybeiftssn62myuu27zjlznpppouuyuuz2okerwsmomkzxqiu24xshisy
awk -F '\t' '$1 == "unicode" {print $4 "\t" $3 "\t" $2}' "$fixture/entries.tsv" >"$work/input"
awk -F '\t' '$1 == "unicode" {print $3 " " $2}' "$fixture/entries.tsv" | LC_ALL=C sort >"$work/expected"
printf '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcd' >"$work/content"

start_file_app "$clean"
seed_targets
test "$(has_block "$blocked_shard")" = false
baseline=$(make_hamt <"$work/input")
test "${baseline%% *}" = "$nested"
test "$(has_block "$descendant")" = true
parent_baseline=$(make_parent "$baseline")
parent="${parent_baseline%% *}"
target=$(docker exec "$app" find /ipfs-storage/blocks -type f -iname "${blocked_shard#b}.data")
test -n "$target"
local_cids >"$work/clean"
docker stop --time 15 "$app" >/dev/null
docker rm "$app" >/dev/null

start_file_app "$recovery"
seed_targets
test "$(has_block "$descendant")" = false
test "$(has_block "$blocked_shard")" = false
docker exec "$app" mkdir -p "$target"
docker exec "$app" touch "$target/obstruction"
status=$(make_hamt --no-fail --output /dev/null --write-out '%{http_code}' <"$work/input")
test "$status" = 500
docker logs "$app" >"$work/failed-write.log" 2>&1
grep -F "Failed to store IPFS block $blocked_shard" "$work/failed-write.log" >/dev/null
test "$(has_block "$descendant")" = true
test "$(has_block "$blocked_shard")" = false
test "$(has_block "$nested")" = false
printf '%s FILE write failed on subshard %s; descendant persisted and HAMT root stayed absent.\n' "$mode" "$blocked_shard"

docker exec "$app" rm -- "$target/obstruction"
docker exec "$app" rmdir "$target"
retried=$(make_hamt <"$work/input")
test "$retried" = "$baseline"
test "$(make_parent "$retried")" = "$parent_baseline"
local_cids >"$work/retried"
diff -u "$work/clean" "$work/retried"
printf '%s FILE retry reproduced the clean HAMT CIDs, Tsize and block set.\n' "$mode"

docker stop --time 15 "$app" >/dev/null
docker rm "$app" >/dev/null
start_file_app "$recovery"
local_cids >"$work/reopened"
diff -u "$work/clean" "$work/reopened"
test "$(lookup_name "$parent" 'subdiretório')" = "/ipfs/$nested"
request "$QUARKUS_URL/unixfs/directory/$nested/entries" | LC_ALL=C sort >"$work/actual"
diff -u "$work/expected" "$work/actual"
test "$(lookup_name "$nested" 'árvore.txt')" = "/ipfs/$file"
request "$QUARKUS_URL/unixfs/file/$file" >"$work/read"
cmp "$work/content" "$work/read"
printf '%s FILE reopened the same volume without Bitswap; listing, Unicode lookup and nested file bytes matched.\n' "$mode"
