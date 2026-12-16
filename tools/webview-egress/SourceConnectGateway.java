package nooir.webview.egress;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Single-source loopback CONNECT gateway. TLS stays end-to-end with the browser.
 * Not a sandbox: OS/browser egress bypass prevention is a separate release gate.
 */
public final class SourceConnectGateway implements AutoCloseable {
    @FunctionalInterface interface Connector { Socket connect(String url) throws IOException; }
    private final Connector connector;
    private final ServerSocket server;
    private final ExecutorService tasks = Executors.newVirtualThreadPerTaskExecutor();
    private final ScheduledExecutorService expiry = Executors.newSingleThreadScheduledExecutor();
    private final Semaphore slots = new Semaphore(4);
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final String password;
    private final byte[] authorization;
    private final String authority;
    private final AtomicInteger accepted = new AtomicInteger();
    private final AtomicInteger malformed = new AtomicInteger();
    private final AtomicInteger challenges = new AtomicInteger();
    private final AtomicInteger denied = new AtomicInteger();
    private final AtomicInteger tunnels = new AtomicInteger();
    private final AtomicInteger failures = new AtomicInteger();

    // Diagnostics contain counters only: no addresses, headers or credentials.
    public record Stats(int accepted, int malformed, int challenges, int denied, int tunnels, int failures) {}
    public Stats stats() { return new Stats(accepted.get(), malformed.get(), challenges.get(),
            denied.get(), tunnels.get(), failures.get()); }

    public SourceConnectGateway(String origin) throws IOException {
        this(origin, new SourceEgress(origin)::connect);
    }

    SourceConnectGateway(String origin, Connector connector) throws IOException {
        this(origin, connector, TimeUnit.MINUTES.toMillis(10));
    }

    SourceConnectGateway(String origin, Connector connector, long lifetimeMillis) throws IOException {
        if (lifetimeMillis <= 0 || lifetimeMillis > TimeUnit.MINUTES.toMillis(10))
            throw new IllegalArgumentException("Invalid gateway lifetime");
        // Reuse the strict origin parser even with an injected test connector.
        new SourceEgress(origin);
        authority = java.net.URI.create(origin).getHost().toLowerCase(Locale.ROOT) + ":443";
        this.connector = java.util.Objects.requireNonNull(connector);
        byte[] entropy = new byte[32];
        new SecureRandom().nextBytes(entropy);
        password = HexFormat.of().formatHex(entropy);
        authorization = ("Basic " + Base64.getEncoder().encodeToString(
                ("nooir:" + password).getBytes(StandardCharsets.US_ASCII)))
                .getBytes(StandardCharsets.US_ASCII);
        server = new ServerSocket();
        try {
            server.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}), 0), 8);
            expiry.schedule(this::close, lifetimeMillis, TimeUnit.MILLISECONDS);
            tasks.submit(this::accept);
        } catch (IOException | RuntimeException e) {
            close();
            throw e;
        }
    }

    public int port() { return server.getLocalPort(); }
    public boolean isOpen() { return !closed.get(); }
    public String username() { return "nooir"; }
    public String password() { return password; }

    private synchronized boolean own(Socket socket) {
        if (closed.get()) { closeSocket(socket); return false; }
        sockets.add(socket);
        return true;
    }

    private void accept() {
        while (!closed.get()) {
            try {
                Socket client = server.accept();
                accepted.incrementAndGet();
                if (!slots.tryAcquire()) { closeSocket(client); continue; }
                if (!own(client)) { slots.release(); continue; }
                try {
                    tasks.submit(() -> {
                        try { handle(client); }
                        finally { sockets.remove(client); closeSocket(client); slots.release(); }
                    });
                } catch (RuntimeException rejected) {
                    sockets.remove(client); closeSocket(client); slots.release();
                }
            } catch (IOException e) {
                if (!closed.get()) close();
            }
        }
    }

    // Read precisely the header, never buffer past CONNECT into TLS bytes.
    private static String header(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int end = 0;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (bytes.size() < 8192 && System.nanoTime() < deadline) {
            int b = input.read();
            if (b < 0 || (b < 32 && b != 13 && b != 10) || b >= 127)
                throw new IOException("Malformed CONNECT header");
            bytes.write(b);
            end = (end << 8) | b;
            if (end == 0x0d0a0d0a) return bytes.toString(StandardCharsets.US_ASCII);
        }
        throw new IOException("CONNECT header limit");
    }

    private static void reply(Socket socket, String status, String extra) throws IOException {
        OutputStream out = socket.getOutputStream();
        out.write(("HTTP/1.1 " + status + "\r\n" + extra + "\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private void handle(Socket client) {
        Socket upstream = null;
        boolean established = false;
        try {
            client.setSoTimeout(1000);
            String[] lines = header(client.getInputStream()).split("\r\n");
            if (lines.length < 1 || lines.length > 64) throw new IOException("Header count");
            String[] request = lines[0].split(" ", -1);
            String supplied = null, host = null;
            boolean invalid = false;
            for (int i=1; i<lines.length; i++) {
                int split = lines[i].indexOf(':');
                if (split < 1) { invalid = true; break; }
                String name = lines[i].substring(0, split).toLowerCase(Locale.ROOT);
                String value = lines[i].substring(split+1).trim();
                if (!name.matches("[a-z0-9-]+") || value.chars().anyMatch(ch -> ch < 32)) {
                    invalid = true; break;
                }
                switch (name) {
                    case "proxy-authorization" -> { if (supplied != null) invalid = true; supplied = value; }
                    case "host" -> { if (host != null) invalid = true; host = value; }
                    case "content-length", "transfer-encoding" -> invalid = true;
                    default -> { /* ignored, never forwarded */ }
                }
            }
            if (invalid || request.length != 3 || !request[0].equals("CONNECT")
                    || !request[2].equals("HTTP/1.1")) {
                malformed.incrementAndGet();
                reply(client, "400 Bad Request", "Content-Length: 0\r\nConnection: close\r\n"); return;
            }
            if (!authority.equalsIgnoreCase(request[1]) || !authority.equalsIgnoreCase(host)) {
                denied.incrementAndGet();
                reply(client, "403 Forbidden", "Content-Length: 0\r\nConnection: close\r\n"); return;
            }
            if (supplied == null || !MessageDigest.isEqual(authorization,
                    supplied.getBytes(StandardCharsets.US_ASCII))) {
                challenges.incrementAndGet();
                reply(client, "407 Proxy Authentication Required",
                        "Proxy-Authenticate: Basic realm=\"Nooir source\"\r\nContent-Length: 0\r\nConnection: close\r\n");
                return;
            }
            // SourceEgress resolves and pins the destination; no proxy DNS or fallback.
            upstream = connector.connect("https://" + authority + "/");
            if (!own(upstream)) return;
            client.setSoTimeout(15000);
            upstream.setSoTimeout(15000);
            reply(client, "200 Connection Established", "");
            established = true;
            tunnels.incrementAndGet();
            Socket remote = upstream;
            // Closing either direction closes both; no unbounded buffered queue.
            tasks.submit(() -> relay(client, remote));
            relay(remote, client);
        } catch (IOException | RuntimeException failure) {
            if (!established) {
                failures.incrementAndGet();
                try { reply(client, "502 Bad Gateway", "Content-Length: 0\r\nConnection: close\r\n"); }
                catch (IOException ignored) { /* already closed */ }
            }
        } finally {
            if (upstream != null) { sockets.remove(upstream); closeSocket(upstream); }
        }
    }

    private static void relay(Socket from, Socket to) {
        try {
            byte[] buffer = new byte[16384];
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            int n;
            while ((n=in.read(buffer)) >= 0) { out.write(buffer,0,n); out.flush(); }
        } catch (IOException ignored) {
            // No credential, URL or tunneled data logging.
        } finally { closeSocket(from); closeSocket(to); }
    }

    private static void closeSocket(Socket socket) {
        try { socket.close(); } catch (IOException ignored) {}
    }

    @Override public synchronized void close() {
        if (!closed.compareAndSet(false,true)) return;
        try { server.close(); } catch (IOException ignored) {}
        for (Socket socket : sockets) closeSocket(socket);
        expiry.shutdownNow();
        tasks.shutdownNow();
    }
}
