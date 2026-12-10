#!/usr/bin/env python3
"""Compile-only reviewed execution candidate. Never change the production pin."""
import pathlib
import subprocess
import sys

EXT = "server/src/main/kotlin/suwayomi/tachidesk/manga/impl/extension/Extension.kt"
MUT = "server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/ExtensionMutation.kt"

def replace_once(s, old, new):
    if s.count(old) != 1:
        raise ValueError("Anchor mismatch: " + old)
    return s.replace(old, new)

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Pass a clean disposable pinned upstream checkout")
    root = pathlib.Path(sys.argv[1]).resolve(strict=True)
    here = pathlib.Path(__file__).resolve().parent
    subprocess.run([sys.executable, str(here.parent / "backend-reviewed-update/apply_review_preflight.py"), str(root)], check=True)
    p = root / EXT
    s = p.read_text(encoding="utf-8")
    s = replace_once(s, '''    suspend fun reviewExtensionUpdate(pkgName: String): ReviewedUpdate = installMutationMutex.withLock {
        val installed = installedReviewState(pkgName)''', '''    suspend fun reviewExtensionUpdate(pkgName: String): ReviewedUpdate = installMutationMutex.withLock {
        withReviewedSnapshot(pkgName) { review, _, _, _ -> review }
    }

    suspend fun executeReviewedExtensionUpdate(approved: ReviewedUpdate): ReviewedUpdate = installMutationMutex.withLock {
        withReviewedSnapshot(approved.pkgName) { fresh, snapshot, installed, original ->
            check(fresh == approved) { "Update review changed; inspect again" }
            installReviewedSnapshot(fresh, snapshot, installed, original)
            fresh
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private suspend fun <T> withReviewedSnapshot(
        pkgName: String,
        consume: suspend (ReviewedUpdate, Path, InstalledReviewState, VerifiedInstallIdentity.Identity) -> T,
    ): T {
        val installed = installedReviewState(pkgName)''')
    s = replace_once(s, '''            ReviewedUpdate(pkgName, installed.repository, installed.versionCode.toString(), installed.versionName,
                original.signerSha256(), original.apkSha256(), candidate.versionCode().toString(),
                candidate.versionName(), candidate.apkSha256(), candidate.signerSha256())
        } finally {
            directory.deleteRecursively()
        }
    }

    suspend fun getExtensionIcon''', '''            val review = ReviewedUpdate(pkgName, installed.repository, installed.versionCode.toString(), installed.versionName,
                original.signerSha256(), original.apkSha256(), candidate.versionCode().toString(),
                candidate.versionName(), candidate.apkSha256(), candidate.signerSha256())
            return consume(review, snapshot, installed, original)
        } finally {
            directory.deleteRecursively()
        }
    }

    /**
     * Retains the old JAR across the commit boundary. No legacy updater or
     * uninstall/reinstall path is invoked. Only updates retaining the exact
     * source ID set are supported by this first candidate.
     */
    @OptIn(ExperimentalPathApi::class)
    private suspend fun installReviewedSnapshot(
        review: ReviewedUpdate,
        snapshot: Path,
        installed: InstalledReviewState,
        original: VerifiedInstallIdentity.Identity,
    ) {
        val pkgName = review.pkgName
        val extensionsRoot = Path(applicationDirs.extensionsRoot)
        val provenanceRoot = extensionsRoot / ".nooir-verified-install"
        val candidate = VerifiedInstallIdentity.inspect(snapshot)
        check(candidate.packageName() == pkgName && candidate.apkSha256() == review.targetApkSha256 &&
            candidate.signerSha256() == original.signerSha256() &&
            candidate.versionCode().toString() == review.targetVersionCode &&
            candidate.versionName() == review.targetVersionName) { "Verified snapshot changed" }

        val packageInfo = getPackageInfo(snapshot)
        check(packageInfo.packageName == pkgName && packageInfo.versionCode.toLong() == candidate.versionCode() &&
            packageInfo.versionName == candidate.versionName()) { "Manifest identity disagreement" }
        val extPackage = ExtensionPackage.Apk(snapshot, packageInfo)
        val metadata = extPackage.metadata
        check(metadata.reqFeatures.contains(EXTENSION_FEATURE)) { "Not an extension" }
        val libVersion = metadata.versionName.substringBeforeLast('.').toDouble()
        check(libVersion.isFinite() && libVersion in LIB_VERSION_MIN..LIB_VERSION_MAX) {
            "Unsupported extension library version"
        }
        val sourceClass = metadata.metaData.getString(METADATA_SOURCE_CLASS)?.trim()
        check(!sourceClass.isNullOrBlank()) { "Missing extension source class" }
        val className = if (sourceClass.startsWith(".")) pkgName + sourceClass else sourceClass
        val extensionName = metadata.metaData.getString(METADATA_NAME)
            ?: metadata.label?.substringAfter("Tachiyomi: ")
            ?: error("Missing extension name")
        val extensionLibVersion = metadata.metaData.getString(METADATA_EXTENSION_LIB)
            .takeUnless { it == "0" } ?: metadata.versionName.substringBeforeLast('.')
        var contentWarning = metadata.metaData.getInt(METADATA_CONTENT_WARNING)
        if (contentWarning == 0) {
            contentWarning = metadata.metaData.getString(METADATA_CONTENT_WARNING)?.toIntOrNull() ?: 0
            if (contentWarning == 0) contentWarning = metadata.metaData.getString(METADATA_NSFW)?.toIntOrNull() ?: 0
        }

        val oldSources = transaction {
            val row = ExtensionTable.selectAll().where { ExtensionTable.pkgName eq pkgName }.single()
            SourceTable.selectAll().where { SourceTable.extension eq row[ExtensionTable.id].value }
                .map { it[SourceTable.id].value }.toSet()
        }
        check(oldSources.isNotEmpty() && 0L !in oldSources) { "Missing installed source identity" }

        // Unique destination; never overwrite an existing installed JAR.
        // The conversion helper also extracts assets; icon update is deferred
        // until after commit, so rejected candidates leave the old icon alone.
        val uniqueName = "nooir-" + java.util.UUID.randomUUID() + "-v" + metadata.versionName
        check(metadata.versionName.matches(Regex("[0-9A-Za-z._-]{1,16}"))) { "Invalid version filename" }
        val jarFile = extensionsRoot / (uniqueName + ".jar")
        val apkName = uniqueName + ".apk"
        check(!Files.exists(jarFile) && jarFile != installed.jar) { "Update destination already exists" }
        var committed = false
        try {
            dex2jar(snapshot, jarFile)
            extractAssetsFromApk(snapshot, jarFile)
            check(jarFile.isRegularFile()) { "Update conversion failed" }
            PackageTools.blockJarUsageWhile(listOf(installed.jar, jarFile)) { loadSources ->
                val instance = loadSources(jarFile, className)
                dbSuspendTransaction {
                    check(installedReviewState(pkgName) == installed &&
                        ExtensionsList.updateMap[pkgName]?.let {
                            it.storeIndexUrl == review.repository && it.versionCode.toString() == review.targetVersionCode &&
                                it.versionName == review.targetVersionName
                        } == true &&
                        VerifiedInstallIdentity.readMatching(provenanceRoot, pkgName, installed.versionCode,
                            installed.versionName, installed.jar).orElse(null) == original) {
                        "Installed or catalog state changed before commit"
                    }
                    setupJar(instance, className, extensionName, extensionLibVersion, apkName, pkgName,
                        metadata.versionName, metadata.versionCode, contentWarning, expectedSourceIds = oldSources)
                }
                committed = true
                // Old class loader and cache are invalidated only after commit.
                // Retain old JAR on disk; no rollback deletion or restart cleanup yet.
                try {
                    unload(installed.jar.nameWithoutExtension + ".apk", oldSources.toList())
                    VerifiedInstallIdentity.record(provenanceRoot, candidate, jarFile)
                    extractAndCacheApkIcon(snapshot, pkgName)
                } catch (e: Exception) {
                    logger.warn(e) { "Update committed; post-commit maintenance needs review" }
                }
                ExtensionsList.updateMap.remove(pkgName)
            }
        } finally {
            if (!committed) {
                // If the DB outcome is uncertain (including cancellation at a
                // commit boundary), do not delete bytes a committed row may use.
                val stillOld = runCatching {
                    transaction {
                        val row = ExtensionTable.selectAll().where { ExtensionTable.pkgName eq pkgName }.single()
                        row[ExtensionTable.isInstalled] &&
                            row[ExtensionTable.versionCode] == installed.versionCode &&
                            getJarPath(row) == installed.jar
                    }
                }.getOrDefault(false)
                if (stillOld) {
                    runCatching { unload(apkName) }
                    runCatching { jarFile.deleteIfExists() }
                }
            }
        }
    }

    suspend fun getExtensionIcon''')
    # The common setup function must reject source additions/removals and
    # duplicate IDs before changing any DB rows, using one factory invocation.
    s = replace_once(s, '''        contentWarning: Int,
    ) {
        // collect sources from the extension''', '''        contentWarning: Int,
        expectedSourceIds: Set<Long>? = null,
    ) {
        // collect sources from the extension''')
    s = replace_once(s, '''        val langs = httpSources.map { it.lang }.toSet()''', '''        if (expectedSourceIds != null) {
            check(httpSources.map { it.id }.toSet() == expectedSourceIds &&
                httpSources.size == expectedSourceIds.size) { "Update changes installed source identities" }
        }
        val langs = httpSources.map { it.lang }.toSet()''')
    p.write_text(s, encoding="utf-8", newline="\n")
    p = root / MUT
    s = p.read_text(encoding="utf-8")
    s = replace_once(s, "    data class FetchExtensionsInput(", '''    data class ExecuteReviewedExtensionUpdateInput(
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

    @RequireAuth
    fun executeReviewedExtensionUpdate(input: ExecuteReviewedExtensionUpdateInput): CompletableFuture<ReviewedExtensionUpdatePayload> =
        future {
            Extension.executeReviewedExtensionUpdate(
                Extension.ReviewedUpdate(input.pkgName, input.repository, input.installedVersionCode,
                    input.installedVersionName, input.installedSignerSha256, input.installedApkSha256,
                    input.targetVersionCode, input.targetVersionName, input.targetApkSha256, input.targetSignerSha256),
            ).toGraphQL()
        }

    data class FetchExtensionsInput(''')
    p.write_text(s, encoding="utf-8", newline="\n")
    subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
    print("PASS: reviewed execution candidate reconstructed; compile and real-server acceptance required")

if __name__ == "__main__":
    main()
