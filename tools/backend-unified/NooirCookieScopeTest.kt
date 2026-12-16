package eu.kanade.tachiyomi.network

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import suwayomi.tachidesk.test.ApplicationTest
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.net.URI

class NooirCookieScopeTest : ApplicationTest() {
    @Test fun actualCookieJarHonorsHostPathSecureExpiryAndPathIdentity() {
        val domain = "nooir-cookie-test.example"
        val origin = "https://$domain/reader/chapter".toHttpUrl()
        val store = Injekt.get<NetworkHelper>().cookieStore
        val jar = PersistentCookieJar(store)
        fun cookie(name: String, value: String, path: String, hostOnly: Boolean = true): Cookie {
            return Cookie.Builder().name(name).value(value).path(path).secure().httpOnly()
                .apply { if (hostOnly) hostOnlyDomain(domain) else domain(domain) }.build()
        }
        store.remove(URI("https://$domain"))
        try {
            jar.saveFromResponse(origin, listOf(
                cookie("sid", "root", "/"),
                cookie("sid", "reader", "/reader"),
                cookie("domainSession", "shared", "/", false),
                Cookie.Builder().name("expired").value("old").hostOnlyDomain(domain)
                    .path("/").secure().expiresAt(1L).build(),
            ))
            assertEquals(listOf("reader", "root"), jar.loadForRequest(origin)
                .filter { it.name == "sid" }.map { it.value })
            assertEquals(listOf("root"), jar.loadForRequest("https://$domain/readers".toHttpUrl())
                .filter { it.name == "sid" }.map { it.value })
            assertEquals(listOf("domainSession"), jar.loadForRequest("https://sub.$domain/".toHttpUrl())
                .map { it.name })
            assertTrue(jar.loadForRequest("https://evil-$domain/".toHttpUrl()).isEmpty())
            assertTrue(jar.loadForRequest("http://$domain/reader/chapter".toHttpUrl()).isEmpty())
            assertFalse(jar.loadForRequest(origin).any { it.name == "expired" })
            assertTrue(jar.loadForRequest(origin).all { it.httpOnly && it.secure })
        } finally {
            store.remove(URI("https://$domain"))
        }
    }
}
