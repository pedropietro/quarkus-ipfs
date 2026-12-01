#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/kubo-test-lib.sh"
source "$(dirname "${BASH_SOURCE[0]}")/kubo-hamt-fixture.sh"

work=$(mktemp -d)
app=
cleanup() {
    local status=$?
    if [[ -n "$app" ]]; then
        cleanup_network "$status" "$network" "$app" "$KUBO_CONTAINER"
    fi
    rm -rf "$work"
}
trap cleanup EXIT

if (( $# > 0 )); then
    mode=$1
    artifact=${2:?Pass the packaged application}
    check_artifact "$mode" "$artifact"
    network=quarkus-kubo-unixfs-$$-$RANDOM
    app="$network-app"
    KUBO_CONTAINER="$network-kubo"
    QUARKUS_URL=http://127.0.0.1:8080
    docker network create --internal "$network" >/dev/null
    docker run -d --name "$KUBO_CONTAINER" --network "$network" --entrypoint sh "$kubo_image" -ec '
        ipfs init --profile=test
        ipfs config Addresses.API /ip4/0.0.0.0/tcp/5001
        ipfs config Import.UnixFSChunker size-131072
        ipfs config --json Import.UnixFSFileMaxLinks 64
        exec ipfs daemon --offline
    ' >/dev/null
    start_app "$app" "$mode" "$artifact" --network "$network" \
        -e QUARKUS_HTTP_LIMITS_MAX_BODY_SIZE=64M \
        -e "QUARKUS_IPFS_KUBO_API_URL=http://$KUBO_CONTAINER:5001" -e QUARKUS_IPFS_KUBO_TIMEOUT=PT120S
    await_ready kubo_ready "$KUBO_CONTAINER"
    await_ready docker exec "$app" curl --fail --silent --max-time 1 "$QUARKUS_URL/ipfs/node/peer-id"
else
    : "${QUARKUS_URL:?Set QUARKUS_URL to a fresh integration-test application URL}"
    : "${KUBO_CONTAINER:?Set KUBO_CONTAINER to the offline Kubo container name}"
fi

kubo() {
    docker exec -i "$KUBO_CONTAINER" ipfs --timeout=70s "$@"
}

request() {
    if [[ -n "$app" ]]; then
        docker exec -i "$app" curl --fail --silent --show-error --max-time 30 "$@"
    else
        curl --fail --silent --show-error --max-time 30 "$@"
    fi
}


compare_lookup() {
    local cid=$1 name=$2 expected actual
    expected=$(resolve_name "$cid" "$name")
    actual=$(lookup_name "$cid" "$name")
    if [[ "$actual" != "$expected" ]]; then
        printf 'Lookup mismatch for %s in %s: expected %s, got %s\n' "$name" "$cid" "$expected" "$actual" >&2
        return 1
    fi
}

expect_lookup_status() {
    local cid=$1 name=$2 expected=$3 actual
    actual=$(lookup_name "$cid" "$name" --no-fail --output /dev/null --write-out '%{http_code}')
    if [[ "$actual" != "$expected" ]]; then
        printf 'Lookup status for %s in %s: expected %s, got %s\n' "$name" "$cid" "$expected" "$actual" >&2
        return 1
    fi
}

compare_absent_lookup() {
    local cid=$1 name=$2 expected_error=${3:-no link named|no such link}
    if resolve_name "$cid" "$name" >"$work/missing-out" 2>"$work/missing-error"; then
        printf 'Kubo resolved a name that should be absent: %s\n' "$name" >&2
        return 1
    fi
    if ! grep -Eq "$expected_error" "$work/missing-error"; then
        cat "$work/missing-error" >&2
        return 1
    fi
    expect_lookup_status "$cid" "$name" 404
}

store_unixfs_block() {
    local cid=$1 stored
    stored=$(kubo block get "$cid" </dev/null | request -H 'Content-Type: application/octet-stream' \
        --data-binary @- "$QUARKUS_URL/unixfs/block/$cid")
    test "$stored" = "$cid"
}

export_unixfs_block() {
    local cid=$1 codec stored
    case "$cid" in
        bafkrei*) codec=raw ;;
        bafybei*) codec=dag-pb ;;
        *) printf 'Unexpected block CID %s\n' "$cid" >&2; return 1 ;;
    esac
    stored=$(request "$QUARKUS_URL/ipfs/block/$cid" </dev/null | kubo block put --cid-codec="$codec" --mhtype=sha2-256)
    test "$stored" = "$cid"
}

quarkus_block_cids() {
    request "$QUARKUS_URL/ipfs/block/list" | tr -d '[] ' | tr ',' '\n' | sed '/^$/d' | LC_ALL=C sort
}

make_directory() {
    request -H 'Content-Type: text/plain; charset=UTF-8' --data-binary @- "$QUARKUS_URL/unixfs/directory"
}

compare_directory() {
    local producer=$1 sample=$2 cid=$3
    kubo ls --size=false --resolve-type=false "/ipfs/$cid" >"$work/cli-list"
    request "$QUARKUS_URL/unixfs/directory/$cid/entries" >"$work/api-list"
    if [[ -s "$work/api-list" ]]; then
        printf '\n' >>"$work/api-list"
    fi
    diff -u "$work/cli-list" "$work/api-list"
    test "$(request "$QUARKUS_URL/unixfs/directory/$cid")" = "$(cut -d' ' -f2- "$work/cli-list")"
    case "$sample" in
        root) grep -Fq ' préface 世界.txt' "$work/cli-list" ;;
        empty) test ! -s "$work/cli-list" ;;
        nested) grep -Fq ' ação.txt' "$work/cli-list" ;;
    esac
    printf '%s %s directory: DagService names and CIDs matched ipfs ls in order.\n' "$producer" "$sample"
}

# Distinct payloads keep the two content-addressed block sets independent.
dd if=/dev/urandom of="$work/quarkus.bin" bs=262144 count=175 status=none
dd if=/dev/urandom of="$work/kubo.bin" bs=524529 count=1 status=none

quarkus_file=$(request --max-time 120 -X POST -H 'Content-Type: application/octet-stream' --upload-file - \
    "$QUARKUS_URL/unixfs/file/stream" <"$work/quarkus.bin")
quarkus_empty=$(make_directory </dev/null)
quarkus_nested=$(printf '%s ação.txt\n' "$quarkus_file" | make_directory)
quarkus_dir=$(printf '%s payload.bin\n%s empty\n%s nested\n%s préface 世界.txt\n' \
    "$quarkus_file" "$quarkus_empty" "$quarkus_nested" "$quarkus_file" | make_directory)
quarkus_block_cids >"$work/quarkus-blocks"
while IFS= read -r cid; do
    export_unixfs_block "$cid"
done <"$work/quarkus-blocks"

first_child=$(kubo refs "/ipfs/$quarkus_file" | sed -n '1p')
[[ "$first_child" == bafybei* ]]
kubo cat "/ipfs/$quarkus_file" >"$work/read-by-kubo.bin"
cmp "$work/quarkus.bin" "$work/read-by-kubo.bin"
kubo cat "/ipfs/$quarkus_dir/payload.bin" >"$work/read-by-kubo-dir.bin"
cmp "$work/quarkus.bin" "$work/read-by-kubo-dir.bin"
printf 'Quarkus -> Kubo: nested file and directory entry matched.\n'

# Compare both extension import paths against the same explicit Kubo CLI options.
compare_add_cid() {
    local label=$1 file=$2
    local embedded kubo_cid client_cid
    embedded=$(request --max-time 180 -X POST -H 'Content-Type: application/octet-stream' --upload-file - \
        "$QUARKUS_URL/unixfs/file/stream" <"$file")
    docker exec -i "$KUBO_CONTAINER" sh -c 'cat >/tmp/cid-fixture.bin' <"$file"
    kubo_cid=$(kubo add -Q --pin=false --cid-version=1 --raw-leaves=true --chunker=size-262144 \
        --hash=sha2-256 --max-file-links=174 --trickle=false /tmp/cid-fixture.bin)
    if [[ "$embedded" != "$kubo_cid" ]]; then
        printf 'CID mismatch (%s): DagService=%s ipfs add=%s\n' "$label" "$embedded" "$kubo_cid" >&2
        return 1
    fi
    if [[ -n "$app" ]]; then
        client_cid=$(request --max-time 180 -X POST -H 'Content-Type: application/octet-stream' --upload-file - \
            "$QUARKUS_URL/kubo/file?pin=false" <"$file")
        if [[ "$client_cid" != "$kubo_cid" ]]; then
            printf 'CID mismatch (%s): KuboClient=%s ipfs add=%s\n' "$label" "$client_cid" "$kubo_cid" >&2
            return 1
        fi
    fi
    printf 'CID match (%s): %s\n' "$label" "$embedded"
}

truncate -s 0 "$work/empty.bin"
truncate -s 262144 "$work/exact.bin"
compare_add_cid 'empty' "$work/empty.bin"
compare_add_cid 'exactly 256 KiB' "$work/exact.bin"
if [[ -n "$app" ]]; then
    # With its 128 KiB default, Kubo splits the last 256 KiB fixture into two blocks.
    default_cid=$(kubo add -Q --pin=false --cid-version=1 /tmp/cid-fixture.bin)
    explicit_cid=$(kubo add -Q --pin=false --cid-version=1 --chunker=size-262144 /tmp/cid-fixture.bin)
    test "$default_cid" != "$explicit_cid"
    printf 'Kubo default chunker (128 KiB) produced a different CID from the pinned 256 KiB profile.\n'
fi
truncate -s 262267 "$work/over.bin"
compare_add_cid '256 KiB + 123 bytes' "$work/over.bin"
for chunks in 173 174; do
    truncate -s "$((chunks * 262144))" "$work/boundary.bin"
    compare_add_cid "$chunks chunks" "$work/boundary.bin"
done
compare_add_cid '175 chunks' "$work/quarkus.bin"


compare_directory Nabu root "$quarkus_dir"
compare_directory Nabu empty "$quarkus_empty"
compare_directory Nabu nested "$quarkus_nested"

docker exec "$KUBO_CONTAINER" mkdir -p /tmp/quarkus-unixfs/root/empty /tmp/quarkus-unixfs/root/nested
docker exec -i "$KUBO_CONTAINER" sh -ec '
    cd /tmp/quarkus-unixfs/root
    cat >payload.bin
    printf unicode >"préface 世界.txt"
    printf nested >"nested/ação.txt"
' <"$work/kubo.bin"
kubo_dir=$(kubo add -Q --recursive --empty-dirs --pin=false --cid-version=1 --raw-leaves=false \
    --max-file-links=2 /tmp/quarkus-unixfs/root)
kubo_file=$(kubo resolve "/ipfs/$kubo_dir/payload.bin")
kubo_empty=$(kubo resolve "/ipfs/$kubo_dir/empty")
kubo_nested=$(kubo resolve "/ipfs/$kubo_dir/nested")
kubo_blocks=$(kubo refs -r -u "/ipfs/$kubo_dir")
while IFS= read -r cid; do
    store_unixfs_block "$cid"
done <<<"$kubo_dir"$'\n'"$kubo_blocks"

compare_directory Kubo root "$kubo_dir"
compare_directory Kubo empty "${kubo_empty#/ipfs/}"
compare_directory Kubo nested "${kubo_nested#/ipfs/}"
compare_lookup "$kubo_dir" 'préface 世界.txt'
compare_lookup "${kubo_nested#/ipfs/}" 'ação.txt'
compare_absent_lookup "$kubo_dir" 'inexistente 世界.txt'
compare_absent_lookup "${kubo_empty#/ipfs/}" 'ação.txt'
printf 'Flat UnixFS lookup matched ipfs resolve for Unicode and absent names.\n'
request "$QUARKUS_URL/unixfs/file/${kubo_file#/ipfs/}" >"$work/read-by-quarkus.bin"
cmp "$work/kubo.bin" "$work/read-by-quarkus.bin"
request "$QUARKUS_URL/unixfs/file/${kubo_file#/ipfs/}/stream" >"$work/streamed-by-quarkus.bin"
cmp "$work/kubo.bin" "$work/streamed-by-quarkus.bin"
printf 'Kubo -> Quarkus: nested file and directory entry matched.\n'

expect_invalid_directory() {
    local cid=$1 status
    status=$(request --no-fail --output /dev/null --write-out '%{http_code}' "$QUARKUS_URL/unixfs/directory/$cid/entries")
    test "$status" = 500
}

copy_hamt_shard() {
    local cid=$1 depth=$2
    store_unixfs_block "$cid"
    if (( depth > deepest_shard )); then
        deepest_shard=$depth
        deepest_cid=$cid
    fi
}

prepare_hamt_directory "$KUBO_CONTAINER"
expected_hamt_names | LC_ALL=C sort >"$work/hamt-names-expected"

for fanout in 8 256; do
    hamt_root=$(kubo add -Q --recursive --pin=false --cid-version=1 --max-directory-links=4 \
        --max-hamt-fanout="$fanout" /tmp/hamt)
    width=1
    deepest_shard=0
    if (( fanout == 8 )); then
        # Ensure root-only storage fails for a real HAMT with subshards.
        store_unixfs_block "$hamt_root"
        expect_invalid_directory "$hamt_root"
        branch=$(kubo refs "/ipfs/$hamt_root" | sed -n '1p')
        kubo ls --size=false --resolve-type=false "/ipfs/$branch" | cut -d' ' -f2- >"$work/branch-names"
        mapfile -t branch_names <"$work/branch-names"
        test "${#branch_names[@]}" -ge 2
        expect_lookup_status "$hamt_root" "${branch_names[0]}" 500
        walk_hamt_shards "$branch" "$width" copy_hamt_shard 2
        compare_lookup "$hamt_root" "${branch_names[0]}"
        compare_lookup "$hamt_root" "${branch_names[1]}"
        expect_invalid_directory "$hamt_root"
        printf 'HAMT lookup matched ipfs resolve through a single loaded branch and failed when its required shard was missing.\n'
    else
        width=2
    fi
    # Deliberately leave every named entry block in Kubo. DagService only needs the shard blocks.
    walk_hamt_shards "$hamt_root" "$width" copy_hamt_shard 1
    if (( fanout == 8 )); then
        test "$deepest_shard" -ge 3
    fi

    # Kubo enumerates HAMT shards in parallel, so compare the exact mappings independent of order.
    kubo ls --size=false --resolve-type=false "/ipfs/$hamt_root" | LC_ALL=C sort >"$work/hamt-cli"
    request "$QUARKUS_URL/unixfs/directory/$hamt_root/entries" | LC_ALL=C sort >"$work/hamt-api"
    diff -u "$work/hamt-cli" "$work/hamt-api"
    cut -d' ' -f2- "$work/hamt-cli" | LC_ALL=C sort >"$work/hamt-names-cli"
    diff -u "$work/hamt-names-expected" "$work/hamt-names-cli"
    request "$QUARKUS_URL/unixfs/directory/$hamt_root" | LC_ALL=C sort >"$work/hamt-names-api"
    diff -u "$work/hamt-names-cli" "$work/hamt-names-api"
    printf 'Kubo HAMT (fanout %s, %s shard levels): 81 Unicode name/CID pairs matched ipfs ls.\n' \
        "$fanout" "$deepest_shard"

    # Entries in the deepest shard share the hash prefix through every ancestor.
    kubo ls --size=false --resolve-type=false "/ipfs/$deepest_cid" | cut -d' ' -f2- >"$work/collision-names"
    mapfile -t collision_names <"$work/collision-names"
    test "${#collision_names[@]}" -ge 2
    compare_lookup "$hamt_root" "${collision_names[0]}"
    compare_lookup "$hamt_root" "${collision_names[1]}"
    compare_lookup "$hamt_root" 'ação 世界 🐘 80.txt'
    compare_lookup "$hamt_root" 'subdiretório'
    compare_absent_lookup "$hamt_root" 'inexistente 世界 🐘.txt'
    printf 'HAMT lookup (fanout %s, %s shard levels) matched ipfs resolve for Unicode, hash collisions and absence.\n' \
        "$fanout" "$deepest_shard"
done

# DAG-PB Data encodes a HAMT with an unsupported hash, or a set bit with no link.
for metadata in '\x0a\x06\x08\x05\x28\x01\x30\x08' '\x0a\x09\x08\x05\x12\x01\x01\x28\x22\x30\x08'; do
    invalid_hamt=$(printf '%b' "$metadata" | kubo block put --cid-codec=dag-pb --mhtype=sha2-256)
    store_unixfs_block "$invalid_hamt"
    expect_invalid_directory "$invalid_hamt"
done
printf 'DagService rejected unsupported HAMT hash metadata and a bitmap/link mismatch.\n'

make_hamt_directory() {
    request -H 'Content-Type: text/plain; charset=UTF-8' --data-binary @- \
        "$QUARKUS_URL/unixfs/directory/hamt?fanout=$1"
}

compare_written_hamt_listing() {
    local cid=$1 entries=$2
    awk -F '\t' '{ print $2 " " $3 }' "$entries" | LC_ALL=C sort >"$work/written-hamt-expected"
    kubo ls --size=false --resolve-type=false "/ipfs/$cid" | LC_ALL=C sort >"$work/written-hamt-cli"
    diff -u "$work/written-hamt-expected" "$work/written-hamt-cli"
}

assert_written_hamt_lookup() {
    local root=$1 name=$2 target=$3 actual
    actual=$(resolve_name "$root" "$name")
    if [[ "$actual" != "/ipfs/$target" ]]; then
        printf 'ipfs resolve mismatch in DagService HAMT %s for %s: expected /ipfs/%s, got %s\n' \
            "$root" "$name" "$target" "$actual" >&2
        return 1
    fi
}

record_written_shard_depth() {
    local depth=$2
    if (( depth > written_depth )); then
        written_depth=$depth
    fi
}

# Write the source DAG entirely through DagService and transport its original blocks to offline Kubo.
quarkus_block_cids >"$work/before-hamt-write"
first_payload='DagService HAMT original payload'
second_payload='DagService HAMT collision payload'
first_cid=$(printf '%s' "$first_payload" | request -H 'Content-Type: application/octet-stream' \
    --data-binary @- "$QUARKUS_URL/unixfs/file")
second_cid=$(printf '%s' "$second_payload" | request -H 'Content-Type: application/octet-stream' \
    --data-binary @- "$QUARKUS_URL/unixfs/file")
test "$first_cid" != "$second_cid"
printf '%s\t%s\tarquivo.txt\n' "${#second_payload}" "$second_cid" >"$work/written-hamt-nested"
: >"$work/written-hamt-empty"

for fanout in 8 256; do
    nested=$(make_hamt_directory "$fanout" <"$work/written-hamt-nested")
    empty=$(make_hamt_directory "$fanout" <"$work/written-hamt-empty")
    nested_size=$(request "$QUARKUS_URL/ipfs/block/$nested" | wc -c)
    empty_size=$(request "$QUARKUS_URL/ipfs/block/$empty" | wc -c)

    # These Unicode names share the first four bucket groups at fanout 8.
    {
        printf '%s\t%s\tação 世界 🐘 25.txt\n' "${#first_payload}" "$first_cid"
        printf '%s\t%s\tação 世界 🐘 28.txt\n' "${#second_payload}" "$second_cid"
        printf '%s\t%s\tcópia.txt\n' "${#first_payload}" "$first_cid"
        printf '%s\t%s\tsubdiretório\n' "$((nested_size + ${#second_payload}))" "$nested"
        printf '%s\t%s\tvazio\n' "$((empty_size))" "$empty"
    } >"$work/written-hamt-root"
    root=$(make_hamt_directory "$fanout" <"$work/written-hamt-root")

    quarkus_block_cids >"$work/after-hamt-write"
    LC_ALL=C comm -13 "$work/before-hamt-write" "$work/after-hamt-write" >"$work/written-hamt-blocks"
    while IFS= read -r cid; do
        export_unixfs_block "$cid"
    done <"$work/written-hamt-blocks"
    mv "$work/after-hamt-write" "$work/before-hamt-write"

    width=2
    min_depth=2
    if (( fanout == 8 )); then
        width=1
        min_depth=5
    fi
    written_depth=0
    walk_hamt_shards "$root" "$width" record_written_shard_depth 1
    test "$written_depth" -ge "$min_depth"

    compare_written_hamt_listing "$root" "$work/written-hamt-root"
    compare_written_hamt_listing "$nested" "$work/written-hamt-nested"
    compare_written_hamt_listing "$empty" "$work/written-hamt-empty"
    while IFS=$'\t' read -r _ cid name; do
        assert_written_hamt_lookup "$root" "$name" "$cid"
    done <"$work/written-hamt-root"
    assert_written_hamt_lookup "$root" 'subdiretório/arquivo.txt' "$second_cid"
    compare_absent_lookup "$root" 'inexistente 世界 🐘.txt'
    # Kubo 0.43.1 reports the omitted bitmap when resolving inside an empty shard.
    compare_absent_lookup "$empty" 'arquivo.txt' "'Data' field not present"
    printf 'DagService -> Kubo HAMT (fanout %s, %s shard levels): ipfs ls and ipfs resolve matched Unicode, collisions, repeated CIDs, nested and empty directories, and absent names.\n' \
        "$fanout" "$written_depth"
done
