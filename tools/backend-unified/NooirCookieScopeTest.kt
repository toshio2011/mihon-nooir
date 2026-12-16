package eu.kanade.tachiyomi.network

import android.content.SharedPreferences
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import suwayomi.tachidesk.test.ApplicationTest
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.net.URI
import xyz.nulldev.androidcompat.io.sharedprefs.JavaSharedPreferences
import java.util.UUID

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
    @Test fun persistedLegacyPreferenceLayoutPreservesPathIdentityAndScopeOnReload() {
        // Use the actual AndroidCompat preference serialization, isolated
        // from the app's normal cookie store. Old files use domain.0/domain.size.
        val key = "nooir-cookie-migration-${UUID.randomUUID()}"
        val original = JavaSharedPreferences(key)
        val domain = "nooir-cookie-migration.example"
        val origin = "https://$domain/reader/chapter".toHttpUrl()
        fun persistent(value: String, path: String) = Cookie.Builder()
            .name("sid").value(value).hostOnlyDomain(domain).path(path)
            .secure().httpOnly().expiresAt(System.currentTimeMillis() + 86_400_000L).build()
        try {
            assertTrue(original.edit().putStringSet(domain, setOf(
                persistent("root", "/").toString(),
                persistent("reader", "/reader").toString(),
                Cookie.Builder().name("expired").value("old").hostOnlyDomain(domain)
                    .path("/").secure().expiresAt(1L).build().toString(),
            )).commit())
            assertTrue(original.all.keys.any { it.startsWith("$domain.") })
            // Load a separate preference instance from disk, not the original map.
            val disk = JavaSharedPreferences(key)
            // Force the test-only cleanup/writeback to finish before deleting
            // the isolated fixture; production retains its normal async writes.
            val synchronous = object : SharedPreferences by disk {
                override fun edit(): SharedPreferences.Editor {
                    val editor = disk.edit()
                    return object : SharedPreferences.Editor by editor {
                        override fun apply() { check(editor.commit()) }
                    }
                }
            }
            val reloaded = PersistentCookieStore(synchronous)
            val jar = PersistentCookieJar(reloaded)
            assertEquals(listOf("reader", "root"), jar.loadForRequest(origin).map { it.value })
            assertTrue(jar.loadForRequest(origin).all { it.hostOnly && it.secure && it.httpOnly && it.persistent })
            assertTrue(jar.loadForRequest("https://sub.$domain/reader".toHttpUrl()).isEmpty())
            assertTrue(jar.loadForRequest("http://$domain/reader".toHttpUrl()).isEmpty())
            assertEquals(listOf("root"), jar.loadForRequest("https://$domain/elsewhere".toHttpUrl()).map { it.value })
        } finally {
            // Disposable QA root only; never clear the global cookie store.
            JavaSharedPreferences(key).edit().clear().commit()
        }
    }
}
