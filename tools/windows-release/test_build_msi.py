import hashlib
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

from build_msi import APP, APPROVAL, BROKER_MAIN, REQUIRED, build_command, checked_image, sha256

REVISION = "a" * 40
VERSION = "1.0.20"
UUID = "12345678-1234-4321-abcd-123456789012"
SERVER = "backend-release/Suwayomi-Server-v2.4.2366.jar"


class BuildMsiTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.image = self.root / "image"
        self.inventory = self.root / "inventory.json"
        for name in REQUIRED | {"backend-cef/runtime/bin/libcef.dll"}:
            path = self.image / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(name.encode())
        broker = self.image / "backend-broker"
        (broker / "service-installer.exe").write_bytes(self.fake_x64_pe())
        (broker / "NooirHubBroker.properties").write_text(
            "main-class=" + BROKER_MAIN + "\nlauncher-as-service=true\n", encoding="utf-8")
        (broker / "NooirHubBroker-service-install.wxi").write_text(
            "<ServiceInstall Name=\"SERVICE_NAME\" />", encoding="utf-8")
        (broker / "NooirHubBroker-service-config.wxi").write_text(
            "APPLICATION_LAUNCHER AppDirectory", encoding="utf-8")
        self.appjar = self.image / "app" / "Nooir.jar"
        self.write_pin(sha256(self.image / SERVER))

    @staticmethod
    def fake_x64_pe():
        # Minimal deterministic PE header fixture; no executable payload is run.
        data = bytearray(70)
        data[:2] = b"MZ"
        data[0x3c:0x40] = (64).to_bytes(4, "little")
        data[64:68] = b"PE\0\0"
        data[68:70] = (0x8664).to_bytes(2, "little")
        return bytes(data)

    def write_pin(self, pin):
        with zipfile.ZipFile(self.appjar, "w") as jar:
            jar.writestr("nooir-release-backend.sha256", pin + "\n")
            jar.writestr(BROKER_MAIN.replace(".", "/") + ".class", b"fixture")

    def write_inventory(self, extra=()):
        files = [{"path": p.relative_to(self.image).as_posix(), "bytes": p.stat().st_size,
                  "sha256": sha256(p)} for p in self.image.rglob("*") if p.is_file()]
        self.inventory.write_text(json.dumps({"schema": 1, "status": "INVENTORIED_NOT_CLEARED",
            "applicationSource": REVISION, "backendSource": "b"*40, "files": files + list(extra)}))
        digest = sha256(self.inventory)
        approval = {"decision": APPROVAL, "inventorySha256": digest,
                    "applicationSource": REVISION, "version": VERSION}
        return digest, approval

    def verify(self, review=None):
        digest, approval = review or self.write_inventory()
        return checked_image(self.image, self.inventory, digest, approval, REVISION, VERSION)

    def test_exact_reviewed_image_and_msi_command(self):
        self.verify()
        args = build_command("jpackage.exe", self.image, self.root / "out", VERSION, UUID)
        self.assertEqual(args[:6], ["jpackage.exe", "--type", "msi", "--app-image", str(self.image), "--name"])
        self.assertIn(APP, args)
        self.assertIn(UUID, args)
        self.assertNotIn("--input", args)
        self.assertNotIn("--win-per-user-install", args)
        self.assertIn("--resource-dir", args)
        self.assertIn(str(self.image / "backend-broker"), args)
        self.assertIn("--add-launcher", args)
        self.assertIn("NooirHubBroker=" + str(self.image / "backend-broker/NooirHubBroker.properties"), args)
        with self.assertRaises(ValueError):
            build_command("jpackage.exe", self.image, self.root, VERSION, "0" * 32)

    def test_rejects_mutated_and_added_files(self):
        review = self.write_inventory()
        target = self.image / SERVER
        original = target.read_bytes()
        target.write_bytes(b"X" + original[1:])
        with self.assertRaisesRegex(ValueError, "byte mismatch"):
            self.verify(review)
        target.write_bytes(original)
        (self.image / "extra.bin").write_bytes(b"extra")
        with self.assertRaisesRegex(ValueError, "file set"):
            self.verify(review)

    def test_rejects_missing_approval_or_bad_inventory_digest(self):
        digest, review = self.write_inventory()
        with self.assertRaisesRegex(ValueError, "approval"):
            self.verify((digest, {}))
        self.inventory.write_text("{}")
        with self.assertRaisesRegex(ValueError, "digest mismatch"):
            self.verify((digest, review))

    def test_rejects_qa_backend_even_with_inventory(self):
        qa = self.image / "backend-repair" / "qa.jar"
        qa.parent.mkdir()
        qa.write_bytes(b"fixture")
        with self.assertRaisesRegex(ValueError, "QA-only"):
            self.verify()

    def test_rejects_missing_or_mismatched_production_pin(self):
        for pin in ("", "3" * 64):
            self.write_pin(pin)
            with self.assertRaisesRegex(ValueError, "does not pin"):
                self.verify()

    def test_rejects_missing_cef(self):
        (self.image / "backend-cef/runtime/bin/libcef.dll").unlink()
        with self.assertRaisesRegex(ValueError, "missing"):
            self.verify()

    def test_rejects_missing_service_launcher_resources(self):
        required = self.image / "backend-broker/NooirHubBroker-service-install.wxi"
        required.unlink()
        with self.assertRaisesRegex(ValueError, "broker service"):
            self.verify()

    def test_rejects_unconfigured_or_invalid_broker_service(self):
        props = self.image / "backend-broker/NooirHubBroker.properties"
        original = props.read_text(encoding="utf-8")
        props.write_text("main-class=wrong.Entry\nlauncher-as-service=false\n", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "approved service entry point"):
            self.verify()
        props.write_text(original, encoding="utf-8")

        installer = self.image / "backend-broker/service-installer.exe"
        installer.write_bytes(b"not a PE")
        with self.assertRaisesRegex(ValueError, "Windows executable"):
            self.verify()

    def test_rejects_missing_broker_service_entry_class(self):
        with zipfile.ZipFile(self.appjar, "w") as jar:
            jar.writestr("nooir-release-backend.sha256", sha256(self.image / SERVER) + "\n")
        with self.assertRaisesRegex(ValueError, "missing the broker service entry point"):
            self.verify()

    def test_rejects_ambiguous_paths(self):
        for name in ("CON.txt", "app/nooir.jar", "a/../b", "app/a:stream", "app/file."):
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, "ambiguous"):
                self.verify(self.write_inventory([{"path": name, "bytes": 1, "sha256": "a"*64}]))

    def test_rejects_symlink_without_following_it(self):
        review = self.write_inventory()
        target = self.root / "other"
        target.write_bytes(b"other")
        (self.image / "external").symlink_to(target)
        with self.assertRaisesRegex(ValueError, "link or reparse"):
            self.verify(review)


if __name__ == "__main__":
    unittest.main()
