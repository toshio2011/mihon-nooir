package dev.nooir.desktop.compose

import org.json.JSONObject
import org.json.JSONArray
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import javax.imageio.ImageIO

fun main() {
    val p = SourceWebViewProtocol
    check(p.endpoint("http://127.0.0.1:4567").toString()=="ws://127.0.0.1:4567/api/v1/webview")
    for (base in listOf("https://localhost:4567","http://example.org:4567","http://127.0.0.1:4567/other","http://user@localhost:4567"))
        check(runCatching{p.endpoint(base)}.isFailure)
    for (url in listOf("file:///etc/passwd","javascript:alert(1)","http://example.org","https://localhost",
        "https://127.0.0.1","https://192.168.1.1","https://host.local","https://user@example.org","https://example.org:8443"))
        check(runCatching{p.load(url)}.isFailure)
    val fixture=SourceWebViewProtocol.GuardedFixture("a".repeat(64),"http://127.0.0.1:18080")
    check(fixture.endpoint("http://127.0.0.1:4567").host=="127.0.0.1")
    check(runCatching{fixture.endpoint("http://localhost:4567")}.isFailure)
    check(runCatching{SourceWebViewProtocol.GuardedFixture("bad","http://127.0.0.1:18080")}.isFailure)
    check(JSONObject(fixture.load("http://127.0.0.1:18080/fixture")).getInt("width")==800)
    for(url in listOf("http://127.0.0.1:18081/","http://localhost:18080/","http://user@127.0.0.1:18080/","https://example.org/","file:///secret"))
        check(runCatching{fixture.load(url)}.isFailure)
    check(p.decode("""{"type":"addressChange","url":"http://127.0.0.1:18080/"}""",fixture)==SourceWebViewProtocol.Event.Address("http://127.0.0.1:18080/"))
    check(p.decode("""{"type":"addressChange","url":"about:blank"}""",fixture)==SourceWebViewProtocol.Event.Ignored)
    check(runCatching{p.decode("""{"type":"addressChange","url":"http://127.0.0.1:18081/"}""",fixture)}.isFailure)
    val load=JSONObject(p.load("https://example.org/manga/42"))
    check(load.getString("type")=="loadUrl" && load.getInt("width")==800 && load.getInt("height")==600)
    check(JSONObject(p.mouse("wheel",12,13,-120)).getInt("deltaY")==-120)
    check(runCatching{p.mouse("mousedown",800,0)}.isFailure)
    check(JSONObject(p.key("keydown","Enter")).getString("key")=="Enter")
    check(runCatching{p.key("keydown","unsupported")}.isFailure)
    check(p.decode("""{"type":"pong"}""")==SourceWebViewProtocol.Event.Pong)
    check(p.decode("""{"type":"consoleMessage","message":"private text"}""")==SourceWebViewProtocol.Event.Ignored)
    check(p.decode("""{"type":"addressChange","url":"https://example.org/login"}""")==SourceWebViewProtocol.Event.Address("https://example.org/login"))
    check(runCatching{p.decode("""{"type":"addressChange","url":"file:///secret"}""")}.isFailure)
    val img=BufferedImage(8,6,BufferedImage.TYPE_INT_RGB)
    img.setRGB(2,3,0xff0055cc.toInt())
    val bytes=ByteArrayOutputStream().also{check(ImageIO.write(img,"png",it))}.toByteArray()
    fun render(data:ByteArray)=JSONObject().put("type","render").put("image",JSONArray(data.map{it.toInt()})).toString()
    val decoded=(p.decode(render(bytes)) as SourceWebViewProtocol.Event.Frame).image
    check(decoded.width==8 && decoded.height==6 && decoded.getRGB(2,3)==img.getRGB(2,3))
    val oversized=bytes.copyOf()
    oversized[16]=0x7f
    check(runCatching{p.decode(render(oversized))}.isFailure)
    check(runCatching{p.decode(render(ByteArray(40)))}.isFailure)
    check(runCatching{p.decode("x".repeat(p.MAX_MESSAGE+1))}.isFailure)
    testHandoffState()
    testAuthenticatedReadiness()
    println("PASS: pinned WebView protocol, loopback connection, initial HTTPS admission, input bounds, PNG frame limits and ignored private console/clipboard events")
}


/** A controlled loopback peer sends no Pong until the test explicitly permits it. */
private fun testAuthenticatedReadiness() {
    ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
        server.soTimeout = 5000
        val upgraded = CountDownLatch(1)
        val releasePong = CountDownLatch(1)
        val sessionDone = CountDownLatch(1)
        val stopped = AtomicInteger()
        val peer = thread(isDaemon = true) {
            server.accept().use { socket ->
                socket.soTimeout = 5000
                val input = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                var key: String? = null
                while (true) {
                    val line = requireNotNull(input.readLine())
                    if (line.isEmpty()) break
                    if (line.startsWith("Sec-WebSocket-Key:", ignoreCase = true)) key = line.substringAfter(':').trim()
                }
                val digest = MessageDigest.getInstance("SHA-1").digest(
                    (requireNotNull(key) + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII),
                )
                val accept = Base64.getEncoder().encodeToString(digest)
                val output = socket.getOutputStream()
                val crlf = 13.toChar().toString() + 10.toChar()
                output.write(listOf(
                    "HTTP/1.1 101 Switching Protocols", "Connection: Upgrade", "Upgrade: websocket",
                    "Sec-WebSocket-Accept: " + accept, "", "",
                ).joinToString(crlf).toByteArray(Charsets.US_ASCII))
                output.flush()
                upgraded.countDown()
                check(releasePong.await(5, TimeUnit.SECONDS))
                val payload = """{"type":"pong"}""".toByteArray(Charsets.US_ASCII)
                output.write(byteArrayOf(0x81.toByte(), payload.size.toByte()) + payload)
                output.flush()
                sessionDone.await(5, TimeUnit.SECONDS)
            }
        }
        val fixture = SourceWebViewProtocol.GuardedFixture("a".repeat(64), "http://127.0.0.1:18080")
        val session = SourceWebViewSession("http://127.0.0.1:" + server.localPort, {}, { stopped.incrementAndGet() }, fixture)
        try {
            val ready = session.connect()
            check(upgraded.await(5, TimeUnit.SECONDS))
            check(!ready.isDone)
            check(runCatching { session.navigate("http://127.0.0.1:18080/") }.isFailure)
            releasePong.countDown()
            ready.get(5, TimeUnit.SECONDS)
            session.close()
            session.close()
            check(stopped.get() == 1)
        } finally {
            releasePong.countDown()
            sessionDone.countDown()
            session.close()
            peer.join(6000)
        }
    }
}

private fun testHandoffState() {
    val path = "https://example.org/source"
    val flow = SourceWebViewHandoffState("source", "current", path)
    check(flow.confirm() == null)
    flow.loading("source", "current", 1)
    flow.confinedPageReady("source", "previous", 1, path)
    flow.confinedPageReady("different-source", "current", 1, path)
    check(flow.confirm() == null)
    flow.confinedPageReady("source", "current", 1, path)
    flow.loading("source", "current", 2)
    flow.confinedPageReady("source", "current", 1, path)
    check(flow.confirm() == null)
    flow.confinedPageReady("source", "current", 2, path)
    check(flow.confirm() == 2L && flow.confirm() == null)
    check(flow.cancel())
    check(flow.phase == SourceWebViewHandoffState.Phase.Cancelling && !flow.cancel())
    flow.cancellationAcknowledged("source", "previous", 2, cancelled = true)
    check(flow.phase == SourceWebViewHandoffState.Phase.Cancelling)
    flow.cancellationAcknowledged("source", "current", 2, cancelled = false)
    check(flow.phase == SourceWebViewHandoffState.Phase.Cancelling)
    flow.acknowledged("source", "current", 2, imported = true)
    check(flow.phase == SourceWebViewHandoffState.Phase.Complete && !flow.cancel())

    val cancelled = SourceWebViewHandoffState("source", "cancelled", path)
    cancelled.loading("source", "cancelled", 1)
    cancelled.confinedPageReady("source", "cancelled", 1, path)
    check(cancelled.confirm() == 1L && cancelled.cancel())
    cancelled.cancellationAcknowledged("source", "cancelled", 0, cancelled = true)
    check(cancelled.phase == SourceWebViewHandoffState.Phase.Cancelling)
    cancelled.acknowledged("source", "cancelled", 1, imported = false)
    check(cancelled.phase == SourceWebViewHandoffState.Phase.Cancelling)
    cancelled.cancellationAcknowledged("source", "cancelled", 1, cancelled = true)
    check(cancelled.phase == SourceWebViewHandoffState.Phase.Cancelled && !cancelled.cancel())

    val unknown = SourceWebViewHandoffState("source", "unknown", path)
    unknown.loading("source", "unknown", 1)
    unknown.confinedPageReady("source", "unknown", 1, path)
    check(unknown.confirm() == 1L && unknown.cancel())
    unknown.transportFailed()
    check(unknown.phase == SourceWebViewHandoffState.Phase.OutcomeUnknown)

    val accepted = SourceWebViewHandoffState("source", "accepted", path)
    accepted.loading("source", "accepted", 1)
    accepted.confinedPageReady("source", "accepted", 1, "https://example.org:443/reader")
    check(accepted.confirm() == 1L)
    accepted.acknowledged("source", "previous", 1, imported = true)
    accepted.acknowledged("source", "accepted", 0, imported = true)
    check(accepted.phase == SourceWebViewHandoffState.Phase.Committing)
    accepted.acknowledged("source", "accepted", 1, imported = true)
    check(accepted.phase == SourceWebViewHandoffState.Phase.Complete && !accepted.cancel())

    val denied = SourceWebViewHandoffState("source", "denied", path)
    denied.loading("source", "denied", 1)
    denied.confinedPageReady("source", "denied", 1, "https://other.example/reader")
    check(denied.confirm() == null && denied.phase == SourceWebViewHandoffState.Phase.Failed)
}
