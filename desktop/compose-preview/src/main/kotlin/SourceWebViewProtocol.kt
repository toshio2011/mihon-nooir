package dev.nooir.desktop.compose

import org.json.JSONObject
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO

/** Pinned Suwayomi KCEF protocol. No independent Chromium or cookie export.
 * Do not activate against an unmanaged backend or until real browser QA passes.
 */
internal object SourceWebViewProtocol {
    const val WIDTH = 800
    const val HEIGHT = 600
    const val MAX_MESSAGE = 10_000_000
    private const val MAX_PNG = 2_500_000

    fun endpoint(base: String): URI {
        val uri = URI(base)
        require(uri.scheme == "http" && uri.host in setOf("127.0.0.1", "localhost", "[::1]", "::1") &&
            uri.port in 1..65535 && uri.rawUserInfo == null && uri.rawQuery == null &&
            uri.rawFragment == null && (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/"))
        return URI("ws", null, uri.host, uri.port, "/api/v1/webview", null, null)
    }

    // Initial navigation only. Remote redirects/resources need backend enforcement.
    fun sourceUrl(value: String): String {
        require(value.length in 9..2048 && value.none { it.isISOControl() || it.isWhitespace() })
        val uri = URI(value)
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
            (uri.port == -1 || uri.port == 443))
        val host = uri.host.lowercase()
        require(!host.contains(':') && host.contains('.') && host.substringAfterLast('.').any { it.isLetter() } &&
            !host.endsWith(".localhost") && !host.endsWith(".local") && !host.endsWith(".internal") &&
            !host.endsWith(".test") && !host.endsWith(".invalid") && !host.endsWith(".onion"))
        return uri.toASCIIString()
    }

    /** Explicit synthetic loopback fixture only; not production source authorization. */
    class GuardedFixture(private val token: String, origin: String) {
        private val uri = URI(origin)
        init {
            require(token.matches(Regex("[0-9a-f]{64}")))
            require(uri.scheme == "http" && uri.host == "127.0.0.1" && uri.port in 1024..65535 &&
                uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
                (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/"))
        }
        fun authenticate(builder: WebSocket.Builder): WebSocket.Builder =
            builder.header("X-Nooir-WebView-Token", token)
        fun endpoint(base: String): URI =
            SourceWebViewProtocol.endpoint(base).also { require(it.host == "127.0.0.1") }
        fun url(value: String): String {
            require(value.length in 1..2048 && value.none { it.isISOControl() || it.isWhitespace() })
            val target = URI(value)
            require(target.scheme == "http" && target.host == "127.0.0.1" &&
                target.port == uri.port && target.rawUserInfo == null)
            return target.toASCIIString()
        }
        fun load(value: String) = JSONObject().put("type", "loadUrl").put("url", url(value))
            .put("width", WIDTH).put("height", HEIGHT).toString()
    }

    fun ping() = JSONObject().put("type", "ping").toString()
    fun load(url: String) = JSONObject().put("type", "loadUrl").put("url", sourceUrl(url))
        .put("width", WIDTH).put("height", HEIGHT).toString()

    fun mouse(type: String, x: Int, y: Int, delta: Int = 0): String {
        require(type in setOf("mousedown", "mouseup", "mousemove", "wheel"))
        require(x in 0 until WIDTH && y in 0 until HEIGHT && delta in -1200..1200)
        return JSONObject().put("type", "event").put("eventType", type)
            .put("clickX", x).put("clickY", y).put("clientX", x).put("clientY", y)
            .put("button", 0).put("deltaY", delta).toString()
    }
    fun key(type: String, key: String, ctrl: Boolean = false, shift: Boolean = false): String {
        require(type in setOf("keydown", "keyup"))
        require((key.length == 1 && !key[0].isISOControl()) ||
            key in setOf("Enter", "Backspace", "Tab", "Escape", "Delete", "ArrowUp", "ArrowDown",
                "ArrowLeft", "ArrowRight", "Home", "End", "PageUp", "PageDown"))
        return JSONObject().put("type", "event").put("eventType", type).put("clickX", 0)
            .put("clickY", 0).put("key", key).put("ctrlKey", ctrl).put("shiftKey", shift).toString()
    }

    sealed interface Event {
        data object Pong : Event
        data class Address(val url: String) : Event
        data class Loaded(val status: Int, val failed: Boolean) : Event
        data class Frame(val image: BufferedImage) : Event
        data object Ignored : Event
    }

    fun decode(message: String, fixture: GuardedFixture? = null): Event {
        require(message.length <= MAX_MESSAGE)
        val obj = JSONObject(message)
        return when (obj.getString("type")) {
            "pong" -> Event.Pong
            "addressChange" -> {
                val address = obj.getString("url")
                if (fixture != null && address == "about:blank") Event.Ignored
                else Event.Address(fixture?.url(address) ?: sourceUrl(address))
            }
            "load" -> Event.Loaded(obj.optInt("status"), !obj.isNull("error"))
            "render" -> {
                val array = obj.getJSONArray("image")
                require(array.length() in 33..MAX_PNG)
                val bytes = ByteArray(array.length()) { index ->
                    val v = array.get(index)
                    require(v is Number && v.toDouble() == v.toInt().toDouble() && v.toInt() in -128..255)
                    v.toByte()
                }
                Event.Frame(decodePng(bytes))
            }
            // Never echo arbitrary page console, status, title or clipboard data.
            "consoleMessage", "statusChange", "copy" -> Event.Ignored
            else -> Event.Ignored
        }
    }

    private fun decodePng(bytes: ByteArray): BufferedImage {
        require(bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(-119,80,78,71,13,10,26,10)))
        fun intAt(offset: Int): Int = (0..3).fold(0) { a, i -> (a shl 8) or (bytes[offset+i].toInt() and 255) }
        require(intAt(8) == 13 && bytes.copyOfRange(12,16).contentEquals("IHDR".toByteArray(Charsets.US_ASCII)))
        require(intAt(16) in 1..WIDTH && intAt(20) in 1..HEIGHT)
        return requireNotNull(ImageIO.read(ByteArrayInputStream(bytes))).also {
            require(it.width in 1..WIDTH && it.height in 1..HEIGHT)
        }
    }
}

/** One session, no reconnect or clipboard sharing. Callbacks must be nonblocking;
 * UI owner must marshal updates to the UI thread and coalesce frame events.
 */
internal class SourceWebViewSession(
    base: String,
    private val receive: (SourceWebViewProtocol.Event) -> Unit,
    private val stopped: () -> Unit,
    private val fixture: SourceWebViewProtocol.GuardedFixture? = null,
) : AutoCloseable {
    private val endpoint = fixture?.endpoint(base) ?: SourceWebViewProtocol.endpoint(base)
    private val authenticated = CompletableFuture<WebSocket>()
    private val closed = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var ready = false
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NEVER).build()

    fun connect(): CompletableFuture<WebSocket> {
        check(started.compareAndSet(false,true) && !closed.get())
        val builder = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(if (fixture == null) 10 else 30))
        fixture?.authenticate(builder)
        authenticated.orTimeout(60, TimeUnit.SECONDS).whenComplete { _, error ->
            if (error != null) close()
        }
        builder.buildAsync(endpoint,
            object : WebSocket.Listener {
                private val message = StringBuilder()
                override fun onOpen(ws: WebSocket) {
                    socket = ws
                    if (closed.get()) { ws.abort(); return }
                    ws.sendText(SourceWebViewProtocol.ping(), true).whenComplete { _, e -> if(e != null) close() }
                    ws.request(1)
                }
                override fun onText(ws: WebSocket, text: CharSequence, last: Boolean): CompletionStage<*>? {
                    try {
                        require(!closed.get() && text.length <= SourceWebViewProtocol.MAX_MESSAGE - message.length)
                        message.append(text)
                        if(last) {
                            val event = SourceWebViewProtocol.decode(message.toString(), fixture)
                            message.setLength(0)
                            if (event == SourceWebViewProtocol.Event.Pong && !closed.get()) {
                                ready = true
                                authenticated.complete(ws)
                            }
                            if (ready && !closed.get()) receive(event)
                        }
                        if(!closed.get()) ws.request(1)
                    } catch(e: Exception) { close() }
                    return null
                }
                override fun onBinary(ws: WebSocket, data: java.nio.ByteBuffer, last: Boolean): CompletionStage<*>? {
                    close()
                    return null
                }
                override fun onClose(ws: WebSocket, code: Int, reason: String): CompletionStage<*>? {
                    close()
                    return null
                }
                override fun onError(ws: WebSocket, error: Throwable) { close() }
            }).whenComplete { ws, error ->
                if(error != null) close()
                else if(closed.get()) ws.abort()
            }
        return authenticated
    }

    // Serialized sends only; the UI must not queue unbounded input events.
    fun send(message: String): CompletableFuture<WebSocket> {
        check(fixture == null) { "Raw sends forbidden in guarded fixture mode" }
        return sendInternal(message)
    }
    fun navigate(url: String) = sendInternal(fixture?.load(url) ?: SourceWebViewProtocol.load(url))
    fun sendMouse(type: String, x: Int, y: Int, delta: Int = 0) =
        sendInternal(SourceWebViewProtocol.mouse(type, x, y, delta))
    fun sendKey(type: String, key: String, ctrl: Boolean = false, shift: Boolean = false) =
        sendInternal(SourceWebViewProtocol.key(type, key, ctrl, shift))
    @Synchronized
    private fun sendInternal(message: String): CompletableFuture<WebSocket> {
        check(ready && !closed.get())
        require(message.length <= 8192)
        return requireNotNull(socket).sendText(message,true).whenComplete { _, e -> if(e != null) close() }
    }
    override fun close() {
        if(closed.compareAndSet(false,true)) {
            ready = false
            socket?.abort()
            authenticated.completeExceptionally(IllegalStateException("Browser session closed"))
            stopped()
        }
    }
}
