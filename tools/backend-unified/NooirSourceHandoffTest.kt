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
}
