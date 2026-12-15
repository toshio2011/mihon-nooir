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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Real pinned KCEF acceptance, synthetic loopback page only. This QA-only
 * driver deliberately uses a local HTTP page, never weakening the production
 * protocol's HTTPS policy. No source site, account, credential or cookie export.
 */
fun main(args: Array<String>) {
    require(args.size == 1 && System.getenv("GITHUB_ACTIONS") == "true")
    val jar = File(args.single()).canonicalFile
    val patched = System.getenv("NOOIR_PATCHED_SERVER_SHA")
    val token=System.getenv("NOOIR_NATIVE_WEBVIEW_TOKEN")
    val fixture=System.getenv("NOOIR_NATIVE_WEBVIEW_FIXTURE_ORIGIN")
    val guarded=patched!=null
    val digest=patched?:SuwayomiProcessManager.OFFICIAL_JAR_SHA256
    check(digest.matches(Regex("[0-9a-f]{64}")) && SuwayomiProcessManager.sha256(jar)==digest)
    check(!guarded || (token?.matches(Regex("[0-9a-f]{64}"))==true && fixture=="http://127.0.0.1:18080"))
    val root = Files.createTempDirectory("nooir-kcef-qa-")
    // CI supplies the previously reviewed publisher runtime. Avoid upstream
    // anonymous release API discovery (which returned HTTP 403 in integration).
    // The staging script independently verifies archive and every file hash.
    val staged = System.getenv("NOOIR_QA_VERIFIED_CEF_DIR")?.let { File(it).canonicalFile }
    if (staged != null) {
        require(guarded && staged.isDirectory && File(staged,"release").isFile &&
            File(staged,"libcef.dll").isFile && File(staged,"jcef.dll").isFile)
        val target=root.resolve("bin/kcef").toFile()
        check(!target.exists() && staged.copyRecursively(target,overwrite=false))
        val layout = File(requireNotNull(System.getenv("NOOIR_QA_VERIFIED_CEF_LAYOUT"))).canonicalFile
        val pin = requireNotNull(System.getenv("NOOIR_VERIFIED_CEF_LAYOUT_SHA256"))
        check(SuwayomiProcessManager.sha256(layout) == pin)
        Files.copy(layout.toPath(),root.resolve("nooir-cef-layout.json"))
        println("PASS: staged verified publisher CEF and pinned layout before backend startup")
    }
    require(!guarded || staged != null) { "Guarded QA requires verified bundled CEF" }
    val page = HttpServer.create(InetSocketAddress("127.0.0.1", if(guarded)18080 else 0), 0)
    val denied=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
    val deniedHits=AtomicInteger()
    val redirectHits=AtomicInteger()
    val mouseHits=AtomicInteger()
    val keyHits=AtomicInteger()
    val rootRequests=AtomicInteger()
    val rootCookieLeaks=AtomicInteger()
    val secondCookieReceived=CountDownLatch(1)
    val secondInputReceived=CountDownLatch(1)
    val allowedProbe=CountDownLatch(1)
    val probesFinished=CountDownLatch(1)
    denied.createContext("/"){ex->
        deniedHits.incrementAndGet()
        ex.responseHeaders.add("Access-Control-Allow-Origin","*")
        ex.sendResponseHeaders(200,-1);ex.close()
    }
    val deniedUrl="http://127.0.0.1:"+denied.address.port+"/blocked"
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
            if (path == "/") {
                rootRequests.incrementAndGet()
                if ("nooir_qa=synthetic" in cookie) rootCookieLeaks.incrementAndGet()
            }
            if ("nooir_qa=synthetic" in cookie) cookieReceived.countDown()
            if (path == "/second-cookie" && "nooir_qa=second" in cookie) secondCookieReceived.countDown()
            if (path == "/second-input" && exchange.requestURI.rawQuery == "value=a") secondInputReceived.countDown()
            if (path == "/mouse") { mouseHits.incrementAndGet(); mouseReceived.countDown() }
            if (path == "/key") { keyHits.incrementAndGet(); keyReceived.countDown() }
            if (path == "/allowed") allowedProbe.countDown()
            if (path == "/probes-finished") probesFinished.countDown()
            if (path == "/redirect"){
                redirectHits.incrementAndGet()
                exchange.responseHeaders.add("Location",deniedUrl)
                exchange.sendResponseHeaders(302,-1)
                return@createContext
            }
            val body = if (path == "/") {
                val second = exchange.requestURI.rawQuery == "session=second"
                exchange.responseHeaders.add("Set-Cookie", "nooir_qa="+(if(second)"second" else "synthetic")+"; Path=/; SameSite=Lax")
                """<!doctype html><html><head><title>Nooir KCEF fixture</title></head>
                <body style="margin:0;background:#2477aa;color:white">
                <div style="position:absolute;left:20px;top:20px;width:400px;height:100px;background:${if(second)"#33aa55" else "#ee7733"}"></div>
                <input id="input" autofocus style="position:absolute;top:150px;left:20px"/>
                <script>document.addEventListener('mousedown',()=>fetch('/mouse'));
                document.addEventListener('keydown',()=>fetch('/key'));
                fetch('${if(second)"/second-cookie" else "/cookie"}');
                ${if(second)"""document.getElementById('input').addEventListener('input',e=>fetch('/second-input?value='+encodeURIComponent(e.target.value)));""" else ""}
                ${if(guarded)"""Promise.allSettled([fetch('/allowed'),fetch('$deniedUrl'),fetch('/redirect')]).then(()=>fetch('/probes-finished'));""" else ""}
                </script></body></html>"""
            } else "ok"
            val bytes = body.toByteArray()
            exchange.responseHeaders.add("Content-Type", if(path=="/") "text/html; charset=utf-8" else "text/plain")
            exchange.sendResponseHeaders(200,bytes.size.toLong())
            exchange.responseBody.use{it.write(bytes)}
        } finally { exchange.close() }
    }
    page.start()
    denied.start()
    val manager = SuwayomiProcessManager(root = root,expectedJarSha256=digest)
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
        val http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()
        val uri=SourceWebViewProtocol.endpoint(endpoint)
        fun builder(credential:String?,origin:String?=null):WebSocket.Builder =
            http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(30)).apply{
                if(credential!=null)header("X-Nooir-WebView-Token",credential)
                if(origin!=null)header("Origin",origin)
            }
        fun refused(credential:String?,origin:String?=null){
            val ended=CountDownLatch(1)
            val rejected=AtomicInteger()
            val messages=AtomicInteger()
            val ws=builder(credential,origin).buildAsync(uri,object:WebSocket.Listener{
                override fun onOpen(ws:WebSocket){ws.request(1)}
                override fun onText(ws:WebSocket,data:CharSequence,last:Boolean):CompletionStage<*>?{
                    messages.incrementAndGet();ws.request(1);return null
                }
                override fun onClose(ws:WebSocket,statusCode:Int,reason:String):CompletionStage<*>?{
                    rejected.set(statusCode);ended.countDown();return null
                }
                override fun onError(ws:WebSocket,error:Throwable){ended.countDown()}
            }).get(30,TimeUnit.SECONDS)
            try{
                check(ended.await(15,TimeUnit.SECONDS) && rejected.get()==1008 && messages.get()==0){
                    "Untrusted/competing session was not refused cleanly"
                }
            }finally{ws.abort()}
        }
        if(guarded){
            refused(null)
            refused("0".repeat(64))
            refused(token,"https://example.org")
        }
        socket=builder(if(guarded)token else null)
            .buildAsync(uri,object:WebSocket.Listener {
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
        if(guarded)refused(token)
        ws.sendText(JSONObject().put("type","loadUrl").put("url",pageUrl+"/")
            .put("width",800).put("height",600).toString(),true).get(15,TimeUnit.SECONDS)
        waitFor(loaded,"HTTP 200 page load",90)
        waitFor(frame,"rendered fixture pixels",90)
        waitFor(cookieReceived,"browser same-origin cookie")
        if(guarded){
            waitFor(allowedProbe,"allowed same-origin resource")
            waitFor(probesFinished,"blocked direct and redirect probes settled")
            check(redirectHits.get()==1){"Redirect fixture was not exercised"}
            check(deniedHits.get()==0){"Off-origin resource reached the denied listener"}
            println("PASS: real guarded KCEF owner retained; unauthenticated, wrong-token and browser-origin clients refused; off-origin resource and redirect blocked")
        }
        ws.sendText(SourceWebViewProtocol.mouse("mousedown",35,165),true).get(15,TimeUnit.SECONDS)
        ws.sendText(SourceWebViewProtocol.mouse("mouseup",35,165),true).get(15,TimeUnit.SECONDS)
        waitFor(mouseReceived,"mouse event")
        ws.sendText(SourceWebViewProtocol.key("keydown","a"),true).get(15,TimeUnit.SECONDS)
        ws.sendText(SourceWebViewProtocol.key("keyup","a"),true).get(15,TimeUnit.SECONDS)
        waitFor(keyReceived,"keyboard event")
        println("PASS: actual pinned KCEF handshake, synthetic page load, decoded rendered pixels, browser cookie, mouse and keyboard events")
        if(guarded){
            // The real owner must be disconnected after a forbidden resize.
            ws.sendText("""{"type":"resize","width":100000,"height":100000}""",true).get(10,TimeUnit.SECONDS)
            val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10)
            while(error.get()==null && System.nanoTime()<deadline)Thread.sleep(50)
            check(error.get()?.message=="Browser connection closed: 1008"){"Oversized resize did not close owner"}
            println("PASS: real guarded KCEF rejected oversized viewport")
            ws.abort()
            val clientReady=CountDownLatch(1)
            val clientFrame=CountDownLatch(1)
            val clientStopped=CountDownLatch(1)
            val clientLoaded=CountDownLatch(1)
            val foreignFrame=AtomicInteger()
            val rootBefore=rootRequests.get()
            val mouseBefore=mouseHits.get()
            val keyBefore=keyHits.get()
            val fixtureConfig=SourceWebViewProtocol.GuardedFixture(requireNotNull(token),requireNotNull(fixture))
            val client=SourceWebViewSession(endpoint, { event ->
                when(event) {
                    SourceWebViewProtocol.Event.Pong -> clientReady.countDown()
                    is SourceWebViewProtocol.Event.Loaded -> if(event.status==200 && !event.failed) clientLoaded.countDown()
                    is SourceWebViewProtocol.Event.Frame -> if(event.image.width==800 && event.image.height==600) {
                        when(event.image.getRGB(30,30) and 0xffffff) {
                            0x33aa55 -> clientFrame.countDown()
                            0xee7733 -> foreignFrame.incrementAndGet()
                        }
                    }
                    else -> Unit
                }
            }, { clientStopped.countDown() },fixtureConfig)
            fun clientWait(latch:CountDownLatch,label:String){
                val until=System.nanoTime()+TimeUnit.SECONDS.toNanos(120)
                while(latch.count>0 && System.nanoTime()<until) {
                    check(clientStopped.count==1L){"Desktop fixture session stopped before "+label}
                    latch.await(250,TimeUnit.MILLISECONDS)
                }
                check(latch.count==0L){"Missing actual desktop client evidence: "+label}
            }
            try {
                client.connect().get(180,TimeUnit.SECONDS)
                clientWait(clientReady,"authenticated handshake")
                check(runCatching{client.send(SourceWebViewProtocol.ping())}.isFailure)
                check(runCatching{client.navigate(deniedUrl)}.isFailure)
                client.navigate(pageUrl+"/?session=second").get(15,TimeUnit.SECONDS)
                clientWait(clientLoaded,"loaded fixture")
                clientWait(clientFrame,"decoded native browser pixels")
                check(rootRequests.get()>rootBefore && rootCookieLeaks.get()==0) {
                    "A newly created guarded session reused cookies from the previous browser context"
                }
                clientWait(secondCookieReceived,"new session cookie")
                check(foreignFrame.get()==0){"Prior browser frame reached the new guarded client"}
                println("PASS: guarded native browser session did not inherit prior session cookies or rendered frames")
                client.sendMouse("mousedown",35,165).get(15,TimeUnit.SECONDS)
                client.sendMouse("mouseup",35,165).get(15,TimeUnit.SECONDS)
                client.sendKey("keydown","a").get(15,TimeUnit.SECONDS)
                client.sendKey("keyup","a").get(15,TimeUnit.SECONDS)
                val until=System.nanoTime()+TimeUnit.SECONDS.toNanos(30)
                while((mouseHits.get()<=mouseBefore || keyHits.get()<=keyBefore) && System.nanoTime()<until) Thread.sleep(100)
                check(mouseHits.get()>mouseBefore && keyHits.get()>keyBefore)
                clientWait(secondInputReceived,"actual input field value")
                check(foreignFrame.get()==0)
                check(deniedHits.get()==0)
                println("PASS: real guarded desktop client authenticated, loaded, rendered and delivered input; raw/off-origin sends rejected")
            } finally {client.close()}
            check(clientStopped.await(5,TimeUnit.SECONDS))
        }
    } finally {
        socket?.abort()
        manager.close()
        page.stop(0)
        denied.stop(0)
        val log=root.resolve("server-output.log")
        if(Files.isRegularFile(log)) {
            println("Backend diagnostic tail (synthetic fixture only):")
            Files.readAllLines(log).takeLast(60).forEach(::println)
        }
        root.toFile().deleteRecursively()
    }
}
