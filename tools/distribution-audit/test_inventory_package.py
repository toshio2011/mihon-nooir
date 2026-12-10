#!/usr/bin/env python3
import hashlib
import pathlib
import tempfile
import unittest
import zipfile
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

if __name__ == "__main__":
    unittest.main()
