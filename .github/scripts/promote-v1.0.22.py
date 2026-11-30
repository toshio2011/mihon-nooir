"""Publish only accepted v1.0.22 artifacts, with verified draft and immutable existing release assets."""
import hashlib,json,pathlib,re,subprocess,zipfile,os,shutil
root=pathlib.Path("patch-promotion")
root.mkdir()
dist=root/"dist"
dist.mkdir()
spec=json.loads(pathlib.Path(".github/scripts/v1.0.22-assets.json").read_text())
repo=os.environ["GH_REPO"]
tag="v1.0.22"
def gh(*args):
    return subprocess.check_output(["gh",*args])
def api(path):
    return json.loads(gh("api",f"repos/{repo}/"+path))
def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()
def checked_run(run,head):
    w=api("actions/runs/"+str(run))
    assert w["head_sha"]==head and w["conclusion"]=="success",run
for k in ("androidRun","composeRun","nativeRun"):
    checked_run(spec[k],spec["candidate"])
checked_run(spec["signedRun"],spec["signedCandidate"])
def download(label,aid,name,digest,run,head):
    meta=api("actions/artifacts/"+str(aid))
    assert meta["name"]==name and not meta["expired"] and meta["digest"]=="sha256:"+digest
    assert meta["workflow_run"]["id"]==run and meta["workflow_run"]["head_sha"]==head
    path=root/(label+".zip")
    with path.open("xb") as out:
        subprocess.run(["gh","api",f"repos/{repo}/actions/artifacts/{aid}/zip"],stdout=out,check=True)
    assert sha(path)==digest,label
    print("Verified artifact",label,aid,digest,flush=True)
    return path
def extract(path,packages,manifests,extra=(),retain=()):
    expected=set(packages)|set(manifests)|set(extra)
    with zipfile.ZipFile(path) as z:
        assert len(z.namelist())==len(expected) and set(z.namelist())==expected,z.namelist()
        assert z.testzip() is None
        hashes={}
        for manifest in manifests:
            for line in z.read(manifest).decode("ascii").splitlines():
                m=re.fullmatch(r"([0-9a-f]{64})  (?:\./)?([\w.-]+)",line)
                assert m and m[2] in packages and m[2] not in hashes,(manifest,line)
                hashes[m[2]]=m[1]
        assert set(hashes)==set(packages)
        for p in packages:
            with z.open(p) as src,(dist/p).open("xb") as dst:
                shutil.copyfileobj(src,dst)
            assert sha(dist/p)==hashes[p],p
        for m in retain:
            (dist/m).write_bytes(z.read(m))
    path.unlink()
# Authenticated exact run, expected name, unique live artifact, and digest.
# Never use an arbitrary latest artifact or sign/rebuild during publication.
signed_name="mihonnooir-v1.0.22-signed-updater-enabled-candidate"
found=[a for a in api("actions/runs/"+str(spec["signedRun"])+"/artifacts?per_page=100")["artifacts"] if a["name"]==signed_name and not a["expired"]]
assert len(found)==1
a=found[0]
assert re.fullmatch(r"sha256:[0-9a-f]{64}",a["digest"])
apk=["app-"+abi+"-foss.apk" for abi in ("arm64-v8a","armeabi-v7a","universal","x86","x86_64")]
extract(download("android",a["id"],signed_name,a["digest"][7:],spec["signedRun"],spec["signedCandidate"]),apk,["SHA256SUMS.txt"],retain=["SHA256SUMS.txt"])
extract(download("compose",*spec["compose"],spec["composeRun"],spec["candidate"]),["MihonNooir-Compose-Windows-1.0.22-x64.zip"],["SHA256SUMS-compose-windows.txt"],retain=["SHA256SUMS-compose-windows.txt"])
native=[]
for platform,aid,name,digest,packages in spec["native"]:
    archive=download(platform,aid,name,digest,spec["nativeRun"],spec["candidate"])
    if platform=="windows-x64":
        extract(archive,packages,["SHA256SUMS-windows.txt"],extra=["MihonNooir-Windows-Preview.zip","MihonNooir-Windows-Preview.zip.sha256"])
    else:
        extract(archive,packages,[p+".sha256" for p in packages])
    native+=packages
assert len(set(native))==13
(dist/"SHA256SUMS-native-desktop.txt").write_text("".join(sha(dist/p)+"  "+p+"\n" for p in sorted(native)),encoding="ascii")
assets={p.name:{"size":p.stat().st_size,"digest":"sha256:"+sha(p)} for p in dist.iterdir()}
assert len(assets)==22
# Require a new tag/release and preserve the old public release.
old=api("releases/tags/v1.0.21")
assert not old["draft"] and len(old["assets"])==22
release_list=json.loads(gh("api","--paginate","--slurp",f"repos/{repo}/releases?per_page=100"))
assert not any(r["tag_name"]==tag for page in release_list for r in page)
assert not subprocess.check_output(["git","ls-remote","--tags","origin","refs/tags/"+tag]).strip()
target=os.environ["GITHUB_SHA"]
notes=pathlib.Path("docs/releases/v1.0.22.md")
subprocess.run(["gh","release","create",tag,*map(str,sorted(dist.iterdir())),"--repo",repo,"--target",target,"--title","MihonNooir v1.0.22 — Firmware Picker Patch","--notes-file",str(notes),"--draft"],check=True)
def verify(d,draft):
    assert d["tag_name"]==tag and d["draft"]==draft and not d["prerelease"]
    assert d["target_commitish"]==target
    assert d["body"].rstrip()==notes.read_text().rstrip()
    assert len(d["assets"])==22 and {a["name"] for a in d["assets"]}==set(assets)
    for a in d["assets"]:
        assert all(a[k]==v for k,v in assets[a["name"]].items()),a["name"]
draft=json.loads(gh("release","view",tag,"--repo",repo,"--json","databaseId"))
release_id=draft["databaseId"]
verify(api("releases/"+str(release_id)),True)
# Verify bytes via GitHub's authenticated SHA-256 asset digests before public visibility.
print("PASS: all 22 draft release asset SHA-256 digests and sizes match exact accepted packages",flush=True)
current=subprocess.check_output(["git","ls-remote","origin","refs/heads/main"]).decode().split()[0]
assert current==spec["base"]
subprocess.run(["gh","release","edit",tag,"--repo",repo,"--draft=false","--prerelease=false","--latest"],check=True)
verify(api("releases/tags/"+tag),False)
assert api("commits/"+tag)["sha"]==target
subprocess.run(["git","push","origin",target+":refs/heads/main"],check=True)
print("PASS: official v1.0.22 published; original v1.0.21 remains untouched")
