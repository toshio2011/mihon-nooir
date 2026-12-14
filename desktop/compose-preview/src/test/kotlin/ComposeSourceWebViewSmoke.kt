package dev.nooir.desktop.compose

import org.json.JSONObject
import org.json.JSONArray
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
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
    println("PASS: pinned WebView protocol, loopback connection, initial HTTPS admission, input bounds, PNG frame limits and ignored private console/clipboard events")
}
