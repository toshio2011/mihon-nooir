package dev.nooir.backend.security;

import com.android.apksig.ApkVerifier;
import net.dongliu.apk.parser.ApkFile;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Backend integration candidate, not yet called by the pinned server installer.
 * The caller must hold the package mutation lock, provide independently retained
 * installed signer/version and the explicitly reviewed target, and use a
 * backend-owned private directory. Never derive installed trust from a catalog.
 */
public final class ReviewedApkUpdate {
    private static final long MAX_BYTES = 128L * 1024 * 1024;

    private ReviewedApkUpdate() {}

    public record Review(String packageName, long installedVersion,
                         String installedSignerSha256, long targetVersion,
                         String targetVersionName, String reviewedApkSha256) {
        public Review {
            Objects.requireNonNull(packageName);
            Objects.requireNonNull(targetVersionName);
            if (packageName.isBlank() || targetVersionName.isBlank()
                    || installedVersion < 0 || targetVersion <= installedVersion
                    || !isSha256(installedSignerSha256) || !isSha256(reviewedApkSha256)) {
                throw new IllegalArgumentException("Incomplete or non-increasing update review");
            }
        }
    }

    @FunctionalInterface
    public interface VerifiedAction<T> {
        // Consume only this owned file synchronously; do not re-download.
        T run(Path verifiedSnapshot) throws Exception;
    }

    public static <T> T verifyAndConsume(Path privateRoot, InputStream candidate,
                                         Review review, VerifiedAction<T> action) throws Exception {
        Objects.requireNonNull(candidate);
        Objects.requireNonNull(review);
        Objects.requireNonNull(action);
        Path directory = Files.createTempDirectory(privateRoot, "nooir-reviewed-apk-");
        Path snapshot = directory.resolve("candidate.apk");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long size = 0;
            try (var out = Files.newOutputStream(snapshot)) {
                byte[] buffer = new byte[64 * 1024];
                int n;
                while ((n = candidate.read(buffer)) != -1) {
                    if (n == 0) continue;
                    size += n;
                    if (size > MAX_BYTES) throw new SecurityException("APK size limit exceeded");
                    digest.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                }
            }
            if (size == 0 || !hex(digest.digest()).equalsIgnoreCase(review.reviewedApkSha256())) {
                throw new SecurityException("Reviewed APK checksum mismatch");
            }
            var verified = new ApkVerifier.Builder(snapshot.toFile()).build().verify();
            if (!verified.isVerified() || verified.getSignerCertificates().size() != 1) {
                throw new SecurityException("APK signature verification failed");
            }
            var cert = verified.getSignerCertificates().get(0);
            String signer = hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
            if (!signer.equalsIgnoreCase(review.installedSignerSha256())) {
                throw new SecurityException("APK signer continuity failed");
            }
            try (var apk = new ApkFile(snapshot.toFile())) {
                var meta = apk.getApkMeta();
                if (!review.packageName().equals(meta.getPackageName())
                        || meta.getVersionCode() == null
                        || meta.getVersionCode().longValue() != review.targetVersion()
                        || !review.targetVersionName().equals(meta.getVersionName())) {
                    throw new SecurityException("APK package or version mismatch");
                }
            }
            // The same private, verified file is handed to the future installer.
            return action.run(snapshot);
        } finally {
            Files.deleteIfExists(snapshot);
            Files.deleteIfExists(directory);
        }
    }

    private static boolean isSha256(String value) {
        return value != null && value.matches("[a-fA-F0-9]{64}");
    }

    private static String hex(byte[] value) {
        return HexFormat.of().formatHex(value);
    }
}
