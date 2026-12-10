#!/usr/bin/env python3
"""Mihon field-110 note bridge, reconstructed on exact pinned backend source."""
import pathlib
import subprocess
import sys

UPSTREAM = "40bc5da57820324ed0ae724cbbc020cc4673b594"
BASE = "server/src/main/kotlin/suwayomi/tachidesk/manga/impl/backup/proto/"
MODEL = BASE + "models/BackupManga.kt"
HANDLER = BASE + "handlers/BackupMangaHandler.kt"
STUB = "AndroidCompat/build.gradle.kts"
EXPECTED = {
    MODEL: "4aee8dfdf7a945ceb3b712f75609920a64d77e06",
    HANDLER: "e3f0412838692647e8d218e511db23f57417a99f",
    STUB: "cdf20edc2d1521a7a44ced045717c8ef96352886",
}

def replace_once(s, old, new):
    if s.count(old) != 1:
        raise ValueError("Anchor mismatch: " + old)
    return s.replace(old, new)

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Pass a clean disposable pinned upstream checkout")
    root = pathlib.Path(sys.argv[1]).resolve(strict=True)
    here = pathlib.Path(__file__).resolve().parent
    def git(*args):
        return subprocess.check_output(["git", "-C", str(root), *args], text=True).strip()
    if git("rev-parse", "HEAD") != UPSTREAM or git("status", "--porcelain"):
        raise SystemExit("Unexpected source checkout")
    for path, blob in EXPECTED.items():
        if git("hash-object", path) != blob:
            raise SystemExit("Unexpected source blob " + path)
    p = root / MODEL
    s = replace_once(p.read_text(encoding="utf-8"),
        "    @ProtoNumber(111) var initialized: Boolean = false,",
        "    // Mihon v0.21.3 portable plain manga notes, not generic client metadata.\n"
        '    @ProtoNumber(110) var notes: String = "",\n'
        "    @ProtoNumber(111) var initialized: Boolean = false,")
    p.write_text(s, encoding="utf-8", newline="\n")
    p = root / HANDLER
    s = p.read_text(encoding="utf-8")
    s = replace_once(s, "object BackupMangaHandler {\n", """object BackupMangaHandler {
    private val noteLogger = io.github.oshai.kotlinlogging.KotlinLogging.logger {}
    private const val NOTE_KEY = "webUI_notes"
    private const val NOTE_LIMIT = 4000

    private fun isNoteKey(key: String): Boolean {
        val lower = key.lowercase()
        return lower == "notes" || lower.endsWith("_notes") ||
            lower.contains("_notes_") || lower.startsWith("notes_")
    }

    private fun validNote(value: String) = value.length <= NOTE_LIMIT && value.none { it == '\\u0000' }

""")
    s = replace_once(s, """                if (flags.includeClientData) {
                    backupManga.meta = Manga.getMangaMetaMap(mangaId)
                }
""", """                if (flags.includeClientData) {
                    backupManga.meta = Manga.getMangaMetaMap(mangaId)
                } else if (since == null) {
                    // Library-only portable backup: include only the explicitly
                    // supported plain note, not cookies, settings or other metadata.
                    val noteRows = Manga.getMangaMetaMap(mangaId).filterKeys(::isNoteKey)
                    val note = noteRows[NOTE_KEY]
                    if (noteRows.isNotEmpty()) {
                        if (noteRows.size == 1 && note != null && validNote(note)) {
                            backupManga.notes = note
                        } else {
                            noteLogger.warn { "Portable backup omitted an unsupported manga note format" }
                        }
                    }
                }
""")
    s = replace_once(s, """            restoreMangaData(backupManga, chapters, dbCategoryIds, history, tracking, flags, syncMode)
""", """            restoreMangaData(backupManga, chapters, dbCategoryIds, history, tracking, flags, syncMode) {
                errors.add(Date() to "Portable manga note not restored: existing or unsupported note retained")
            }
""")
    s = replace_once(s, """        tracks: List<BackupTracking>,
        flags: BackupFlags,
        syncMode: SyncRestoreMode,
    ) {
""", """        tracks: List<BackupTracking>,
        flags: BackupFlags,
        syncMode: SyncRestoreMode,
        onNoteConflict: () -> Unit,
    ) {
""")
    s = replace_once(s, """                if (flags.includeClientData && manga.meta.isNotEmpty()) {
                    modifyMangasMetas(mapOf(mangaId to manga.meta))
                }
""", """                if (flags.includeClientData && manga.meta.isNotEmpty()) {
                    modifyMangasMetas(mapOf(mangaId to manga.meta))
                }
                // Normal library-file merge only. No sync or full client-data
                // semantics changed. Missing/empty incoming notes never clear.
                if (!flags.includeClientData && !syncMode.isSync && manga.notes.isNotEmpty()) {
                    val localNotes = Manga.getMangaMetaMap(mangaId).filterKeys(::isNoteKey)
                    if (!validNote(manga.notes)) {
                        onNoteConflict()
                    } else if (localNotes.isEmpty()) {
                        Manga.modifyMangaMeta(mangaId, NOTE_KEY, manga.notes)
                    } else if (localNotes.size != 1 || localNotes[NOTE_KEY] != manga.notes) {
                        // Keep local note (including an explicitly empty value).
                        // Incoming text stays in the original backup for review.
                        onNoteConflict()
                    }
                }
""")
    p.write_text(s, encoding="utf-8", newline="\n")
    p = root / STUB
    s = replace_once(p.read_text(encoding="utf-8"), "    implementation(libs.android.stubs)",
        '    implementation(files("lib/android.jar"))')
    p.write_text(s, encoding="utf-8", newline="\n")
    p = root / "server/src/test/kotlin/suwayomi/tachidesk/manga/impl/backup/proto/handlers/PortableNotesRoundTripTest.kt"
    if p.exists():
        raise ValueError("Unexpected test collision")
    p.write_text((here / "PortableNotesRoundTripTest.kt").read_text(encoding="utf-8"), encoding="utf-8", newline="\n")
    subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
    print("PASS: exact source note bridge reconstructed")

if __name__ == "__main__":
    main()
