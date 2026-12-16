package nooir.webview.egress;

import java.util.List;

import org.cef.browser.CefBrowser;
import org.cef.callback.CefAuthCallback;
import org.cef.handler.CefRequestHandlerAdapter;

/** One dedicated CEF process, one gateway. Never install this in the shared
 * backend Chromium instance: the command-line proxy is process-wide.
 * These switches are defense in depth, not an OS confinement boundary. */
public final class SourceCefProxy extends CefRequestHandlerAdapter {
    private final SourceConnectGateway gateway;
    private final java.util.concurrent.atomic.AtomicInteger challenges = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger grants = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger rejectionBits = new java.util.concurrent.atomic.AtomicInteger();
    public String diagnostics() { return "callbacks=" + challenges.get() + ", grants=" + grants.get() +
        ", rejectionBits=" + rejectionBits.get(); }
    public SourceCefProxy(SourceConnectGateway gateway) {
        this.gateway = java.util.Objects.requireNonNull(gateway);
    }

    public List<String> switches() {
        return List.of(
            "--proxy-server=http://127.0.0.1:" + gateway.port(),
            "--proxy-bypass-list=<-loopback>",
            "--disable-quic",
            "--disable-background-networking",
            "--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1"
        );
    }

    // Keep credentials in memory; never include them in command line, URL,
    // browser prompt, site authentication, logs, or IPC.
    @Override public boolean getAuthCredentials(CefBrowser browser, String originUrl,
            boolean isProxy, String host, int port, String realm, String scheme,
            CefAuthCallback callback) {
        challenges.incrementAndGet();
        int rejected = (!isProxy ? 1 : 0) | (!"127.0.0.1".equals(host) ? 2 : 0)
                | (port != gateway.port() ? 4 : 0) | (!"Nooir source".equals(realm) ? 8 : 0)
                | (!"basic".equalsIgnoreCase(scheme) ? 16 : 0) | (!gateway.isOpen() ? 32 : 0);
        if (rejected != 0) {
            rejectionBits.getAndAccumulate(rejected, (a,b) -> a | b);
            return false;
        }
        grants.incrementAndGet();
        callback.Continue(gateway.username(), gateway.password());
        return true;
    }
}
