import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from bundle_verified_cef import bundle, verify

class BundleTests(unittest.TestCase):
    def test_copy_and_refuse_mutation(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            runtime, materials = root / "runtime", root / "materials"
            runtime.mkdir()
            materials.mkdir()
            (materials / "license-text").mkdir()
            entries = {}
            for name in ("release", "libcef.dll", "jcef.dll"):
                data = name.encode()
                (runtime / name).write_bytes(data)
                entries[name] = dict(bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), publisher_member=name)
            notice = b"synthetic notice"
            nh = hashlib.sha256(notice).hexdigest()
            (materials / "license-text" / (nh + ".txt")).write_bytes(notice)
            (materials / "CEF-release.txt").write_bytes(b"release")
            for name, value in {
                "installed-layout.json": dict(entries=entries, archive_sha256="a", version="test"),
                "publisher-identity.json": dict(archive_sha256="a"),
                "archive-inventory.json": dict(entries=entries, version="test", notices=[dict(bytes=len(notice), sha256=nh)]),
            }.items():
                (materials / name).write_text(json.dumps(value), encoding="utf-8")
            dest = root / "bundle"
            self.assertEqual(bundle(runtime, materials, dest), 3)
            with self.assertRaises(ValueError):
                bundle(runtime, materials, dest)
            target = dest / "runtime" / "libcef.dll"
            target.write_bytes(b"tampered")
            with self.assertRaises(ValueError):
                verify(dest / "runtime", dest / "materials")
            target.write_bytes(b"libcef.dll")
            (dest / "runtime" / "extra.dll").write_bytes(b"extra")
            with self.assertRaises(ValueError):
                verify(dest / "runtime", dest / "materials")
            (dest / "runtime" / "extra.dll").unlink()
            (dest / "materials" / "license-text" / (nh + ".txt")).unlink()
            with self.assertRaises((ValueError, KeyError)):
                verify(dest / "runtime", dest / "materials")

if __name__ == "__main__":
    unittest.main()
