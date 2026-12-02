#!/usr/bin/env bash

verify_hamt_consumer() {
    local sample fanout width cid deepest_shard deepest_cid status
    local input="$work/hamt"
    local -a write_env=()
    mkdir -p "$input"
    docker run -d --name "$kubo" --network "$network" --entrypoint sh "$kubo_image" -ec '
        ipfs init --profile=test
        touch /tmp/hamt-ready
        exec sleep infinity
    ' >/dev/null
    await_ready docker exec "$kubo" test -f /tmp/hamt-ready
    source "$root/integration-tests/src/test/scripts/kubo-hamt-fixture.sh"
    prepare_hamt_directory "$kubo"
    expected_hamt_names | LC_ALL=C sort >"$input/names"

    for fanout in 8 256; do
        sample="$input/$fanout"
        mkdir -p "$sample/blocks"
        width=1
        if (( fanout == 256 )); then width=2; fi
        cid=$(kubo add -Q --recursive --pin=false --cid-version=1 --max-directory-links=4 \
            --max-hamt-fanout="$fanout" /tmp/hamt)
        printf '%s\n' "$cid" >"$sample/root"
        kubo ls --size=false --resolve-type=false "/ipfs/$cid" >"$sample/ipfs-ls"
        deepest_shard=0
        walk_hamt_shards "$cid" "$width" stage_hamt_shard 1
        if (( deepest_shard < (fanout == 8 ? 3 : 2) )); then
            printf 'Expected multiple HAMT shard levels for fanout %s, got %s.\n' "$fanout" "$deepest_shard" >&2
            return 1
        fi
        printf '%s\n' "$deepest_shard" >"$sample/depth"
        if [[ "$hamt_lookup" == true ]]; then
            prepare_hamt_lookups "$cid" "$deepest_cid" "$sample/lookup.tsv"
        fi
    done

    if [[ "$hamt_write" == true ]]; then
        write_env=(-e IPFS_TEST_HAMT_OUTPUT=/tmp/hamt-written)
    fi
    start_app "$app" "$mode" "$artifact" --network "$network" \
        --mount "type=bind,src=$input,dst=/hamt,readonly" \
        -e IPFS_TEST_HAMT_FIXTURE=/hamt -e QUARKUS_IPFS_RUN_BITSWAP=false "${write_env[@]}"
    status=$(timeout --kill-after=10s 90s docker wait "$app")
    docker logs "$app"
    test "$status" = 0
    if [[ "$hamt_write" == true ]]; then
        docker cp "$app:/tmp/hamt-written" "$work/hamt-written"
        verify_written_hamt "$work/hamt-written"
    fi
}


verify_written_hamt() {
    local output=$1 fanout sample root_cid nested empty width deepest_shard deepest_cid
    local path cid codec stored name resolved
    local KUBO_CONTAINER="$kubo"

    for path in "$output"/blocks/*; do
        cid=${path##*/}
        case "$cid" in
            bafkrei*) codec=raw ;;
            bafybei*) codec=dag-pb ;;
            *) printf 'Unexpected consumer block CID %s\n' "$cid" >&2; return 1 ;;
        esac
        stored=$(kubo block put --cid-codec="$codec" --mhtype=sha2-256 <"$path")
        test "$stored" = "$cid"
    done

    for fanout in 8 256; do
        sample="$output/$fanout"
        root_cid=$(<"$sample/root")
        nested=$(<"$sample/nested")
        empty=$(<"$sample/empty")
        width=2
        if (( fanout == 8 )); then width=1; fi
        deepest_shard=0
        walk_hamt_shards "$root_cid" "$width" record_hamt_depth 1
        test "$deepest_shard" -ge "$((fanout == 8 ? 5 : 2))"

        compare_written_listing "$root_cid" "$sample/root-ls"
        compare_written_listing "$nested" "$sample/nested-ls"
        kubo ls --size=false --resolve-type=false "/ipfs/$empty" >"$sample/empty-ls"
        test ! -s "$sample/empty-ls"

        while IFS=$'\t' read -r cid name _; do
            resolved=$(resolve_name "$root_cid" "$name")
            if [[ "$resolved" != "/ipfs/$cid" ]]; then
                printf 'ipfs resolve for %s in %s: expected /ipfs/%s, got %s\n' \
                    "$name" "$root_cid" "$cid" "$resolved" >&2
                return 1
            fi
        done <"$sample/resolve.tsv"
        if resolve_name "$root_cid" 'inexistente 世界 🐘.txt' >"$sample/missing" 2>&1; then
            printf 'Kubo unexpectedly resolved an absent entry in %s\n' "$root_cid" >&2
            return 1
        fi
        grep -Eq 'no link named|no such link' "$sample/missing"
        if [[ "$hamt_sized_write" == true ]]; then
            python3 -B "$fixture/kubo/hamt-size.py" "$kubo" "$output/blocks" "$sample"
        fi
        printf 'Maven Central consumer wrote HAMT fanout=%s shardLevels=%s verified by ipfs ls and ipfs resolve.\n' \
            "$fanout" "$deepest_shard"
    done
}

compare_written_listing() {
    local cid=$1 expected=$2
    LC_ALL=C sort "$expected" >"$expected.sorted"
    kubo ls --size=false --resolve-type=false "/ipfs/$cid" | LC_ALL=C sort >"$expected.actual"
    diff -u "$expected.sorted" "$expected.actual"
}

prepare_hamt_lookups() {
    local root_cid=$1 shard=$2 manifest=$3 name resolved
    local KUBO_CONTAINER="$kubo"
    local -a collisions
    local absent='inexistente 世界 🐘.txt'

    # Entries in this deepest shard have a common hash prefix through its ancestors.
    kubo ls --size=false --resolve-type=false "/ipfs/$shard" | LC_ALL=C sort | cut -d' ' -f2- >"$manifest.names"
    mapfile -t collisions <"$manifest.names"
    test "${#collisions[@]}" -ge 2
    for name in "${collisions[0]}" "${collisions[1]}" 'subdiretório'; do
        resolved=$(resolve_name "$root_cid" "$name")
        [[ "$resolved" == /ipfs/* ]]
        printf '%s\t%s\n' "$name" "${resolved#/ipfs/}"
    done >"$manifest"
    if resolve_name "$root_cid" "$absent" >"$manifest.missing" 2>&1; then
        printf 'Kubo unexpectedly resolved an absent name: %s\n' "$absent" >&2
        return 1
    fi
    grep -Eq 'no link named|no such link' "$manifest.missing"
    printf '%s\t\n' "$absent" >>"$manifest"
}

kubo() {
    docker exec -i "$kubo" ipfs --timeout=70s "$@"
}

stage_hamt_shard() {
    local cid=$1 depth=$2
    kubo block get "$cid" </dev/null >"$sample/blocks/$cid"
    record_hamt_depth "$cid" "$depth"
}

record_hamt_depth() {
    local cid=$1 depth=$2
    if (( depth > deepest_shard )); then
        deepest_shard=$depth
        deepest_cid=$cid
    fi
}
