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
        if (!isProxy || !"127.0.0.1".equals(host) || port != gateway.port()
                || !"Nooir source".equals(realm) || !"basic".equalsIgnoreCase(scheme)
                || !gateway.isOpen()) return false;
        callback.Continue(gateway.username(), gateway.password());
        return true;
    }
}
