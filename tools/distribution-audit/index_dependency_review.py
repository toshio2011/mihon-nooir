#!/usr/bin/env python3
"""Index embedded Maven declarations; never treat metadata as clearance."""
import hashlib
import json
import pathlib
import sys
import xml.etree.ElementTree as ET

root = pathlib.Path(sys.argv[1])
inv = json.loads((root / "inventory.json").read_text(encoding="utf-8-sig"))
rows = []
def text(el, name):
    child = el.find("{*}" + name)
    return (child.text or "").strip() if child is not None else ""
for item in inv["selectedArchiveMembers"]:
    if item["kind"] != "maven-metadata" or not item["member"].endswith("/pom.xml"):
        continue
    digest = item["sha256"]
    data = (root / "notices" / (digest + ".txt")).read_bytes()
    assert hashlib.sha256(data).hexdigest() == digest
    row = {"archive": item["archive"], "member": item["member"], "sha256": digest}
    try:
        assert len(data) <= 2 * 1024 * 1024
        if b"<!DOCTYPE" in data.upper() or b"<!ENTITY" in data.upper():
            raise ValueError("External/expanded declarations are not parsed")
        pom = ET.fromstring(data)
        parent = pom.find("{*}parent")
        row["coordinates"] = {k: text(pom,k) for k in ("groupId","artifactId","version")}
        if parent is not None:
            row["parent"] = {k: text(parent,k) for k in ("groupId","artifactId","version")}
        row["declaredLicenses"] = [{k:text(license,k) for k in ("name","url","distribution")} for license in pom.findall("{*}licenses/{*}license")]
        row["status"] = "DIRECT_DECLARATION_UNREVIEWED" if row["declaredLicenses"] else "PARENT_OR_EXTERNAL_REVIEW_REQUIRED"
    except (ET.ParseError, ValueError, AssertionError):
        row["status"] = "UNPARSED_REVIEW_REQUIRED"
    rows.append(row)
report = {"status":"INVENTORIED_NOT_CLEARED","application":inv["applicationSource"],
          "pomOccurrences":len(rows),
          "directDeclarations":sum(r["status"]=="DIRECT_DECLARATION_UNREVIEWED" for r in rows),
          "unresolvedDeclarations":sum(r["status"]!="DIRECT_DECLARATION_UNREVIEWED" for r in rows),
          "nativeMembers":[r for r in inv["selectedArchiveMembers"] if r["kind"]=="native"],
          "nativeFiles":[r for r in inv["files"] if r["kind"]=="native"],
          "pomRecords":rows,
          "limitations":["Direct declaration is not a verified license or proof of compliance.",
                         "Parent licenses and shaded components must be resolved independently.",
                         "Native binaries and runtime downloads need separate provenance and notice review."]}
(root/"dependency-license-review-index.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
print("Review index:",report["pomOccurrences"],"POM occurrences;",report["unresolvedDeclarations"],"without direct resolved declaration. Not cleared.")
