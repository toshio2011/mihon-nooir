package dev.nooir.backend.security;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;

public final class ReviewedApkUpdateSmoke {
    private static String sha(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }

    private static ReviewedApkUpdate.Review review(String pkg, String signer, long target,
                                                    String name, String hash) {
        return new ReviewedApkUpdate.Review(pkg, 1, signer, target, name, hash);
    }

    private static void reject(Path root, Path candidate, ReviewedApkUpdate.Review review) throws Exception {
        AtomicInteger calls = new AtomicInteger();
        try (InputStream input = Files.newInputStream(candidate)) {
            try {
                ReviewedApkUpdate.verifyAndConsume(root, input, review, file -> {
                    calls.incrementAndGet();
                    return null;
                });
                throw new AssertionError("Invalid candidate accepted: " + candidate.getFileName());
            } catch (SecurityException expected) {
                if (calls.get() != 0) throw new AssertionError("Unverified callback invoked");
            }
        }
        assertEmpty(root);
    }

    private static void assertEmpty(Path root) throws Exception {
        try (var files = Files.list(root)) {
            if (files.findAny().isPresent()) throw new AssertionError("Snapshot was not cleaned up");
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createDirectory(Path.of(args[0]));
        String pkg = args[1], signer = args[2];
        Path valid = Path.of(args[3]), old = Path.of(args[4]), unsigned = Path.of(args[5]),
             wrongSigner = Path.of(args[6]), tampered = Path.of(args[7]), v2Only = Path.of(args[8]);
        for (Path accepted : new Path[]{valid, v2Only}) {
            String hash = sha(accepted);
            try (InputStream input = Files.newInputStream(accepted)) {
                String consumed = ReviewedApkUpdate.verifyAndConsume(root, input,
                        review(pkg, signer, 2, "1.6.2", hash), ReviewedApkUpdateSmoke::sha);
                if (!hash.equals(consumed)) throw new AssertionError("Consumer received different bytes");
            }
            assertEmpty(root);
        }
        reject(root, valid, review(pkg, signer, 2, "1.6.2", "0".repeat(64)));
        reject(root, valid, review(pkg + ".other", signer, 2, "1.6.2", sha(valid)));
        reject(root, valid, review(pkg, signer, 3, "1.6.2", sha(valid)));
        reject(root, valid, review(pkg, signer, 2, "1.6.3", sha(valid)));
        for (Path invalid : new Path[]{old, unsigned, wrongSigner, tampered}) {
            reject(root, invalid, review(pkg, signer, 2, "1.6.2", sha(invalid)));
        }
        for (long target : new long[]{0, 1}) {
            try {
                review(pkg, signer, target, "1.6.2", sha(valid));
                throw new AssertionError("Non-increasing target accepted");
            } catch (IllegalArgumentException expected) { }
        }
        // Consumer failure must not leave a reusable snapshot.
        try (InputStream input = Files.newInputStream(valid)) {
            try {
                ReviewedApkUpdate.verifyAndConsume(root, input, review(pkg, signer, 2, "1.6.2", sha(valid)),
                        file -> { throw new IllegalStateException("fixture consumer failure"); });
                throw new AssertionError("Consumer failure swallowed");
            } catch (IllegalStateException expected) { }
        }
        assertEmpty(root);
        System.out.println("PASS: JVM backend verifier candidate: v1/v2 and v2-only, exact consumed bytes, rejection before callback, downgrade and cleanup");
    }
}
