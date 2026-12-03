#!/usr/bin/env bash
set -euo pipefail

mode=${1:?Usage: kubo-unixfs-bitswap.sh jvm|native path-to-app}
artifact=${2:?Pass the packaged application}
source "$(dirname "${BASH_SOURCE[0]}")/kubo-test-lib.sh"
check_artifact "$mode" "$artifact"

network=quarkus-unixfs-bitswap-$$-$RANDOM
app="$network-app"
kubo_node="$network-kubo"
work=$(mktemp -d)
cleanup() {
    local status=$?
    cleanup_network "$status" "$network" "$app" "$kubo_node"
    rm -rf -- "$work"
}
trap cleanup EXIT

docker network create --internal "$network" >/dev/null
docker run -d --name "$kubo_node" --network "$network" --entrypoint sh "$kubo_image" -ec '
    ipfs init --profile=server
    ipfs bootstrap rm --all
    ipfs config --json DNS.Resolvers "{}"
    ipfs config --json Routing.DelegatedRouters "[]"
    ipfs config --json Ipns.DelegatedPublishers "[]"
    ipfs config --json AutoConf.Enabled false
    ipfs config Routing.Type none
    ipfs config --json Discovery.MDNS.Enabled false
    ipfs config --json Swarm.AddrFilters "[]"
    ipfs config --json Addresses.Swarm "[\"/ip4/0.0.0.0/tcp/4001\"]"
    exec ipfs daemon
' >/dev/null
await_ready kubo_ready "$kubo_node"

kubo() {
    docker exec -i "$kubo_node" ipfs --timeout=25s "$@"
}

request() {
    docker exec -i "$app" curl --fail --silent --show-error --max-time 35 "$@"
}

url=http://127.0.0.1:8080
start_app "$app" "$mode" "$artifact" --network "$network" -e QUARKUS_IPFS_RUN_BITSWAP=true
await_ready request "$url/ipfs/node/peer-id"
kubo_ip=$(docker inspect --format '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' "$kubo_node")
kubo_id=$(kubo id -f='<id>')
request -H 'Content-Type: text/plain' --data-binary "/ip4/$kubo_ip/tcp/4001/p2p/$kubo_id" "$url/ipfs/node/peers"

# Distinct multiblock files are imported only by their source peer.
dd if=/dev/urandom of="$work/quarkus.bin" bs=1024 count=640 status=none
dd if=/dev/urandom of="$work/kubo.bin" bs=1024 count=640 status=none

quarkus_cid=$(request -H 'Content-Type: application/octet-stream' --data-binary @- \
    "$url/unixfs/file/stream" <"$work/quarkus.bin")
[[ "$quarkus_cid" == bafybei* ]]
kubo_local=$(kubo refs local)
[[ "$kubo_local" != *"$quarkus_cid"* ]]
kubo cat "/ipfs/$quarkus_cid" >"$work/read-by-kubo.bin"
cmp "$work/quarkus.bin" "$work/read-by-kubo.bin"
printf '%s Quarkus -> Kubo: UnixFS file retrieved by root CID via Bitswap.\n' "$mode"

docker exec -i "$kubo_node" sh -c 'cat >/tmp/kubo.bin' <"$work/kubo.bin"
kubo_cid=$(kubo add -Q --cid-version=1 --raw-leaves=true --chunker=size-262144 /tmp/kubo.bin)
[[ "$kubo_cid" == bafybei* ]]
quarkus_local=$(request "$url/ipfs/block/list")
[[ "$quarkus_local" != *"$kubo_cid"* ]]
request "$url/unixfs/file/$kubo_cid/stream" >"$work/read-by-quarkus.bin"
cmp "$work/kubo.bin" "$work/read-by-quarkus.bin"
printf '%s Kubo -> Quarkus: UnixFS file retrieved by root CID via Bitswap.\n' "$mode"
