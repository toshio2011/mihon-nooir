#!/usr/bin/env python3
import hashlib
import pathlib
import tempfile
import unittest
import zipfile
import warnings
from unittest.mock import patch
from unittest.mock import patch
from inventory_package import inspect

class InventoryTest(unittest.TestCase):
    def test_actual_bytes_and_notice_dedup(self):
        with tempfile.TemporaryDirectory() as temp:
            base = pathlib.Path(temp)
            package = base / "package"
            package.mkdir()
            (package / "runtime").mkdir()
            (package / "runtime" / "release").write_text('JAVA_VERSION="21"\n')
            (package / "NOTICE").write_bytes(b"notice")
            (package / "nooir.exe").write_bytes(b"synthetic native")
            with zipfile.ZipFile(package / "example.jar", "w") as jar:
                jar.writestr("META-INF/LICENSE.txt", b"notice")
                jar.writestr("META-INF/LICENSE.class", b"not a notice")
                jar.writestr("native/demo.dll", b"native member")
                jar.writestr("META-INF/maven/demo/example/pom.properties", b"version=1")
                jar.writestr("embedded.jar", b"nested example")
            result = inspect(package, base / "evidence", "a"*40, "b"*40)
            self.assertEqual(result["status"], "INVENTORIED_NOT_CLEARED")
            self.assertEqual(len(result["files"]), 4)
            self.assertEqual(len(result["selectedArchiveMembers"]), 4)
            self.assertTrue(any("nested archive" in x["reason"] for x in result["reviewItems"]))
            self.assertTrue((base / "evidence" / "notices" / (hashlib.sha256(b"notice").hexdigest()+".txt")).is_file())
            self.assertTrue(any(x["kind"] == "runtime-release" for x in result["files"]))
            with self.assertRaises(ValueError):
                inspect(package, package / "evidence", "a"*40, "b"*40)
            with self.assertRaises(ValueError):
                inspect(package, base / "evidence", "a"*40, "b"*40)

    def test_duplicate_classes_and_notices_are_separately_hashed(self):
        with tempfile.TemporaryDirectory() as temp:
            base = pathlib.Path(temp)
            package = base / "package"
            package.mkdir()
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)
                with zipfile.ZipFile(package / "shadow.jar", "w") as jar:
                    for name, value in [("example/A.class", b"same"), ("example/A.class", b"same"),
                                        ("example/B.class", b"first"), ("example/B.class", b"second"),
                                        ("META-INF/NOTICE", b"one"), ("META-INF/NOTICE", b"two")]:
                        jar.writestr(name, value)
            result = inspect(package, base / "evidence", "a"*40, "b"*40)
            groups = {row["member"]: row for row in result["duplicateArchiveGroups"]}
            self.assertEqual(groups["example/A.class"]["status"], "IDENTICAL_BYTES")
            self.assertEqual(groups["example/B.class"]["status"], "DISTINCT_BYTES")
            self.assertEqual(groups["META-INF/NOTICE"]["status"], "DISTINCT_BYTES")
            self.assertEqual([x["sha256"] for x in groups["example/B.class"]["occurrences"]],
                             [hashlib.sha256(x).hexdigest() for x in [b"first", b"second"]])
            self.assertEqual(len(result["reviewItems"]), 2)
            self.assertEqual({x["member"] for x in result["reviewItems"]},
                             {"example/B.class", "META-INF/NOTICE"})
            self.assertTrue(all(x["reason"] == "duplicate entry contents differ"
                                for x in result["reviewItems"]))
            self.assertEqual(groups["example/A.class"]["status"], "IDENTICAL_BYTES")
            self.assertEqual(result["status"], "INVENTORIED_NOT_CLEARED")

    def test_unresolved_duplicate_hashes_remain_review_items(self):
        with tempfile.TemporaryDirectory() as temp:
            base = pathlib.Path(temp)
            package = base / "package"
            package.mkdir()
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)
                with zipfile.ZipFile(package / "shadow.jar", "w") as jar:
                    jar.writestr("example/A.class", b"first")
                    jar.writestr("example/A.class", b"second")
            with patch("inventory_package.MAX_DUPLICATE_BYTES", 0):
                result = inspect(package, base / "evidence", "a"*40, "b"*40)
            self.assertEqual(result["duplicateArchiveGroups"][0]["status"], "UNRESOLVED_LIMIT")
            self.assertEqual(result["reviewItems"], [{
                "path": "shadow.jar", "member": "example/A.class",
                "reason": "duplicate entry contents not fully hashed"}])

    def test_external_directory_link_not_followed(self):
        with tempfile.TemporaryDirectory() as temp:
            base = pathlib.Path(temp)
            package = base / "package"
            package.mkdir()
            external = base / "external"
            external.mkdir()
            (external / "private.txt").write_text("not part of package")
            try:
                (package / "linked").symlink_to(external, target_is_directory=True)
            except OSError:
                self.skipTest("Directory symlink creation is unavailable on this runner")
            result = inspect(package, base / "evidence", "a"*40, "b"*40)
            self.assertEqual(result["files"], [])
            self.assertEqual(result["reviewItems"], [{"path": "linked", "reason": "symlink/junction not inventoried"}])

    def test_unreadable_subtree_does_not_produce_partial_inventory(self):
        with tempfile.TemporaryDirectory() as temp:
            base = pathlib.Path(temp)
            root = base / "package"
            root.mkdir()
            out = base / "evidence"

            def walk(_root, *, topdown, followlinks, onerror=None):
                yield str(root), ["runtime"], []
                if onerror:
                    onerror(PermissionError(13, "Permission denied", str(root / "runtime")))

            with patch("inventory_package.os.walk", side_effect=walk):
                with self.assertRaises(PermissionError):
                    inspect(root, out, "a"*40, "b"*40)
            self.assertFalse((out / "inventory.json").exists())

if __name__ == "__main__":
    unittest.main()
