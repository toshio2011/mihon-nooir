package suwayomi.tachidesk.manga.impl.sync

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import suwayomi.tachidesk.manga.impl.backup.BackupFlags
import suwayomi.tachidesk.manga.impl.backup.proto.handlers.BackupMangaHandler
import suwayomi.tachidesk.manga.impl.backup.proto.models.BackupManga
import suwayomi.tachidesk.manga.impl.backup.proto.models.BackupChapter
import suwayomi.tachidesk.manga.model.table.ChapterTable
import suwayomi.tachidesk.manga.model.table.MangaTable
import suwayomi.tachidesk.test.ApplicationTest
import suwayomi.tachidesk.test.clearTables
import java.util.Date
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import suwayomi.tachidesk.graphql.types.KoreaderSyncConflictStrategy
import suwayomi.tachidesk.server.serverConfig

class NooirRemoteProgressTest : ApplicationTest() {
    @AfterEach fun tearDown() { clearTables(ChapterTable, MangaTable) }

    @Test fun remoteResponseCannotOverwriteChangedLocalProgress() {
        val errors = mutableListOf<Pair<Date, String>>()
        val flags = BackupFlags(includeManga = true, includeCategories = false, includeChapters = true,
            includeTracking = false, includeHistory = false, includeClientData = false, includeServerSettings = false)
        BackupMangaHandler.restore(BackupManga(source = 42, url = "/nooir-sync", title = "Sync fixture",
            chapters = listOf(BackupChapter(url = "/one", name = "One", bookmark = true, sourceOrder = 1))),
            emptyMap(), emptyMap(), errors, flags)
        assertTrue(errors.isEmpty(), errors.joinToString())
        val id = transaction {
            val id = ChapterTable.selectAll().single()[ChapterTable.id].value
            ChapterTable.update({ ChapterTable.id eq id }) {
                it[pageCount] = 8; it[lastPageRead] = 2; it[lastReadAt] = 10L
                it[isBookmarked] = true; it[isDownloaded] = true; it[isRead] = true
            }
            id
        }
        val before = requireNotNull(NooirRemoteProgress.snapshot(id))
        transaction { ChapterTable.update({ ChapterTable.id eq id }) { it[lastPageRead] = 5; it[lastReadAt] = 11L } }
        assertFalse(NooirRemoteProgress.apply(before, 3, 20L))
        val latest = requireNotNull(NooirRemoteProgress.snapshot(id))
        assertEquals(5, latest.page)
        assertFalse(NooirRemoteProgress.apply(latest, 8, 20L))
        assertFalse(NooirRemoteProgress.apply(latest, -1, 20L))
        assertFalse(NooirRemoteProgress.apply(latest, 3, -1L))
        // A user-configured KEEP_REMOTE policy can intentionally rewind, but
        // only against a matching local snapshot.
        assertTrue(NooirRemoteProgress.apply(latest, 3, 20L))
        assertFalse(NooirRemoteProgress.apply(latest, 4, 21L))
        val accepted = requireNotNull(NooirRemoteProgress.snapshot(id))
        assertEquals(3, accepted.page)
        assertEquals(20L, accepted.timestamp)
        transaction {
            val row = ChapterTable.selectAll().single()
            assertTrue(row[ChapterTable.isRead])
            assertTrue(row[ChapterTable.isBookmarked])
            assertTrue(row[ChapterTable.isDownloaded])
            ChapterTable.update({ ChapterTable.id eq id }) { it[isSyncing] = true }
        }
        assertFalse(NooirRemoteProgress.apply(accepted, 4, 21L))
    }

    @Test fun explicitSendOnlyPublishReportsActualHttpOutcome() = runBlocking {
        val errors = mutableListOf<Pair<Date, String>>()
        val flags = BackupFlags(includeManga = true, includeCategories = false, includeChapters = true,
            includeTracking = false, includeHistory = false, includeClientData = false, includeServerSettings = false)
        BackupMangaHandler.restore(BackupManga(source = 42, url = "/nooir-publish", title = "Publish fixture",
            chapters = listOf(BackupChapter(url = "/one", name = "One", sourceOrder = 1))),
            emptyMap(), emptyMap(), errors, flags)
        assertTrue(errors.isEmpty(), errors.joinToString())
        val id = transaction {
            val id = ChapterTable.selectAll().single()[ChapterTable.id].value
            ChapterTable.update({ ChapterTable.id eq id }) {
                it[pageCount] = 8; it[lastPageRead] = 3; it[lastReadAt] = 10L
                it[koreaderHash] = "0123456789abcdef0123456789abcdef"
            }
            id
        }
        val requests = AtomicInteger()
        val body = AtomicReference("")
        val status = AtomicInteger(200)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/users/auth") { ex ->
            ex.sendResponseHeaders(200, -1); ex.close()
        }
        server.createContext("/syncs/progress") { ex ->
            requests.incrementAndGet()
            body.set(ex.requestBody.readBytes().toString(Charsets.UTF_8))
            ex.sendResponseHeaders(status.get(), -1); ex.close()
        }
        val originalForward = serverConfig.koreaderSyncStrategyForward.value
        val originalBackward = serverConfig.koreaderSyncStrategyBackward.value
        server.start()
        try {
            val local = requireNotNull(NooirRemoteProgress.snapshot(id))
            serverConfig.koreaderSyncStrategyForward.value = KoreaderSyncConflictStrategy.PROMPT
            serverConfig.koreaderSyncStrategyBackward.value = KoreaderSyncConflictStrategy.PROMPT
            assertTrue(KoreaderSyncService.connect("http://127.0.0.1:${server.address.port}", "fixture", "synthetic").status.isLoggedIn)
            assertEquals("POLICY_BLOCKED", KoreaderSyncService.publishNooirProgress(local))
            assertEquals(0, requests.get())
            serverConfig.koreaderSyncStrategyForward.value = KoreaderSyncConflictStrategy.KEEP_LOCAL
            serverConfig.koreaderSyncStrategyBackward.value = KoreaderSyncConflictStrategy.KEEP_LOCAL
            assertEquals("LOCAL_CHANGED", KoreaderSyncService.publishNooirProgress(local.copy(page = 2)))
            assertEquals(0, requests.get())
            assertEquals("PUBLISHED", KoreaderSyncService.publishNooirProgress(local))
            assertEquals(1, requests.get())
            val payload = kotlinx.serialization.json.Json.parseToJsonElement(body.get()) as kotlinx.serialization.json.JsonObject
            assertEquals(kotlinx.serialization.json.JsonPrimitive("4"), payload["progress"])
            assertEquals(kotlinx.serialization.json.JsonPrimitive(0.5), payload["percentage"])
            status.set(503)
            assertEquals("UNCONFIRMED", KoreaderSyncService.publishNooirProgress(local))
            assertEquals(2, requests.get())
            assertEquals(local, NooirRemoteProgress.snapshot(id))
        } finally {
            KoreaderSyncService.logout()
            serverConfig.koreaderSyncStrategyForward.value = originalForward
            serverConfig.koreaderSyncStrategyBackward.value = originalBackward
            server.stop(0)
        }
    }
}
