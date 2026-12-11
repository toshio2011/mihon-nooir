package dev.nooir.backend.security;

/*
 * New Nooir source for the pinned Suwayomi integration candidate.
 * This file retains observed cryptographic installation identity, not an
 * approval or endorsement of any repository.
 */

import com.android.apksig.ApkVerifier;
import net.dongliu.apk.parser.ApkFile;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

public final class VerifiedInstallIdentity {
    private static final long MAX_APK_BYTES = 128L * 1024 * 1024;
    private static final long MAX_JAR_BYTES = 512L * 1024 * 1024;
    private static final int MAX_RECORD_BYTES = 8192;
    private static final Set<String> KEYS = Set.of(
            "schema", "package", "versionCode", "versionName", "signerSha256", "apkSha256", "jarSha256");

    private VerifiedInstallIdentity() {}

    public record Identity(String packageName, long versionCode, String versionName,
                           String signerSha256, String apkSha256) {
        public Identity {
            packageKey(packageName);
            if (versionCode < 0 || versionName == null || versionName.isBlank()
                    || versionName.length() > 128 || !validSha(signerSha256) || !validSha(apkSha256))
                throw new IllegalArgumentException("Invalid installation identity");
            signerSha256 = signerSha256.toLowerCase(Locale.ROOT);
            apkSha256 = apkSha256.toLowerCase(Locale.ROOT);
        }
    }

    private static String packageKey(String pkg) {
        if (pkg == null || pkg.length() > 128 || !pkg.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)*"))
            throw new IllegalArgumentException("Invalid extension package");
        return pkg;
    }

    private static boolean validSha(String value) {
        return value != null && value.matches("[a-fA-F0-9]{64}");
    }

    /** Copy into a backend-owned unique directory before verifying or parsing. */
    public static void copyBounded(Path original, Path snapshot) throws Exception {
        long size = 0;
        try (InputStream in = Files.newInputStream(original);
             var out = Files.newOutputStream(snapshot, java.nio.file.StandardOpenOption.CREATE_NEW,
                     java.nio.file.StandardOpenOption.WRITE)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) {
                size += n;
                if (size > MAX_APK_BYTES) throw new SecurityException("APK exceeds verification limit");
                out.write(buffer, 0, n);
            }
        }
        if (size == 0) throw new SecurityException("Empty APK");
    }

    public static Identity inspect(Path snapshot) throws Exception {
        String hash = sha(snapshot, MAX_APK_BYTES);
        var result = new ApkVerifier.Builder(snapshot.toFile()).build().verify();
        if (!result.isVerified() || result.getSignerCertificates().size() != 1)
            throw new SecurityException("Unverified or ambiguous APK signer");
        String signer = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(result.getSignerCertificates().get(0).getEncoded()));
        try (var apk = new ApkFile(snapshot.toFile())) {
            var meta = apk.getApkMeta();
            if (meta.getVersionCode() == null) throw new SecurityException("Missing APK version");
            return new Identity(meta.getPackageName(), meta.getVersionCode().longValue(),
                    meta.getVersionName(), signer, hash);
        }
    }

    /** A legacy install or a failed record is never inferred to be verified. */
    public static Optional<Identity> readMatching(Path root, String pkg, long version,
                                                   String versionName, Path installedJar) {
        try {
            Path path = recordPath(root, pkg);
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
            byte[] data;
            try (var in = Files.newInputStream(path)) {
                data = in.readNBytes(MAX_RECORD_BYTES + 1);
            }
            if (data.length > MAX_RECORD_BYTES) return Optional.empty();
            Properties p = new Properties();
            p.load(new java.io.ByteArrayInputStream(data));
            if (!p.stringPropertyNames().equals(KEYS) || !"1".equals(p.getProperty("schema")))
                return Optional.empty();
            Identity identity = new Identity(p.getProperty("package"),
                    Long.parseLong(p.getProperty("versionCode")), p.getProperty("versionName"),
                    p.getProperty("signerSha256"), p.getProperty("apkSha256"));
            if (!pkg.equals(identity.packageName()) || version != identity.versionCode()
                    || !Objects.equals(versionName, identity.versionName())
                    || !sha(installedJar, MAX_JAR_BYTES).equals(p.getProperty("jarSha256")))
                return Optional.empty();
            return Optional.of(identity);
        } catch (Exception invalid) {
            return Optional.empty();
        }
    }

    /** Call before a new installation, never delete an installed package's record on a failed review. */
    public static void forget(Path root, String pkg) throws Exception {
        Files.deleteIfExists(recordPath(root, pkg));
    }

    /** Call only after verified APK conversion and successful database commit. */
    public static void record(Path root, Identity identity, Path installedJar) throws Exception {
        String jarSha = sha(installedJar, MAX_JAR_BYTES);
        Files.createDirectories(root);
        Path target = recordPath(root, identity.packageName());
        Path temp = Files.createTempFile(root, "record-", ".tmp");
        try {
            Properties p = new Properties();
            p.setProperty("schema", "1");
            p.setProperty("package", identity.packageName());
            p.setProperty("versionCode", Long.toString(identity.versionCode()));
            p.setProperty("versionName", identity.versionName());
            p.setProperty("signerSha256", identity.signerSha256());
            p.setProperty("apkSha256", identity.apkSha256());
            p.setProperty("jarSha256", jarSha);
            try (var out = Files.newOutputStream(temp)) {
                p.store(out, "Observed APK provenance; not repository approval");
            }
            if (Files.size(temp) > MAX_RECORD_BYTES) throw new SecurityException("Record too large");
            try (var channel = java.nio.channels.FileChannel.open(temp, java.nio.file.StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static Path recordPath(Path root, String pkg) throws Exception {
        String key = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(packageKey(pkg).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return root.resolve(key + ".properties");
    }

    private static String sha(Path file, long limit) throws Exception {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new SecurityException("Not a regular file");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long size = 0;
        try (var in = Files.newInputStream(file)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) {
                size += n;
                if (size > limit) throw new SecurityException("File exceeds verification limit");
                digest.update(buffer, 0, n);
            }
        }
        if (size == 0) throw new SecurityException("Empty artifact");
        return HexFormat.of().formatHex(digest.digest());
    }
}
