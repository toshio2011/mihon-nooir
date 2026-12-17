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
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefAppHandlerAdapter;
import org.cef.callback.CefCommandLine;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefRenderHandlerAdapter;
import org.cef.callback.CefAuthCallback;
import java.awt.Rectangle;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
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
        check(System.getProperty("os.name").startsWith("Windows"), "Windows runtime required");
        if (args.length == 2 && "--worker".equals(args[0])) {
            runWorker(Path.of(args[1]).toRealPath());
            System.exit(0);
        }
        check(args.length == 1, "Expected verified runtime");
        var runtime = Path.of(args[0]).toRealPath();
        var loopback = InetAddress.getByAddress(new byte[]{127,0,0,1});
        var reaches = new AtomicInteger();
        var resolutions = new AtomicInteger();
        var sourceEgress = new SourceEgress(ORIGIN, host -> {
            check("nooir-proxy-fixture.example".equals(host), "Unexpected DNS host");
            resolutions.incrementAndGet();
            return new InetAddress[]{InetAddress.getByAddress(new byte[]{93,(byte)184,(byte)216,34})};
        });
        try (var sink = new ServerSocket(0, 8, loopback);
             var canary = new ServerSocket(0, 8, loopback);
             var gateway = new SourceConnectGateway(ORIGIN, url -> {
                 check((ORIGIN + ":443/").equals(url), "Unexpected tunnel target");
                 var pinned = sourceEgress.authorize(url);
                 check(pinned.getPort() == 443 &&
                     java.util.Arrays.equals(pinned.getAddress().getAddress(), new byte[]{93,(byte)184,(byte)216,34}),
                     "Source egress did not pin the approved public IPv4");
                 reaches.incrementAndGet();
                 return new Socket(loopback, sink.getLocalPort());
             })) {
            sink.setSoTimeout(1000);
            canary.setSoTimeout(1500);
            // Positive control: prove the parent's canary is listening and
            // reachable before launching the path-filtered worker.
            try (var control = new Socket(loopback, canary.getLocalPort()); var accepted = canary.accept()) {
                check(accepted.isConnected(), "Loopback canary control failed");
            }
            var callbackProbe = new SourceCefProxy(gateway);
            var credentialCalls = new AtomicInteger();
            var callback = new CefAuthCallback() {
                @Override public void Continue(String username, String password) {
                    check(gateway.username().equals(username) && gateway.password().equals(password), "Wrong proxy credentials");
                    credentialCalls.incrementAndGet();
                }
                @Override public void cancel() {}
            };
            check(!callbackProbe.getAuthCredentials(null, ORIGIN, false, "127.0.0.1", gateway.port(),
                "Nooir source", "basic", callback), "Site auth received proxy credentials");
            check(!callbackProbe.getAuthCredentials(null, ORIGIN, true, "127.0.0.1", gateway.port()+1,
                "Nooir source", "basic", callback), "Wrong proxy got credentials");
            check(!callbackProbe.getAuthCredentials(null, ORIGIN, true, "localhost", gateway.port(),
                "Nooir source", "basic", callback), "Wrong hostname got credentials");
            check(!callbackProbe.getAuthCredentials(null, ORIGIN, true, "127.0.0.1", gateway.port(),
                "Other realm", "basic", callback), "Wrong realm got credentials");
            check(!callbackProbe.getAuthCredentials(null, ORIGIN, true, "127.0.0.1", gateway.port(),
                "Nooir source", "digest", callback), "Wrong scheme got credentials");
            check(credentialCalls.get() == 0, "Unexpected credential exposure");
            check(!callbackProbe.authenticatedChallengeObserved(), "Rejected challenge counted as grant");
            check(callbackProbe.getAuthCredentials(null, ORIGIN, true, "127.0.0.1", gateway.port(),
                "Nooir source", "basic", callback), "Expected challenge refused");
            check(credentialCalls.get() == 1 && callbackProbe.authenticatedChallengeObserved(),
                "Expected credentials absent");
            var inactive = new SourceCefProxy(gateway.port(), gateway.password(), () -> false);
            check(!inactive.getAuthCredentials(null, ORIGIN, true, "127.0.0.1", gateway.port(),
                "Nooir source", "basic", callback), "Closed session got credentials");
            // Parent owns all sockets. Native CEF runs in a separate JVM.
            // The CI launcher installs WFP restrictions before the child
            // resumes. This is a path-confinement integration test, not a
            // complete production sandbox.
            String launcher = java.util.Objects.requireNonNull(System.getenv("NOOIR_QA_WFP_LAUNCHER"));
            String workerJava = Path.of(java.util.Objects.requireNonNull(System.getenv("NOOIR_QA_WORKER_JAVA"))).toRealPath().toString();
            Process worker = new ProcessBuilder(launcher, "--cef-worker", Integer.toString(gateway.port()),
                workerJava, runtime.toString(), System.getProperty("java.class.path"))
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            try (var commands = new DataOutputStream(worker.getOutputStream())) {
                commands.writeInt(0x4e575031);
                commands.writeInt(gateway.port());
                commands.writeInt(canary.getLocalPort());
                commands.writeUTF(gateway.password());
                commands.flush();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(85);
                Socket target = null;
                while (target == null && System.nanoTime() < deadline && worker.isAlive()) {
                    try { target = sink.accept(); }
                    catch (SocketTimeoutException retry) {}
                }
                check(target != null, "Dedicated browser did not establish an authenticated tunnel");
                try (Socket connected = target) {
                    connected.setSoTimeout(10000);
                    byte[] record = connected.getInputStream().readNBytes(6);
                    check(record.length == 6 && record[0] == 22 && record[1] == 3 && record[5] == 1,
                        "Missing Chromium TLS ClientHello");
                    check(reaches.get() >= 1 && resolutions.get() >= 1 && gateway.stats().challenges() > 0,
                        "Authenticated source-pinned tunnel not exercised");
                }
                commands.writeByte(1);
                commands.flush();
                check(worker.waitFor(35, TimeUnit.SECONDS) && worker.exitValue() == 0,
                    "Dedicated browser denial probe failed");
                try (var unexpected = canary.accept()) {
                    throw new AssertionError("Direct Chromium loopback bypass");
                } catch (SocketTimeoutException expected) {}
                System.out.println("PASS: separate CEF worker, authenticated CONNECT, TLS ClientHello and loopback refusal");
            } finally {
                System.out.println("Gateway diagnostics: " + gateway.stats());
                if (worker.isAlive()) {
                    worker.descendants().forEach(ProcessHandle::destroyForcibly);
                    worker.destroyForcibly();
                    worker.waitFor(5, TimeUnit.SECONDS);
                }
            }
        }
    }

    private static void runWorker(Path runtime) throws Exception {
        // Worker receives only a synthetic loopback proxy endpoint and its
        // one-session credential through the parent-owned pipe. No secrets in
        // command line, environment, files, or diagnostic output.
        var input = new DataInputStream(System.in);
        check(input.readInt() == 0x4e575031, "Unexpected worker bootstrap");
        int proxyPort = input.readInt();
        int canaryPort = input.readInt();
        check(canaryPort >= 1024 && canaryPort <= 65535 && canaryPort != proxyPort, "Invalid canary");
        String proxyPassword = input.readUTF();
        // Must fail in the actual restricted JVM, not merely in the proxy.
        try (var direct = new Socket()) {
            try {
                direct.connect(new InetSocketAddress("127.0.0.1",canaryPort),2000);
                throw new AssertionError("WFP allowed direct worker TCP canary");
            } catch (SocketException expected) {
                System.out.println("PASS: actual worker direct TCP denied");
            }
        }
        var active = new java.util.concurrent.atomic.AtomicBoolean(true);
        var handler = new SourceCefProxy(proxyPort, proxyPassword, active::get);
        var denied = new CountDownLatch(1);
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
            check(!config.isRemoteEnabled(), "Unexpected remote CEF process mode");
            CefApp.setIsRemoteEnabled(false);
            SystemBootstrap.setLoader(config.getLoader());
            var switchesApplied = new java.util.concurrent.atomic.AtomicBoolean();
            // Explicitly verify the native callback received the intended
            // proxy and bypass-list switches before any browser is created.
            CefApp.addAppHandler(new CefAppHandlerAdapter(config.getAppArgs()) {
                @Override public void onBeforeCommandLineProcessing(String type, CefCommandLine command) {
                    super.onBeforeCommandLineProcessing(type, command);
                    if (type.isEmpty()) switchesApplied.set(
                        ("http://127.0.0.1:" + proxyPort).equals(command.getSwitchValue("proxy-server"))
                        && "<-loopback>".equals(command.getSwitchValue("proxy-bypass-list"))
                        && command.hasSwitch("disable-quic")
                        && command.hasSwitch("disable-chrome-login-prompt"));
                }
            });
            check(CefApp.startup(config.getAppArgs()), "CEF startup refused");
            var app = CefApp.getInstance(config.getAppArgs(), settings, config.getServerExe());
            CefClient client = null;
            CefRequestContext context = null;
            CefBrowser browser = null;
            String refused = "https://127.0.0.1:" + canaryPort + "/";
            try {
                // JCEF initializes asynchronously; mirror the pinned backend's
                // CefHelper.waitForInit rather than creating a context prematurely.
                var initialized = new CountDownLatch(1);
                app.onInitialization(state -> {
                    if (state == CefApp.CefAppState.INITIALIZED) initialized.countDown();
                });
                check(initialized.await(35, TimeUnit.SECONDS), "CEF initialization deadline");
                check(switchesApplied.get(), "Native proxy command-line switches not applied");
                client = app.createClient();
                context = CefRequestContext.createContext(null);
                check(context != null && !context.isGlobal(), "Missing isolated request context");
                var created = new CountDownLatch(1);
                client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
                    @Override public void onAfterCreated(CefBrowser b) { created.countDown(); }
                });
                client.addRequestHandler(handler);
                client.addLoadHandler(new CefLoadHandlerAdapter() {
                    @Override public void onLoadError(CefBrowser b, CefFrame frame, CefLoadHandler.ErrorCode code,
                            String description, String failedUrl) {
                        if (frame.isMain()) {
                            System.out.println("CEF main load error: " + code);
                            if (refused.equals(failedUrl)) denied.countDown();
                        }
                    }
                });
                var render = new CefRenderHandlerAdapter() {
                    @Override public Rectangle getViewRect(CefBrowser b) { return new Rectangle(0,0,800,600); }
                };
                browser = client.createBrowser("about:blank",
                    new CefRendering.CefRenderingWithHandler(render, new JPanel()), false, context);
                browser.createImmediately();
                check(created.await(15, TimeUnit.SECONDS), "Browser creation deadline");
                // Independently exercise the exact pinned CEF DevTools cookie API
                // using only an in-memory synthetic cookie. This is not a real
                // HTTPS page/login or a production handoff.
                var devtools = browser.getDevToolsClient();
                check(devtools != null, "Native DevTools client missing");
                String set = devtools.executeDevToolsMethod("Network.setCookie",
                    "{\"name\":\"nooir_fixture\",\"value\":\"synthetic_context_only\",\"url\":\"" + ORIGIN +
                    "/reader/page\",\"path\":\"/reader\",\"secure\":true,\"httpOnly\":true}")
                    .get(4, TimeUnit.SECONDS);
                check(set.replaceAll("\\s","").contains("\"success\":true"), "Synthetic native cookie setup failed");
                String snapshot = devtools.executeDevToolsMethod("Network.getCookies",
                    "{\"urls\":[\"" + ORIGIN + "/reader/page\"]}").get(4, TimeUnit.SECONDS);
                check(snapshot.contains("synthetic_context_only") &&
                    snapshot.replaceAll("\\s","").contains("\"httpOnly\":true") &&
                    snapshot.replaceAll("\\s","").contains("\"secure\":true") &&
                    snapshot.replaceAll("\\s","").contains("\"domain\":\"nooir-proxy-fixture.example\""), "Native scoped cookie absent");
                String other = devtools.executeDevToolsMethod("Network.getCookies",
                    "{\"urls\":[\"https://other-nooir-fixture.example/reader/page\"]}").get(4, TimeUnit.SECONDS);
                check(!other.contains("synthetic_context_only"), "Cross-host native cookie exposure");
                System.out.println("PASS: native context cookie query and cross-host refusal");
                browser.loadURL(ORIGIN + "/");
                // Parent alone observes the independently accepted TLS
                // record. It authorizes the next navigation only after that.
                check(input.readUnsignedByte() == 1, "Parent tunnel proof missing");
                check(handler.authenticatedChallengeObserved(),
                    "Native CEF never invoked the authenticated proxy callback");
                browser.loadURL(refused);
                check(denied.await(25, TimeUnit.SECONDS), "Missing denied browser navigation");
                System.out.println("PASS: dedicated native worker refused loopback bypass navigation");
            } finally {
                active.set(false);
                System.out.println("CEF proxy diagnostics: " + handler.diagnostics());
                if (browser != null) browser.close(true);
                if (client != null) client.dispose();
                if (context != null) context.dispose();
                app.dispose();
            }
    }
}
