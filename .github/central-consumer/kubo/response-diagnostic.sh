#!/usr/bin/env bash
# Keep the client sink paused until the responder records exactly how the wire response ended.
verify_response_diagnostics() {
    local certificates=$1 rotation outcome coordination status
    source "$fixture/kubo/readiness.sh"
    for rotation in unchanged rotated; do
        for outcome in complete short-body missing-end error-trailer; do
            coordination="$work/response-${rotation}-${outcome}"
            mkdir -- "$coordination"
            cp -- "$certificates/ca.pem" "$coordination/ca.pem"
            switch_proxy_certificate "$certificates/rotation" old
            diagnostic="$network-diagnostic"
            docker run -d --name "$diagnostic" --user 0:0 --network "$network" \
                --network-alias kubo-diagnostic \
                --mount "type=bind,src=$certificates,dst=/fixture,readonly" \
                --mount "type=bind,src=$coordination,dst=/diagnostic" \
                --mount "type=bind,src=$fixture/kubo/response-diagnostic.py,dst=/response-diagnostic.py,readonly" \
                --entrypoint python3 "$app_image" /response-diagnostic.py "$outcome" >/dev/null
            await_ready test -f "$coordination/listening"
            start_app "$app" "$mode" "$artifact" --network "$network" \
                --mount "type=bind,src=$coordination,dst=/diagnostic" \
                -e KUBO_TEST_EXPECT=response-diagnostic -e KUBO_TEST_CA=/diagnostic/ca.pem \
                -e "KUBO_TEST_WIRE_OUTCOME=$outcome" -e "KUBO_TEST_DIAGNOSTIC_ROTATION=$rotation" \
                -e KUBO_TEST_RELOAD_PERIOD=2s -e QUARKUS_IPFS_KUBO_TIMEOUT=60s \
                -e QUARKUS_IPFS_KUBO_API_URL=https://kubo-diagnostic:9443 \
                -e QUARKUS_IPFS_KUBO_BEARER_TOKEN=central-consumer-test
            await_ready test -f "$coordination/paused"
            expect_readiness UP 200
            if [[ "$rotation" == rotated ]]; then
                replace_trust_store "$certificates/untrusted.pem" "$coordination"
                await_readiness DOWN 503
                switch_proxy_certificate "$certificates/rotation" next
                await_readiness UP 200
                printf 'Readiness UP -> DOWN -> UP during the paused %s response.\n' "$outcome"
            else
                sleep 2
                expect_readiness UP 200
            fi
            touch "$coordination/release-tail"
            status=$(timeout --kill-after=10s 65s docker wait "$app")
            docker logs "$diagnostic"
            docker logs "$app"
            test "$status" = 0
            docker rm -fv "$app" "$diagnostic" >/dev/null
            diagnostic=
        done
    done
    switch_proxy_certificate "$certificates/rotation" old
}
