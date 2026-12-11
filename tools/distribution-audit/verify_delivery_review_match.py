#!/usr/bin/env python3
"""Fail closed if a delivery rebuild differs from reviewed third-party inputs."""
import hashlib
import json
import pathlib
import re
import sys
import zipfile
from collections import Counter

materials, current = map(pathlib.Path, sys.argv[1:])
def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

expected = {
    "accepted-evidence.zip": "5c20920176757175c1f5d884051a535576145878848831191b24b5ac8b7b6b67",
    "windows-recipient-source.zip": "3852657b1310fdb11b703a72b3a3cfca6e4ee4185213082332f40ac45d6aa18e",
    "java-runtime-source.zip": "87092b72d7a2b4d3fce753c52e205d3f2af9f98f26b36e62ee01eab0d9a31bcd",
}
for name, sha in expected.items():
    assert digest(materials / name) == sha, name

with zipfile.ZipFile(materials / "accepted-evidence.zip") as baseline:
    old = json.loads(baseline.read("inventory.json"))
    new = json.loads((current / "inventory.json").read_text(encoding="utf-8-sig"))
    for key in ("applicationSource", "backendSource"):
        assert old[key] == new[key], key
    # Rebuilt application/backend archives differ in our own QA digest and
    # build timestamp. All other third-party files must match exactly.
    own_jar = re.compile(r"app/mihonnooir-compose-preview-[0-9a-f]+\.jar$")
    def normal(path):
        return "app/OWN-APPLICATION.jar" if own_jar.fullmatch(path) else path
    def immutable_files(inv):
        result = {}
        for f in inv["files"]:
            name = f["path"]
            if own_jar.fullmatch(name) or name in {
                "backend-repair/Suwayomi-Server-v2.4.2366.jar",
                "app/MihonNooir-Compose-Preview.cfg",
                "app/.jpackage.xml",
            }:
                continue
            # The actual native launcher and both entire Java images are
            # required to match; do not waive changes in these components.
            assert name not in result
            result[name] = (f["sha256"], f["kind"])
        return result
    assert immutable_files(old) == immutable_files(new), "Immutable packaged dependencies or native runtime changed"
    def selected(inv):
        return Counter((normal(x["archive"]),x["member"],x["kind"],x["sha256"]) for x in inv["selectedArchiveMembers"])
    assert selected(old) == selected(new), "Notice, metadata or native archive member changed"
    def review(inv):
        return Counter((normal(x["path"]),x.get("member"),x["reason"]) for x in inv["reviewItems"])
    assert review(old) == review(new), "Archive review shape changed"
    stable = [
        "backend-source.patch", "api.txt", "build.gradle", "settings.gradle",
        "android-stub-recipe.sh", "AOSP-frameworks-base-34a1b9c-NOTICE.txt",
        "UPSTREAM-MPL-2.0.txt", "NOOIR-LICENSE.txt", "nested-archive-review.json",
        "generation-evidence/normalized-java-input-manifest.json",
    ]
    for name in stable:
        assert baseline.read(name) == (current / name).read_bytes(), name
    # Generator output contains Gradle banners and elapsed times that vary.
    # Compare all actual generator dependency names and hashes instead.
    def generator_hashes(data):
        result = [line.strip() for line in data.decode("utf-8-sig").splitlines()
                  if re.fullmatch(r"[^\s]+\.(?:jar|pom|zip|aar) [0-9a-f]{64}",line.strip())]
        assert result, "Generator dependency digests missing"
        return Counter(result)
    gen = "generation-evidence/generator-dependencies.txt"
    assert generator_hashes(baseline.read(gen)) == generator_hashes((current/gen).read_bytes()), "Generator dependencies changed"
    for name in baseline.namelist():
        if name.startswith(("notices/", "new-backend-source/")) and not name.endswith("/"):
            assert baseline.read(name) == (current / name).read_bytes(), name
    # Gradle's wall-time banners vary. Compare every dependency-tree line,
    # preserving the exact dependency graph, order, version and resolution.
    def graph(data):
        return [line.strip() for line in data.decode("utf-8-sig").splitlines()
                if re.match(r"^[ |]*(?:\+---|\\---)",line)]
    for name in ("backend-runtime-dependencies.txt", "desktop-runtime-dependencies.txt"):
        a,b = graph(baseline.read(name)),graph((current/name).read_bytes())
        assert a and a==b, name
    def app_patch(data):
        s=data.decode("utf-8-sig")
        s=re.sub(r"(?m)^index [0-9a-f]+\.\.[0-9a-f]+ 100644$", "index <scratch>",s)
        return re.sub(r'(?m)^\+(\s*(?:private val qaDigest|val expected) = ")[0-9a-f]{64}"$',r'+\1<same-job digest>"',s)
    assert app_patch(baseline.read("application-qa.patch")) == app_patch((current/"application-qa.patch").read_bytes()), "Application source changed beyond same-job digest"
    proof=json.loads((current/"same-package-signed-acceptance.json").read_text(encoding="utf-8-sig"))
    sha=(current/"backend-sha256.txt").read_text().strip()
    assert proof["result"]=="PASSED_SAME_BACKEND_BYTES" and proof["sha256"]==sha
    assert sum(1 for f in new["files"] if own_jar.fullmatch(f["path"]))==1
    print("PASS: exact reviewed source inputs, notices, nested members, dependency graphs and immutable runtime files match; same-job runtime acceptance verified")
