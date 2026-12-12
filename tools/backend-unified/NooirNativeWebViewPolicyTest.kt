package suwayomi.tachidesk.global.impl

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class NooirNativeWebViewPolicyTest {
    private val token="a".repeat(64)
    private val fixture="http://127.0.0.1:18080"
    private val policy=NooirNativeWebViewPolicy(token,fixture)
    @Test fun credentialAndOriginAdmission() {
        assertTrue(policy.admit(mapOf("x-nooir-webview-token" to token)))
        assertFalse(policy.admit(emptyMap()))
        assertFalse(policy.admit(mapOf("X-Nooir-WebView-Token" to "b".repeat(64))))
        assertFalse(policy.admit(mapOf("X-Nooir-WebView-Token" to token,"origin" to "https://example.org")))
        assertFalse(policy.admit(mapOf("X-Nooir-WebView-Token" to token,"x-nooir-webview-token" to token)))
        assertFalse(NooirNativeWebViewPolicy("bad",fixture).admit(mapOf("X-Nooir-WebView-Token" to "bad")))
        assertFalse(NooirNativeWebViewPolicy(token,null).admit(mapOf("X-Nooir-WebView-Token" to token)))
        assertFalse(NooirNativeWebViewPolicy(token,"https://example.org").admit(mapOf("X-Nooir-WebView-Token" to token)))
        assertTrue(NooirNativeWebViewPolicy(null,null).admit(emptyMap()))
    }
    @Test fun fixtureScopeAndBoundedInput() {
        assertTrue(policy.urlAllowed("$fixture/page?test=1"))
        for (url in listOf("https://example.org","http://localhost:18080/page","http://127.0.0.1:18081/page",
            "http://127.0.0.1:18080@evil.org/page","file:///private","data:text/plain,a","http://[::1]:18080/"))
            assertFalse(policy.urlAllowed(url),url)
        assertTrue(policy.dimensions(800,600))
        assertFalse(policy.dimensions(800,601))
        assertFalse(policy.dimensions(Int.MAX_VALUE,Int.MAX_VALUE))
        assertTrue(policy.messageLength(8192)); assertFalse(policy.messageLength(8193))
        val mouse=WebView.JsEventMessage("wheel",10f,20f,deltaY=100f)
        assertTrue(policy.eventAllowed(mouse))
        assertFalse(policy.eventAllowed(mouse.copy(clickX=Float.NaN)))
        assertFalse(policy.eventAllowed(mouse.copy(deltaY=1201f)))
        assertFalse(policy.eventAllowed(mouse.copy(clientX=800f)))
        assertFalse(policy.eventAllowed(mouse.copy(eventType="paste")))
        assertTrue(policy.eventAllowed(WebView.JsEventMessage("keydown",0f,0f,key="Enter")))
        assertFalse(policy.eventAllowed(WebView.JsEventMessage("keydown",0f,0f,key="unbounded")))
    }
}
