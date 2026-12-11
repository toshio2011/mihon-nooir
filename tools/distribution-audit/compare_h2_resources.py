#!/usr/bin/env python3
"""Map nested H2 resources to exact pinned source bytes; flag transformations."""
import hashlib, json, pathlib, subprocess, sys, zipfile
ev, root, out = map(pathlib.Path, sys.argv[1:])
assert subprocess.check_output(["git","-C",str(root),"rev-parse","HEAD"],text=True).strip()=="c8eb81be7a30786b7534377a7e475bdaa08aeeb8"
with zipfile.ZipFile(ev) as z:
    nested=json.loads(z.read("nested-archive-review.json"))
assert len(nested)==1 and nested[0]["path"]=="org/h2/util/data.zip"
tracked=subprocess.check_output(["git","-C",str(root),"ls-files","-z"]).decode().split("\0")
rows=[]
for member in nested[0]["members"]:
    name=member["path"]
    matches=[p for p in tracked if p.endswith("/"+name)]
    candidates=[]
    for p in matches:
        data=subprocess.check_output(["git","-C",str(root),"show","HEAD:"+p])
        candidates.append({"sourcePath":p,"sha256":hashlib.sha256(data).hexdigest()})
    status="exact" if any(c["sha256"]==member["sha256"] for c in candidates) else "transformed-or-unmapped"
    rows.append({"member":name,"sha256":member["sha256"],"status":status,"candidates":candidates})
report={"sourceCommit":"c8eb81be7a30786b7534377a7e475bdaa08aeeb8","archiveSha256":nested[0]["sha256"],"sourceArchive":"h2-2.4.240-source.tar.gz","resources":rows,"status":"SOURCE_RETAINED_REVIEW_ONLY"}
(out/"h2-nested-resource-provenance.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
print("H2 source retained:",sum(r["status"]=="exact" for r in rows),"/",len(rows),"exact resources; remaining transformations recorded.")
