package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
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
    private data class Pending(val source: HttpSource, val sourceId: Long?, val host: String, val deadline: Long)
    private data class Entry(val host: String, val jar: ScopedJar, var client: OkHttpClient? = null)
    private val pending = IdentityHashMap<Ticket, Pending>()
    private val active = IdentityHashMap<HttpSource, Entry>()
    // Source IDs are resolved only by GetSource's owned registry. Keep the
    // object identity too, so replacement under the same ID invalidates tickets.
    private val sources = HashMap<Long, HttpSource>()
    private const val LIMIT = 32
    private const val COOKIE_LIMIT = 64
    private val ticketNanos = TimeUnit.MINUTES.toNanos(10)
    private val cookieNanos = TimeUnit.MINUTES.toNanos(30)

    private fun origin(source: HttpSource): String? {
        val url = source.baseUrl.toHttpUrlOrNull() ?: return null
        return url.host.takeIf { url.isHttps && url.port == 443 &&
            url.username.isEmpty() && url.password.isEmpty() }
    }

    @Synchronized fun registerSource(sourceId: Long, source: HttpSource) {
        val previous = sources[sourceId]
        if (previous === source) return
        if (previous != null) revoke(previous)
        sources[sourceId] = source
    }

    @Synchronized fun unregisterSource(sourceId: Long, source: HttpSource): Boolean {
        if (sources[sourceId] !== source) return false
        sources.remove(sourceId)
        revoke(source)
        return true
    }

    @Synchronized fun beginForSourceId(sourceId: Long): Ticket? {
        val source = sources[sourceId] ?: return null
        return begin(source, sourceId)
    }

    @Synchronized fun beginBrowserSession(sourceId: Long): BrowserSession? {
        val source = sources[sourceId] ?: return null
        if (source.javaClass.getMethod("getClient").declaringClass != HttpSource::class.java || origin(source) == null) return null
        return BrowserSession(sourceId, source)
    }

    @Synchronized private fun isCurrent(sourceId: Long, source: HttpSource) = sources[sourceId] === source

    /** Owner-side binding for one authenticated browser connection. Navigation
     * IDs are minted by the backend and tickets rotate on each top-level load. */
    internal class BrowserSession internal constructor(
        private val sourceId: Long,
        private val source: HttpSource,
    ) : AutoCloseable {
        private var latestNavigation = 0L
        private var ticket: Ticket? = null
        private var closed = false

        @Synchronized fun navigationStarted(navigationId: Long): Boolean {
            if (closed || navigationId <= latestNavigation || !NooirSourceCookies.isCurrent(sourceId, source)) return false
            ticket?.let { NooirSourceCookies.cancel(it, source) }
            ticket = NooirSourceCookies.beginForSourceId(sourceId) ?: return false
            latestNavigation = navigationId
            return true
        }

        @Synchronized fun confirm(navigationId: Long, actualPageUrl: String, browserSnapshot: String): Boolean {
            if (closed || navigationId != latestNavigation) return false
            val current = ticket ?: return false
            ticket = null
            return NooirSourceCookies.commitBrowserSnapshot(current, source, actualPageUrl, browserSnapshot)
        }

        @Synchronized fun cancelPending(): Boolean {
            val current = ticket ?: return false
            ticket = null
            return NooirSourceCookies.cancel(current, source)
        }

        @Synchronized override fun close() {
            if (closed) return
            closed = true
            ticket?.let { NooirSourceCookies.cancel(it, source) }
            ticket = null
        }
    }

    @Synchronized fun begin(source: HttpSource): Ticket? = begin(source, null)

    private fun begin(source: HttpSource, sourceId: Long?): Ticket? {
        if (source.javaClass.getMethod("getClient").declaringClass != HttpSource::class.java) return null
        val host = origin(source) ?: return null
        val now = System.nanoTime()
        pending.entries.removeIf { now - it.value.deadline >= 0 }
        // Only the newest ticket for a particular source instance is valid.
        pending.entries.removeIf { it.value.source === source }
        if (pending.size >= LIMIT || (active.size >= LIMIT && !active.containsKey(source))) return null
        return Ticket().also { pending[it] = Pending(source, sourceId, host, now + ticketNanos) }
    }

    // A browser cancel closes only its pending ticket, not a previously accepted session.
    @Synchronized fun cancel(ticket: Ticket, source: HttpSource): Boolean {
        if (pending[ticket]?.source !== source) return false
        pending.remove(ticket)
        return true
    }

    private fun claim(ticket: Ticket, source: HttpSource, now: Long): Pending? {
        val request = pending.remove(ticket) ?: return null
        return request.takeIf {
            it.source === source && it.host == origin(source) && now - it.deadline < 0 &&
                (it.sourceId == null || sources[it.sourceId] === source) &&
                (active.size < LIMIT || active.containsKey(source))
        }
    }

    @Synchronized fun commit(ticket: Ticket, source: HttpSource, cookies: List<Cookie>): Boolean {
        val now = System.nanoTime()
        val request = claim(ticket, source, now) ?: return false
        return install(request, cookies, now)
    }

    private fun install(request: Pending, cookies: List<Cookie>, now: Long): Boolean {
        if (cookies.isEmpty() || cookies.size > COOKIE_LIMIT) return false
        val source = request.source
        val jar = ScopedJar(request.host, now + cookieNanos)
        if (!jar.importCookies(cookies)) return false
        active.remove(source)?.jar?.revoke()
        active[source] = Entry(request.host, jar)
        return true
    }

    /**
     * Only the authenticated browser owner may call this with a result from
     * Network.getCookies on its private browser context. Never accept page JS,
     * HTTP request bodies, or a global Chromium cookie-manager export here.
     * The one-use ticket is consumed even on malformed or out-of-scope input.
     */
    @Synchronized fun commitBrowserSnapshot(ticket: Ticket, source: HttpSource, pageUrl: String, json: String): Boolean {
        val now = System.nanoTime()
        val request = claim(ticket, source, now) ?: return false
        val cookies = try {
            parseBrowserSnapshot(request.host, pageUrl, json)
        } catch (_: IllegalArgumentException) {
            return false
        } catch (_: IllegalStateException) {
            return false
        }
        return install(request, cookies, now)
    }

    private fun parseBrowserSnapshot(host: String, pageUrl: String, json: String): List<Cookie> {
        require(pageUrl.length <= 2048 && json.length in 1..450_000)
        val page = requireNotNull(pageUrl.toHttpUrlOrNull())
        require(page.isHttps && page.port == 443 && page.host == host &&
            page.username.isEmpty() && page.password.isEmpty())
        val result = Json.parseToJsonElement(json) as? JsonObject ?: error("Invalid snapshot")
        val values = result["cookies"] as? JsonArray ?: error("Invalid snapshot")
        require(values.size in 1..COOKIE_LIMIT)
        return values.map { element ->
            val row = element as? JsonObject ?: error("Invalid cookie")
            fun string(key: String): String {
                val value = row[key] as? JsonPrimitive ?: error("Invalid cookie field")
                require(value.isString)
                return value.content
            }
            fun flag(key: String): Boolean {
                val value = row[key] as? JsonPrimitive ?: error("Invalid cookie field")
                require(!value.isString)
                return value.boolean
            }
            // CDP denotes domain cookies with a leading dot. Refuse domain,
            // partitioned, opaque-partition, insecure and cross-host cookies;
            // OkHttp cannot represent a Chromium partition key safely.
            require(string("domain") == host && flag("secure") &&
                "partitionKey" !in row && "partitionKeyOpaque" !in row &&
                string("sourceScheme") == "Secure")
            val expires = row["expires"] as? JsonPrimitive ?: error("Invalid expiry")
            require(!expires.isString)
            val seconds = expires.double
            val session = flag("session")
            require(seconds.isFinite() && (if (session) seconds == -1.0 else seconds > 0.0 &&
                seconds <= 253402300799.0))
            val builder = Cookie.Builder().name(string("name")).value(string("value"))
                .hostOnlyDomain(host).path(string("path")).secure()
            if (flag("httpOnly")) builder.httpOnly()
            if (!session) builder.expiresAt((seconds * 1000).toLong())
            builder.build().also { require(it.matches(page)) }
        }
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
        sources.entries.removeIf { it.value === source }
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
