#!/usr/bin/env bash
set -euo pipefail

fixture=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
root=$(cd -- "$fixture/../.." && pwd -P)

reactor=false
if [[ "${1:-}" == --reactor ]]; then
    reactor=true
    mode=${2:?Usage: verify.sh --reactor jvm|native [block|kubo|kubo-https|kubo-metrics|kubo-metrics-disabled|kubo-readiness|kubo-readiness-no-health]}
    scenario=${3:-kubo}
    read -r ipfs_version quarkus_version < <(python3 - "$root/pom.xml" <<'PY'
import sys
import xml.etree.ElementTree as ET

pom = ET.parse(sys.argv[1]).getroot()
print(pom.findtext("{*}version"), pom.findtext("{*}properties/{*}quarkus.version"))
PY
    )
else
    ipfs_version=${1:?Usage: verify.sh ipfs-version quarkus-version [jvm|native] [block|kubo|kubo-https|kubo-metrics|kubo-metrics-disabled|kubo-readiness|kubo-readiness-no-health]}
    quarkus_version=${2:?Pass the Quarkus version}
    mode=${3:-jvm}
    scenario=${4:-block}
fi

metrics=none
readiness=false
case "$scenario" in
    block|kubo|kubo-https) ;;
    kubo-metrics) metrics=enabled ;;
    kubo-metrics-disabled) metrics=disabled ;;
    kubo-readiness|kubo-readiness-no-health) readiness=true ;;
    *) printf 'Unknown consumer scenario: %s\n' "$scenario" >&2; exit 1 ;;
esac
hamt=false
paused_upload_nginx=false
# These APIs and the Nginx fixture are part of the 0.15 release surface.
if [[ "$reactor" == true || ! "$ipfs_version" =~ ^0\.([0-9]|1[0-4])\. ]]; then
    case "$scenario" in
        block) hamt=true ;;
        kubo-https) paused_upload_nginx=true ;;
    esac
fi
hamt_lookup=false
if [[ "$hamt" == true && ( "$reactor" == true || "$ipfs_version" != 0.15.* ) ]]; then
    hamt_lookup=true
fi
hamt_write=false
if [[ "$hamt" == true && ( "$reactor" == true || ! "$ipfs_version" =~ ^0\.([0-9]|1[0-6])\. ) ]]; then
    hamt_write=true
fi
hamt_sized_write=false
if [[ "$hamt_write" == true && ( "$reactor" == true || "$ipfs_version" != 0.17.* ) ]]; then
    hamt_sized_write=true
fi
paused_upload_https=false
if [[ "$scenario" == kubo-https ]]; then
    # Published versions before the HTTP/1 upload fix still support the original HTTPS smoke tests.
    if [[ "$reactor" == true || ( "$ipfs_version" != 0.[0-9].* && "$ipfs_version" != 0.1[0-3].* ) ]]; then
        paused_upload_https=true
    fi
fi
rotation_mode=none
directory_listing=false
if [[ "$scenario" == kubo-https ]]; then
    if [[ "$reactor" == true || "$ipfs_version" != 0.[0-9].* ]]; then
        rotation_mode=automatic
        directory_listing=true
    elif [[ "$ipfs_version" == 0.9.* ]]; then
        rotation_mode=manual
    fi
fi
directory_policy=false
if [[ "$scenario" == kubo-https || "$metrics" != none ]]; then
    if [[ "$reactor" == true || ( "$ipfs_version" != 0.[0-9].* && "$ipfs_version" != 0.10.* ) ]]; then
        directory_policy=true
    fi
fi
package_args=()
case "$mode" in
    jvm) ;;
    native)
        package_args=(-Dquarkus.native.enabled=true -Dquarkus.package.jar.enabled=false)
        if [[ "$ipfs_version" == 0.5.0 ]]; then
            package_args+=(-Pnetty-compat)
        fi
        ;;
    *) printf 'Expected jvm or native, got %s\n' "$mode" >&2; exit 1 ;;
esac
if [[ "$reactor" == false ]]; then
    case "$ipfs_version" in
        0.*|1.0.0|1.0.1) package_args+=(-Plegacy-ipfs) ;;
    esac
fi
temp_root=$(cd -- "${TMPDIR:-/tmp}" && pwd -P)
work=$(mktemp -d "$temp_root/quarkus-nabu-consumer.XXXXXXXXXX")
network=
cleanup() {
    local status=$?
    if [[ -n "$network" ]]; then
        cleanup_network "$status" "$network" "$app" "$kubo" ${proxy:+"$proxy"} ${diagnostic:+"$diagnostic"}
    fi
    rm -rf -- "$work"
}
trap cleanup EXIT

cp -- "$fixture/pom.xml" "$work/"
if [[ "$readiness" == true ]]; then
    mkdir -p "$work/src/main/java/org/acme" "$work/src/main/resources"
    cp -- "$fixture/kubo/KuboReadinessApp.java" "$work/src/main/java/org/acme/"
    cp -- "$fixture/kubo/application.properties" "$work/src/main/resources/"
    echo quarkus.ipfs.kubo.health-enabled=true >> "$work/src/main/resources/application.properties"
    package_args+=("-P$scenario")
elif [[ "$scenario" != block ]]; then
    mkdir -p "$work/src/main/java/org/acme" "$work/src/main/resources"
    cp -- "$fixture/kubo/KuboSmokeTest.java" "$fixture/kubo/KuboCaRotationCheck.java" "$work/src/main/java/org/acme/"
    cp -- "$fixture/kubo/application.properties" "$work/src/main/resources/"
    if [[ "$metrics" != none ]]; then
        package_args+=(-Pkubo-micrometer)
        cp -- "$fixture/kubo/KuboMetricsCheck.java" "$work/src/main/java/org/acme/"
        if [[ "$metrics" == disabled ]]; then
            echo quarkus.ipfs.metrics-enabled=false >> "$work/src/main/resources/application.properties"
        fi
    fi
    if [[ "$directory_listing" == true ]]; then
        cp -- "$fixture/kubo/KuboDirectoryCheck.java" "$work/src/main/java/org/acme/"
    fi
    if [[ "$directory_policy" == true ]]; then
        cp -- "$fixture/kubo/KuboDirectoryPolicyCheck.java" "$work/src/main/java/org/acme/"
    fi
    if [[ "$paused_upload_https" == true ]]; then
        cp -- "$fixture/kubo/KuboRpcPolicyCheck.java" "$fixture/kubo/UploadProxyProbe.java" "$work/src/main/java/org/acme/"
        cat >> "$work/src/main/resources/application.properties" <<'PROPERTIES'
quarkus.log.category."io.quarkiverse.ipfs.runtime.KuboClient".level=${KUBO_TEST_CLIENT_LOG_LEVEL:INFO}
PROPERTIES
    fi
    if [[ "$reactor" == true && "$scenario" == kubo-https ]]; then
        cp -- "$fixture/kubo/KuboResponseDiagnostic.java" "$work/src/main/java/org/acme/"
    fi
    if [[ "$rotation_mode" == automatic ]]; then
        package_args+=(-Pkubo-readiness)
        cat >> "$work/src/main/resources/application.properties" <<'PROPERTIES'
quarkus.ipfs.kubo.health-enabled=true
quarkus.tls.kubo.reload-period=${KUBO_TEST_RELOAD_PERIOD:}
PROPERTIES
    fi
    if [[ "$scenario" == kubo-https || "$metrics" != none ]]; then
        cat >> "$work/src/main/resources/application.properties" <<'PROPERTIES'
quarkus.ipfs.kubo.tls-configuration-name=kubo
quarkus.tls.kubo.trust-store.pem.certs=${KUBO_TEST_CA}
PROPERTIES
    fi
else
    mkdir -p "$work/src/main/java/org/acme"
    cp -- "$fixture/src/main/java/org/acme/ConsumerSmokeTest.java" "$work/src/main/java/org/acme/"
    if [[ "$hamt" == true ]]; then
        cp -- "$fixture/src/main/java/org/acme/ConsumerHamtCheck.java" "$work/src/main/java/org/acme/"
    fi
    if [[ "$hamt_lookup" == true ]]; then
        cp -- "$fixture/src/main/java/org/acme/ConsumerHamtLookup.java" "$work/src/main/java/org/acme/"
    fi
    if [[ "$hamt_write" == true ]]; then
        cp -- "$fixture/src/main/java/org/acme/ConsumerHamtWriter.java" "$work/src/main/java/org/acme/"
    fi
    if [[ "$hamt_sized_write" == true ]]; then
        cp -- "$fixture/src/main/java/org/acme/ConsumerHamtSizedWrites.java" "$work/src/main/java/org/acme/"
    fi
fi

stage_artifact() {
    local module=$1 artifact=$2
    local dest="$work/reactor-repository/io/quarkiverse/nabu/$artifact/$ipfs_version"
    mkdir -p "$dest"
    cp -- "$root/$module/pom.xml" "$dest/$artifact-$ipfs_version.pom"
    if [[ "$module" != . ]]; then
        cp -- "$root/$module/target/$artifact-$ipfs_version.jar" "$dest/"
    fi
}

if [[ "$reactor" == true ]]; then
    stage_artifact . quarkus-nabu-parent
    stage_artifact nabu-upstream quarkus-nabu-upstream
    stage_artifact runtime quarkus-nabu
    stage_artifact deployment quarkus-nabu-deployment
fi
printf '<settings/>\n' > "$work/global-settings.xml"
cp -- "$work/global-settings.xml" "$work/settings.xml"
cd -- "$work"
if [[ "$reactor" == true ]]; then
    python3 -B - "$work/reactor-repository" <<'PYTHON' > "$work/settings.xml"
import sys
from pathlib import Path

repository = Path(sys.argv[1]).as_uri()
print(f"""<settings>
  <profiles>
    <profile>
      <id>reactor-artifacts</id>
      <repositories>
        <repository>
          <id>quarkus-nabu-reactor</id>
          <url>{repository}</url>
        </repository>
      </repositories>
    </profile>
  </profiles>
  <activeProfiles><activeProfile>reactor-artifacts</activeProfile></activeProfiles>
</settings>""")
PYTHON
    printf 'Resolving Quarkus Nabu %s with an empty local Maven repository and reactor artifacts (%s, %s).\n' "$ipfs_version" "$mode" "$scenario"
else
    printf 'Resolving published extension %s with an empty local Maven repository (%s, %s).\n' "$ipfs_version" "$mode" "$scenario"
fi
mkdir -- "$work/repository"
python3 -B "$root/.github/scripts/maven_verify.py" --package "$root/mvnw" \
    -s "$work/settings.xml" -gs "$work/global-settings.xml" "-Dmaven.repo.local=$work/repository" \
    "-Dipfs.version=$ipfs_version" "-Dquarkus.version=$quarkus_version" "${package_args[@]}"

if [[ "$reactor" == true ]]; then
    while IFS= read -r -d '' staged; do
        cmp -- "$staged" "$work/repository/${staged#"$work/reactor-repository/"}"
    done < <(find "$work/reactor-repository" -type f -print0)
    printf 'Verified the Maven cache contains the reactor artifacts for %s.\n' "$ipfs_version"
fi

if [[ "$mode" == native ]]; then
    shopt -s nullglob
    runners=(target/*-runner)
    if (( ${#runners[@]} != 1 )) || [[ ! -x "${runners[0]}" ]]; then
        printf 'Expected one executable native consumer in target/.\n' >&2
        exit 1
    fi
    artifact=${runners[0]}
else
    artifact=target/quarkus-app
fi

if [[ "$scenario" == block && "$hamt" == false ]]; then
    if [[ "$mode" == native ]]; then
        timeout --kill-after=10s 90s "$artifact" -Dquarkus.ipfs.run-bitswap=false
    else
        timeout --kill-after=10s 90s java -Dquarkus.ipfs.run-bitswap=false -jar "$artifact/quarkus-run.jar"
    fi
    exit
fi

APP_IMAGE=${QUARKUS_NATIVE_BUILDER_IMAGE:-${APP_IMAGE:-}} source "$root/integration-tests/src/test/scripts/kubo-test-lib.sh"
check_artifact "$mode" "$artifact"
network="quarkus-central-kubo-$$-$RANDOM"
kubo="$network-kubo"
app="$network-app"
docker network create --internal "$network" >/dev/null
if [[ "$hamt" == true ]]; then
    source "$fixture/kubo/hamt.sh"
    verify_hamt_consumer
    exit
fi
docker run -d --name "$kubo" --network "$network" --entrypoint sh "$kubo_image" -ec '
    if [ ! -f "${IPFS_PATH:-/data/ipfs}/config" ]; then
        ipfs init --profile=server
        ipfs bootstrap rm --all
        ipfs config Addresses.API /ip4/0.0.0.0/tcp/5001
        ipfs config --json API.Authorizations "{\"test\":{\"AuthSecret\":\"bearer:central-consumer-test\",\"AllowedPaths\":[\"/api/v0/add\",\"/api/v0/cat\",\"/api/v0/block/get\",\"/api/v0/version\",\"/api/v0/files/stat\",\"/api/v0/ls\"]}}"
    fi
    exec ipfs daemon --offline
' >/dev/null
await_ready kubo_ready "$kubo"
if [[ "$readiness" == true ]]; then
    source "$fixture/kubo/readiness.sh"
    verify_kubo_readiness
    exit
fi
if [[ "$scenario" == kubo-https || "$metrics" != none ]]; then
    source "$fixture/kubo/https.sh"
    verify_https
    exit
fi
start_app "$app" "$mode" "$artifact" --network "$network" \
    -e "QUARKUS_IPFS_KUBO_API_URL=http://$kubo:5001" \
    -e QUARKUS_IPFS_KUBO_BEARER_TOKEN=central-consumer-test

result=$(timeout --kill-after=10s 90s docker wait "$app")
docker logs "$app"
test "$result" = 0
