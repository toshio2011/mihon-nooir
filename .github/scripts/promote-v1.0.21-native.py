"""Promote only exact native artifacts from the accepted v1.0.21 workflow."""
import hashlib,json,pathlib,re,subprocess,zipfile,os
ROOT=pathlib.Path("native-promotion")
ROOT.mkdir(exist_ok=False)
DIST=ROOT/"dist"
DIST.mkdir()
spec=json.loads(pathlib.Path(".github/scripts/v1.0.21-native-assets.json").read_text())
repo=os.environ["GH_REPO"]
rc="3954295f8db55e30434e2048f8dea4e180925333"
tag="v1.0.21"
run=46353133894
def gh(*args):
    return subprocess.check_output(["gh",*args])
def api(path):
    return json.loads(gh("api",f"repos/{repo}/"+path))
def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()
def release():
    d=api("releases/tags/"+tag)
    assert d["id"]==spec["releaseId"] and not d["draft"] and not d["prerelease"]
    return d
def check_original(d):
    for a in spec["original"]:
        found=[x for x in d["assets"] if x["name"]==a["name"]]
        assert len(found)==1 and all(found[0][k]==v for k,v in a.items()),a["name"]
d=release()
check_original(d)
w=api("actions/runs/"+str(run))
assert w["head_sha"]==rc and w["conclusion"]=="success"
for platform,aid,name,digest,packages in spec["artifacts"]:
    meta=api("actions/artifacts/"+str(aid))
    assert meta["name"]==name and not meta["expired"] and meta["digest"]=="sha256:"+digest
    assert meta["workflow_run"]["id"]==run and meta["workflow_run"]["head_sha"]==rc
    archive=ROOT/(platform+".zip")
    with archive.open("wb") as out:
        subprocess.run(["gh","api",f"repos/{repo}/actions/artifacts/{aid}/zip"],stdout=out,check=True)
    assert sha(archive)==digest,platform
    with zipfile.ZipFile(archive) as z:
        names=z.namelist()
        expected=set(packages)
        if platform=="windows-x64":
            expected|={"SHA256SUMS-windows.txt","MihonNooir-Windows-Preview.zip","MihonNooir-Windows-Preview.zip.sha256"}
        else:
            expected|={p+".sha256" for p in packages}
        assert len(names)==len(expected) and set(names)==expected,(platform,names)
        assert z.testzip() is None
        for p in packages:
            if platform=="windows-x64":
                lines=z.read("SHA256SUMS-windows.txt").decode("ascii").splitlines()
                matches=[re.fullmatch(r"([0-9a-f]{64})  "+re.escape(p),line) for line in lines]
                hashes=[m.group(1) for m in matches if m]
            else:
                line=z.read(p+".sha256").decode("ascii").strip()
                match=re.fullmatch(r"([0-9a-f]{64})  "+re.escape(p),line)
                hashes=[match.group(1)] if match else []
            assert len(hashes)==1,p
            with z.open(p) as src,(DIST/p).open("xb") as dst:
                import shutil
                shutil.copyfileobj(src,dst)
            assert sha(DIST/p)==hashes[0],p
    archive.unlink()
    print("PASS:",platform,packages,flush=True)
names=sorted(p.name for p in DIST.iterdir())
assert len(names)==13
(DIST/"SHA256SUMS-native-desktop.txt").write_text("".join(sha(DIST/n)+"  "+n+"\n" for n in names),encoding="ascii")
expected={p.name:{"size":p.stat().st_size,"digest":"sha256:"+sha(p)} for p in DIST.iterdir()}
original={a["name"] for a in spec["original"]}
d=release()
check_original(d)
for a in d["assets"]:
    if a["name"] not in original:
        assert a["name"] in expected and all(a[k]==v for k,v in expected[a["name"]].items()),a["name"]
for p in sorted(DIST.iterdir()):
    d=release()
    check_original(d)
    found=[x for x in d["assets"] if x["name"]==p.name]
    if found:
        assert len(found)==1 and all(found[0][k]==v for k,v in expected[p.name].items())
        continue
    subprocess.run(["gh","release","upload",tag,str(p),"--repo",repo],check=True)
    print("Uploaded",p.name,flush=True)
d=release()
check_original(d)
assert {a["name"] for a in d["assets"]}==original|set(expected)
for a in d["assets"]:
    if a["name"] in expected:
        assert all(a[k]==v for k,v in expected[a["name"]].items()),a["name"]
print("PASS: all 22 public asset identities, sizes and SHA-256 digests verified; originals untouched")
