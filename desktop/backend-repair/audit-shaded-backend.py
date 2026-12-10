"""Read-only member identity review, not a license or redistribution verdict."""
import collections
import hashlib
import json
import pathlib
import sys
import zipfile

resolution, backend, output = map(pathlib.Path, sys.argv[1:4])
out = output
out.mkdir(parents=True, exist_ok=False)
def digest(p):
    with p.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()
def member_digest(z, entry):
    with z.open(entry) as f:
        return hashlib.file_digest(f, "sha256").hexdigest()
resolved = json.loads(resolution.read_text(encoding="utf-8"))
assert isinstance(resolved, list) and resolved
identities = collections.defaultdict(list)
components = []
for idx, item in enumerate(resolved):
    p = pathlib.Path(item["file"])
    assert p.is_file(), p.name
    record = dict(id=idx, component=item["component"], artifact=item["artifact"],
                  filename=p.name, sha256=digest(p), bytes=p.stat().st_size,
                  member_count=0, matched_members=0)
    components.append(record)
    if not zipfile.is_zipfile(p):
        record["kind"] = "non-archive"
        continue
    record["kind"] = "archive"
    with zipfile.ZipFile(p) as z:
        for entry in z.infolist():
            if entry.is_dir():
                continue
            sha = member_digest(z, entry)
            identities[(entry.filename, sha)].append(idx)
            record["member_count"] += 1
matches = []
unmatched = []
counts = collections.Counter()
nested = []
with zipfile.ZipFile(backend) as z:
    for entry in z.infolist():
        if entry.is_dir():
            continue
        sha = member_digest(z, entry)
        counts[entry.filename] += 1
        row = dict(name=entry.filename, occurrence=counts[entry.filename],
                   bytes=entry.file_size, sha256=sha)
        hits = sorted(set(identities.get((entry.filename, sha), [])))
        if hits:
            row["candidate_components"] = hits
            matches.append(row)
            for idx in hits:
                components[idx]["matched_members"] += 1
        else:
            unmatched.append(row)
        if entry.filename.lower().endswith((".jar", ".zip", ".so", ".dll", ".dylib", ".jnilib")):
            nested.append(row)
def write(name, obj):
    (out/name).write_text(json.dumps(obj, indent=2, ensure_ascii=False)+"\n", encoding="utf-8")
write("resolved-artifacts.json", components)
write("matched-members.json", matches)
write("unmatched-members.json", unmatched)
write("nested-and-native-members.json", nested)
special = [r for r in components if any(k in r["component"].lower() for k in ("jcef", "junrar", "axml"))]
summary = dict(backend_sha256=digest(backend), resolved_artifacts=len(components),
               total_members=len(matches)+len(unmatched), exact_member_matches=len(matches),
               unmatched_members=len(unmatched), nested_or_native_members=len(nested),
               focus_components=special,
               note="Exact path+SHA256 matches are candidate origins, not exclusive ownership. Unmatched members can include project output, generated classes, transformed services/resources, WebUI and other shaded content. All unresolved attribution, license, source and relinking obligations require review.")
write("summary.json", summary)
print("PASS: captured actual resolved artifact identities and exact backend member crosswalk", json.dumps({k:v for k,v in summary.items() if k not in ("focus_components","note")}))
