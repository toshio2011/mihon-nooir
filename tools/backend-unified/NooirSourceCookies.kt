package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.IdentityHashMap
import java.util.concurrent.TimeUnit

/**
 * Backend-only handoff contract, not a public endpoint. The future authenticated
 * browser owner must bind a ticket to its isolated source session and consume
 * it only after a user-confirmed handoff. Never use global cookieStore.
 * Default HttpSource clients only; overridden clients are refused rather than
 * pretending a handoff reached them. No disk persistence in this candidate.
 */
internal object NooirSourceCookies {
    internal class Ticket
    private data class Pending(val source: HttpSource, val host: String, val deadline: Long)
    private data class Entry(val host: String, val jar: ScopedJar, var client: OkHttpClient? = null)
    private val pending = IdentityHashMap<Ticket, Pending>()
    private val active = IdentityHashMap<HttpSource, Entry>()
    private const val LIMIT = 32
    private const val COOKIE_LIMIT = 64
    private val ticketNanos = TimeUnit.MINUTES.toNanos(10)
    private val cookieNanos = TimeUnit.MINUTES.toNanos(30)

    private fun origin(source: HttpSource): String? {
        val url = source.baseUrl.toHttpUrlOrNull() ?: return null
        return url.host.takeIf { url.isHttps && url.port == 443 &&
            url.username.isEmpty() && url.password.isEmpty() }
    }

    @Synchronized fun begin(source: HttpSource): Ticket? {
        if (source.javaClass.getMethod("getClient").declaringClass != HttpSource::class.java) return null
        val host = origin(source) ?: return null
        val now = System.nanoTime()
        pending.entries.removeIf { now - it.value.deadline >= 0 }
        // Only the newest ticket for a particular source instance is valid.
        pending.entries.removeIf { it.value.source === source }
        if (pending.size >= LIMIT || (active.size >= LIMIT && !active.containsKey(source))) return null
        return Ticket().also { pending[it] = Pending(source, host, now + ticketNanos) }
    }

    @Synchronized fun commit(ticket: Ticket, source: HttpSource, cookies: List<Cookie>): Boolean {
        val request = pending.remove(ticket) ?: return false
        val now = System.nanoTime()
        if (request.source !== source || request.host != origin(source) || now - request.deadline >= 0 ||
            cookies.isEmpty() || cookies.size > COOKIE_LIMIT ||
            (active.size >= LIMIT && !active.containsKey(source))) return false
        val jar = ScopedJar(request.host, now + cookieNanos)
        if (!jar.importCookies(cookies)) return false
        active.remove(source)?.jar?.revoke()
        active[source] = Entry(request.host, jar)
        return true
    }

    @Synchronized fun clientFor(source: HttpSource, base: OkHttpClient): OkHttpClient {
        val entry = active[source] ?: return base
        if (origin(source) != entry.host) entry.jar.revoke()
        // A scoped client never falls back to the global CookieJar,
        // including after expiry. No shared HTTP cache or global CF cookie writer.
        return entry.client ?: base.newBuilder().cookieJar(entry.jar).cache(null).apply {
            interceptors().removeAll { it is CloudflareInterceptor }
        }.build().also { entry.client = it }
    }

    @Synchronized fun revoke(source: HttpSource) {
        pending.entries.removeIf { it.value.source === source }
        active.remove(source)?.jar?.revoke()
    }

    private class ScopedJar(private val host: String, private val deadline: Long) : CookieJar {
        private val cookies = LinkedHashMap<Pair<String, String>, Cookie>()
        private var closed = false
        private fun allowed(url: HttpUrl) = url.isHttps && url.port == 443 && url.host == host
        private fun valid(cookie: Cookie) = cookie.hostOnly && cookie.secure && cookie.domain == host &&
            cookie.name.length in 1..256 && cookie.value.length <= 4096 && cookie.path.length in 1..2048 &&
            cookie.path.startsWith("/")
        private fun alive() = !closed && System.nanoTime() - deadline < 0

        @Synchronized fun importCookies(values: List<Cookie>): Boolean {
            if (!alive() || values.any { !valid(it) || it.expiresAt <= System.currentTimeMillis() }) return false
            val keys = values.map { it.name to it.path }
            if (keys.toSet().size != keys.size) return false
            values.forEach { cookies[it.name to it.path] = it }
            return true
        }

        @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> {
            if (!alive()) { revoke(); return emptyList() }
            if (!allowed(url)) return emptyList()
            val now = System.currentTimeMillis()
            cookies.entries.removeIf { it.value.expiresAt <= now }
            return cookies.values.filter { it.matches(url) }.sortedByDescending { it.path.length }
        }

        @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (!alive()) { revoke(); return }
            if (!allowed(url)) return
            val now = System.currentTimeMillis()
            this.cookies.entries.removeIf { it.value.expiresAt <= now }
            for (cookie in cookies) {
                if (!valid(cookie)) continue
                val key = cookie.name to cookie.path
                if (cookie.expiresAt <= now) this.cookies.remove(key)
                else if (this.cookies.size < COOKIE_LIMIT || this.cookies.containsKey(key)) this.cookies[key] = cookie
            }
        }

        @Synchronized fun revoke() { closed = true; cookies.clear() }
    }
}
