#!/usr/bin/env python3
"""Reconstruct the two source modifications used in diagnostic CI 46591308195.

This is source provenance, not a production installer or a binary trust grant.
Run against a clean, disposable checkout of the exact upstream commit.
"""
import pathlib
import subprocess
import sys

UPSTREAM = "40bc5da57820324ed0ae724cbbc020cc4673b594"
MUTATION = "server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/BackupMutation.kt"
STUB_BUILD = "AndroidCompat/build.gradle.kts"
EXPECTED = {MUTATION: "19ba10ccaa5d821bbf9b7806dc3d5a45b29c2eb7",
            STUB_BUILD: "cdf20edc2d1521a7a44ced045717c8ef96352886"}

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Pass the path of a clean disposable Suwayomi checkout")
    root = pathlib.Path(sys.argv[1]).resolve(strict=True)
    def git(*args):
        return subprocess.check_output(["git", "-C", str(root), *args], text=True).strip()
    if git("rev-parse", "HEAD") != UPSTREAM or git("status", "--porcelain"):
        raise SystemExit("Refusing anything other than the clean pinned source checkout")
    for name, expected in EXPECTED.items():
        if git("hash-object", name) != expected:
            raise SystemExit("Unexpected source blob: " + name)
    def replace_once(s, old, new):
        if s.count(old) != 1:
            raise ValueError("Patch anchor mismatch: " + old)
        return s.replace(old, new)
    p = root / MUTATION
    s = p.read_text(encoding="utf-8")
    s = replace_once(s, "import kotlinx.coroutines.flow.first\n",
        "import kotlinx.coroutines.flow.first\nimport kotlinx.coroutines.flow.onSubscription\n")
    s = replace_once(s, "            val restoreId =\n                ProtoBackupImport.restore(\n                    backup.content(),",
        "            val maxUpload = 32 * 1024 * 1024\n"
        "            val owned = backup.content().use { it.readNBytes(maxUpload + 1) }\n"
        '            require(owned.size in 1..maxUpload) { "Backup exceeds diagnostic upload limit or is empty" }\n'
        "            val restoreId =\n                ProtoBackupImport.restore(\n                    owned.inputStream(),")
    s = replace_once(s, "                ProtoBackupImport.notifyFlow.first {\n                    ProtoBackupImport.getRestoreState(restoreId) != null\n                }",
        "                ProtoBackupImport.notifyFlow.onSubscription { emit(Unit) }.first {\n"
        "                    val state = ProtoBackupImport.getRestoreState(restoreId)\n"
        "                    state != null && state != ProtoBackupImport.BackupRestoreState.Idle\n"
        "                }")
    stub = root / STUB_BUILD
    t = replace_once(stub.read_text(encoding="utf-8"), "    implementation(libs.android.stubs)",
        '    implementation(files("lib/android.jar"))')
    p.write_text(s, encoding="utf-8", newline="\n")
    stub.write_text(t, encoding="utf-8", newline="\n")
    subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
    if set(git("diff", "--name-only").splitlines()) != set(EXPECTED):
        raise SystemExit("Unexpected modified paths")
    print("Pinned upstream source patch applied; no binary has been built or approved.")

if __name__ == "__main__":
    main()
