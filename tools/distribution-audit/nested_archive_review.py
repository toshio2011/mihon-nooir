#!/usr/bin/env python3
"""Inspect bounded nested ZIP metadata and preserve distinct original notices."""
import hashlib, io, json, pathlib, re, sys, zipfile
jar, out = map(pathlib.Path, sys.argv[1:])
report = []
limit = 64 * 1024 * 1024
notice = re.compile(r"(?i)^(license|licence|notice|copyright|copying|third[-_ ]party)([._ -]|$)")
with zipfile.ZipFile(jar) as outer:
    for entry in outer.infolist():
        if not entry.filename.lower().endswith((".jar", ".zip")):
            continue
        if entry.file_size > limit:
            raise ValueError("Nested archive exceeds bound: " + entry.filename)
        data = outer.read(entry)
        row = {"path": entry.filename, "sha256": hashlib.sha256(data).hexdigest(), "members": []}
        with zipfile.ZipFile(io.BytesIO(data)) as inner:
            items = inner.infolist()
            if len(items) > 10000 or sum(x.file_size for x in items) > limit:
                raise ValueError("Nested archive uncompressed limit exceeded")
            for item in items:
                if item.is_dir(): continue
                name = pathlib.PurePosixPath(item.filename).name
                content = inner.read(item)
                digest = hashlib.sha256(content).hexdigest()
                rec = {"path": item.filename, "bytes": len(content), "sha256": digest}
                if notice.match(name) and not name.lower().endswith((".class",".dll",".exe",".so")):
                    if len(content) > 2 * 1024 * 1024: raise ValueError("Notice too large")
                    (out / "notices" / (digest + ".txt")).write_bytes(content)
                    rec["notice"] = True
                if name.lower().endswith((".zip", ".jar")): rec["review"] = "Further nesting requires separate review"
                row["members"].append(rec)
        report.append(row)
(out / "nested-archive-review.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
print("PASS: nested archive metadata inventoried:", len(report), "not clearance")
