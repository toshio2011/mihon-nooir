package nooir.webview.egress;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

public final class SourceConnectGatewayTest {
    static void check(boolean value) { if (!value) throw new AssertionError("Gateway check failed"); }
    static String readHeader(Socket socket) throws IOException {
        var in = socket.getInputStream();
        var bytes = new java.io.ByteArrayOutputStream();
        int end = 0;
        while (bytes.size() < 4096) {
            int b = in.read();
            if (b < 0) throw new IOException("Premature EOF");
            bytes.write(b); end = (end << 8) | b;
            if (end == 0x0d0a0d0a) return bytes.toString(StandardCharsets.US_ASCII);
        }
        throw new IOException("Header too long");
    }
    static Socket request(SourceConnectGateway gateway, String authority, String auth, String extra)
            throws IOException {
        Socket socket = new Socket(InetAddress.getByName("127.0.0.1"),gateway.port());
        socket.setSoTimeout(5000);
        String header = "CONNECT " + authority + " HTTP/1.1\r\nHost: " + authority + "\r\n"
                + (auth == null ? "" : "Proxy-Authorization: " + auth + "\r\n") + extra + "\r\n";
        socket.getOutputStream().write(header.getBytes(StandardCharsets.US_ASCII));
        return socket;
    }
    public static void main(String[] args) throws Exception {
        AtomicInteger hits = new AtomicInteger();
        try (ServerSocket echo = new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
             SourceConnectGateway gateway = new SourceConnectGateway("https://source.example", url -> {
                 check(url.equals("https://source.example:443/"));
                 hits.incrementAndGet();
                 return new Socket(InetAddress.getByName("127.0.0.1"),echo.getLocalPort());
             })) {
            String auth = "Basic " + Base64.getEncoder().encodeToString(
                    (gateway.username()+":"+gateway.password()).getBytes(StandardCharsets.US_ASCII));
            try (Socket s = request(gateway,"source.example:443",null,"")) {
                String challenge = readHeader(s);
                check(challenge.startsWith("HTTP/1.1 407") && challenge.contains("Content-Length: 0\r\n"));
            }
            try (Socket s = request(gateway,"source.example:443","Basic wrong","")) {
                check(readHeader(s).startsWith("HTTP/1.1 407"));
            }
            for (String denied : new String[]{"127.0.0.1:443","evil.example:443","source.example:444"}) {
                try (Socket s = request(gateway,denied,auth,"")) {
                    check(readHeader(s).startsWith("HTTP/1.1 403"));
                }
            }
            try (Socket s = request(gateway,"source.example:443",auth,"Content-Length: 1\r\n")) {
                check(readHeader(s).startsWith("HTTP/1.1 400"));
            }
            try (Socket s = request(gateway,"source.example:443",auth,"Proxy-Authorization: "+auth+"\r\n")) {
                check(readHeader(s).startsWith("HTTP/1.1 400"));
            }
            try (Socket s = request(gateway,"evil.example:443",null,"")) {
                check(readHeader(s).startsWith("HTTP/1.1 403"));
            }
            check(hits.get()==0);
            check(gateway.stats().challenges()==2 && gateway.stats().denied()==4 && gateway.stats().malformed()==2);
            try (Socket s = request(gateway,"source.example:443",auth,"");
                 Socket remote = echo.accept()) {
                remote.setSoTimeout(5000);
                check(readHeader(s).startsWith("HTTP/1.1 200"));
                byte[] marker = new byte[]{22,3,3,0,4,1,2,3,4};
                s.getOutputStream().write(marker);
                check(java.util.Arrays.equals(marker,remote.getInputStream().readNBytes(marker.length)));
                remote.getOutputStream().write(marker);
                check(java.util.Arrays.equals(marker,s.getInputStream().readNBytes(marker.length)));
                check(hits.get()==1);
            }
        }
        // Expiry closes both sides of a live tunnel and the listener,
        // rather than just rejecting the next request.
        try (ServerSocket echo = new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
             SourceConnectGateway gateway = new SourceConnectGateway("https://source.example",
                     url -> new Socket(InetAddress.getByName("127.0.0.1"),echo.getLocalPort()), 2000)) {
            echo.setSoTimeout(5000);
            String auth = "Basic " + Base64.getEncoder().encodeToString(
                    (gateway.username()+":"+gateway.password()).getBytes(StandardCharsets.US_ASCII));
            try (Socket client = request(gateway,"source.example:443",auth,"");
                 Socket remote = echo.accept()) {
                remote.setSoTimeout(5000);
                check(readHeader(client).startsWith("HTTP/1.1 200"));
                check(client.getInputStream().read() == -1);
                check(remote.getInputStream().read() == -1);
                try (Socket unexpected = new Socket()) {
                    try {
                        unexpected.connect(new java.net.InetSocketAddress("127.0.0.1",gateway.port()), 1000);
                        throw new AssertionError("Expired listener accepted a connection");
                    } catch (java.net.ConnectException expected) {}
                }
            }
        }
        System.out.println("PASS: real loopback CONNECT authentication, authority refusal, header rejection and opaque duplex relay");
    }
}
