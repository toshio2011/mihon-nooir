#!/usr/bin/env python3
"""Bundle a previously authenticated CEF staging output; no trust promotion."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import shutil
import stat

def require(condition, message):
    if not condition:
        raise ValueError(message)

def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def is_link(path):
    return path.is_symlink() or (hasattr(path, "is_junction") and path.is_junction())

def files(root):
    require(root.is_dir() and not is_link(root), "Missing or linked root")
    result, folded = {}, set()
    for folder, dirs, names in os.walk(root, followlinks=False):
        for name in dirs + names:
            require(not is_link(Path(folder) / name), "Linked entry")
        for name in names:
            path = Path(folder) / name
            require(stat.S_ISREG(path.lstat().st_mode), "Non-regular entry")
            rel = path.relative_to(root).as_posix()
            key = rel.casefold()
            require(key not in folded, "Windows path collision")
            folded.add(key)
            result[rel] = path
    return result

def verify_entry(path, record):
    require(path.stat().st_size == record["bytes"] and digest(path) == record["sha256"],
            "File hash or size differs: " + path.name)

def verify(runtime, materials):
    mf = files(materials)
    require("installed-layout.json" in mf and "archive-inventory.json" in mf and
            "publisher-identity.json" in mf and "CEF-release.txt" in mf, "Missing review materials")
    require(all(p.suffix.lower() not in {".exe", ".dll", ".jar", ".so", ".lib", ".class"} for p in mf.values()),
            "Executable review material")
    layout = json.loads(mf["installed-layout.json"].read_text(encoding="utf-8"))
    inventory = json.loads(mf["archive-inventory.json"].read_text(encoding="utf-8"))
    identity = json.loads(mf["publisher-identity.json"].read_text(encoding="utf-8"))
    require(layout["archive_sha256"] == identity["archive_sha256"] and
            layout["version"] == inventory["version"], "Review identity mismatch")
    entries = layout["entries"]
    actual = files(runtime)
    require(set(actual) == set(entries), "Runtime file set differs")
    require({"release", "libcef.dll", "jcef.dll"} <= set(actual), "Missing engine files")
    for rel, record in entries.items():
        key = PurePosixPath(rel)
        require(not key.is_absolute() and ".." not in key.parts and chr(92) not in rel and ":" not in rel,
                "Invalid manifest path")
        original = inventory["entries"][record["publisher_member"]]
        require(record["sha256"] == original["sha256"] and record["bytes"] == original["bytes"],
                "Manifest differs from reviewed publisher member")
        verify_entry(actual[rel], record)
    require(actual["release"].read_bytes() == mf["CEF-release.txt"].read_bytes(), "Release metadata differs")
    for notice in inventory["notices"]:
        verify_entry(mf["license-text/" + notice["sha256"] + ".txt"], notice)
    return len(actual)

def bundle(runtime, materials, destination):
    require(not destination.exists() and not is_link(destination), "Destination must be new")
    verify(runtime, materials)
    destination.mkdir()
    try:
        shutil.copytree(runtime, destination / "runtime")
        shutil.copytree(materials, destination / "materials")
        result = verify(destination / "runtime", destination / "materials")
        source_material = files(materials)
        copied = files(destination / "materials")
        require(set(source_material) == set(copied) and all(
            digest(source_material[k]) == digest(copied[k]) for k in copied), "Review materials changed")
        return result
    except BaseException:
        shutil.rmtree(destination)
        raise

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--verify-only", action="store_true")
    parser.add_argument("runtime", type=Path)
    parser.add_argument("materials", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    if args.verify_only:
        require(args.runtime.resolve() == (args.destination / "runtime").resolve() and
                args.materials.resolve() == (args.destination / "materials").resolve(), "Expected bundle paths")
        count = verify(args.runtime, args.materials)
    else:
        count = bundle(args.runtime, args.materials, args.destination)
    print("PASS: verified CEF package runtime and notice inventory:", count, "files; not distribution clearance")

if __name__ == "__main__":
    main()
