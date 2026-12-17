package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import suwayomi.tachidesk.test.ApplicationTest

class NooirSourceHandoffTest : ApplicationTest() {
    private open class Fixture : HttpSource() {
        override val name = "Nooir handoff fixture"
        override val lang = "en"
        override val supportsLatest = false
        override val baseUrl = "https://handoff.example"
    }
    @Test fun sourceIdTicketsStayBoundToTheRegisteredSourceInstance() {
        val first = Fixture()
        val replacement = Fixture()
        val url = "https://handoff.example/reader/page"
        val row = """{"name":"sid","value":"browser-fixture","domain":"handoff.example","path":"/reader","secure":true,"httpOnly":true,"session":true,"expires":-1,"sourceScheme":"Secure"}"""
        val snapshot = """{"cookies":[$row]}"""
        val sourceId = 73001L
        try {
            assertNull(NooirSourceCookies.beginForSourceId(sourceId))
            NooirSourceCookies.registerSource(sourceId, first)
            val stale = requireNotNull(NooirSourceCookies.beginForSourceId(sourceId))
            NooirSourceCookies.registerSource(sourceId, replacement)
            assertFalse(NooirSourceCookies.commitBrowserSnapshot(stale, first, url, snapshot))
            assertTrue(first.client.cookieJar.loadForRequest(url.toHttpUrl()).isEmpty())

            val current = requireNotNull(NooirSourceCookies.beginForSourceId(sourceId))
            assertTrue(NooirSourceCookies.commitBrowserSnapshot(current, replacement, url, snapshot))
            assertEquals("browser-fixture", replacement.client.cookieJar.loadForRequest(url.toHttpUrl()).single().value)
            assertTrue(first.client.cookieJar.loadForRequest(url.toHttpUrl()).isEmpty())

            val removed = requireNotNull(NooirSourceCookies.beginForSourceId(sourceId))
            assertTrue(NooirSourceCookies.unregisterSource(sourceId, replacement))
            assertFalse(NooirSourceCookies.commitBrowserSnapshot(removed, replacement, url, snapshot))
            assertTrue(replacement.client.cookieJar.loadForRequest(url.toHttpUrl()).isEmpty())
            assertNull(NooirSourceCookies.beginForSourceId(sourceId))
        } finally {
            NooirSourceCookies.unregisterSource(sourceId, first)
            NooirSourceCookies.unregisterSource(sourceId, replacement)
            NooirSourceCookies.revoke(first)
            NooirSourceCookies.revoke(replacement)
        }
    }

    @Test fun browserSessionRotatesTicketsAndRejectsStaleOrClosedNavigation() {
        val source = Fixture()
        val replacement = Fixture()
        val sourceId = 73002L
        val page = "https://handoff.example/reader/page"
        val row = """{"name":"sid","value":"confirmed","domain":"handoff.example","path":"/reader","secure":true,"httpOnly":true,"session":true,"expires":-1,"sourceScheme":"Secure"}"""
        val snapshot = """{"cookies":[$row]}"""
        try {
            NooirSourceCookies.registerSource(sourceId, source)
            val session = requireNotNull(NooirSourceCookies.beginBrowserSession(sourceId))
            assertTrue(session.navigationStarted(1))
            assertFalse(session.confirm(0, page, snapshot))
            assertTrue(session.navigationStarted(2)) // invalidates navigation 1 ticket
            assertFalse(session.confirm(1, page, snapshot))
            assertTrue(session.confirm(2, page, snapshot))
            assertFalse(session.confirm(2, page, snapshot)) // one-use
            assertTrue(source.client.cookieJar.loadForRequest(page.toHttpUrl()).single().value == "confirmed")

            assertTrue(session.navigationStarted(3))
            assertTrue(session.cancelPending())
            assertFalse(session.confirm(3, page, snapshot))

            assertTrue(session.navigationStarted(4))
            NooirSourceCookies.registerSource(sourceId, replacement)
            assertFalse(session.navigationStarted(5)) // detached source owner
            assertFalse(session.confirm(4, page, snapshot))
            session.close()
            assertFalse(session.navigationStarted(6))
            assertTrue(source.client.cookieJar.loadForRequest(page.toHttpUrl()).isEmpty())
        } finally {
            NooirSourceCookies.unregisterSource(sourceId, source)
            NooirSourceCookies.unregisterSource(sourceId, replacement)
            NooirSourceCookies.revoke(source)
            NooirSourceCookies.revoke(replacement)
        }
    }

    @Test fun defaultSourceClientReceivesOnlyItsOwnHandedOffCookies() {
        val a = Fixture()
        val b = Fixture() // deliberately same source ID and origin; different instance
        val custom = object : Fixture() {
            override val client: OkHttpClient get() = super.client
        }
        val origin = "https://handoff.example/reader/page".toHttpUrl()
        val secure = Cookie.Builder().name("sid").value("synthetic").hostOnlyDomain("handoff.example")
            .path("/reader").secure().httpOnly().build()
        val otherDomain = Cookie.Builder().name("sid").value("wrong").domain("handoff.example")
            .path("/reader").secure().build()
        try {
            assertNull(NooirSourceCookies.begin(custom))
            val wrong = requireNotNull(NooirSourceCookies.begin(a))
            assertFalse(NooirSourceCookies.commit(wrong,b,listOf(secure)))
            assertFalse(NooirSourceCookies.commit(wrong,a,listOf(secure)))
            assertFalse(NooirSourceCookies.commit(requireNotNull(NooirSourceCookies.begin(a)),a,listOf(otherDomain)))
            val ticket = requireNotNull(NooirSourceCookies.begin(a))
            assertTrue(NooirSourceCookies.commit(ticket,a,listOf(secure)))
            assertFalse(NooirSourceCookies.commit(ticket,a,listOf(secure)))
            val oldClient = a.client
            assertEquals(listOf(secure), oldClient.cookieJar.loadForRequest(origin))
            assertNotSame(oldClient.cookieJar, b.client.cookieJar)
            assertTrue(b.client.cookieJar.loadForRequest(origin).none { it.value == "synthetic" })
            assertTrue(oldClient.cookieJar.loadForRequest("http://handoff.example/reader/page".toHttpUrl()).isEmpty())
            assertTrue(oldClient.cookieJar.loadForRequest("https://handoff.example:444/reader/page".toHttpUrl()).isEmpty())
            assertTrue(oldClient.cookieJar.loadForRequest("https://sub.handoff.example/reader/page".toHttpUrl()).isEmpty())
            assertTrue(oldClient.cookieJar.loadForRequest("https://handoff.example/readers".toHttpUrl()).isEmpty())
            oldClient.cookieJar.saveFromResponse(origin,listOf(otherDomain))
            assertEquals(listOf(secure),oldClient.cookieJar.loadForRequest(origin))
            NooirSourceCookies.revoke(a)
            assertTrue(oldClient.cookieJar.loadForRequest(origin).isEmpty())
            assertSame(b.client.cookieJar,a.client.cookieJar)
        } finally { NooirSourceCookies.revoke(a); NooirSourceCookies.revoke(b) }
    }
    @Test fun cancellationOnlyClosesTheCurrentTicketForTheOwningSource() {
        val a = Fixture()
        val sameId = Fixture()
        val url = "https://handoff.example/reader/page".toHttpUrl()
        val cookie = Cookie.Builder().name("sid").value("accepted")
            .hostOnlyDomain("handoff.example").path("/reader").secure().build()
        try {
            assertTrue(NooirSourceCookies.commit(requireNotNull(NooirSourceCookies.begin(a)), a, listOf(cookie)))
            val older = requireNotNull(NooirSourceCookies.begin(a))
            val current = requireNotNull(NooirSourceCookies.begin(a))
            assertFalse(NooirSourceCookies.cancel(older, a))
            assertFalse(NooirSourceCookies.cancel(current, sameId))
            assertTrue(NooirSourceCookies.cancel(current, a))
            assertFalse(NooirSourceCookies.cancel(current, a))
            assertFalse(NooirSourceCookies.commit(current, a, listOf(cookie)))
            assertEquals(listOf(cookie), a.client.cookieJar.loadForRequest(url))

            // In the opposite serialized order, a commit wins; late cancellation
            // must not revoke or falsely report that the new accepted cookies are absent.
            val committed = requireNotNull(NooirSourceCookies.begin(a))
            val newest = Cookie.Builder().name("sid").value("committed-first")
                .hostOnlyDomain("handoff.example").path("/reader").secure().build()
            assertTrue(NooirSourceCookies.commit(committed, a, listOf(newest)))
            assertFalse(NooirSourceCookies.cancel(committed, a))
            assertEquals(listOf(newest), a.client.cookieJar.loadForRequest(url))
        } finally { NooirSourceCookies.revoke(a); NooirSourceCookies.revoke(sameId) }
    }

    @Test fun browserSnapshotOnlyImportsExactHostSecureUnpartitionedCookiesAndConsumesTicket() {
        val a = Fixture()
        val b = Fixture()
        val url = "https://handoff.example/reader/page"
        val row = """{"name":"sid","value":"browser-fixture","domain":"handoff.example","path":"/reader","secure":true,"httpOnly":true,"session":true,"expires":-1,"sourceScheme":"Secure"}"""
        fun snapshot(cookie: String) = """{"cookies":[$cookie]}"""
        fun rejected(page: String, json: String) {
            val ticket = requireNotNull(NooirSourceCookies.begin(a))
            assertFalse(NooirSourceCookies.commitBrowserSnapshot(ticket,a,page,json))
            assertFalse(NooirSourceCookies.commitBrowserSnapshot(ticket,a,url,snapshot(row)))
        }
        try {
            rejected(url,"not-json")
            rejected(url,snapshot(row.replace("handoff.example",".handoff.example")))
            rejected(url,snapshot(row.replace("handoff.example","other.example")))
            rejected(url,snapshot(row.replace("\"secure\":true","\"secure\":false")))
            rejected(url,snapshot(row.replace("\"session\":true","\"session\":false")))
            rejected(url,snapshot(row.replace("\"path\":\"/reader\"","\"path\":\"/private\"")))
            rejected(url,snapshot(row.dropLast(1) + ""","partitionKey":{"topLevelSite":"https://handoff.example"}}"""))
            rejected(url,snapshot(row.dropLast(1) + ""","partitionKeyOpaque":true}"""))
            rejected(url,snapshot("$row,$row"))
            rejected("https://other.example/reader/page",snapshot(row))
            rejected("http://handoff.example/reader/page",snapshot(row))
            val ticket = requireNotNull(NooirSourceCookies.begin(a))
            assertTrue(NooirSourceCookies.commitBrowserSnapshot(ticket,a,url,snapshot(row)))
            val cookie = a.client.cookieJar.loadForRequest(url.toHttpUrl()).single()
            assertEquals("browser-fixture",cookie.value)
            assertTrue(cookie.hostOnly && cookie.secure && cookie.httpOnly && !cookie.persistent)
            assertTrue(b.client.cookieJar.loadForRequest(url.toHttpUrl()).none { it.value == "browser-fixture" })
            assertTrue(a.client.cookieJar.loadForRequest("https://handoff.example/other".toHttpUrl()).isEmpty())
            assertFalse(NooirSourceCookies.commitBrowserSnapshot(ticket,a,url,snapshot(row)))
        } finally { NooirSourceCookies.revoke(a); NooirSourceCookies.revoke(b) }
    }
}
