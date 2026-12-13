#!/usr/bin/env python3
"""Resolve exact Maven parent declarations for review, not redistribution clearance."""
import hashlib
import json
import pathlib
import re
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET

LIMIT = 2 * 1024 * 1024
PART = re.compile(r"[A-Za-z0-9_][A-Za-z0-9_.+~-]{0,199}\Z")

def sha(data):
    return hashlib.sha256(data).hexdigest()

def parse(data):
    if len(data) > LIMIT or any(x in data.upper() for x in (b"<!DOCTYPE", b"<!ENTITY")):
        raise ValueError("unsafe or oversized XML")
    return ET.fromstring(data)

def value(el, name):
    if el is None:
        return ""
    c = el.find("{*}" + name)
    return (c.text or "").strip() if c is not None else ""

def coord(el):
    return tuple(value(el, k) for k in ("groupId", "artifactId", "version"))

def valid(c):
    return len(c) == 3 and all(PART.fullmatch(x) and ".." not in x for x in c)

def licenses(el):
    return [{k: value(l, k) for k in ("name","url","distribution")}
            for l in el.findall("{*}licenses/{*}license")]

def actual_coord(el):
    c = coord(el)
    p = coord(el.find("{*}parent"))
    return (c[0] or p[0], c[1], c[2] or p[2])

def resolve(el, fetch):
    seen = set()
    chain = []
    for _ in range(12):
        direct = licenses(el)
        if direct:
            if not all(l["name"] and "${" not in l["name"]+l["url"] for l in direct):
                return "UNRESOLVED_LICENSE_PROPERTY", direct, chain
            return ("INHERITED_DECLARATION_UNREVIEWED" if chain else "DIRECT_DECLARATION_UNREVIEWED"),direct,chain
        p = coord(el.find("{*}parent"))
        if not valid(p):
            return "MISSING_OR_UNRESOLVED_PARENT", [], chain
        if p in seen:
            return "PARENT_CYCLE", [], chain
        seen.add(p)
        try:
            data, source = fetch(p)
            parent = parse(data)
            if actual_coord(parent) != p:
                raise ValueError("parent identity mismatch")
        except (OSError, ValueError, ET.ParseError) as e:
            chain.append({"coordinates":p, "error":str(e)[:250]})
            return "PARENT_FETCH_OR_IDENTITY_UNRESOLVED", [], chain
        chain.append({"coordinates":p, "sha256":sha(data), "source":source})
        el = parent
    return "PARENT_DEPTH_LIMIT", [], chain

def self_test():
    def pom(g,a,v,body=""):
        return parse(("<project xmlns='http://maven.apache.org/POM/4.0.0'><groupId>"+g+"</groupId><artifactId>"+a+"</artifactId><version>"+v+"</version>"+body+"</project>").encode())
    parent = "<parent><groupId>test</groupId><artifactId>parent</artifactId><version>1</version></parent>"
    license_xml = "<licenses><license><name>Apache-2.0</name></license></licenses>"
    root = pom("test","child","1",parent)
    parent_bytes=ET.tostring(pom("test","parent","1",license_xml))
    assert resolve(root,lambda c:(parent_bytes,"fixture"))[0]=="INHERITED_DECLARATION_UNREVIEWED"
    assert resolve(pom("test","child","1",license_xml),lambda c:None)[0]=="DIRECT_DECLARATION_UNREVIEWED"
    assert resolve(root,lambda c:(ET.tostring(pom("wrong","parent","1",license_xml)),"fixture"))[0]=="PARENT_FETCH_OR_IDENTITY_UNRESOLVED"
    assert resolve(root,lambda c:(ET.tostring(pom("test","parent","1",parent)),"fixture"))[0]=="PARENT_CYCLE"
    assert not valid(("test","../unsafe","1"))
    try:
        parse(b"<!DOCTYPE x [<!ENTITY e SYSTEM 'file:///etc/passwd'>]><x>&e;</x>")
    except ValueError:
        pass
    else:
        raise AssertionError("unsafe XML accepted")
    print("PASS: inherited license, direct declaration, identity mismatch, cycle and unsafe XML tests")

def main(root,out):
    inv=json.loads((root/"inventory.json").read_text(encoding="utf-8-sig"))
    assert inv["applicationSource"]=="6284639cf45395006c2b0250ce922aad8ceb95d3"
    out.mkdir()
    (out/"parent-poms").mkdir()
    embedded={}
    records=[]
    for row in inv["selectedArchiveMembers"]:
        if row["kind"]!="maven-metadata" or not row["member"].endswith("/pom.xml"):
            continue
        data=(root/"notices"/(row["sha256"]+".txt")).read_bytes()
        assert sha(data)==row["sha256"]
        records.append((row,data))
        try:
            key=actual_coord(parse(data))
            if valid(key):
                embedded.setdefault(key,{})[sha(data)]=data
        except (ValueError,ET.ParseError):
            pass
    cache={}
    requests=0
    # Fixed repository only. Do not follow POM-provided URLs, relative paths,
    # repository definitions, or executable Maven build instructions.
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self,*args,**kwargs):
            return None
    opener=urllib.request.build_opener(NoRedirect())
    def fetch(c):
        nonlocal requests
        if c in cache:
            result=cache[c]
            if isinstance(result,Exception):
                raise result
            return result
        candidates=embedded.get(c,{})
        if len(candidates)>1:
            raise ValueError("conflicting embedded parent occurrences")
        if candidates:
            data=next(iter(candidates.values()))
            source="embedded"
        else:
            if not valid(c) or requests>=180:
                raise ValueError("invalid coordinate or request budget exceeded")
            g,a,v=c
            url="https://repo.maven.apache.org/maven2/"+g.replace(".","/")+"/"+a+"/"+v+"/"+a+"-"+v+".pom"
            last=None
            for attempt in range(2):
                if requests>=180:
                    raise ValueError("request budget exceeded")
                requests+=1
                try:
                    req=urllib.request.Request(url,headers={"User-Agent":"Nooir-license-evidence/1"})
                    with opener.open(req,timeout=8) as resp:
                        data=resp.read(LIMIT+1)
                    parse(data)
                    last=None
                    break
                except (OSError,ValueError,ET.ParseError) as e:
                    last=e
                    if isinstance(e,urllib.error.HTTPError) and e.code not in (429,502,503,504):
                        break
                    time.sleep(1)
            if last is not None:
                cache[c]=last
                raise last
            source=url
        (out/"parent-poms"/(sha(data)+".xml")).write_bytes(data)
        cache[c]=(data,source)
        return data,source
    rows=[]
    for row,data in records:
        result={k:row[k] for k in ("archive","member","sha256")}
        try:
            el=parse(data)
            result["coordinates"]=actual_coord(el)
            status,decl,chain=resolve(el,fetch)
            result.update(status=status,declaredLicenses=decl,parentChain=chain)
        except (ValueError,ET.ParseError) as e:
            result.update(status="UNPARSED_REVIEW_REQUIRED",error=str(e)[:250])
        rows.append(result)
    counts={}
    for r in rows:
        counts[r["status"]]=counts.get(r["status"],0)+1
    report={"status":"INVENTORIED_NOT_CLEARED","application":inv["applicationSource"],
            "counts":counts,"pomOccurrences":len(rows),"networkRequests":requests,"records":rows,
            "limitations":["Maven declarations, including inherited declarations, are not a legal conclusion.",
            "Exact artifact license/notice terms, shaded and native dependencies, runtime downloads and source obligations still need independent review.",
            "Missing, conflicting, property-based and non-Central parents remain explicitly unresolved."]}
    (out/"maven-parent-review.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
    print("Maven review:",json.dumps(counts,sort_keys=True),"network requests",requests)

if __name__=="__main__":
    if sys.argv[1:]==["--self-test"]:
        self_test()
    else:
        main(pathlib.Path(sys.argv[1]),pathlib.Path(sys.argv[2]))
