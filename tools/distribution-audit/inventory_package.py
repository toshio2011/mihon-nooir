#!/usr/bin/env python3
"""Inventory actual unpacked Nooir distribution bytes; not license clearance."""
import argparse
import hashlib
import json
import os
import pathlib
import re
import stat
import zipfile

MAX_NOTICE = 2 * 1024 * 1024
MAX_ENTRIES = 250_000
MAX_NESTED = 512 * 1024 * 1024

def digest(stream):
    h = hashlib.sha256()
    while block := stream.read(1024 * 1024):
        h.update(block)
    return h.hexdigest()

def is_notice(name):
    n = pathlib.PurePosixPath(name).name.lower()
    if n.endswith((".class", ".so", ".dll", ".exe")):
        return False
    return bool(re.match(r"^(license|licence|notice|copying|copyright|third[-_ ]party|additional_license_info|assembly_exception)([._ -]|$)", n)) or (
        "/legal/" in "/" + name.lower() and n.endswith((".md", ".txt")))

def is_native(name):
    return bool(re.search(r"(?i)(\.dll|\.exe|\.dylib|\.jnilib|\.so(?:\.\d+)*)$", name))

def classify(name):
    if is_notice(name):
        return "notice"
    if is_native(name):
        return "native"
    if name.lower().endswith((".jar", ".zip")):
        return "archive"
    if pathlib.PurePosixPath(name).name == "release":
        return "runtime-release"
    return "other"

def inspect(root, out, app_commit, backend_commit):
    root = root.resolve(strict=True)
    out = out.resolve()
    if not root.is_dir() or out == root or root in out.parents:
        raise ValueError("Output must be outside the package")
    if out.exists():
        raise ValueError("Choose a new inventory directory")
    for rev in (app_commit, backend_commit):
        if not re.fullmatch(r"[a-f0-9]{40}", rev):
            raise ValueError("Exact commit IDs required")
    out.mkdir(parents=True)
    notices = out / "notices"
    notices.mkdir()
    files, members, errors = [], [], []
    count = 0
    def save_notice(data):
        h = hashlib.sha256(data).hexdigest()
        dest = notices / (h + ".txt")
        if not dest.exists():
            dest.write_bytes(data)
        return h
    def archive(file, name):
        nonlocal count
        try:
            with zipfile.ZipFile(file) as z:
                seen = set()
                for item in z.infolist():
                    count += 1
                    if count > MAX_ENTRIES:
                        raise ValueError("Archive entry limit exceeded")
                    if item.is_dir():
                        continue
                    kind = classify(item.filename)
                    if item.filename in seen:
                        errors.append({"path": name, "member": item.filename, "reason": "duplicate entry"})
                    seen.add(item.filename)
                    if kind not in ("notice", "native", "archive") and not re.fullmatch(r"META-INF/maven/.+/pom\.(properties|xml)", item.filename):
                        continue
                    if kind == "other":
                        kind = "maven-metadata"
                    size = item.file_size
                    row = {"archive": name, "member": item.filename, "kind": kind, "bytes": size}
                    limit = MAX_NOTICE if kind in ("notice", "maven-metadata") else MAX_NESTED
                    if size > limit:
                        errors.append({"path": name, "member": item.filename, "reason": "bounded member limit"})
                    else:
                        with z.open(item) as stream:
                            if kind in ("notice", "maven-metadata"):
                                data = stream.read(limit + 1)
                                if len(data) != size:
                                    raise ValueError("Unexpected member length")
                                row["sha256"] = save_notice(data)
                            else:
                                row["sha256"] = digest(stream)
                        if kind == "archive":
                            errors.append({"path": name, "member": item.filename, "reason": "nested archive requires separate review"})
                    members.append(row)
        except (OSError, ValueError, RuntimeError, zipfile.BadZipFile, NotImplementedError) as exc:
            errors.append({"path": name, "reason": type(exc).__name__ + ": " + str(exc)})
    def walk_regular_candidates():
        # Prune directory links/junctions before recursion, including on Windows.
        for directory, dirs, names in os.walk(root, topdown=True, followlinks=False):
            parent = pathlib.Path(directory)
            for name in sorted(dirs):
                child = parent / name
                if child.is_symlink() or (hasattr(child, "is_junction") and child.is_junction()):
                    dirs.remove(name)
                    errors.append({"path": child.relative_to(root).as_posix(), "reason": "symlink/junction not inventoried"})
            dirs.sort()
            for name in sorted(names):
                yield parent / name

    for file in walk_regular_candidates():
        rel = file.relative_to(root).as_posix()
        mode = file.lstat().st_mode
        if stat.S_ISLNK(mode) or (hasattr(file, "is_junction") and file.is_junction()):
            errors.append({"path": rel, "reason": "symlink/junction not inventoried"})
            continue
        if not stat.S_ISREG(mode):
            errors.append({"path": rel, "reason": "non-regular file"})
            continue
        if len(files) >= MAX_ENTRIES:
            raise ValueError("Package file limit exceeded")
        kind = classify(rel)
        with file.open("rb") as stream:
            row = {"path": rel, "kind": kind, "bytes": file.stat().st_size, "sha256": digest(stream)}
        files.append(row)
        if kind in ("notice", "runtime-release"):
            if row["bytes"] <= MAX_NOTICE:
                data = file.read_bytes()
                if hashlib.sha256(data).hexdigest() != row["sha256"]:
                    raise ValueError("Package changed during inventory")
                save_notice(data)
            else:
                errors.append({"path": rel, "reason": "notice or runtime metadata exceeds limit"})
        elif kind == "archive":
            archive(file, rel)
    report = {
        "schema": 1,
        "applicationSource": app_commit,
        "backendSource": backend_commit,
        "files": files,
        "selectedArchiveMembers": members,
        "reviewItems": errors,
        "status": "INVENTORIED_NOT_CLEARED",
        "limitations": [
            "Inventory is not a license determination or authorization to redistribute.",
            "Shaded dependencies can lack their original Maven metadata and notice files.",
            "Nested archives require separate review; source and runtime build materials must be matched separately.",
            "Package must be immutable during scanning; source commits are caller-supplied and require independent build provenance.",
        ],
    }
    (out / "inventory.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return report

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=pathlib.Path)
    parser.add_argument("output", type=pathlib.Path)
    parser.add_argument("--application-commit", required=True)
    parser.add_argument("--backend-commit", required=True)
    args = parser.parse_args()
    result = inspect(args.package, args.output, args.application_commit, args.backend_commit)
    print("Inventoried", len(result["files"]), "files,", len(result["selectedArchiveMembers"]), "archive members;",
          len(result["reviewItems"]), "review items. No distribution clearance.")

if __name__ == "__main__":
    main()
