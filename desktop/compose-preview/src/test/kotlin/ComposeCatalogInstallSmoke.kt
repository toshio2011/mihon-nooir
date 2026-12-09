package dev.nooir.desktop.compose

import com.sun.net.httpserver.HttpServer
import dev.nooir.desktop.suwayomi.DesktopBackupTransport
import dev.nooir.desktop.suwayomi.SuwayomiClient
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Test the real transport without downloading, executing or contacting any extension. */
fun main() {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val url = "https://example.org/synthetic/repo.json"
    val installed = AtomicBoolean(false)
    val calls = AtomicInteger(0)
    val rejectMutation = AtomicBoolean(false)
    val loseResponse = AtomicBoolean(false)
    val exactQueries = AtomicInteger(0)
    val fullQueries = AtomicInteger(0)
    val duplicateRows = AtomicBoolean(false)
    val membership = AtomicBoolean(false)
    val categoryIds = java.util.concurrent.atomic.AtomicReference(setOf(1))
    val sourceUrl = java.util.concurrent.atomic.AtomicReference("https://example.org/manga/1")
    val key = java.util.concurrent.atomic.AtomicReference("synthetic-key")
    val version = java.util.concurrent.atomic.AtomicReference("7")
    fun node(): String =
        """{"pkgName":"synthetic.catalog","name":"Synthetic catalog extension","storeIndexUrl":"$url","isInstalled":${installed.get()},"isObsolete":false,"versionCodeLong":"${version.get()}","versionName":"1.${version.get()}","source":{"nodes":[{"id":"42"}]}}"""
    server.createContext("/api/graphql") { exchange ->
        try {
            val q = exchange.requestBody.readNBytes(200001).toString(Charsets.UTF_8)
            val body = when {
                "NooirMangaMembership" in q -> """{"data":{"manga":{"id":1,"inLibrary":${membership.get()}}}}"""
                "NooirLibraryMembership" in q -> {
                    membership.set("inLibrary: true" in q)
                    """{"data":{"updateManga":{"manga":{"id":1,"inLibrary":${membership.get()}}}}}"""
                }
                "NooirCategories" in q -> """{"data":{"categories":{"totalCount":2,"nodes":[{"id":1,"name":"Reading","order":1},{"id":2,"name":"Finished","order":2}]}}}"""
                "NooirMangaCategoryIds" in q -> {
                    val ids = categoryIds.get()
                    val nodes = ids.joinToString(",") { """{"id":$it}""" }
                    """{"data":{"manga":{"id":1,"categories":{"totalCount":${ids.size},"nodes":[$nodes]}}}}"""
                }
                "NooirSetMangaCategories" in q -> {
                    check("addToCategories: [2]" in q && "removeFromCategories: [1]" in q)
                    categoryIds.set(setOf(2))
                    """{"data":{"updateMangaCategories":{"manga":{"id":1}}}}"""
                }
                "query NooirManga {" in q -> """{"data":{"manga":{"id":1,"title":"Synthetic manga","author":"QA","description":"Updated description","status":"ONGOING","genre":["Mystery"],"realUrl":"${sourceUrl.get()}","updateStrategy":"ALWAYS_UPDATE","chaptersAge":"86400","source":{"displayName":"Fixture"},"firstUnreadChapter":null,"chapters":{"nodes":[]}}}}"""
                "NooirBackupStores" in q ->
                    """{"data":{"extensionStores":{"totalCount":1,"nodes":[{"name":"Synthetic","badgeLabel":"QA","signingKey":"${key.get()}","contactWebsite":"https://example.org","contactDiscord":null,"indexUrl":"$url","isLegacy":true,"extensionListUrl":null}]}}}"""
                "NooirExactCatalog" in q -> {
                    exactQueries.incrementAndGet()
                    check("equalTo:" in q && "synthetic.catalog" in q)
                    if (duplicateRows.get()) """{"data":{"extensions":{"totalCount":2,"nodes":[${node()},${node()}]}}}"""
                    else """{"data":{"extensions":{"totalCount":1,"nodes":[${node()}]}}}"""
                }
                "NooirBackupCatalog" in q -> {
                    fullQueries.incrementAndGet()
                    """{"data":{"extensions":{"totalCount":1,"nodes":[${node()}]}}}"""
                }
                "NooirRecoverExtension" in q -> {
                    check("synthetic.catalog" in q && "install: true" in q)
                    calls.incrementAndGet()
                    if (rejectMutation.get()) """{"errors":[{"message":"synthetic private diagnostic"}]}"""
                    else {
                        check(installed.compareAndSet(false,true))
                        if (loseResponse.get()) """{"errors":[{"message":"synthetic uncertain response"}]}"""
                        else """{"data":{"updateExtension":{"extension":${node()}}}}"""
                    }
                }
                else -> error("Unexpected operation")
            }.toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        } finally { exchange.close() }
    }
    server.start()
    try {
        val api = DesktopBackupTransport("http://127.0.0.1:" + server.address.port)
        val store = api.extensionStores().single()
        val item = api.extensionCatalog().single()
        check(!item.installed && calls.get() == 0)
        check((runCatching { api.installCatalogExtension(item.copy(versionCode = null), store) }.exceptionOrNull() as? DesktopBackupTransport.CatalogInstallFailure)?.stage == DesktopBackupTransport.CatalogInstallStage.REVIEW)
        key.set("changed-key")
        check(runCatching { api.installCatalogExtension(item, store) }.isFailure)
        key.set("synthetic-key")
        version.set("8")
        check(runCatching { api.installCatalogExtension(item, store) }.isFailure)
        check(calls.get() == 0)
        version.set("7")
        duplicateRows.set(true)
        check(runCatching { api.installCatalogExtension(item, store) }.isFailure)
        check(calls.get() == 0)
        duplicateRows.set(false)
        rejectMutation.set(true)
        val rejected = runCatching { api.installCatalogExtension(item, store) }.exceptionOrNull() as? DesktopBackupTransport.CatalogInstallFailure
        check(rejected?.stage == DesktopBackupTransport.CatalogInstallStage.MUTATION)
        check(rejected?.message?.contains("synthetic private diagnostic") == false)
        check(!installed.get() && calls.get() == 1)
        check(rejected?.readback == DesktopBackupTransport.CatalogInstallReadback.NOT_INSTALLED)
        check(fullQueries.get() == 1)
        rejectMutation.set(false)
        check(api.installCatalogExtension(item, store) == setOf(42L))
        check(calls.get() == 2 && api.extensionCatalog().single().installed)
        check(runCatching { api.installCatalogExtension(item, store) }.isFailure)
        check(calls.get() == 2)
        check(fullQueries.get() == 2 && exactQueries.get() >= 4)
        installed.set(false)
        loseResponse.set(true)
        val uncertain = runCatching { api.installCatalogExtension(item, store) }.exceptionOrNull() as? DesktopBackupTransport.CatalogInstallFailure
        check(uncertain?.readback == DesktopBackupTransport.CatalogInstallReadback.INSTALLED)
        check(calls.get() == 3 && installed.get() && fullQueries.get() == 2)
        println("PASS: reviewed catalogue install and stale identity refusal")
        println("PASS: targeted lookup and uncertain mutation readback")
        val client = SuwayomiClient("http://127.0.0.1:" + server.address.port)
        check(!client.mangaInLibrary(1))
        check(client.setMangaInLibrary(1, true) && client.mangaInLibrary(1))
        check(client.mangaCategoryIds(1) == setOf(1))
        check(runCatching { client.setMangaCategories(1, emptySet(), setOf(2)) }.isFailure)
        client.setMangaCategories(1, setOf(1), setOf(2))
        check(client.mangaCategoryIds(1) == setOf(2))
        check(!client.setMangaInLibrary(1, false) && !client.mangaInLibrary(1))
        println("PASS: verified membership, category changes and stale review refusal")
        val detail = client.manga(1)
        check(detail.description == "Updated description" && detail.sourceName == "Fixture" && detail.genres == listOf("Mystery"))
        check(detail.status == "ONGOING" && detail.chaptersAgeSeconds == 86400L && detail.realUrl == sourceUrl.get())
        for (unsafe in listOf("file:///tmp/test", "javascript:alert(1)", "https://user:password@example.org/test", "relative/path")) {
            sourceUrl.set(unsafe)
            check(client.manga(1).realUrl == null)
        }
        println("PASS: fresh detail metadata and source URL validation")
    } finally { server.stop(0) }
}
