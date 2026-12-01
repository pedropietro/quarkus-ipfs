#!/usr/bin/env bash

verify_hamt_consumer() {
    local sample fanout width cid deepest_shard status
    local input="$work/hamt"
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
    done

    start_app "$app" "$mode" "$artifact" --network "$network" \
        --mount "type=bind,src=$input,dst=/hamt,readonly" \
        -e IPFS_TEST_HAMT_FIXTURE=/hamt -e QUARKUS_IPFS_RUN_BITSWAP=false
    status=$(timeout --kill-after=10s 90s docker wait "$app")
    docker logs "$app"
    test "$status" = 0
}

kubo() {
    docker exec -i "$kubo" ipfs --timeout=70s "$@"
}

stage_hamt_shard() {
    local cid=$1 depth=$2
    kubo block get "$cid" </dev/null >"$sample/blocks/$cid"
    if (( depth > deepest_shard )); then
        deepest_shard=$depth
    fi
}
