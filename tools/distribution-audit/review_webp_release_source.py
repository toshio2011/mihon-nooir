#!/usr/bin/env python3
"""Resolve the WebP source candidate from the exact publisher release and gitlink.

No runtime execution, no binary retention, no legal clearance inference.
"""
import hashlib, json, pathlib, subprocess, sys, zipfile

APP="6284639cf45395006c2b0250ce922aad8ceb95d3"
WRAPPER="24d455f3283dc79cd351922422c8acec8bd6b6a2"
LIBWEBP="4fa21912338357f89e4fd51cf2368325b59e9bd9"
wrapper,libwebp,evidence,out=map(pathlib.Path,sys.argv[1:])
out.mkdir()
def git(root,*args):
    return subprocess.check_output(["git","-C",str(root),*args])
def sha(raw):
    return hashlib.sha256(raw).hexdigest()
assert git(wrapper,"rev-parse","HEAD").decode().strip()==WRAPPER
assert git(libwebp,"rev-parse","HEAD").decode().strip()==LIBWEBP
assert git(wrapper,"rev-parse","HEAD:libwebp-jni/libwebp").decode().strip()==LIBWEBP
assert git(wrapper,"rev-parse","HEAD:LICENSE").decode().strip()=="0add43f7fd3fa0208b5e99acabfe420fcf08453b"
assert git(wrapper,"rev-parse","HEAD:NOTICE").decode().strip()=="c1190cdae397bacd126b138a1ab9347fcb5cd95e"
assert git(libwebp,"rev-parse","HEAD:COPYING").decode().strip()=="7a6f99547d4d6b4c5e6d5321acfaeba313e08de3"
assert git(libwebp,"rev-parse","HEAD:PATENTS").decode().strip()=="caedf607e95ae4c3dc84d057fddcc301cd0e4863"
with zipfile.ZipFile(evidence) as z:
    report=json.loads(z.read("webp-native-review.json"))
assert report["application"]==APP and report["coordinate"]=="com.github.usefulness:webp-imageio:0.11.0"
assert len(report["matches"])==11 and all(x["exact"] for x in report["matches"])
matches=[]
prefix="webp-imageio/src/main/resources/"
for row in report["matches"]:
    member=row["member"]
    assert member.startswith("native/"),member
    path=prefix+member
    raw=git(wrapper,"show","HEAD:"+path)
    digest=sha(raw)
    assert digest==row["packageSha256"]==row["publisherSha256"],path
    matches.append({"path":path,"sha256":digest,"bytes":len(raw)})
# Export tracked release source and exact native submodule source. Exclude
# only enumerated precompiled resources; retain test inputs/build recipes.
excluded_wrapper={x["path"] for x in matches}|{
    "gradle/wrapper/gradle-wrapper.jar","testing/gradle/wrapper/gradle-wrapper.jar"}
excluded_lib={"gradle/wrapper/gradle-wrapper.jar","swig/libwebp.jar"}
def archive(root,excluded,name,gitlink=None):
    entries=git(root,"ls-tree","-rz","HEAD").split(b"\0")
    seen=set()
    manifest={}
    with zipfile.ZipFile(out/name,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for entry in entries:
            if not entry:continue
            meta,rawname=entry.split(b"\t",1)
            mode,kind,blob=meta.decode().split()
            n=rawname.decode("utf-8")
            assert not pathlib.PurePosixPath(n).is_absolute() and ".." not in pathlib.PurePosixPath(n).parts
            if kind=="commit":
                assert n==gitlink and blob==LIBWEBP
                continue
            assert kind=="blob"
            if n in excluded:
                seen.add(n)
                continue
            assert not n.lower().endswith((".jar",".dll",".so",".dylib",".exe",".class",".a",".lib",".aar")),n
            raw=git(root,"cat-file","blob",blob)
            info=zipfile.ZipInfo(n,date_time=(2026,1,1,0,0,0))
            info.create_system=3
            info.external_attr=int(mode,8)<<16
            info.compress_type=zipfile.ZIP_DEFLATED
            z.writestr(info,raw)
            manifest[n]={"gitBlob":blob,"sha256":sha(raw),"bytes":len(raw),"mode":mode}
    assert seen==excluded,(seen,excluded)
    with zipfile.ZipFile(out/name) as z:
        assert z.testzip() is None
    return {"archive":name,"sha256":sha((out/name).read_bytes()),"files":manifest,"excludedPrecompiled":sorted(excluded)}
source1=archive(wrapper,excluded_wrapper,"webp-imageio-v0.11.0-source.zip","libwebp-jni/libwebp")
source2=archive(libwebp,excluded_lib,"libwebp-v1.6.0-source.zip")
for n,root,target in [
    ("LICENSE",wrapper,"webp-imageio-LICENSE.txt"),("NOTICE",wrapper,"webp-imageio-NOTICE.txt"),
    ("libwebp-jni/LICENSE",wrapper,"webp-jni-LICENSE.txt"),("COPYING",libwebp,"libwebp-COPYING.txt"),
    ("PATENTS",libwebp,"libwebp-PATENTS.txt"),("AUTHORS",libwebp,"libwebp-AUTHORS.txt")]:
    (out/target).write_bytes(git(root,"show","HEAD:"+n))
result={"status":"EXACT_RELEASE_SOURCE_CANDIDATE_NOT_DISTRIBUTION_CLEARANCE",
"application":APP,"coordinate":report["coordinate"],"wrapperCommit":WRAPPER,"libwebpCommit":LIBWEBP,
"matches":matches,"sourceArchives":[source1,source2],
"limitations":["Native bytes match release repository and Maven artifact; source tree and gitlink are pinned.",
"Build recipes retained; independent byte-reproducible native compilation not performed.",
"Third-party and toolchain obligations still require substantive review; no binary distribution approval."]}
(out/"webp-release-source-review.json").write_text(json.dumps(result,indent=2)+"\n")
print("PASS: all",len(matches),"package native hashes match exact release source tree; libwebp 1.6.0 gitlink verified")
print("Source archive file counts:",len(source1["files"]),len(source2["files"]))
