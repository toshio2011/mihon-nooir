#!/usr/bin/env python3
"""Reconcile exact current JDK files with previously verified publisher hashes."""
import hashlib,json,pathlib,re,sys,zipfile
root,out=map(pathlib.Path,sys.argv[1:])
out.mkdir()
APP="6284639cf45395006c2b0250ce922aad8ceb95d3"
def load(z,name):
    hits=[n for n in z.namelist() if n==name or n.endswith("/"+name)]
    assert len(hits)==1,(name,hits)
    return json.loads(z.read(hits[0]).decode("utf-8-sig"))
def digest_member(z,name):
    hits=[n for n in z.namelist() if n==name or n.endswith("/"+name)]
    assert len(hits)==1,(name,hits)
    with z.open(hits[0]) as f:
        return hashlib.file_digest(f,"sha256").hexdigest()
with zipfile.ZipFile(root/"current.zip") as z:
    inv=load(z,"inventory.json")
    assert inv["applicationSource"]==APP
with zipfile.ZipFile(root/"java.zip") as z:
    prior=load(z,"java-provenance.json")
    assert prior["officialJdk"]=="21.0.13.1+2 Windows x64"
    assert prior["sourceCommit"]=="8799347eca78943c35c07c3b1842df37f0467f11"
    assert prior["buildCommit"]=="8d9fd6fa96e5066571a13823b07c2934e5958d8b"
    sources="OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz"
    assert digest_member(z,sources)=="427e3eaec042f61c93258b5a42c86f3ddbad45a2ba95132dd4a3e3c07414bc8c"
    build=digest_member(z,"temurin-build-8d9fd6f.tar.gz")
official={}
for runtime,rows in prior["runtimes"].items():
    for r in rows:
        if r["officialSha"]:
            h=r["officialSha"]
            assert re.fullmatch(r"[a-f0-9]{64}",h)
            assert official.setdefault(r["path"],h)==h
native=[r for r in inv["files"] if r["kind"]=="native"]+[r for r in inv["selectedArchiveMembers"] if r["kind"]=="native"]
runtime_report={}
confirmed=set()
for prefix in ("backend-java/","runtime/"):
    rows=[]
    for f in inv["files"]:
        if not f["path"].startswith(prefix):continue
        name=f["path"][len(prefix):]
        expected=official.get(name)
        status="IDENTICAL_PUBLISHER_BYTES" if expected==f["sha256"] else ("TRANSFORMED_OR_DIFFERENT" if expected else "NO_PRIOR_PUBLISHER_HASH")
        rows.append({"path":name,"kind":f["kind"],"sha256":f["sha256"],"officialSha":expected,"status":status})
        if status=="IDENTICAL_PUBLISHER_BYTES" and f["kind"]=="native":confirmed.add(f["sha256"])
    assert rows,prefix
    counts={s:sum(r["status"]==s for r in rows) for s in ("IDENTICAL_PUBLISHER_BYTES","TRANSFORMED_OR_DIFFERENT","NO_PRIOR_PUBLISHER_HASH")}
    runtime_report[prefix]={"counts":counts,"files":rows}
    print(prefix,json.dumps(counts,sort_keys=True))
    for r in rows:
        if r["status"]!="IDENTICAL_PUBLISHER_BYTES":
            print("JDK REVIEW:",prefix+r["path"],r["status"])
# The older portable inventory was produced by a different script. Normalize
# key spelling and uppercase hexadecimal values without guessing identity.
def walk(node):
    if isinstance(node,dict):
        for k,v in node.items():
            if isinstance(v,str) and re.fullmatch(r"[a-fA-F0-9]{64}",v):
                yield (v.lower(),k,node)
            else:yield from walk(v)
    elif isinstance(node,list):
        for v in node:yield from walk(v)
with zipfile.ZipFile(root/"prior-package.zip") as z:
    older=load(z,"exact-package-distribution-inventory.json")
    entries=list(walk(older))
    keys={}
    old_hashes={}
    for h,k,row in entries:
        keys[k]=keys.get(k,0)+1
        # Do not mistake a source or notice hash for an actual binary hash.
        if k.lower().replace("_","").replace("-","") in ("sha256","filesha256","binarysha256"):
            old_hashes.setdefault(h,[]).append(row)
    overlap=[{"current":r,"prior":old_hashes[r["sha256"]]} for r in native if r["sha256"] in old_hashes]
    print("Prior inventory hash field counts:",json.dumps(keys,sort_keys=True))
    print("Normalized prior native matches:",len({r["current"]["sha256"] for r in overlap}))
unmatched=[r for r in native if r["sha256"] not in confirmed]
# Group remaining native files by containing archive / package directory,
# preserving every occurrence and hash for targeted publisher review.
groups={}
for r in unmatched:
    k=r.get("archive") or r["path"].split("/")[0]
    groups.setdefault(k,[]).append(r)
for k,rows in sorted(groups.items()):
    print("NATIVE REVIEW:",k,len(rows),"occurrences")
report={"status":"PROVENANCE_REVIEW_ONLY_NOT_CLEARED","application":APP,
        "sourceArtifact":16485469068,"sourceSha256":"427e3eaec042f61c93258b5a42c86f3ddbad45a2ba95132dd4a3e3c07414bc8c",
        "buildArchiveSha256":build,"runtimes":runtime_report,
        "currentDistinctNativeHashes":len({r["sha256"] for r in native}),
        "confirmedJdkNativeHashes":len(confirmed),"priorNativeHashOverlaps":overlap,
        "remainingNativeGroups":groups,
        "limitations":["Matching publisher hashes establishes exact binary provenance, not license compliance.",
        "Prior inventory overlap alone does not identify a publisher.",
        "Transformed jlink modules, bundled native dependencies and runtime-downloaded components require separate review."]}
(out/"current-native-provenance.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
print("Publisher-confirmed JDK native hashes:",len(confirmed),"of",report["currentDistinctNativeHashes"])
