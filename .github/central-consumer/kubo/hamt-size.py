"""Check the cumulative size reported by the consumer against the DAG in Kubo."""

import json
from functools import lru_cache
from pathlib import Path
import subprocess
import sys


def verify(container, blocks, sample):
    def block_size(cid):
        return (blocks / cid).stat().st_size

    @lru_cache(maxsize=None)
    def dag_links(cid):
        data = subprocess.check_output(
            ["docker", "exec", container, "ipfs", "--timeout=70s", "dag", "get", "--output-codec=dag-json", cid]
        )
        return json.loads(data)["Links"]

    @lru_cache(maxsize=None)
    def cumulative_size(cid):
        size = block_size(cid)
        if cid.startswith("bafkrei"):
            return size
        for link in dag_links(cid):
            child = link["Hash"]["/"]
            expected = cumulative_size(child)
            reported = link.get("Tsize")
            if type(reported) is not int or reported != expected:
                raise ValueError(f"{cid} link {link['Name']!r} has Tsize {reported!r}, expected {expected}")
            size += expected
        return size

    def check_size(cid, reported):
        expected = cumulative_size(cid)
        if reported != expected:
            raise ValueError(f"Consumer returned Tsize {reported} for {cid}, expected {expected}")

    root = (sample / "root").read_text(encoding="utf-8").strip()
    check_size(root, int((sample / "root-tsize").read_text(encoding="utf-8")))
    targets = {}
    for row in (sample / "resolve.tsv").read_text(encoding="utf-8").splitlines():
        cid, name, size = row.split("\t")
        check_size(cid, int(size))
        targets[name] = cid

    file_cid = targets["subdiretório/arquivo.txt"]
    if not (file_cid == targets["ação 世界 🐘 28.txt"] == targets["cópia.txt"]):
        raise ValueError("Expected three names to reference the same multiblock file")
    file_links = dag_links(file_cid)
    if len(file_links) != 2 or any(not link["Hash"]["/"].startswith("bafkrei") for link in file_links):
        raise ValueError(f"Expected a UnixFS file with two raw blocks at {file_cid}")

    print(f"Maven Central consumer HAMT fanout={sample.name} verified cumulative Tsize with ipfs dag get "
          f"for a nested multiblock file and repeated CID {file_cid}.")


if __name__ == "__main__":
    verify(sys.argv[1], Path(sys.argv[2]), Path(sys.argv[3]))
