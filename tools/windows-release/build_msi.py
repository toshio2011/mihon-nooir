#!/usr/bin/env python3
"""Build a private MSI from the exact reviewed production image; never publish."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PureWindowsPath
import re
import stat
import subprocess
import tempfile
import uuid
import zipfile

APP = "NooirHub"  # Match the release-only jpackage app image and launcher.
REQUIRED = {
    APP + ".exe",
    "app/" + APP + ".cfg",
    "runtime/bin/java.dll",
    "backend-java/bin/java.exe",
    "backend-release/Suwayomi-Server-v2.4.2366.jar",
    "backend-cef/materials/installed-layout.json",
}
APPROVAL = "APPROVED_EXACT_PRODUCTION_IMAGE_FOR_PRIVATE_MSI_BUILD"


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def require_sha(value, length=64):
    if not isinstance(value, str) or not re.fullmatch(r"[a-f0-9]{%s}" % length, value):
        raise ValueError("Expected an exact lowercase Git revision or SHA-256")


def regular_entries(root):
    if not root.is_dir():
        raise ValueError("Missing application image")

    def check(path):
        info = path.lstat()
        if (stat.S_ISLNK(info.st_mode) or
                getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT):
            raise ValueError(f"Application image contains a link or reparse point: {path.name}")
        return info

    check(root)

    def raise_walk_error(error):
        raise error

    for parent, dirs, files in os.walk(root, onerror=raise_walk_error, followlinks=False):
        for name in dirs:
            if not stat.S_ISDIR(check(Path(parent, name)).st_mode):
                raise ValueError("Non-directory in directory listing")
        for name in files:
            path = Path(parent, name)
            if not stat.S_ISREG(check(path).st_mode):
                raise ValueError("Application image contains a non-regular file")
            yield path.relative_to(root).as_posix(), path


def checked_image(image, inventory, inventory_sha, approval, revision, version):
    """Hashes are supplied from a trusted release approval, not from the candidate itself."""
    require_sha(inventory_sha)
    require_sha(revision, 40)
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version):
        raise ValueError("Expected shared three-part Android/Windows release version")
    major, minor, build = map(int, version.split("."))
    if major > 255 or minor > 255 or build > 65535:
        raise ValueError("Version exceeds MSI ProductVersion limits")
    if approval != {
        "decision": APPROVAL,
        "inventorySha256": inventory_sha,
        "applicationSource": revision,
        "version": version,
    }:
        raise ValueError("Explicit private production-image build approval required")
    raw = inventory.read_bytes()
    if hashlib.sha256(raw).hexdigest() != inventory_sha:
        raise ValueError("Inventory digest mismatch")
    review = json.loads(raw)
    if (review.get("schema") != 1 or review.get("status") != "INVENTORIED_NOT_CLEARED"
            or review.get("applicationSource") != revision):
        raise ValueError("Inventory schema, status or source does not match")
    require_sha(review.get("backendSource"), 40)
    expected = {}
    folded = set()
    for row in review["files"]:
        name = row["path"]
        parts = name.split("/")
        if (any(not part or part in (".", "..") or part[-1:] in (".", " ") or
                re.search(r'[<>:"\\|?*\x00-\x1f]', part) or PureWindowsPath(part).is_reserved()
                for part in parts) or name.casefold() in folded):
            raise ValueError("Invalid or ambiguous Windows image path")
        require_sha(row["sha256"])
        if type(row["bytes"]) is not int or row["bytes"] < 0:
            raise ValueError("Invalid inventory size")
        expected[name] = (row["bytes"], row["sha256"])
        folded.add(name.casefold())
    if not REQUIRED <= expected.keys() or not any(
        name.startswith("backend-cef/runtime/") and name.endswith("/libcef.dll")
        for name in expected
    ):
        raise ValueError("Production image is missing a launcher, Java, backend, or CEF")
    actual = dict(regular_entries(image))
    if actual.keys() != expected.keys():
        raise ValueError("Application image file set differs from reviewed inventory")
    for name, path in actual.items():
        length, digest = expected[name]
        if path.stat().st_size != length or sha256(path) != digest:
            raise ValueError(f"Application image byte mismatch: {name}")
    if any(name.startswith("backend-repair/") for name in actual):
        raise ValueError("QA-only backend files cannot ship in a production MSI")
    pins = []
    for name, path in actual.items():
        if name.startswith("app/") and name.endswith(".jar"):
            with zipfile.ZipFile(path) as jar:
                for entry in jar.infolist():
                    if entry.filename == "nooir-release-backend.sha256":
                        if entry.file_size > 65:
                            raise ValueError("Unexpected embedded backend pin size")
                        pins.append(jar.read(entry).decode("ascii").strip())
    backend_sha = expected["backend-release/Suwayomi-Server-v2.4.2366.jar"][1]
    if pins != [backend_sha]:
        raise ValueError("Production app does not pin the exact bundled backend")


def build_command(jpackage, image, output, version, upgrade_id):
    upgrade_id = str(uuid.UUID(upgrade_id))
    if uuid.UUID(upgrade_id).int == 0:
        raise ValueError("A permanent, non-nil Nooir upgrade UUID is required")
    return [str(jpackage), "--type", "msi", "--app-image", str(image),
            "--name", APP, "--app-version", version, "--vendor", "Nooir Hub",
            "--win-upgrade-uuid", upgrade_id, "--win-per-user-install", "--win-menu",
            "--dest", str(output)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--image", required=True, type=Path)
    parser.add_argument("--inventory", required=True, type=Path)
    parser.add_argument("--approved-inventory-sha", required=True)
    parser.add_argument("--approval", required=True, type=Path)
    parser.add_argument("--revision", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--upgrade-uuid", required=True)
    parser.add_argument("--jpackage", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    if os.name != "nt":
        parser.error("MSI creation requires the Windows packaging host")
    if not args.jpackage.is_absolute() or not args.jpackage.is_file():
        parser.error("Use an absolute path to the pinned Windows jpackage.exe")
    image = args.image.absolute()
    output = args.output.resolve()
    if output.exists() or image.resolve() in output.parents:
        parser.error("Choose a new output folder outside the immutable reviewed image")
    approval = json.loads(args.approval.read_text(encoding="utf-8"))
    verify = lambda: checked_image(image, args.inventory, args.approved_inventory_sha,
                                   approval, args.revision, args.version)
    verify()
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="nooir-msi-", dir=output.parent) as staging:
        staging = Path(staging)
        subprocess.run(build_command(args.jpackage, image, staging, args.version,
                                     args.upgrade_uuid), check=True)
        result = list(staging.glob("*.msi"))
        if len(result) != 1 or result[0].stat().st_size == 0:
            raise RuntimeError("Expected exactly one non-empty MSI")
        verify()
        output.mkdir()
        msi = output / result[0].name
        result[0].rename(msi)
        (output / "UNSIGNED-PACKAGE-EVIDENCE.json").write_text(json.dumps({
            "applicationSource": args.revision,
            "inventorySha256": args.approved_inventory_sha,
            "version": args.version,
            "upgradeUuid": str(uuid.UUID(args.upgrade_uuid)),
            "msiSha256": sha256(msi),
            "status": "UNSIGNED_NOT_APPROVED_FOR_DISTRIBUTION",
        }, indent=2) + "\n", encoding="utf-8")
        print("Private unsigned MSI created; installed-image QA and signing remain required")


if __name__ == "__main__":
    main()
