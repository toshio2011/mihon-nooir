#!/usr/bin/env python3
"""Compare actual package inventory with the official Windows JDK archive."""
import hashlib, json, pathlib, sys, zipfile
evidence, binary, out = map(pathlib.Path, sys.argv[1:])
with zipfile.ZipFile(evidence) as z:
    inv = json.loads(z.read("inventory.json"))
with zipfile.ZipFile(binary) as z:
    members = {}
    for entry in z.infolist():
        if entry.is_dir(): continue
        _, sep, name = entry.filename.partition("/")
        assert sep and name not in members, entry.filename
        with z.open(entry) as stream:
            members[name] = hashlib.file_digest(stream, "sha256").hexdigest()
report = {"officialJdk":"21.0.13.1+2 Windows x64", "sourceCommit":"8799347eca78943c35c07c3b1842df37f0467f11", "buildCommit":"8d9fd6fa96e5066571a13823b07c2934e5958d8b", "runtimes":{}}
for prefix in ("backend-java/", "runtime/"):
    rows = []
    for f in inv["files"]:
        if not f["path"].startswith(prefix): continue
        name = f["path"][len(prefix):]
        original = members.get(name)
        status = "identical" if original == f["sha256"] else "transformed-or-different" if original else "not-in-official-archive"
        rows.append(dict(path=name,packageSha=f["sha256"],officialSha=original,status=status))
    assert rows
    report["runtimes"][prefix] = rows
    counts = {status:sum(r["status"]==status for r in rows) for status in ("identical","transformed-or-different","not-in-official-archive")}
    print(prefix,counts)
    for row in rows:
        if row["status"]!="identical":
            print("REVIEW",prefix+row["path"],row["status"])
    # Compose's native launcher uses a stripped jlink runtime. It need not
    # include java.exe. Require the exact official JVM DLL in both images.
    assert any(r["path"]=="bin/server/jvm.dll" and r["status"]=="identical" for r in rows), prefix
    if prefix == "backend-java/":
        assert any(r["path"]=="bin/java.exe" and r["status"]=="identical" for r in rows), prefix
        assert all(r["status"]=="identical" for r in rows), "Full backend JDK differs"
    else:
        differences = {r["path"] for r in rows if r["status"]!="identical"}
        assert differences <= {"release", "lib/modules"}, differences
        # This is a bounded provenance comparison, not proof of the
        # transformed module contents or a redistribution determination.
        report["composeTransformationReview"] = sorted(differences)
# A transformed jlink image is not assumed identical to the vendor archive.
# Differing files are retained as review items, not accepted silently.
report["status"]="SOURCE_RETAINED_COMPARISON_REVIEW_REQUIRED"
(out/"java-provenance.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
