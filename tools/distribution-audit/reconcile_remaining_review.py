#!/usr/bin/env python3
"""Reconcile retained native notice candidates and report precise remaining gaps."""
import hashlib
import json
import pathlib
import re
import sys
import zipfile

root=pathlib.Path(sys.argv[1])
out=pathlib.Path(sys.argv[2])
out.mkdir()
APP="6284639cf45395006c2b0250ce922aad8ceb95d3"
def sha(b): return hashlib.sha256(b).hexdigest()
def get(z,name):
    matches=[x for x in z.namelist() if x==name or x.endswith("/"+name)]
    assert len(matches)==1,(name,matches)
    return z.read(matches[0])
def load(z,name): return json.loads(get(z,name).decode("utf-8-sig"))
def retain(z,name,digest):
    data=get(z,name)
    assert sha(data)==digest,(name,digest)
    d=out/"retained-notices"
    d.mkdir(exist_ok=True)
    (d/(digest+".txt")).write_bytes(data)
    return digest
with zipfile.ZipFile(root/"current.zip") as z:
    inv=load(z,"inventory.json")
    assert inv["applicationSource"]==APP
    dependencies=load(z,"dependency-license-review-index.json")
    assert dependencies["application"]==APP
with zipfile.ZipFile(root/"maven.zip") as z:
    m=load(z,"maven-parent-review.json")
    assert m["application"]==APP and m["pomOccurrences"]==114
    unresolved=[r for r in m["records"] if r["status"] not in ("DIRECT_DECLARATION_UNREVIEWED","INHERITED_DECLARATION_UNREVIEWED")]
    assert len(unresolved)==7
for r in unresolved:
    print("UNRESOLVED:",":".join(r.get("coordinates",[])),json.dumps(r.get("parentChain",[]),sort_keys=True))
# Compare exact SHA-256 values, not merely names/versions. The package
# inventory only includes selected native members; unmatched does not prove absence.
current_native=[r for r in inv["files"] if r["kind"]=="native"]+[r for r in inv["selectedArchiveMembers"] if r["kind"]=="native"]
byhash={}
for r in current_native:
    if "sha256" in r:
        byhash.setdefault(r["sha256"],[]).append(r)
def walk(node):
    if isinstance(node,dict):
        if isinstance(node.get("sha256"),str):
            yield node
        for v in node.values(): yield from walk(v)
    elif isinstance(node,list):
        for v in node: yield from walk(v)
with zipfile.ZipFile(root/"prior-package.zip") as z:
    prior=load(z,"exact-package-distribution-inventory.json")
    prior_hashes={}
    for r in walk(prior):
        if r["sha256"] in byhash:
            prior_hashes.setdefault(r["sha256"],[]).append(r)
    prior_runtime_matches=[{"sha256":h,"current":byhash[h],"prior":rs} for h,rs in sorted(prior_hashes.items())]
with zipfile.ZipFile(root/"native-publisher.zip") as z:
    native=load(z,"native-notice-inventory.json")
    assert native["notices"]
    for n in native["notices"]:
        retain(z,"notices/"+n["sha256"]+".txt",n["sha256"])
    native["currentIcuMatch"] = byhash.get(native["icu_sha256"],[])
with zipfile.ZipFile(root/"native-pins.zip") as z:
    pinned=load(z,"notice-inventory.json")
    assert not pinned["missing_explicit_notice"]
    for n in pinned["entries"]:
        retain(z,"notices/"+n["component"]+"/"+n["member"],n["sha256"])
with zipfile.ZipFile(root/"cef.zip") as z:
    cef=load(z,"publisher-identity.json")
    cef_inventory=load(z,"archive-inventory.json")
    cef_matches=[{"path":p,"sha256":r["sha256"],"current":byhash[r["sha256"]]} for p,r in cef_inventory["entries"].items() if r["sha256"] in byhash]
report={"status":"REVIEW_ONLY_NOT_CLEARED","application":APP,"unresolvedDeclarations":unresolved,
        "currentNativeOccurrences":len(current_native),"priorExactNativeHashMatches":prior_runtime_matches,
        "nativePublisherNoticeCandidates":native,"pinnedSourceNoticeCandidates":pinned,
        "cefPublisherIdentity":cef,"cefExactNativeHashMatches":cef_matches,
        "limitations":["Native hash overlap establishes identical inventoried bytes only, not that all obligations are satisfied.",
          "ICU data and nested non-native resources may not be included in the current selected native inventory.",
          "Publisher notice candidates must be reviewed for applicability to the accepted build.",
          "Runtime downloaded CEF, shaded classes, relinkability and complete corresponding source require independent disposition."]}
(out/"remaining-distribution-review.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
print("Exact native hashes shared with earlier package:",len(prior_runtime_matches),"of",len(byhash),"distinct current native hashes")
print("CEF publisher native hash overlaps:",len(cef_matches))
print("Pinned native notice candidates:",len(pinned["entries"]),"publisher notice candidates:",len(native["notices"]))
print("Unresolved POM occurrences:",len(unresolved),"Not cleared.")
