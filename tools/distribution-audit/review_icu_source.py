#!/usr/bin/env python3
"""Match the seven missing ICU module declarations to pinned upstream source."""
import hashlib,json,pathlib,subprocess,sys,zipfile,xml.etree.ElementTree as ET
ev,icu,out=map(pathlib.Path,sys.argv[1:])
out.mkdir()
rev="21d1eb0f306e1141c10931e914dfc038c06121da"
assert subprocess.check_output(["git","-C",str(icu),"rev-parse","HEAD"],text=True).strip()==rev
def sha(b):return hashlib.sha256(b).hexdigest()
def blob(b):return hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
def read(path,expected):
    b=subprocess.check_output(["git","-C",str(icu),"show",rev+":"+path])
    assert blob(b)==expected,(path,blob(b))
    target=out/path
    target.parent.mkdir(parents=True,exist_ok=True)
    target.write_bytes(b)
    return b
license=read("LICENSE","5a2eda629500c36c75377c1d693d8b584fcf40e6")
parent=read("icu4j/pom.xml","791727aac2c97587bcecf21d9cd0460246b42500")
def val(el,k):
    e=el.find("{*}"+k)
    return (e.text or "").strip() if e is not None else ""
def coord(el):return [val(el,k) for k in ("groupId","artifactId","version")]
root=ET.fromstring(parent)
assert coord(root)==["com.ibm.icu","icu4j-root","78.3"]
assert [val(l,"name") for l in root.findall("{*}licenses/{*}license")]==["Unicode-3.0"]
pins={"collate":("icu4j/main/collate/pom.xml","5dd52c0d45ba900076318ecda44caac15cb3a405"),
"core":("icu4j/main/core/pom.xml","101413df7275390eb3ac676db4208e066b29a1a8"),
"currdata":("icu4j/main/currdata/pom.xml","d85788c197bea1465528f6c7ea27fa167b1a7d1c"),
"langdata":("icu4j/main/langdata/pom.xml","782536a15748039fa48c9f896acafe3eaf548e2a"),
"regiondata":("icu4j/main/regiondata/pom.xml","000b31546f31991a2a7b6555f189d69da09347bb"),
"tools_taglets":("icu4j/tools/taglets/pom.xml","3040c0f13f255cb12ff9f97d242ebbd334c19266"),
"translit":("icu4j/main/translit/pom.xml","96839ae9081be23913a91c14be35c93aae78cdf1")}
with zipfile.ZipFile(ev) as z:
    inv=json.loads(z.read("inventory.json"))
    assert inv["applicationSource"]=="6284639cf45395006c2b0250ce922aad8ceb95d3"
    rows=[]
    for r in inv["selectedArchiveMembers"]:
        if r["kind"]!="maven-metadata" or not r["member"].endswith("/pom.xml"):continue
        b=z.read("notices/"+r["sha256"]+".txt")
        assert sha(b)==r["sha256"]
        el=ET.fromstring(b)
        p=el.find("{*}parent")
        if p is None or coord(p)!=coord(root):continue
        name=val(el,"artifactId")
        assert name in pins
        path,h=pins[name]
        raw=read(path,h)
        child=ET.fromstring(raw)
        assert val(child,"artifactId")==name and coord(child.find("{*}parent"))==coord(root)
        rows.append({"member":r["member"],"archive":r["archive"],"embeddedSha256":sha(b),"upstreamSha256":sha(raw),"byteIdentical":b==raw,"module":name,"declaredLicense":"Unicode-3.0","status":"PINNED_UPSTREAM_DECLARATION_REVIEW_ONLY"})
    assert len(rows)==7 and {r["module"] for r in rows}==set(pins)
    embedded_license_matches=[r for r in inv["selectedArchiveMembers"] if r.get("sha256")==sha(license)]
report={"status":"SOURCE_DECLARATION_EVIDENCE_NOT_CLEARANCE","revision":rev,"parentSha256":sha(parent),"licenseSha256":sha(license),"embeddedLicenseMatches":embedded_license_matches,"modules":rows,"limitations":["Exact upstream parent declaration and license text retained. Byte difference in published POM does not establish binary source correspondence.","Review all Unicode and third-party terms in the complete ICU license; native ICU is separate."]}
(out/"icu-review.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
print("PASS: seven exact ICU4J 78.3 module parent identities; byte-identical POMs",sum(r["byteIdentical"] for r in rows),"of 7; embedded root-license matches",len(embedded_license_matches))
