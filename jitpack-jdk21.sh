#!/usr/bin/env bash
# Install and select JDK 21 for a JitPack build.
# jitpack.yml sources this file so `sdk use` and JAVA_HOME apply to the build shell.

java_major() {
    java -version 2>&1 | sed -n 's/.* version "\([0-9][0-9]*\).*/\1/p' | head -n 1
}

if [ -f "${HOME}/.sdkman/bin/sdkman-init.sh" ]; then
    # shellcheck disable=SC1091
    source "${HOME}/.sdkman/bin/sdkman-init.sh"
fi

if [ "$(java_major)" = "21" ]; then
    echo "JDK 21 already selected: $(java -version 2>&1 | head -n 1)"
    return 0 2>/dev/null || exit 0
fi

list_url="https://api.sdkman.io/2/candidates/java/linuxx64/versions/list?current=&installed="
temurin_id="$(curl -fsSL "$list_url" | awk 'NF && $NF ~ /^21\..*-tem$/ { print $NF; exit }' || true)"

candidates=()
if [ -n "$temurin_id" ]; then
    candidates+=("$temurin_id")
fi
# Published JDK 21 identifiers as of December 2026. 21.0.2-open is not among them.
candidates+=("21.0.13.1+2-tem" "21.0.13.1.2-amzn" "21.0.0.0+35-open")

selected=""
if command -v sdk >/dev/null 2>&1; then
    seen=""
    for id in "${candidates[@]}"; do
        case " ${seen} " in
            *" ${id} "*) continue ;;
        esac
        seen="${seen} ${id}"
        sdk install java "$id" < /dev/null || true
        if [ -d "${HOME}/.sdkman/candidates/java/${id}" ]; then
            sdk default java "$id" || true
            sdk use java "$id" || true
            export JAVA_HOME="${HOME}/.sdkman/candidates/java/${id}"
            export PATH="${JAVA_HOME}/bin:${PATH}"
            if [ "$(java_major)" = "21" ]; then
                selected="$id"
                break
            fi
        fi
    done
fi

if [ -z "$selected" ] && [ ! -x /usr/lib/jvm/java-21-openjdk-amd64/bin/java ] && command -v apt-get >/dev/null 2>&1; then
    if [ "$(id -u)" -eq 0 ]; then
        apt-get update
        apt-get install -y openjdk-21-jdk
    elif command -v sudo >/dev/null 2>&1; then
        sudo apt-get update
        sudo apt-get install -y openjdk-21-jdk
    fi
fi

if [ -z "$selected" ] && [ -x /usr/lib/jvm/java-21-openjdk-amd64/bin/java ]; then
    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="${JAVA_HOME}/bin:${PATH}"
    selected="apt-openjdk-21"
fi

echo "Selected JDK 21 (${selected:-none})"
echo "JAVA_HOME=${JAVA_HOME:-}"
java -version
if [ "$(java_major)" != "21" ]; then
    echo "JitPack build requires JDK 21." >&2
    return 1 2>/dev/null || exit 1
fi
return 0 2>/dev/null || exit 0
