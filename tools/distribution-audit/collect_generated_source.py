#!/usr/bin/env python3
"""Retain only verified generated Java inputs used by javac."""
import hashlib, json, pathlib, sys, zipfile
root, manifest, out = map(pathlib.Path, sys.argv[1:])
expected = json.loads(manifest.read_text(encoding="utf-8"))
files = {p.relative_to(root).as_posix(): p for p in root.rglob("*.java")}
assert set(files) == set(expected), "Generated source set changed"
target = out / "generated-java-source.zip"
with zipfile.ZipFile(target, "x", compression=zipfile.ZIP_DEFLATED) as z:
    for name, path in sorted(files.items()):
        data = path.read_bytes()
        assert hashlib.sha256(data).hexdigest() == expected[name], name
        z.writestr(name, data)
with zipfile.ZipFile(target) as z:
    assert z.testzip() is None
    assert {n: hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist()} == expected
print("PASS: preserved exact normalized source inputs:", len(files))
