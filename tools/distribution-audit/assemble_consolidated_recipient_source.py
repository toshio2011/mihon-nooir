#!/usr/bin/env python3
"""Assemble source-only materials from the accepted generated Windows evidence.

Not release clearance. No executable or package is reconstructed or uploaded.
"""
import hashlib
import io
import json
import pathlib
import re
import shutil
import stat
import subprocess
import sys
import zipfile

evidence, upstream, app, out = map(pathlib.Path, sys.argv[1:5])
expected_evidence = sys.argv[5]
assert len(sys.argv) == 6 and re.fullmatch(r'[0-9a-f]{64}', expected_evidence)
APP = '6284639cf45395006c2b0250ce922aad8ceb95d3'
UPSTREAM = '40bc5da57820324ed0ae724cbbc020cc4673b594'
upstream, app, out = upstream.resolve(), app.resolve(), out.resolve()
assert not out.exists()
assert hashlib.sha256(evidence.read_bytes()).hexdigest() == expected_evidence

def git(root, *args):
    return subprocess.check_output(["git", "-C", str(root), *args])

def sha(data):
    return hashlib.sha256(data).hexdigest()

assert git(upstream, "rev-parse", "HEAD").decode().strip() == "40bc5da57820324ed0ae724cbbc020cc4673b594"
assert git(app, "rev-parse", "HEAD").decode().strip() == "6284639cf45395006c2b0250ce922aad8ceb95d3"
assert not git(upstream, "status", "--porcelain")
assert not git(app, "status", "--porcelain")
out.mkdir()
with zipfile.ZipFile(evidence) as z:
    assert z.testzip() is None
    assert len(set(z.namelist())) == len(z.namelist())
    inv = json.loads(z.read("inventory.json"))
    assert inv["applicationSource"] == "6284639cf45395006c2b0250ce922aad8ceb95d3"
    assert inv["backendSource"] == "40bc5da57820324ed0ae724cbbc020cc4673b594"
    backend_digest = z.read("backend-sha256.txt").decode().strip()
    assert re.fullmatch(r"[0-9a-f]{64}", backend_digest)
    assert z.read("application-commit.txt").decode().strip() == APP
    assert z.read("upstream-commit.txt").decode().strip() == UPSTREAM
    accepted = json.loads(z.read("same-package-signed-acceptance.json").decode("utf-8-sig"))
    assert accepted["result"] == "PASSED_SAME_BACKEND_BYTES"
    assert accepted["application"] == APP and accepted["sha256"] == backend_digest
    assert accepted["generator"] == z.read("generator-revision.txt").decode().strip()
    assert any("owned backend exited normally" in check for check in accepted["checks"])
    assert any("atomic chapter completion" in check for check in accepted["checks"])
    assert any("real active backend download overlaps" in check for check in accepted["checks"])
    assert re.fullmatch(r"[0-9a-f]{64}", z.read("staged-windows-zip-sha256.txt").decode().strip())
    bundled = [r for r in inv["files"] if r["path"].endswith("/Suwayomi-Server-v2.4.2366.jar")]
    assert len(bundled) == 1 and bundled[0]["sha256"] == backend_digest
    # Patches were captured from the accepted image. Apply only in disposable clones.
    for root, name in ((upstream, "backend-source.patch"), (app, "application-qa.patch")):
        patch = z.read(name)
        subprocess.run(["git", "-C", str(root), "apply", "--check", "-"], input=patch, check=True)
        subprocess.run(["git", "-C", str(root), "apply", "-"], input=patch, check=True)
        subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
        (out / name).write_bytes(patch)
    new_prefix = "new-backend-source/"
    new_paths = set()
    for name in z.namelist():
        if name.startswith(new_prefix) and not name.endswith("/"):
            rel = name.removeprefix(new_prefix)
            assert re.fullmatch(r"server/src/(main|test)/(java|kotlin)/[A-Za-z0-9_./-]+\.(java|kt)", rel)
            assert ".." not in pathlib.PurePosixPath(rel).parts
            p = upstream / rel
            assert not p.exists()
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_bytes(z.read(name))
            new_paths.add(rel)
    assert len(new_paths) == 5, sorted(new_paths)
    assert any(p.endswith("/NooirRemoteProgress.kt") for p in new_paths)
    assert any(p.endswith("/NooirRemoteProgressTest.kt") for p in new_paths)
    # Archive the full changed upstream source, preserving symlinks as tracked
    # git objects. No checkout build artifacts or .git directory are included.
    subprocess.run(["git", "-C", str(upstream), "add", "-A"], check=True)
    tree = git(upstream, "write-tree").decode().strip()
    archive = out / "Suwayomi-Server-Nooir-modified-source.tar.gz"
    with archive.open("wb") as stream:
        subprocess.run(["git", "-C", str(upstream), "archive", "--format=tar.gz", "--prefix=Suwayomi-Server-Nooir/", tree], stdout=stream, check=True)
    (out / "backend-source-tree.txt").write_text(tree + "\n")
    # Preserve actual changed source bytes and full generator input. The app's
    # unchanged source is pinned by public commit; its scratch patch is included.
    for name in ("generated-java-source.zip", "api.txt", "build.gradle", "settings.gradle",
                 "android-stub-recipe.sh", "android-stub-sha256.txt",
                 "AOSP-frameworks-base-34a1b9c-NOTICE.txt", "UPSTREAM-MPL-2.0.txt", "NOOIR-LICENSE.txt",
                 "inventory.json", "nested-archive-review.json", "backend-runtime-dependencies.txt",
                 "desktop-runtime-dependencies.txt", "application-commit.txt", "upstream-commit.txt",
                 "generator-revision.txt", "backend-sha256.txt", "persistence-seed-proof.txt",
                 "persistence-restart-proof.txt", "same-package-signed-acceptance.json", "staged-windows-zip-sha256.txt"):
        (out / name).write_bytes(z.read(name))
    manifest = json.loads(z.read("generation-evidence/normalized-java-input-manifest.json"))
    with zipfile.ZipFile(io.BytesIO(z.read("generated-java-source.zip"))) as generated:
        assert set(generated.namelist()) == set(manifest)
        assert all(name.endswith(".java") and sha(generated.read(name)) == digest for name,digest in manifest.items())
    for name in z.namelist():
        if re.fullmatch(r"generation-evidence/[A-Za-z0-9_.-]+\.(txt|json|log)", name):
            dest = out / name
            dest.parent.mkdir(exist_ok=True)
            dest.write_bytes(z.read(name))
    # Preserve each distinct original notice/metadata blob without collapsing
    # differently hashed duplicate archive names.
    notices = out / "notices"
    notices.mkdir()
    for name in z.namelist():
        if re.fullmatch(r"notices/[0-9a-f]{64}\.txt", name):
            data = z.read(name)
            assert sha(data) == pathlib.PurePosixPath(name).stem
            (out / name).write_bytes(data)
    rows = []
    for item in inv["files"]:
        if item["kind"] in ("notice","runtime-release"):
            rows.append((item["path"], "", item["kind"], item["sha256"]))
    for item in inv["selectedArchiveMembers"]:
        if item["kind"] in ("notice","maven-metadata") and "sha256" in item:
            rows.append((item["archive"], item["member"], item["kind"], item["sha256"]))
    assert all((notices / (row[3] + ".txt")).is_file() for row in rows)
    with (out / "notice-index.tsv").open("w", encoding="utf-8", newline="\n") as f:
        f.write("package_path\tarchive_member\tkind\tsha256\n")
        for row in rows:
            assert all("\t" not in x and "\n" not in x for x in row)
            f.write("\t".join(row) + "\n")
    (out / "evidence-archive-sha256.txt").write_text(expected_evidence + "\n", encoding="utf-8")
    (out / "README.txt").write_text(
        "SOURCE AND NOTICE REVIEW ONLY — not an installable package or redistribution approval.\n"
        "Application: https://github.com/toshio2011/mihon-nooir/tree/6284639cf45395006c2b0250ce922aad8ceb95d3 plus application-qa.patch.\n"
        "Modified Suwayomi source: full archive plus exact input patch and source tree ID. "
        "Generated compatibility source and generator materials included; no SDK prebuilt binary.\n"
        "Exact Java sources/build materials, nested and shaded dependency obligations, "
        "and final same-package acceptance still require review. Preserve all notices in a final release.\n",
        encoding="utf-8")
    entries = sorted(p for p in out.rglob("*") if p.is_file())
    (out / "SHA256SUMS.txt").write_text("".join(sha(p.read_bytes()) + "  " + p.relative_to(out).as_posix() + "\n" for p in entries), encoding="utf-8")
    print("PASS: source tree", tree, ";", len(manifest), "generated Java files;", len(list(notices.iterdir())), "distinct notice/metadata blobs;", len(rows), "indexed occurrences. Review only.")
