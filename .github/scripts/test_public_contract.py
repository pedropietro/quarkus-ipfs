import copy
import json
import unittest

from public_contract import BASELINE, differences


class PublicContractTest(unittest.TestCase):
    def setUp(self):
        self.baseline = json.loads(BASELINE.read_text(encoding="utf-8"))
        self.candidate = copy.deepcopy(self.baseline)

    def changes(self):
        return list(differences(self.baseline, self.candidate))

    def test_accepts_additive_changes(self):
        api = self.candidate["api"]["io.quarkiverse.ipfs.runtime.BlockService"]
        api["members"].append("public int newMethod();")
        config = self.candidate["config"]
        config["quarkus.ipfs.storage-type"]["enum_values"].append("new")
        config["quarkus.ipfs.example"] = {"optional": False, "default": "true"}
        config["quarkus.ipfs.optional-example"] = {"optional": True, "default": None}
        self.assertEqual([], self.changes())

    def test_rejects_changes_to_types_and_generic_signatures(self):
        api = self.candidate["api"]
        api.pop("io.quarkiverse.ipfs.runtime.DagService$DirectoryLink")
        block = api["io.quarkiverse.ipfs.runtime.BlockService"]
        block["declaration"] = block["declaration"].replace("public class", "public final class")
        block["members"] = [member.replace("java.util.List<io.ipfs.cid.Cid>", "java.util.List<java.lang.String>")
                            for member in block["members"]]
        changes = self.changes()
        self.assertEqual(3, len(changes))
        for expected in ("Removed public type", "Changed declaration", "listAll()"):
            self.assertTrue(any(expected in error for error in changes), changes)

    def test_rejects_missing_keys_changed_defaults_phase_and_enum_values(self):
        config = self.candidate["config"]
        config.pop("quarkus.ipfs.devservices.shared")
        config["quarkus.ipfs.storage-type"]["enum_values"].remove("file")
        config["quarkus.ipfs.run-bitswap"]["default"] = "false"
        config["quarkus.ipfs.kubo.timeout"]["phase"] = "BUILD_AND_RUN_TIME_FIXED"
        config["quarkus.ipfs.storage-path"]["optional"] = False
        config["quarkus.ipfs.swarm-addresses"]["element_type"] = "integer"
        config["quarkus.ipfs.new-required"] = {"optional": False, "default": None}
        changes = self.changes()
        self.assertEqual(7, len(changes))
        for expected in ("devservices.shared", "storage-type enum_values", "run-bitswap default",
                         "kubo.timeout phase", "storage-path optional", "swarm-addresses element_type", "new-required"):
            self.assertTrue(any(expected in error for error in changes), changes)


if __name__ == "__main__":
    unittest.main()
