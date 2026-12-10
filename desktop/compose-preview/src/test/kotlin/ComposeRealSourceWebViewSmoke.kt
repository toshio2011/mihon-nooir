package dev.nooir.desktop.compose

import com.sun.net.httpserver.HttpServer
import dev.nooir.desktop.suwayomi.SuwayomiProcessManager
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.CompletionStage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Real pinned KCEF acceptance, synthetic loopback page only. This QA-only
 * driver deliberately uses a local HTTP page, never weakening the production
 * protocol's HTTPS policy. No source site, account, credential or cookie export.
 */
fun main(args: Array<String>) {
    require(args.size == 1 && System.getenv("GITHUB_ACTIONS") == "true")
    val jar = File(args.single()).canonicalFile
    check(SuwayomiProcessManager.sha256(jar) == SuwayomiProcessManager.OFFICIAL_JAR_SHA256)
    val root = Files.createTempDirectory("nooir-kcef-qa-")
    val page = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val cookieReceived = CountDownLatch(1)
    val mouseReceived = CountDownLatch(1)
    val keyReceived = CountDownLatch(1)
    val loaded = CountDownLatch(1)
    val pong = CountDownLatch(1)
    val frame = CountDownLatch(1)
    val error = AtomicReference<Throwable?>(null)
    val pageUrl = "http://127.0.0.1:" + page.address.port
    page.createContext("/") { exchange ->
        try {
            val path = exchange.requestURI.path
            val cookie = exchange.requestHeaders.getFirst("Cookie").orEmpty()
            if ("nooir_qa=synthetic" in cookie) cookieReceived.countDown()
            if (path == "/mouse") mouseReceived.countDown()
            if (path == "/key") keyReceived.countDown()
            val body = if (path == "/") {
                exchange.responseHeaders.add("Set-Cookie", "nooir_qa=synthetic; Path=/; SameSite=Lax")
                """<!doctype html><html><head><title>Nooir KCEF fixture</title></head>
                <body style="margin:0;background:#2477aa;color:white">
                <div style="position:absolute;left:20px;top:20px;width:400px;height:100px;background:#ee7733"></div>
                <input id="input" autofocus style="position:absolute;top:150px;left:20px"/>
                <script>document.addEventListener('mousedown',()=>fetch('/mouse'));
                document.addEventListener('keydown',()=>fetch('/key'));
                fetch('/cookie');</script></body></html>"""
            } else "ok"
            val bytes = body.toByteArray()
            exchange.responseHeaders.add("Content-Type", if(path=="/") "text/html; charset=utf-8" else "text/plain")
            exchange.sendResponseHeaders(200,bytes.size.toLong())
            exchange.responseBody.use{it.write(bytes)}
        } finally { exchange.close() }
    }
    page.start()
    val manager = SuwayomiProcessManager(root = root)
    var socket: WebSocket? = null
    fun waitFor(latch: CountDownLatch, label:String, seconds:Long=45) {
        val deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds)
        while(latch.count>0 && System.nanoTime()<deadline) {
            error.get()?.let{throw IllegalStateException("KCEF connection failed",it)}
            latch.await(250,TimeUnit.MILLISECONDS)
        }
        check(latch.count==0L) { "Missing actual browser evidence: " + label }
    }
    try {
        val endpoint=manager.start(jar,startupTimeoutSeconds=150)
        socket=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()
            .newWebSocketBuilder().connectTimeout(Duration.ofSeconds(30))
            .buildAsync(SourceWebViewProtocol.endpoint(endpoint),object:WebSocket.Listener {
                val pending=StringBuilder()
                override fun onOpen(ws:WebSocket){ws.request(1);ws.sendText(SourceWebViewProtocol.ping(),true)}
                override fun onText(ws:WebSocket,data:CharSequence,last:Boolean):CompletionStage<*>? {
                    try {
                        require(data.length<=SourceWebViewProtocol.MAX_MESSAGE-pending.length)
                        pending.append(data)
                        if(last) {
                            val raw=pending.toString();pending.setLength(0)
                            val obj=JSONObject(raw)
                            when(obj.getString("type")) {
                                "pong" -> pong.countDown()
                                "load" -> if(obj.optString("url")==pageUrl+"/" && obj.optInt("status")==200 && obj.isNull("error")) loaded.countDown()
                                "render" -> {
                                    // Ignore only the pre-resize/initial render.
                                    val decoded=runCatching{SourceWebViewProtocol.decode(raw)}.getOrNull()
                                    if(decoded is SourceWebViewProtocol.Event.Frame && decoded.image.width==800 && decoded.image.height==600) {
                                        val rgb=decoded.image.getRGB(30,30) and 0xffffff
                                        if(rgb==0xee7733) frame.countDown()
                                    }
                                }
                            }
                        }
                        ws.request(1)
                    } catch(e:Throwable) {error.compareAndSet(null,e);ws.abort()}
                    return null
                }
                override fun onError(ws:WebSocket,e:Throwable){error.compareAndSet(null,e)}
                override fun onClose(ws:WebSocket,statusCode:Int,reason:String):CompletionStage<*>? {
                    error.compareAndSet(null,IllegalStateException("Browser connection closed: "+statusCode))
                    return null
                }
            }).get(180,TimeUnit.SECONDS)
        val ws=requireNotNull(socket)
        waitFor(pong,"protocol handshake",180)
        ws.sendText(JSONObject().put("type","loadUrl").put("url",pageUrl+"/")
            .put("width",800).put("height",600).toString(),true).get(15,TimeUnit.SECONDS)
        waitFor(loaded,"HTTP 200 page load",90)
        waitFor(frame,"rendered fixture pixels",90)
        waitFor(cookieReceived,"browser same-origin cookie")
        ws.sendText(SourceWebViewProtocol.mouse("mousedown",35,165),true).get(15,TimeUnit.SECONDS)
        ws.sendText(SourceWebViewProtocol.mouse("mouseup",35,165),true).get(15,TimeUnit.SECONDS)
        waitFor(mouseReceived,"mouse event")
        ws.sendText(SourceWebViewProtocol.key("keydown","a"),true).get(15,TimeUnit.SECONDS)
        ws.sendText(SourceWebViewProtocol.key("keyup","a"),true).get(15,TimeUnit.SECONDS)
        waitFor(keyReceived,"keyboard event")
        println("PASS: actual pinned KCEF handshake, synthetic page load, decoded rendered pixels, browser cookie, mouse and keyboard events")
    } finally {
        socket?.abort()
        manager.close()
        page.stop(0)
        val log=root.resolve("server-output.log")
        if(Files.isRegularFile(log)) {
            println("Backend diagnostic tail (synthetic fixture only):")
            Files.readAllLines(log).takeLast(60).forEach(::println)
        }
        root.toFile().deleteRecursively()
    }
}
