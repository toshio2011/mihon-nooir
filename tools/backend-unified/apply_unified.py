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
    # New Nooir-only CAS mutation, preserving upstream updateChapter semantics.
    chapter="server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/ChapterMutation.kt"
    assert git(root,"hash-object",chapter)==git(root,"rev-parse",PIN+":"+chapter)
    path=root/chapter
    content=path.read_text(encoding="utf-8")
    anchor="    data class UpdateChapterPatch("
    assert content.count(anchor)==1
    addition="""    data class FinishNooirChapterInput(
        val chapterId: Int,
        val mangaId: Int,
        val sourceOrder: Int,
        val pageCount: Int,
        val expectedPage: Int,
    )

    // Explicit forward transition beyond the final decoded page. A concurrent
    // progress change refuses the entire write, including the read flag.
    @RequireAuth
    fun finishNooirChapter(input: FinishNooirChapterInput): AdvanceNooirPositionPayload {
        require(input.chapterId > 0 && input.mangaId > 0 && input.sourceOrder >= 0)
        require(input.pageCount in 1..5000 && input.expectedPage in 0 until input.pageCount)
        return transaction {
            val updated = ChapterTable.update({
                (ChapterTable.id eq input.chapterId) and
                    (ChapterTable.manga eq input.mangaId) and
                    (ChapterTable.sourceOrder eq input.sourceOrder) and
                    (ChapterTable.pageCount eq input.pageCount) and
                    (ChapterTable.lastPageRead eq input.expectedPage) and
                    (ChapterTable.isRead eq false) and
                    (ChapterTable.isSyncing eq false)
            }) {
                it[ChapterTable.lastPageRead] = input.pageCount - 1
                it[ChapterTable.isRead] = true
                it[ChapterTable.lastReadAt] = Instant.now().epochSecond
            }
            val current = ChapterTable.selectAll().where {
                (ChapterTable.id eq input.chapterId) and
                    (ChapterTable.manga eq input.mangaId) and
                    (ChapterTable.sourceOrder eq input.sourceOrder) and
                    (ChapterTable.pageCount eq input.pageCount)
            }.single()
            AdvanceNooirPositionPayload(updated == 1, ChapterType(current))
        }
    }

    data class AdvanceNooirPositionInput(
        val chapterId: Int,
        val mangaId: Int,
        val sourceOrder: Int,
        val pageCount: Int,
        val expectedPage: Int,
        val page: Int,
    )

    data class AdvanceNooirPositionPayload(
        val applied: Boolean,
        val chapter: ChapterType,
    )

    // Conditional database write; never replace newer progress or alter flags.
    // This is local server progress, not a remote Koreader sync operation.
    @RequireAuth
    fun advanceNooirPosition(input: AdvanceNooirPositionInput): AdvanceNooirPositionPayload {
        require(input.chapterId > 0 && input.mangaId > 0 && input.sourceOrder >= 0)
        require(input.pageCount in 1..5000 && input.expectedPage in 0 until input.page &&
            input.page in 0 until input.pageCount)
        return transaction {
            val updated = ChapterTable.update({
                (ChapterTable.id eq input.chapterId) and
                    (ChapterTable.manga eq input.mangaId) and
                    (ChapterTable.sourceOrder eq input.sourceOrder) and
                    (ChapterTable.pageCount eq input.pageCount) and
                    (ChapterTable.lastPageRead eq input.expectedPage) and
                    (ChapterTable.isSyncing eq false)
            }) {
                it[ChapterTable.lastPageRead] = input.page
                it[ChapterTable.lastReadAt] = Instant.now().epochSecond
            }
            val current = ChapterTable.selectAll().where {
                (ChapterTable.id eq input.chapterId) and
                    (ChapterTable.manga eq input.mangaId) and
                    (ChapterTable.sourceOrder eq input.sourceOrder) and
                    (ChapterTable.pageCount eq input.pageCount)
            }.single()
            AdvanceNooirPositionPayload(updated == 1, ChapterType(current))
        }
    }

"""
    path.write_text(content.replace(anchor,addition+anchor),encoding="utf-8",newline="\n")
    git(root,"diff","--check")
    print("PASS: independently pinned extension security, restore repair, note bridge and conditional progress reconstructed together")
if __name__=="__main__":
    main()
