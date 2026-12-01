#!/usr/bin/env bash

# Send filenames as UTF-8 bytes across Docker hosts.
prepare_hamt_directory() {
    docker exec -i "$1" sh -es <<'HAMT_FIXTURE'
mkdir -p "/tmp/hamt/subdiretório"
cd /tmp/hamt
for i in $(seq 1 80); do
    printf "payload %s\n" "$i" >"ação 世界 🐘 $i.txt"
done
printf "nested file\n" >"subdiretório/arquivo.txt"
HAMT_FIXTURE
}

expected_hamt_names() {
    for i in $(seq 1 80); do
        printf 'ação 世界 🐘 %s.txt\n' "$i"
    done
    printf 'subdiretório\n'
}

resolve_name() {
    printf '/ipfs/%s/%s\n' "$1" "$2" | docker exec -i "$KUBO_CONTAINER" sh -c '
        IFS= read -r path
        ipfs --timeout=70s resolve "$path"
    '
}

lookup_name() {
    local cid=$1 name=$2
    shift 2
    printf '%s' "$name" | request --get --data-urlencode 'name@-' "$@" \
        "$QUARKUS_URL/unixfs/directory/$cid/entry"
}

# A link with only the hexadecimal bucket prefix points to a structural subshard.
walk_hamt_shards() {
    local cid=$1 width=$2 visit=$3 depth=$4 children child
    "$visit" "$cid" "$depth"
    children=$(kubo dag get --output-codec=dag-json "$cid" </dev/null |
        sed 's/},{/}\n{/g' |
        sed -nE 's/.*"Hash":\{"\/":"([^"]+)"\},"Name":"[0-9A-F]{'"$width"'}",.*/\1/p')
    if [[ -n "$children" ]]; then
        while IFS= read -r child; do
            walk_hamt_shards "$child" "$width" "$visit" "$((depth + 1))"
        done <<<"$children"
    fi
}
