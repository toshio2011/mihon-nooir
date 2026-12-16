package nooir.webview.egress;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.Proxy;
import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.*;

/**
 * Candidate transport primitive for an owned source session.
 * Not a browser sandbox: the browser must be prevented from bypassing this
 * connector before production activation. IPv6 and cross-origin requests
 * are deliberately unsupported in this first policy.
 */
public final class SourceEgress {
    @FunctionalInterface
    interface Resolver {
        InetAddress[] resolve(String host) throws IOException;
    }

    // Native DNS can ignore interruption. A process-wide bounded, no-queue
    // executor prevents timed-out lookups from growing without limit.
    private static final ExecutorService DNS = new ThreadPoolExecutor(
            0, 4, 30, TimeUnit.SECONDS, new SynchronousQueue<>(), runnable -> {
                Thread thread = new Thread(runnable, "nooir-source-dns");
                thread.setDaemon(true);
                return thread;
            });
    private final long dnsTimeoutMillis;
    private final String host;
    private final Resolver resolver;

    public SourceEgress(String selectedSourceOrigin) {
        this(selectedSourceOrigin, InetAddress::getAllByName);
    }

    SourceEgress(String selectedSourceOrigin, Resolver resolver) {
        this(selectedSourceOrigin, resolver, 3000);
    }

    SourceEgress(String selectedSourceOrigin, Resolver resolver, long dnsTimeoutMillis) {
        if (dnsTimeoutMillis <= 0 || dnsTimeoutMillis > 3000)
            throw new IllegalArgumentException("Invalid DNS deadline");
        this.dnsTimeoutMillis = dnsTimeoutMillis;
        URI origin = parse(selectedSourceOrigin);
        if (origin.getRawQuery() != null || origin.getRawFragment() != null
                || !(origin.getRawPath().isEmpty() || origin.getRawPath().equals("/"))) {
            throw new IllegalArgumentException("Expected source origin only");
        }
        this.host = hostOf(origin);
        this.resolver = Objects.requireNonNull(resolver);
    }

    private static URI parse(String value) {
        if (value == null || value.isEmpty() || value.length() > 2048
                || value.chars().anyMatch(c -> c <= 32 || c >= 127 || c == 92)) {
            throw new IllegalArgumentException("Invalid HTTPS URL");
        }
        URI uri = URI.create(value);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.isOpaque()
                || uri.getRawUserInfo() != null || uri.getHost() == null
                || (uri.getPort() != -1 && uri.getPort() != 443)) {
            throw new IllegalArgumentException("Expected HTTPS DNS host on port 443");
        }
        String raw = uri.getRawAuthority();
        if (!(raw.equalsIgnoreCase(uri.getHost()) || raw.equalsIgnoreCase(uri.getHost() + ":443"))) {
            throw new IllegalArgumentException("Noncanonical authority");
        }
        return uri;
    }

    private static String hostOf(URI uri) {
        String h = uri.getHost().toLowerCase(Locale.ROOT);
        if (h.length() > 253 || !h.contains(".") || h.endsWith(".")
                || !h.substring(h.lastIndexOf('.') + 1).matches("[a-z][a-z0-9-]*")) {
            throw new IllegalArgumentException("Expected qualified DNS name");
        }
        for (String label : h.split("\\.", -1)) {
            if (!label.matches("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")) {
                throw new IllegalArgumentException("Invalid DNS label");
            }
        }
        return h;
    }

    static boolean publicIpv4(InetAddress address) {
        if (!(address instanceof Inet4Address)) return false;
        byte[] bytes = address.getAddress();
        int a = bytes[0] & 255, b = bytes[1] & 255, c = bytes[2] & 255;
        return !(a == 0 || a == 10 || a == 127 || a >= 224
                || (a == 100 && b >= 64 && b <= 127)
                || (a == 169 && b == 254) || (a == 172 && b >= 16 && b <= 31)
                || (a == 192 && (b == 0 || b == 168 || (b == 88 && c == 99)))
                || (a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100)))
                || (a == 203 && b == 0 && c == 113));
    }

    /** Resolve once, validate every answer, then return a numeric address.
     * No hostname-based connect, retry, redirect or private-address fallback. */
    InetSocketAddress authorize(String requestUrl) throws IOException {
        URI request = parse(requestUrl);
        if (!host.equals(hostOf(request))) throw new IOException("Source origin denied");
        Future<InetAddress[]> lookup;
        try {
            lookup = DNS.submit(() -> resolver.resolve(host));
        } catch (RejectedExecutionException saturated) {
            throw new IOException("DNS capacity exhausted");
        }
        InetAddress[] answers;
        try {
            answers = lookup.get(dnsTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("DNS interrupted");
        } catch (TimeoutException | ExecutionException failed) {
            throw new IOException("DNS unavailable");
        } finally {
            lookup.cancel(true);
        }
        if (answers == null || answers.length == 0 || answers.length > 32) {
            throw new IOException("No bounded DNS answer");
        }
        for (InetAddress answer : answers) {
            if (!publicIpv4(answer)) throw new IOException("Non-public or unsupported DNS answer");
        }
        return new InetSocketAddress(answers[0], 443);
    }

    /** The caller retains the original hostname for TLS/SNI and certificate
     * verification. This raw TCP socket is not permission to send plaintext. */
    public Socket connect(String requestUrl) throws IOException {
        InetSocketAddress pinned = authorize(requestUrl);
        Socket socket = new Socket(Proxy.NO_PROXY);
        try {
            socket.connect(pinned, 5000);
            socket.setSoTimeout(15000);
            return socket;
        } catch (IOException | RuntimeException failure) {
            try { socket.close(); } catch (IOException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }
}
