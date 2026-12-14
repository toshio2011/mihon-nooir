#!/usr/bin/env python3
"""Verify remaining WebP native members using the exact backend dependency."""
import hashlib,io,json,pathlib,re,sys,urllib.request,zipfile

APP="6284639cf45395006c2b0250ce922aad8ceb95d3"
COORD="com.github.usefulness:webp-imageio:0.11.0"
REL="com/github/usefulness/webp-imageio/0.11.0/webp-imageio-0.11.0"
LIMIT=64*1024*1024
root,out=map(pathlib.Path,sys.argv[1:])
out.mkdir()
def sha(b):return hashlib.sha256(b).hexdigest()
def get(z,n):return z.read(n)
def load(z,n):return json.loads(get(z,n).decode("utf-8-sig"))
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):return None
def fetch(suffix):
    errors=[]
    for base in ("https://repo.maven.apache.org/maven2/","https://repo1.maven.org/maven2/"):
        url=base+REL+suffix
        try:
            req=urllib.request.Request(url,headers={"User-Agent":"Nooir-WebP-source-review/1"})
            with urllib.request.build_opener(NoRedirect()).open(req,timeout=20) as f:
                raw=f.read(LIMIT+1)
            if len(raw)>LIMIT:raise ValueError("download limit")
            return raw,url
        except (OSError,ValueError) as e:errors.append(str(e))
    raise RuntimeError("Exact publisher artifact unavailable: "+repr(errors))
with zipfile.ZipFile(root/"current.zip") as z:
    inv=load(z,"inventory.json")
    assert inv["applicationSource"]==APP
    deps=get(z,"backend-runtime-dependencies.txt").decode("utf-8-sig",errors="replace")
    assert any(COORD in line and not re.search(r"0\.11\.0\s*->\s*[^\s]+",line) for line in deps.splitlines()),"Exact resolved WebP dependency not found"
with zipfile.ZipFile(root/"previous.zip") as z:
    prior=load(z,"publisher-native-review.json")
    assert prior["application"]==APP
    remaining=prior["remaining"]
    assert len({r["sha256"] for r in remaining})==12
wanted=[r for r in remaining if "webp-imageio" in r.get("member","")]
assert len(wanted)==11
launcher=[r for r in remaining if not r.get("archive")]
assert len(launcher)==1
raw,url=fetch(".jar")
notice=[]
matches=[]
with zipfile.ZipFile(io.BytesIO(raw)) as z:
    assert len(z.infolist())<10000
    assert len(z.namelist())==len(set(z.namelist()))
    for r in wanted:
        i=z.getinfo(r["member"])
        assert i.file_size==r["bytes"] and i.file_size<=LIMIT
        with z.open(i) as stream:h=hashlib.file_digest(stream,"sha256").hexdigest()
        matches.append({"member":r["member"],"packageSha256":r["sha256"],"publisherSha256":h,"exact":h==r["sha256"]})
    for i in z.infolist():
        name=pathlib.PurePosixPath(i.filename).name
        if not i.is_dir() and re.match(r"(?i)^(license|licence|notice|copying|copyright|third[-_ ]party)([._ -]|$)",name) and i.file_size<=2*1024*1024:
            b=z.read(i);h=sha(b)
            (out/(h+".txt")).write_bytes(b)
            notice.append({"member":i.filename,"sha256":h})
# Preserve the POM and source-only publisher archive where available.
pom,pom_url=fetch(".pom")
(out/"webp-imageio-0.11.0.pom").write_bytes(pom)
source_record=None
try:
    sources,source_url=fetch("-sources.jar")
    with zipfile.ZipFile(io.BytesIO(sources)) as z:
        assert len(z.infolist())<100000 and sum(i.file_size for i in z.infolist())<=128*1024*1024
        assert any(n.endswith((".java",".c",".cpp",".h")) for n in z.namelist())
        assert not any(pathlib.PurePosixPath(n).is_absolute() or ".." in pathlib.PurePosixPath(n).parts or re.search(r"(?i)\.(class|exe|dll|jar|so|dylib|lib)$",n) for n in z.namelist())
        assert z.testzip() is None
    (out/"webp-imageio-0.11.0-sources.zip").write_bytes(sources)
    source_record={"url":source_url,"sha256":sha(sources),"status":"SOURCE_CANDIDATE_NOT_COMPLETE_NATIVE_SOURCE"}
except (OSError,RuntimeError,ValueError,AssertionError,zipfile.BadZipFile) as e:
    source_record={"status":"UNRESOLVED","error":str(e)[:300]}
report={"status":"REVIEW_ONLY_NOT_CLEARED","application":APP,"coordinate":COORD,"publisherJar":{"url":url,"sha256":sha(raw)},"pom":{"url":pom_url,"sha256":sha(pom)},"sourceCandidate":source_record,"matches":matches,"notices":notice,"launcher":launcher,
"limitations":["Matching native bytes proves artifact identity, not complete native source or third-party notice obligations.","Java publisher sources may not include the exact libwebp native source/build inputs.","The application launcher requires separate generation provenance; no executable retained."]}
(out/"webp-native-review.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
print("Exact WebP native matches:",sum(r["exact"] for r in matches),"of 11")
print("Publisher notice occurrences:",len(notice),"source archive:",source_record["status"])
for r in matches:
    if not r["exact"]:print("UNMATCHED:",r["member"])
print("Remaining launcher:",launcher[0]["path"],launcher[0]["sha256"])
