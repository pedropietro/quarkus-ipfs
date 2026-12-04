"""Check the published IPFS API and configuration baseline against the Quarkus Nabu runtime JAR."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
BASELINE = ROOT / ".github/public-contract/v0.18.0.json"
CONFIG_MODEL = "META-INF/quarkus-config-doc/quarkus-config-model.json"
RUNTIME_PACKAGE = "io.quarkiverse.ipfs.runtime."
API_TYPES = (
    "BlockService",
    "BlockService$BlockFetchException",
    "DagService",
    "DagService$DirectoryEntry",
    "DagService$DirectoryLink",
    "IpfsClient",
    "IpfsNodeInfo",
    "IpnsService",
    "KuboClient",
    "KuboClient$DirectoryEntry",
    "KuboClient$KuboRequestException",
    "SwarmService",
)


def snapshot_api(jar):
    types = [RUNTIME_PACKAGE + name for name in API_TYPES]
    result = subprocess.run(
        [os.environ.get("JAVAP", "javap"), "-public", "-classpath", str(jar), *types],
        check=True,
        capture_output=True,
        text=True,
    )
    declarations = [line for line in result.stdout.splitlines() if line and not line.startswith("Compiled from ")]
    blocks = "\n".join(declarations).split("\n}")
    blocks = [block.strip() for block in blocks if block.strip()]
    if len(blocks) != len(types):
        raise ValueError(f"Expected {len(types)} public types in {jar}, got {len(blocks)}")
    api = {}
    for name, block in zip(types, blocks):
        header, *members = (line.strip() for line in block.splitlines())
        if not header.startswith("public ") or not header.endswith(" {") or name not in header.split():
            raise ValueError(f"Unexpected declaration for {name}: {header}")
        api[name] = {"declaration": header[:-2], "members": sorted(members)}
    return api


def snapshot_config(jar):
    def properties(items):
        for item in items:
            if "items" in item:
                yield from properties(item["items"])
            else:
                yield item

    with ZipFile(jar) as archive:
        model = json.loads(archive.read(CONFIG_MODEL))
    config = {}
    for root in model["configRoots"]:
        for item in properties(root["items"]):
            path = item["path"]
            name = path["property"]
            if not name.startswith("quarkus.ipfs."):
                continue
            if name in config:
                raise ValueError(f"Duplicate configuration key {name}")
            prop = {
                "environment": path["environmentVariable"],
                "phase": item["phase"],
                "type": item["type"],
                "optional": item.get("optional", False),
                "default": item.get("defaultValue"),
            }
            for flag in ("list", "map"):
                if item.get(flag, False):
                    prop[flag] = True
                    prop["element_type"] = item["typeDescription"]
            if "enumAcceptedValues" in item:
                values = item["enumAcceptedValues"]["values"].values()
                prop["enum_values"] = sorted(value["configValue"] for value in values)
            config[name] = prop
    if not config:
        raise ValueError(f"No quarkus.ipfs properties in {jar}")
    return config


def differences(baseline, candidate):
    api = candidate["api"]
    for name, expected in baseline["api"].items():
        actual = api.get(name)
        if actual is None:
            yield f"Removed public type {name}"
            continue
        if actual["declaration"] != expected["declaration"]:
            yield f"Changed declaration of {name}: {expected['declaration']} -> {actual['declaration']}"
        for member in sorted(set(expected["members"]) - set(actual["members"])):
            yield f"Removed or changed member of {name}: {member}"

    config = candidate["config"]
    for name, expected in baseline["config"].items():
        actual = config.get(name)
        if actual is None:
            yield f"Removed configuration key {name}"
            continue
        for field in sorted(expected.keys() | actual.keys()):
            before, after = expected.get(field), actual.get(field)
            if field == "enum_values":
                if set(before or []) <= set(after or []):
                    continue
            elif before == after:
                continue
            yield f"Changed {name} {field}: {before!r} -> {after!r}"
    for name in sorted(config.keys() - baseline["config"].keys()):
        prop = config[name]
        if not prop["optional"] and prop["default"] is None:
            yield f"New configuration key requires a value: {name}"


def current_jar():
    version = ET.parse(ROOT / "pom.xml").getroot().findtext("{*}version")
    return ROOT / "runtime/target" / f"quarkus-nabu-{version}.jar"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate", type=Path, help="Runtime JAR (defaults to the current reactor version)")
    parser.add_argument("--record", metavar="VERSION", help="Print a new baseline from a verified release JAR")
    args = parser.parse_args()
    jar = args.candidate or current_jar()
    candidate = {"api": snapshot_api(jar), "config": snapshot_config(jar)}
    if args.record:
        candidate["version"] = args.record
        candidate["sha256"] = hashlib.sha256(jar.read_bytes()).hexdigest()
        print(json.dumps(candidate, indent=2, sort_keys=True))
        return 0

    baseline = json.loads(BASELINE.read_text(encoding="utf-8"))
    errors = list(differences(baseline, candidate))
    if errors:
        print("Public contract violations:")
        for error in errors:
            print(f"- {error}")
        return 1
    print(f"Public contract matches v{baseline['version']} "
          f"({len(baseline['api'])} types, {len(baseline['config'])} configuration keys).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
