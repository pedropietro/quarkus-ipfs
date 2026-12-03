#!/usr/bin/env bash
set -euo pipefail

mode=${1:?Usage: kubo-ipns-unixfs.sh jvm|native path-to-app}
artifact=${2:?Pass the packaged application}
source "$(dirname "${BASH_SOURCE[0]}")/kubo-test-lib.sh"
check_artifact "$mode" "$artifact"

network=quarkus-ipns-unixfs-$$-$RANDOM
app="$network-app"
kubo_node="$network-kubo"
# WAN DHT peers need non-private addresses. This subnet is confined to the internal Docker network.
prefix="11.$((RANDOM % 254 + 1)).$((RANDOM % 254 + 1))"
app_ip="$prefix.2"
kubo_ip="$prefix.3"
work=$(mktemp -d)
cleanup() {
    local status=$?
    cleanup_network "$status" "$network" "$app" "$kubo_node"
    rm -rf -- "$work"
}
trap cleanup EXIT

docker network create --internal --subnet "$prefix.0/24" "$network" >/dev/null
docker run -d --name "$kubo_node" --network "$network" --ip "$kubo_ip" \
    -e "TEST_IP=$kubo_ip" --entrypoint sh "$kubo_image" -ec '
        ipfs init --profile=server
        ipfs bootstrap rm --all
        ipfs config --json DNS.Resolvers "{}"
        ipfs config --json Routing.DelegatedRouters "[]"
        ipfs config --json Ipns.DelegatedPublishers "[]"
        ipfs config --json AutoConf.Enabled false
        ipfs config --json Discovery.MDNS.Enabled false
        ipfs config Routing.Type dhtserver
        # Broadcast wants to the embedded peer on the isolated WAN DHT subnet.
        ipfs config --json Internal.Bitswap.BroadcastControl.Enable false
        ipfs config --json Addresses.Swarm "[\"/ip4/$TEST_IP/tcp/4001\"]"
        exec ipfs daemon
    ' >/dev/null
await_ready kubo_ready "$kubo_node"

kubo() {
    docker exec -i "$kubo_node" ipfs --timeout=25s "$@"
}

request() {
    docker exec -i "$app" curl --fail --silent --show-error --max-time 35 "$@"
}

bitswap_counter() {
    kubo bitswap stat --enc=json | sed -nE "s/.*\"$1\":[[:space:]]*([0-9]+).*/\1/p"
}

assert_resolved_path() {
    local actual=$1 expected=$2
    if [[ "$actual" != "$expected" ]]; then
        printf 'IPNS resolved to %s, expected %s\n' "$actual" "$expected" >&2
        return 1
    fi
}

url=http://127.0.0.1:8080
kubo_id=$(kubo id -f='<id>')
start_app "$app" "$mode" "$artifact" --network "$network" --ip "$app_ip" \
    -e QUARKUS_IPFS_RUN_BITSWAP=true \
    -e "QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/$app_ip/tcp/4001" \
    -e "QUARKUS_IPFS_BOOTSTRAP_ADDRESSES=/ip4/$kubo_ip/tcp/4001/p2p/$kubo_id"
await_ready request "$url/ipfs/node/peer-id"
quarkus_id=$(request "$url/ipfs/node/peer-id")

kubo_has_quarkus_peer() {
    kubo swarm peers | grep -F "/p2p/$quarkus_id"
}
await_ready kubo_has_quarkus_peer

# Import different multiblock files on the two publishing nodes.
dd if=/dev/urandom of="$work/quarkus.bin" bs=1024 count=640 status=none
dd if=/dev/urandom of="$work/kubo.bin" bs=1024 count=640 status=none

quarkus_cid=$(request -H 'Content-Type: application/octet-stream' --data-binary @- \
    "$url/unixfs/file/stream" <"$work/quarkus.bin")
[[ "$quarkus_cid" == bafybei* ]]
published=$(request -i -H 'Content-Type: text/plain' --data-binary "/ipfs/$quarkus_cid" "$url/ipns?sequence=1")
grep -Eqi '^X-IPNS-Replicas: [1-9]' <<<"$published"
resolved_by_kubo=$(kubo name resolve --nocache "/ipns/$quarkus_id")
assert_resolved_path "$resolved_by_kubo" "/ipfs/$quarkus_cid"
kubo_local=$(kubo refs local)
[[ "$kubo_local" != *"$quarkus_cid"* ]]
received_before=$(bitswap_counter BlocksReceived)
kubo cat "$resolved_by_kubo" >"$work/read-by-kubo.bin"
cmp "$work/quarkus.bin" "$work/read-by-kubo.bin"
received_after=$(bitswap_counter BlocksReceived)
test "$received_after" -gt "$received_before"
printf '%s Quarkus -> Kubo: IPNS resolved to %s, file matched, Bitswap blocks received %s -> %s.\n' \
    "$mode" "$resolved_by_kubo" "$received_before" "$received_after"

docker exec -i "$kubo_node" sh -c 'cat >/tmp/kubo.bin' <"$work/kubo.bin"
kubo_cid=$(kubo add -Q --cid-version=1 --raw-leaves=true --chunker=size-262144 /tmp/kubo.bin)
[[ "$kubo_cid" == bafybei* && "$kubo_cid" != "$quarkus_cid" ]]
kubo name publish --resolve=false --v1compat=false --sequence=1 "/ipfs/$kubo_cid"
resolved_by_quarkus=$(request "$url/ipns/$kubo_id?minResults=1")
assert_resolved_path "$resolved_by_quarkus" "/ipfs/$kubo_cid"
resolved_cid=${resolved_by_quarkus#/ipfs/}
test "$(request "$url/ipfs/block/$resolved_cid/has")" = false
sent_before=$(bitswap_counter BlocksSent)
request "$url/unixfs/file/$resolved_cid/stream" >"$work/read-by-quarkus.bin"
cmp "$work/kubo.bin" "$work/read-by-quarkus.bin"
sent_after=$(bitswap_counter BlocksSent)
test "$sent_after" -gt "$sent_before"
printf '%s Kubo -> Quarkus: IPNS resolved to %s, file matched, Bitswap blocks sent %s -> %s.\n' \
    "$mode" "$resolved_by_quarkus" "$sent_before" "$sent_after"
