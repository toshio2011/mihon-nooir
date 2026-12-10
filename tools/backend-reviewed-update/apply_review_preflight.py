#!/usr/bin/env python3
"""Reconstruct backend-side read-only review on the pinned provenance candidate."""
import pathlib
import subprocess
import sys

UPSTREAM = "40bc5da57820324ed0ae724cbbc020cc4673b594"
EXT = "server/src/main/kotlin/suwayomi/tachidesk/manga/impl/extension/Extension.kt"
MUT = "server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/ExtensionMutation.kt"
EXPECTED = {EXT: "5495211b4bb82bfdd87564849d94e3f0ce7f2f90",
            MUT: "b81619319e6165c35d98a4e66268bc12013058d4"}

def replace_once(s, old, new):
    if s.count(old) != 1:
        raise ValueError("Anchor mismatch: " + old)
    return s.replace(old, new)

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Pass a clean disposable pinned upstream checkout")
    root = pathlib.Path(sys.argv[1]).resolve(strict=True)
    here = pathlib.Path(__file__).resolve().parent
    def git(*args):
        return subprocess.check_output(["git", "-C", str(root), *args], text=True).strip()
    if git("rev-parse", "HEAD") != UPSTREAM or git("status", "--porcelain"):
        raise SystemExit("Unexpected source checkout")
    for path, blob in EXPECTED.items():
        if git("hash-object", path) != blob:
            raise SystemExit("Unexpected source blob " + path)
    subprocess.run([sys.executable, str(here.parent / "backend-install-provenance/apply_install_provenance.py"), str(root)], check=True)
    p = root / EXT
    s = p.read_text(encoding="utf-8")
    s = replace_once(s, "import java.nio.file.Files\n",
        "import java.nio.file.Files\nimport java.net.URI\n")
    # Keep synchronous REST callers compatible. Refuse concurrent removal
    # rather than blocking a request thread or taking a second coroutine lock.
    s = replace_once(s, """    fun uninstallExtension(pkgName: String) {
        logger.debug { "Uninstalling $pkgName" }
""", """    fun uninstallExtension(pkgName: String) {
        check(installMutationMutex.tryLock()) { "Another extension operation is active" }
        try {
            uninstallLocked(pkgName)
        } finally {
            installMutationMutex.unlock()
        }
    }

    private fun uninstallLocked(pkgName: String) {
        logger.debug { "Uninstalling $pkgName" }
""")
    # Remove a stale record only after uninstall has committed. A failed cleanup
    # cannot confer trust: matching also requires a currently installed row/JAR.
    s = replace_once(s, """            tryToDeleteFile(getJarPath(extensionRecord))
        }
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun updateExtension""", """            tryToDeleteFile(getJarPath(extensionRecord))
        }
        try {
            VerifiedInstallIdentity.forget(Path(applicationDirs.extensionsRoot) / ".nooir-verified-install", pkgName)
        } catch (e: Exception) {
            logger.warn(e) { "Could not remove old installation provenance" }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun updateExtension""")
    anchor = "    suspend fun getExtensionIcon(pkgName: String): Pair<InputStream, String> {"
    review = '''    /**
     * A review is evidence, not an install token. The future executor must
     * revalidate all fields and consume one private verified snapshot.
     */
    data class ReviewedUpdate(
        val pkgName: String,
        val repository: String,
        val installedVersionCode: String,
        val installedVersionName: String,
        val installedSignerSha256: String,
        val installedApkSha256: String,
        val targetVersionCode: String,
        val targetVersionName: String,
        val targetApkSha256: String,
        val targetSignerSha256: String,
    )

    private data class InstalledReviewState(
        val repository: String,
        val versionCode: Long,
        val versionName: String,
        val jar: Path,
    )

    private fun installedReviewState(pkgName: String): InstalledReviewState =
        transaction {
            val row = ExtensionTable.selectAll().where { ExtensionTable.pkgName eq pkgName }.single()
            check(row[ExtensionTable.isInstalled] && row[ExtensionTable.hasUpdate] &&
                !row[ExtensionTable.isObsolete]) { "No current installed update target" }
            val repository = checkNotNull(row[ExtensionTable.storeIndexUrl]) { "No installed repository binding" }
            InstalledReviewState(repository, row[ExtensionTable.versionCode],
                row[ExtensionTable.versionName], getJarPath(row))
        }

    @OptIn(ExperimentalPathApi::class)
    suspend fun reviewExtensionUpdate(pkgName: String): ReviewedUpdate = installMutationMutex.withLock {
        val installed = installedReviewState(pkgName)
        val provenanceRoot = Path(applicationDirs.extensionsRoot) / ".nooir-verified-install"
        val original = VerifiedInstallIdentity.readMatching(provenanceRoot, pkgName, installed.versionCode,
            installed.versionName, installed.jar).orElseThrow {
                IllegalStateException("Installed APK provenance is unavailable; update cannot be reviewed")
            }
        val target = checkNotNull(ExtensionsList.updateMap[pkgName]) { "Refresh the catalog and review again" }
        check(target.pkgName == pkgName && target.storeIndexUrl == installed.repository &&
            target.versionCode > installed.versionCode && target.versionCode <= Int.MAX_VALUE.toLong()) {
            "Catalog target does not match the installed package or repository"
        }
        // No JAR-only update review, redirects, plain HTTP, credentials or alternate ports.
        // Do not accept an arbitrary URL from the caller.
        val url = URI(target.apkUrl)
        require(url.scheme == "https" && !url.host.isNullOrBlank() && url.rawUserInfo == null &&
            url.rawFragment == null && (url.port == -1 || url.port == 443)) {
            "APK update URL requires review"
        }
        val tempRoot = Path(applicationDirs.tempRoot).createDirectories()
        val directory = Files.createTempDirectory(tempRoot, "nooir-review-")
        try {
            val snapshot = directory.resolve("candidate.apk")
            val client = network.client.newBuilder().followRedirects(false).followSslRedirects(false).build()
            client.newCall(GET(target.apkUrl, cache = CacheControl.FORCE_NETWORK)).await().use { response ->
                check(response.isSuccessful) { "APK review download failed" }
                val limit = 128L * 1024 * 1024
                check(response.body.contentLength() <= limit) { "APK review exceeds size limit" }
                response.body.byteStream().use { input ->
                    Files.newOutputStream(snapshot, java.nio.file.StandardOpenOption.CREATE_NEW,
                        java.nio.file.StandardOpenOption.WRITE).use { out ->
                        val buffer = ByteArray(65536)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= limit) { "APK review exceeds size limit" }
                            out.write(buffer, 0, count)
                        }
                        check(total > 0) { "Empty APK review" }
                    }
                }
            }
            val candidate = VerifiedInstallIdentity.inspect(snapshot)
            check(candidate.packageName() == pkgName && candidate.versionCode() == target.versionCode &&
                candidate.versionName() == target.versionName &&
                candidate.signerSha256() == original.signerSha256()) { "APK update identity or signer mismatch" }
            // Catalog refresh can occur independently. Return only an exact
            // current match; no target is reserved or authorized by this read.
            check(ExtensionsList.updateMap[pkgName] == target && installedReviewState(pkgName) == installed &&
                VerifiedInstallIdentity.readMatching(provenanceRoot, pkgName, installed.versionCode,
                    installed.versionName, installed.jar).orElse(null) == original) {
                "Installed or catalog state changed; review again"
            }
            ReviewedUpdate(pkgName, installed.repository, installed.versionCode.toString(), installed.versionName,
                original.signerSha256(), original.apkSha256(), candidate.versionCode().toString(),
                candidate.versionName(), candidate.apkSha256(), candidate.signerSha256())
        } finally {
            directory.deleteRecursively()
        }
    }

'''
    s = replace_once(s, anchor, review + anchor)
    p.write_text(s, encoding="utf-8", newline="\n")
    p = root / MUT
    s = p.read_text(encoding="utf-8")
    anchor = "    data class FetchExtensionsInput("
    s = replace_once(s, anchor, '''    data class ReviewExtensionUpdateInput(
        val pkgName: String,
    )

    // GraphQL schema generation accepts only suwayomi.tachidesk.graphql types.
    // Keep installer-domain evidence separate from the public response type.
    data class ReviewedExtensionUpdatePayload(
        val pkgName: String,
        val repository: String,
        val installedVersionCode: String,
        val installedVersionName: String,
        val installedSignerSha256: String,
        val installedApkSha256: String,
        val targetVersionCode: String,
        val targetVersionName: String,
        val targetApkSha256: String,
        val targetSignerSha256: String,
    )

    private fun Extension.ReviewedUpdate.toGraphQL() = ReviewedExtensionUpdatePayload(
        pkgName, repository, installedVersionCode, installedVersionName,
        installedSignerSha256, installedApkSha256, targetVersionCode,
        targetVersionName, targetApkSha256, targetSignerSha256,
    )

    @RequireAuth
    fun reviewExtensionUpdate(input: ReviewExtensionUpdateInput): CompletableFuture<ReviewedExtensionUpdatePayload> =
        future { Extension.reviewExtensionUpdate(input.pkgName).toGraphQL() }

''' + anchor)
    p.write_text(s, encoding="utf-8", newline="\n")
    subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
    print("PASS: pinned backend reviewed update preflight and shared removal guard reconstructed")

if __name__ == "__main__":
    main()
