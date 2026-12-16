package suwayomi.tachidesk.global.impl

import java.net.URI
import java.security.MessageDigest

/** Deliberately fixture-only native session. No production source URLs or
 * cookie transfer are admitted by this candidate. */
internal class NooirNativeWebViewPolicy(private val token: String?, fixture: String?,
    private val releaseLocked: Boolean = false) {
    // A packaged backend cannot serve the original unconfined WebView route.
    // This remains closed even if a caller accidentally inherits fixture credentials.
    val enabled = releaseLocked || token != null || fixture != null
    private val origin = runCatching { URI(fixture ?: "") }.getOrNull()?.takeIf {
        it.scheme == "http" && it.host == "127.0.0.1" && it.port in 1024..65535 &&
            it.rawUserInfo == null && it.rawQuery == null && it.rawFragment == null &&
            (it.rawPath.isNullOrEmpty() || it.rawPath == "/")
    }
    fun admit(headers: Map<String,String>): Boolean {
        if (releaseLocked) return false
        if (!enabled) return true
        val expected = token?.takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: return false
        if (origin == null || headers.keys.any { it.equals("Origin", true) }) return false
        val supplied = headers.entries.filter { it.key.equals("X-Nooir-WebView-Token", true) }.singleOrNull()?.value
            ?: return false
        return supplied.length == 64 &&
            MessageDigest.isEqual(expected.toByteArray(Charsets.US_ASCII), supplied.toByteArray(Charsets.US_ASCII))
    }
    fun urlAllowed(value: String): Boolean {
        if (releaseLocked) return false
        if (!enabled) return true
        if (value.length !in 1..2048 || value.any { it.isISOControl() || it.isWhitespace() }) return false
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return origin != null && uri.scheme == "http" && uri.host == "127.0.0.1" &&
            uri.port == origin.port && uri.rawUserInfo == null
    }
    fun dimensions(width: Int,height: Int): Boolean = !releaseLocked && (!enabled || (width == 800 && height == 600))
    fun messageLength(size: Int): Boolean = !releaseLocked && (!enabled || size in 1..8192)
    fun eventAllowed(event: WebView.JsEventMessage): Boolean {
        if (releaseLocked) return false
        if (!enabled) return true
        if (!event.clickX.isFinite() || !event.clickY.isFinite() ||
            event.clickX !in 0f..799f || event.clickY !in 0f..599f ||
            event.clientX?.let { !it.isFinite() || it !in 0f..799f } == true ||
            event.clientY?.let { !it.isFinite() || it !in 0f..599f } == true ||
            event.deltaY?.let { !it.isFinite() || it !in -1200f..1200f } == true ||
            event.button?.let { it != 0 } == true || event.altKey == true || event.metaKey == true) return false
        if (event.eventType in setOf("mousedown","mouseup","mousemove","wheel"))
            return event.key == null && event.code == null
        if (event.eventType !in setOf("keydown","keyup") || event.code != null) return false
        val key=event.key ?: return false
        return (key.length == 1 && !key[0].isISOControl()) ||
            key in setOf("Enter","Backspace","Tab","Escape","Delete","ArrowUp","ArrowDown","ArrowLeft",
                "ArrowRight","Home","End","PageUp","PageDown")
    }
    companion object {
        val current = NooirNativeWebViewPolicy(System.getenv("NOOIR_NATIVE_WEBVIEW_TOKEN"),
            System.getenv("NOOIR_NATIVE_WEBVIEW_FIXTURE_ORIGIN"),
            System.getProperty("nooir.owned.release") == "true")
    }
}
