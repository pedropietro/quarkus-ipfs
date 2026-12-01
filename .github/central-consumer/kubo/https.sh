#!/usr/bin/env bash
# HTTPS fixture used by verify.sh. All services stay on its internal Docker network.
verify_https() {
    local certificates="$work/https"
    mkdir -p "$certificates"
    openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj '/CN=Kubo Test CA' \
        -keyout "$certificates/ca.key" -out "$certificates/ca.pem"
    openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj '/CN=Untrusted Test CA' \
        -keyout "$certificates/untrusted.key" -out "$certificates/untrusted.pem"
    openssl req -newkey rsa:2048 -nodes -subj '/CN=kubo-proxy' \
        -keyout "$certificates/server.key" -out "$certificates/server.csr"
    printf 'subjectAltName=DNS:kubo-proxy,DNS:redirect-target,DNS:kubo-diagnostic,IP:127.0.0.1\nextendedKeyUsage=serverAuth\n' >"$certificates/server.ext"
    openssl x509 -req -in "$certificates/server.csr" -CA "$certificates/ca.pem" -CAkey "$certificates/ca.key" \
        -CAcreateserial -days 2 -extfile "$certificates/server.ext" -out "$certificates/server.pem"
    sed -e "s/@KUBO@/$kubo/g" -e "s/@UPLOAD_PEER@/$app/g" "$fixture/kubo/nginx.conf" >"$certificates/nginx.conf"

    if [[ "$rotation_mode" != none ]]; then
        source "$fixture/kubo/rotation.sh"
        prepare_rotation "$certificates"
    fi

    if [[ "$directory_listing" == true ]]; then
        source "$fixture/kubo/directories.sh"
        prepare_directory_limit "$certificates"
    fi

    proxy="$network-proxy"
    local image='nginx:1.28.0-alpine@sha256:30f1c0d78e0ad60901648be663a710bdadf19e4c10ac6782c235200619158284'
    docker run -d --name "$proxy" --network "$network" \
        --network-alias kubo-proxy --network-alias wrong-host --network-alias redirect-target \
        --mount "type=bind,src=$certificates,dst=/fixture,readonly" \
        --entrypoint nginx "$image" -c /fixture/nginx.conf -g 'daemon off;' >/dev/null
    await_ready docker exec "$proxy" wget -q -O /dev/null http://127.0.0.1:8080/ready

    run_https_consumer success kubo-proxy rpc ca.pem
    if [[ "$directory_policy" == true ]]; then
        run_local_policy_check directory-policy
    fi
    if [[ "$scenario" == kubo-https ]]; then
        if [[ "$reactor" == true ]]; then
            run_local_policy_check rpc-policy
        fi
        if [[ "$paused_upload_nginx" == true ]]; then
            run_https_consumer paused-upload-nginx kubo-proxy paused-upload ca.pem
        fi
        if [[ "$paused_upload_https" == true ]]; then
            # Terminate TLS in the controlled peer so its EOF measures the client's connection.
            openssl pkcs12 -export -inkey "$certificates/server.key" -in "$certificates/server.pem" \
                -out "$certificates/upload.p12" -passout pass:upload-fixture
            run_https_consumer paused-upload-https 127.0.0.1 '' ca.pem
        fi
        run_https_consumer unauthenticated kubo-proxy rpc ca.pem ''
        APP_MAX_HEAP=64m run_https_consumer streaming kubo-proxy rpc ca.pem
        if [[ "$directory_listing" == true ]]; then
            verify_directories
        fi
        if [[ "$rotation_mode" != none ]]; then
            if [[ "$reactor" == true ]]; then
                source "$fixture/kubo/response-diagnostic.sh"
                verify_response_diagnostics "$certificates"
                verify_rotation "$certificates" control
            fi
            verify_rotation "$certificates"
        fi
    fi
    if [[ "$metrics" == disabled ]]; then
        return
    fi
    run_https_consumer 'untrusted CA' kubo-proxy rpc untrusted.pem
    run_https_consumer 'hostname mismatch' wrong-host rpc ca.pem
    run_https_consumer trailers kubo-proxy late ca.pem
    run_https_consumer redirect kubo-proxy redirect ca.pem
    if [[ "$metrics" == enabled ]]; then
        run_https_consumer interrupted kubo-proxy stall ca.pem
    fi
    if docker logs "$proxy" 2>&1 | grep -F '/capture'; then
        printf 'The redirect target received a request.\n' >&2
        return 1
    fi
    echo 'Kubo HTTPS proxy checks passed. The redirect target received no requests.'
    if [[ "$reactor" == true && "$scenario" == kubo-https ]]; then
        KUBO_TEST_CLIENT_LOG_LEVEL=DEBUG run_local_policy_check paused-upload 300
    fi
}

run_local_policy_check() {
    local expected=$1 wait_seconds=${2:-60} status
    start_app "$app" "$mode" "$artifact" --network "$network" \
        --mount "type=bind,src=$work/https/ca.pem,dst=/fixture-ca.pem,readonly" \
        -e KUBO_TEST_CA=/fixture-ca.pem -e "KUBO_TEST_EXPECT=$expected" -e "KUBO_EXPECT_METRICS=$metrics" \
        -e QUARKUS_IPFS_KUBO_TLS_CONFIGURATION_NAME= -e QUARKUS_IPFS_KUBO_TIMEOUT=4s \
        -e QUARKUS_IPFS_KUBO_API_URL=http://127.0.0.1:19080 \
        -e "KUBO_TEST_CLIENT_LOG_LEVEL=${KUBO_TEST_CLIENT_LOG_LEVEL:-INFO}" \
        -e QUARKUS_IPFS_KUBO_BEARER_TOKEN=central-consumer-test
    status=$(timeout --kill-after=10s "$wait_seconds" docker wait "$app")
    docker logs "$app"
    test "$status" = 0
    docker rm -v "$app" >/dev/null
}

run_https_consumer() {
    local expected=$1 host=$2 prefix=$3 ca=$4 token=${5-central-consumer-test} status
    local port=8443 wait_seconds=90 extra_args=()
    case "$expected" in
        paused-upload-nginx)
            port=19081
            wait_seconds=300
            extra_args=(--add-host kubo-proxy:127.0.0.1 -e "KUBO_TEST_NGINX_HOST=$proxy"
                -e QUARKUS_IPFS_KUBO_TIMEOUT=10s)
            ;;
        paused-upload-https)
            port=19080
            extra_args=(--mount "type=bind,src=$work/https/upload.p12,dst=/fixture-upload.p12,readonly"
                -e KUBO_TEST_UPLOAD_KEYSTORE=/fixture-upload.p12 -e QUARKUS_IPFS_KUBO_TIMEOUT=4s)
            ;;
        directory*) extra_args=(--mount "type=bind,src=$work/directories,dst=/directories,readonly") ;;
        interrupted) extra_args=(-e QUARKUS_IPFS_KUBO_TIMEOUT=2s) ;;
        streaming)
            extra_args=(-e QUARKUS_IPFS_KUBO_TIMEOUT=60s)
            wait_seconds=150
            ;;
    esac
    start_app "$app" "$mode" "$artifact" --network "$network" \
        --mount "type=bind,src=$work/https/$ca,dst=/fixture-ca.pem,readonly" \
        -e KUBO_TEST_CA=/fixture-ca.pem -e "KUBO_TEST_EXPECT=$expected" \
        -e "KUBO_EXPECT_METRICS=$metrics" "${extra_args[@]}" \
        -e "QUARKUS_IPFS_KUBO_API_URL=https://$host:$port/$prefix" \
        -e "QUARKUS_IPFS_KUBO_BEARER_TOKEN=$token"
    status=$(timeout --kill-after=10s "$wait_seconds" docker wait "$app")
    docker logs "$app"
    test "$status" = 0
    docker rm -v "$app" >/dev/null
}
