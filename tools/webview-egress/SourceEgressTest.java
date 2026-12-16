package nooir.webview.egress;

import java.io.IOException;
import java.net.InetAddress;
import java.util.concurrent.atomic.AtomicInteger;

public final class SourceEgressTest {
    interface Attempt { void run() throws Exception; }
    static void check(boolean condition) {
        if (!condition) throw new AssertionError("Egress policy assertion");
    }
    static void reject(Attempt attempt) throws Exception {
        try { attempt.run(); } catch (IOException | IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    static InetAddress ip(String value) throws IOException {
        return InetAddress.getByName(value); // numeric test inputs only
    }
    public static void main(String[] args) throws Exception {
        AtomicInteger calls = new AtomicInteger();
        SourceEgress policy = new SourceEgress("https://source.example:443", host -> {
            check(host.equals("source.example"));
            calls.incrementAndGet();
            return new InetAddress[]{ip("93.184.216.34")};
        });
        var first = policy.authorize("https://SOURCE.example/chapter?x=1");
        check(!first.isUnresolved() && first.getAddress().equals(ip("93.184.216.34"))
                && first.getPort() == 443 && calls.get() == 1);
        for (String value : new String[]{
                "http://source.example/", "https://source.example:444/", "https://source.example.evil/",
                "https://evil.example/", "https://source.example@evil.example/", "https://source.example./",
                "https://source.example:0443/", "https://source.example:/", "https://source.example\\evil/",
                "https://127.0.0.1/", "https://2130706433/", "https://[::1]/",
                "file:///secret", "data:text/plain,hello", "https://source.example/%0a\n"}) {
            reject(() -> policy.authorize(value));
        }
        check(calls.get() == 1); // origin denied before DNS
        for (String address : new String[]{
                "0.1.2.3","10.0.0.1","100.64.0.1","100.127.255.254","127.1.2.3",
                "169.254.169.254","172.16.0.1","172.31.255.254","192.0.0.1",
                "192.0.2.1","192.88.99.1","192.168.1.1","198.18.0.1","198.19.0.1",
                "198.51.100.1","203.0.113.1","224.0.0.1","240.0.0.1","255.255.255.255",
                "::1","fc00::1","2001:4860:4860::8888","::ffff:127.0.0.1"}) {
            SourceEgress denied = new SourceEgress("https://source.example", h -> new InetAddress[]{
                    ip("93.184.216.34"), ip(address)});
            reject(() -> denied.authorize("https://source.example/"));
        }
        reject(() -> new SourceEgress("https://source.example/path", h -> new InetAddress[0]));
        reject(() -> new SourceEgress("https://source.example", h -> new InetAddress[0])
                .authorize("https://source.example/"));
        reject(() -> new SourceEgress("https://source.example", h -> { throw new IOException("DNS failed"); })
                .authorize("https://source.example/"));
        reject(() -> new SourceEgress("https://source.example", h -> new InetAddress[33])
                .authorize("https://source.example/"));
        reject(() -> new SourceEgress("https://source.example", h -> new InetAddress[]{null})
                .authorize("https://source.example/"));
        AtomicInteger rebind = new AtomicInteger();
        SourceEgress changing = new SourceEgress("https://source.example", h -> new InetAddress[]{
                ip(rebind.getAndIncrement() == 0 ? "93.184.216.34" : "127.0.0.1")});
        var pinned = changing.authorize("https://source.example/");
        reject(() -> changing.authorize("https://source.example/"));
        check(pinned.getAddress().equals(ip("93.184.216.34")) && rebind.get() == 2);
        // A stuck native resolver must not hold the caller indefinitely.
        var started = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        SourceEgress slow = new SourceEgress("https://source.example", h -> {
            started.countDown();
            // Model native resolution ignoring interrupt until the OS returns.
            while (release.getCount() != 0) {
                try { release.await(); } catch (InterruptedException ignored) {}
            }
            return new InetAddress[]{ip("93.184.216.34")};
        }, 250);
        try {
            long before = System.nanoTime();
            reject(() -> slow.authorize("https://source.example/"));
            check(started.getCount() == 0);
            check(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-before) < 2000);
        } finally {
            release.countDown();
        }
        System.out.println("PASS: exact HTTPS origin, pre-DNS rejection, mixed DNS rejection and numeric pinning");
    }
}
