package dev.nooir.backend.security;

import java.nio.file.Files;
import java.nio.file.Path;

public final class VerifiedInstallIdentitySmoke {
    public static void main(String[] args) throws Exception {
        Path temp = Files.createTempDirectory("nooir-provenance-smoke-");
        Path root = temp.resolve("records"), jar = temp.resolve("fixture.jar");
        Files.writeString(jar, "original synthetic JAR bytes");
        var id = new VerifiedInstallIdentity.Identity("dev.nooir.fixture", 1, "1.6.1",
                "a".repeat(64), "b".repeat(64));
        if (VerifiedInstallIdentity.readMatching(root, id.packageName(), 1, "1.6.1", jar).isPresent())
            throw new AssertionError("Legacy install inferred to be verified");
        VerifiedInstallIdentity.record(root, id, jar);
        if (!VerifiedInstallIdentity.readMatching(root, id.packageName(), 1, "1.6.1", jar).orElseThrow().equals(id))
            throw new AssertionError("Persistent identity mismatch");
        if (VerifiedInstallIdentity.readMatching(root, id.packageName(), 2, "1.6.2", jar).isPresent()
                || VerifiedInstallIdentity.readMatching(root, "dev.nooir.other", 1, "1.6.1", jar).isPresent())
            throw new AssertionError("Stale identity accepted");
        Files.writeString(jar, "different synthetic JAR bytes");
        if (VerifiedInstallIdentity.readMatching(root, id.packageName(), 1, "1.6.1", jar).isPresent())
            throw new AssertionError("Modified JAR accepted");
        Files.writeString(jar, "original synthetic JAR bytes");
        Path record;
        try (var paths = Files.list(root)) { record = paths.findFirst().orElseThrow(); }
        Files.writeString(record, "schema=999\n");
        if (VerifiedInstallIdentity.readMatching(root, id.packageName(), 1, "1.6.1", jar).isPresent())
            throw new AssertionError("Malformed record accepted");
        VerifiedInstallIdentity.record(root, id, jar);
        VerifiedInstallIdentity.forget(root, id.packageName());
        if (VerifiedInstallIdentity.readMatching(root, id.packageName(), 1, "1.6.1", jar).isPresent())
            throw new AssertionError("Forgotten identity accepted");
        try {
            VerifiedInstallIdentity.forget(root, "../escape");
            throw new AssertionError("Invalid package path accepted");
        } catch (IllegalArgumentException expected) { }
        System.out.println("PASS: persisted identity, legacy/stale/tampered/malformed rejection and safe record path");
    }
}
