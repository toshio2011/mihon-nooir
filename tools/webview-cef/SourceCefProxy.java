package nooir.webview.egress;

import java.util.List;

import org.cef.browser.CefBrowser;
import org.cef.callback.CefAuthCallback;
import org.cef.handler.CefRequestHandlerAdapter;

/** One dedicated CEF process, one gateway. Never install this in the shared
 * backend Chromium instance: the command-line proxy is process-wide.
 * These switches are defense in depth, not an OS confinement boundary. */
public final class SourceCefProxy extends CefRequestHandlerAdapter {
    private final int proxyPort;
    private final String password;
    private final java.util.function.BooleanSupplier active;
    private final java.util.concurrent.atomic.AtomicInteger challenges = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger grants = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger rejectionBits = new java.util.concurrent.atomic.AtomicInteger();
    public boolean authenticatedChallengeObserved() { return grants.get() > 0; }
    public String diagnostics() { return "callbacks=" + challenges.get() + ", grants=" + grants.get() +
        ", rejectionBits=" + rejectionBits.get(); }
    public SourceCefProxy(SourceConnectGateway gateway) {
        this(gateway.port(), gateway.password(), gateway::isOpen);
    }

    SourceCefProxy(int port, String password, java.util.function.BooleanSupplier active) {
        if (port < 1024 || port > 65535 || password == null || !password.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("Invalid proxy session");
        this.proxyPort = port;
        this.password = password;
        this.active = java.util.Objects.requireNonNull(active);
    }

    public List<String> switches() {
        return List.of(
            "--proxy-server=http://127.0.0.1:" + proxyPort,
            "--proxy-bypass-list=<-loopback>",
            // Chrome runtime otherwise bypasses GetAuthCredentials for login prompts.
            // CEF #3603: force all challenges into our exact-proxy-only callback.
            "--disable-chrome-login-prompt",
            "--disable-quic",
            "--disable-background-networking",
            "--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1"
        );
    }

    // Keep credentials in memory; never include them in command line, URL,
    // browser prompt, site authentication or logs. Only the owning parent
    // may provision a child via its private inherited stdin pipe.
    @Override public boolean getAuthCredentials(CefBrowser browser, String originUrl,
            boolean isProxy, String host, int port, String realm, String scheme,
            CefAuthCallback callback) {
        challenges.incrementAndGet();
        int rejected = (!isProxy ? 1 : 0) | (!"127.0.0.1".equals(host) ? 2 : 0)
                | (port != proxyPort ? 4 : 0) | (!"Nooir source".equals(realm) ? 8 : 0)
                | (!"basic".equalsIgnoreCase(scheme) ? 16 : 0) | (!active.getAsBoolean() ? 32 : 0);
        if (rejected != 0) {
            rejectionBits.getAndAccumulate(rejected, (a,b) -> a | b);
            return false;
        }
        grants.incrementAndGet();
        callback.Continue("nooir", password);
        return true;
    }
}
