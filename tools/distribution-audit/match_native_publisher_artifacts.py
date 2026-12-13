#!/usr/bin/env python3
"""Compare native member bytes with fixed-repository publisher JAR candidates.

No downloaded executable is run or retained in review output.
"""
import collections,concurrent.futures,hashlib,io,json,pathlib,re,sys,urllib.request,zipfile

APP="6284639cf45395006c2b0250ce922aad8ceb95d3"
LIMIT=64*1024*1024
PART=re.compile(r"[A-Za-z0-9_][A-Za-z0-9_.+~-]{0,199}\Z")
NATIVE=re.compile(r"(?i)\.(dll|exe|dylib|jnilib|so(?:\.\d+)*)$")
NOTICE=re.compile(r"(?i)^(license|licence|notice|copying|copyright|third[-_ ]party)([._ -]|$)")
def sha(b):return hashlib.sha256(b).hexdigest()
def valid(c):return len(c)==3 and all(PART.fullmatch(x) and ".." not in x for x in c)
def load(z,n):return json.loads(z.read(n).decode("utf-8-sig"))
def inspect(raw,wanted):
    matches=[]
    notices=[]
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        if len(z.infolist())>100000:raise ValueError("entry limit")
        for i in z.infolist():
            if i.is_dir():continue
            if NATIVE.search(i.filename) and i.file_size<=LIMIT:
                with z.open(i) as f:digest=hashlib.file_digest(f,"sha256").hexdigest()
                if digest in wanted:
                    matches.append({"member":i.filename,"sha256":digest,"bytes":i.file_size})
        if matches:
            for i in z.infolist():
                if not i.is_dir() and NOTICE.match(pathlib.PurePosixPath(i.filename).name) and i.file_size<=2*1024*1024:
                    b=z.read(i)
                    notices.append((i.filename,sha(b),b))
    return matches,notices
def selftest():
    b=io.BytesIO()
    with zipfile.ZipFile(b,"w") as z:
        z.writestr("x/test.dll",b"fixture native")
        z.writestr("META-INF/LICENSE",b"fixture license")
    m,n=inspect(b.getvalue(),{sha(b"fixture native")})
    assert len(m)==len(n)==1 and not inspect(b.getvalue(),{"0"*64})[0]
    assert not valid(("test","../bad","1"))
    print("PASS: exact native hashes, notice association and coordinate validation")
def main(root,out):
    out.mkdir()
    (out/"publisher-notices").mkdir()
    with zipfile.ZipFile(root/"current.zip") as z:
        inv=load(z,"inventory.json")
        assert inv["applicationSource"]==APP
        deps=z.read("backend-runtime-dependencies.txt").decode("utf-8-sig",errors="replace")
        desktop=z.read("desktop-runtime-dependencies.txt").decode("utf-8-sig",errors="replace")
    with zipfile.ZipFile(root/"native.zip") as z:
        prior=load(z,"current-native-provenance.json")
        assert prior["application"]==APP
        wanted={r["sha256"] for rows in prior["remainingNativeGroups"].values() for r in rows}
        assert len(wanted)==73
    with zipfile.ZipFile(root/"maven.zip") as z:
        maven=load(z,"maven-parent-review.json")
        assert maven["application"]==APP
    # Only use literal coordinates from retained actual runtime dependency
    # reports or embedded POMs; no latest-version substitution.
    coords=set()
    for line in (deps+"\n"+desktop).splitlines():
        m=re.search(r"(?:\+---|\\---) ([\w.+~-]+):([\w.+~-]+):([\w.+~-]+)(?: -> ([\w.+~-]+))?",line)
        if m:
            c=(m[1],m[2],m[4] or m[3])
            if valid(c):coords.add(c)
    for r in maven["records"]:
        c=tuple(r.get("coordinates",[]))
        if valid(c):coords.add(c)
    # Prioritize likely native-bearing libraries; retain full candidate list.
    pattern=re.compile(r"(?i)(jna|skiko|netty|sqlite|cef|jffi|dorkbox|snappy|zstd|lz4|jna-platform|junixsocket|rocksdb|javacpp|opencv|native|jansi|jline|compose|graal|brotli|conscrypt)")
    ranked=sorted(coords,key=lambda c:(not bool(pattern.search(":".join(c))),c))
    chosen=ranked[:100]
    bases=("https://repo.maven.apache.org/maven2/","https://repo1.maven.org/maven2/",
           "https://packages.jetbrains.team/maven/p/ij/intellij-dependencies/")
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self,*args,**kwargs):return None
    def review(c):
        g,a,v=c
        rel=g.replace(".","/")+"/"+a+"/"+v+"/"+a+"-"+v+".jar"
        errors=[]
        for base in bases:
            url=base+rel
            try:
                req=urllib.request.Request(url,headers={"User-Agent":"Nooir-native-provenance/1"})
                with urllib.request.build_opener(NoRedirect()).open(req,timeout=12) as f:
                    length=f.headers.get("Content-Length")
                    if length and int(length)>LIMIT:raise ValueError("publisher archive limit")
                    raw=f.read(LIMIT+1)
                if len(raw)>LIMIT:raise ValueError("publisher archive limit")
                matches,notices=inspect(raw,wanted)
                for member,h,b in notices:
                    (out/"publisher-notices"/(h+".txt")).write_bytes(b)
                return {"coordinate":c,"url":url,"archiveSha256":sha(raw),"matches":matches,
                        "notices":[{"member":n,"sha256":h} for n,h,b in notices],"status":"INSPECTED"}
            except (OSError,ValueError,zipfile.BadZipFile,RuntimeError) as e:errors.append(str(e)[:180])
        return {"coordinate":c,"status":"UNAVAILABLE","errors":errors}
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
        records=list(pool.map(review,chosen))
    hits={}
    for r in records:
        for m in r.get("matches",[]):
            hits.setdefault(m["sha256"],[]).append({"coordinate":r["coordinate"],"url":r["url"],"archiveSha256":r["archiveSha256"],"member":m["member"],"notices":r["notices"]})
    remaining=[]
    for rows in prior["remainingNativeGroups"].values():
        for r in rows:
            if r["sha256"] not in hits:remaining.append(r)
    report={"status":"PROVENANCE_REVIEW_ONLY_NOT_CLEARED","application":APP,
            "candidateCoordinates":len(coords),"inspectedCandidates":sum(r["status"]=="INSPECTED" for r in records),
            "records":records,"matchedHashes":hits,"remaining":remaining,
            "unattemptedCoordinates":ranked[100:],
            "limitations":["Exact member hashes identify publisher candidates, not complete linked third-party obligations.",
             "Unresolved classifier/native variants, shaded artifacts and first-party launchers require further provenance.",
             "No downloaded JAR is executed or retained. No redistribution approval."]}
    (out/"publisher-native-review.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
    print("Publisher candidates inspected:",report["inspectedCandidates"],"of",len(chosen),"total discovered",len(coords))
    print("New exact native hash matches:",len(hits),"of",len(wanted))
    for h,rows in sorted(hits.items()):print("MATCH:",h,":".join(rows[0]["coordinate"]),rows[0]["member"])
    for r in remaining:print("REMAINING:",r.get("archive",""),r.get("member",r.get("path","")),r["sha256"])
    print("Not cleared; unresolved distinct hashes",len({r["sha256"] for r in remaining}))
if __name__=="__main__":
    if sys.argv[1:]==["--self-test"]:selftest()
    else:main(pathlib.Path(sys.argv[1]),pathlib.Path(sys.argv[2]))
