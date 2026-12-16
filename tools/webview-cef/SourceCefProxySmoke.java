package nooir.webview.egress;

import com.jetbrains.cef.JCefAppConfig;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.SystemBootstrap;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefRendering;
import org.cef.browser.CefRequestContext;
import org.cef.handler.CefLoadHandler;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefRenderHandlerAdapter;
import org.cef.callback.CefAuthCallback;
import java.awt.Rectangle;
import javax.swing.JPanel;
import java.net.*;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Windows CI only: the real Chromium connects through the actual gateway.
 * The injected connector reaches only a loopback TLS-record sink. It never
 * contacts an external site or bypasses TLS certificate validation. */
public final class SourceCefProxySmoke {
    private static final String ORIGIN = "https://nooir-proxy-fixture.example";
    static void check(boolean pass, String reason) {
        if (!pass) throw new AssertionError(reason);
    }
    public static void main(String[] args) throws Exception {
        check("true".equals(System.getenv("GITHUB_ACTIONS")), "CI only");
        check(args.length == 1 && System.getProperty("os.name").startsWith("Windows"), "Windows runtime required");
        var runtime = Path.of(args[0]).toRealPath();
        var loopback = InetAddress.getByAddress(new byte[]{127,0,0,1});
        var reaches = new AtomicInteger();
        var denied = new CountDownLatch(1);
        try (var sink = new ServerSocket(0, 8, loopback);
             var canary = new ServerSocket(0, 8, loopback);
             var gateway = new SourceConnectGateway(ORIGIN, url -> {
                 check((ORIGIN + ":443/").equals(url), "Unexpected tunnel target");
                 reaches.incrementAndGet();
                 return new Socket(loopback, sink.getLocalPort());
             })) {
            sink.setSoTimeout(45000);
            canary.setSoTimeout(1500);
            var handler = new SourceCefProxy(gateway);
            var credentialCalls = new AtomicInteger();
            var callback = new CefAuthCallback() {
                @Override public void Continue(String username, String password) {
                    check(gateway.username().equals(username) && gateway.password().equals(password), "Wrong proxy credentials");
                    credentialCalls.incrementAndGet();
                }
                @Override public void cancel() {}
            };
            check(!handler.getAuthCredentials(null, ORIGIN, false, "127.0.0.1", gateway.port(),
                "Nooir source", "basic", callback), "Site auth received proxy credentials");
            check(!handler.getAuthCredentials(null, ORIGIN, true, "127.0.0.1", gateway.port()+1,
                "Nooir source", "basic", callback), "Wrong proxy got credentials");
            check(!handler.getAuthCredentials(null, ORIGIN, true, "localhost", gateway.port(),
                "Nooir source", "basic", callback), "Wrong hostname got credentials");
            check(!handler.getAuthCredentials(null, ORIGIN, true, "127.0.0.1", gateway.port(),
                "Other realm", "basic", callback), "Wrong realm got credentials");
            check(credentialCalls.get() == 0, "Unexpected credential exposure");
            check(handler.getAuthCredentials(null, ORIGIN, true, "127.0.0.1", gateway.port(),
                "Nooir source", "basic", callback), "Expected challenge refused");
            check(credentialCalls.get() == 1, "Expected credentials absent");
            // Same loader and publisher runtime as the pinned backend, but a
            // distinct JVM so these process-wide switches cannot change it.
            System.loadLibrary("jawt");
            var config = JCefAppConfig.getInstance(runtime.toString(), false);
            config.getAppArgsAsList().addAll(handler.switches());
            config.getAppArgsAsList().add("--disable-gpu");
            config.getAppArgsAsList().add("--off-screen-rendering-enabled");
            var settings = config.getCefSettings();
            settings.windowless_rendering_enabled = true;
            settings.log_file = Path.of("nooir-cef-proxy.log").toAbsolutePath().toString();
            config.getLoader().loadLibrary("chrome_elf");
            config.getLoader().loadLibrary("libcef");
            config.getLoader().loadLibrary("jcef");
            CefApp.setIsRemoteEnabled(config.isRemoteEnabled());
            SystemBootstrap.setLoader(config.getLoader());
            check(CefApp.startup(config.getAppArgs()), "CEF startup refused");
            var app = CefApp.getInstance(config.getAppArgs(), settings, config.getServerExe());
            CefClient client = null;
            CefRequestContext context = null;
            CefBrowser browser = null;
            String refused = "https://127.0.0.1:" + canary.getLocalPort() + "/";
            try {
                // JCEF initializes asynchronously; mirror the pinned backend's
                // CefHelper.waitForInit rather than creating a context prematurely.
                var initialized = new CountDownLatch(1);
                app.onInitialization(state -> {
                    if (state == CefApp.CefAppState.INITIALIZED) initialized.countDown();
                });
                check(initialized.await(35, TimeUnit.SECONDS), "CEF initialization deadline");
                client = app.createClient();
                context = CefRequestContext.createContext(null);
                check(context != null && !context.isGlobal(), "Missing isolated request context");
                client.addRequestHandler(handler);
                client.addLoadHandler(new CefLoadHandlerAdapter() {
                    @Override public void onLoadError(CefBrowser b, CefFrame frame, CefLoadHandler.ErrorCode code,
                            String description, String failedUrl) {
                        if (frame.isMain() && refused.equals(failedUrl)) denied.countDown();
                    }
                });
                var render = new CefRenderHandlerAdapter() {
                    @Override public Rectangle getViewRect(CefBrowser b) { return new Rectangle(0,0,800,600); }
                };
                browser = client.createBrowser(ORIGIN + "/",
                    new CefRendering.CefRenderingWithHandler(render, new JPanel()), false, context);
                browser.createImmediately();
                try (var target = sink.accept()) {
                    target.setSoTimeout(10000);
                    byte[] record = target.getInputStream().readNBytes(6);
                    check(record.length == 6 && record[0] == 22 && record[1] == 3 && record[5] == 1,
                        "Missing Chromium TLS ClientHello");
                    check(reaches.get() >= 1, "Authenticated tunnel not exercised");
                }
                browser.loadURL(refused);
                check(denied.await(25, TimeUnit.SECONDS), "Missing denied browser navigation");
                try (var unexpected = canary.accept()) {
                    throw new AssertionError("Direct Chromium loopback bypass");
                } catch (SocketTimeoutException expected) {}
                System.out.println("PASS: actual CEF proxy challenge, authenticated CONNECT, TLS ClientHello and loopback bypass refusal");
            } finally {
                if (browser != null) browser.close(true);
                if (client != null) client.dispose();
                if (context != null) context.dispose();
                app.dispose();
            }
        }
        // Native shutdown may retain the AWT event thread in this CI-only JVM.
        System.exit(0);
    }
}
