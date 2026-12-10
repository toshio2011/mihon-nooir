package suwayomi.tachidesk.manga.impl.backup.proto.handlers

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import suwayomi.tachidesk.manga.impl.Manga
import suwayomi.tachidesk.manga.impl.backup.BackupFlags
import suwayomi.tachidesk.manga.impl.backup.proto.models.BackupManga
import suwayomi.tachidesk.manga.model.table.MangaMetaTable
import suwayomi.tachidesk.manga.model.table.MangaTable
import suwayomi.tachidesk.test.ApplicationTest
import suwayomi.tachidesk.test.clearTables
import java.util.Date

@OptIn(ExperimentalSerializationApi::class)
class PortableNotesRoundTripTest : ApplicationTest() {
    private val flags = BackupFlags(
        includeManga = true,
        includeCategories = false,
        includeChapters = false,
        includeTracking = false,
        includeHistory = false,
        includeClientData = false,
        includeServerSettings = false,
    )

    // Field numbers and wire types from pinned Mihon feadad5e BackupManga.
    // This minimal peer is not the actual Android application restore path.
    @Serializable
    private data class MihonNoteWire(
        @ProtoNumber(1) val source: Long,
        @ProtoNumber(2) val url: String,
        @ProtoNumber(110) val notes: String = "",
    )

    @AfterEach
    fun tearDown() {
        clearTables(MangaMetaTable, MangaTable)
    }

    private fun restore(manga: BackupManga): List<Pair<Date, String>> {
        val errors = mutableListOf<Pair<Date, String>>()
        BackupMangaHandler.restore(manga, emptyMap(), emptyMap(), errors, flags)
        return errors
    }

    private fun id(url: String): Int = transaction {
        MangaTable.selectAll().where { MangaTable.url eq url }.single()[MangaTable.id].value
    }

    @Test
    fun plainNoteWireRoundTripAndConflictPreservation() {
        val note = "Reading notes: quoted \"text\"\nUnicode: 日本語"
        val incoming = ProtoBuf.encodeToByteArray(MihonNoteWire.serializer(), MihonNoteWire(-42, "/note", note))
        val decoded = ProtoBuf.decodeFromByteArray(BackupManga.serializer(), incoming)
        assertEquals(note, decoded.notes)
        assertTrue(restore(decoded).isEmpty())
        val originalId = id("/note")
        assertEquals(note, Manga.getMangaMetaMap(originalId)["webUI_notes"])
        Manga.modifyMangaMeta(originalId, "private_client_setting", "synthetic-should-not-export")
        val exported = BackupMangaHandler.backup(flags).single()
        assertEquals(note, exported.notes)
        assertTrue(exported.meta.isEmpty())
        val outgoing = ProtoBuf.encodeToByteArray(BackupManga.serializer(), exported)
        val peer = ProtoBuf.decodeFromByteArray(MihonNoteWire.serializer(), outgoing)
        assertEquals(note, peer.notes)
        assertEquals(-42L, peer.source)
        assertTrue(restore(decoded).isEmpty())
        assertTrue(restore(decoded.copy(notes = "")).isEmpty())
        assertEquals(note, Manga.getMangaMetaMap(originalId)["webUI_notes"])
        val conflicts = restore(decoded.copy(notes = "Different incoming note"))
        assertEquals(1, conflicts.size)
        assertTrue(conflicts.single().second.contains("existing or unsupported note retained"))
        assertEquals(note, Manga.getMangaMetaMap(originalId)["webUI_notes"])
    }

    @Test
    fun unsupportedAndOversizedNotesAreNeverOverwritten() {
        val manga = BackupManga(source = 43, url = "/chunked", title = "Fixture")
        assertTrue(restore(manga).isEmpty())
        val originalId = id("/chunked")
        Manga.modifyMangaMeta(originalId, "webUI_notes_0", "original chunk")
        assertEquals(1, restore(manga.copy(notes = "Incoming plain note")).size)
        assertEquals(mapOf("webUI_notes_0" to "original chunk"), Manga.getMangaMetaMap(originalId))
        assertEquals("", BackupMangaHandler.backup(flags).single().notes)
        val huge = BackupManga(source = 43, url = "/huge", title = "Fixture", notes = "x".repeat(4001))
        assertEquals(1, restore(huge).size)
        assertTrue(Manga.getMangaMetaMap(id("/huge")).isEmpty())
    }
}
