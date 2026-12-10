#!/usr/bin/env python3
"""Compose independently validated exact upstream source candidates."""
import pathlib
import shutil
import subprocess
import sys
import tempfile

PIN = "40bc5da57820324ed0ae724cbbc020cc4673b594"
ROOT = pathlib.Path(__file__).resolve().parents[2]
STUB = "AndroidCompat/build.gradle.kts"

def git(root,*args):
    return subprocess.check_output(["git","-C",str(root),*args])

def apply(script, root):
    subprocess.run([sys.executable,str(ROOT/script),str(root)],check=True)

def combine(root, script, allowed, new_files=()):
    with tempfile.TemporaryDirectory(prefix="nooir-pinned-worktree-") as tmp:
        work=pathlib.Path(tmp)/"upstream"
        git(root,"worktree","add","--detach",str(work),PIN)
        try:
            apply(script,work)
            changed=set(git(work,"diff","--name-only").decode().splitlines())
            assert changed==set(allowed)|{STUB}, changed
            assert (work/STUB).read_bytes()==(root/STUB).read_bytes()
            for name in allowed:
                assert git(root,"hash-object",name)==git(work,"rev-parse",PIN+":"+name)
            diff=git(work,"diff","--binary","--",*allowed)
            subprocess.run(["git","-C",str(root),"apply","--check"],input=diff,check=True)
            subprocess.run(["git","-C",str(root),"apply"],input=diff,check=True)
            untracked=set(git(work,"ls-files","--others","--exclude-standard").decode().splitlines())
            assert untracked==set(new_files), untracked
            for name in new_files:
                dst=root/name
                assert not dst.exists()
                dst.parent.mkdir(parents=True,exist_ok=True)
                shutil.copyfile(work/name,dst)
        finally:
            git(root,"worktree","remove","--force",str(work))

def main():
    if len(sys.argv)!=2:
        raise SystemExit("Pass a clean disposable pinned upstream checkout")
    root=pathlib.Path(sys.argv[1]).resolve(strict=True)
    assert git(root,"rev-parse","HEAD").decode().strip()==PIN
    assert not git(root,"status","--porcelain").strip()
    apply("tools/backend-reviewed-execution/apply_review_execution.py",root)
    combine(root,"desktop/backend-repair/apply_verified_patch.py",[
        "server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/BackupMutation.kt"])
    proto="server/src/main/kotlin/suwayomi/tachidesk/manga/impl/backup/proto/"
    combine(root,"tools/backend-portable-notes/apply_portable_notes.py",
        [proto+"models/BackupManga.kt",proto+"handlers/BackupMangaHandler.kt"],
        ["server/src/test/kotlin/suwayomi/tachidesk/manga/impl/backup/proto/handlers/PortableNotesRoundTripTest.kt"])
    git(root,"diff","--check")
    print("PASS: independently pinned extension security, restore repair and note bridge reconstructed together")
if __name__=="__main__":
    main()
