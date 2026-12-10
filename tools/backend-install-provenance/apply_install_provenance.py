#!/usr/bin/env python3
"""Apply catalog binding plus installation provenance to exact pinned upstream."""
import pathlib
import subprocess
import sys

UPSTREAM = "40bc5da57820324ed0ae724cbbc020cc4673b594"
EXT = "server/src/main/kotlin/suwayomi/tachidesk/manga/impl/extension/Extension.kt"
BUILD = "server/build.gradle.kts"
STUB = "AndroidCompat/build.gradle.kts"
JAVA = "server/src/main/java/dev/nooir/backend/security/VerifiedInstallIdentity.java"
EXPECTED = {
    EXT: "5495211b4bb82bfdd87564849d94e3f0ce7f2f90",
    BUILD: "2ac223b644fac2c56d737f28af5f11d1c6625b7d",
    STUB: "cdf20edc2d1521a7a44ced045717c8ef96352886",
}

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
    subprocess.run([sys.executable, str(here.parent / "backend-catalog-binding/apply_catalog_binding.py"), str(root)], check=True)
    def replace_once(s, old, new):
        if s.count(old) != 1:
            raise ValueError("Anchor mismatch: " + old)
        return s.replace(old, new)

    p = root / EXT
    s = p.read_text(encoding="utf-8")
    s = replace_once(s, "import android.app.Application\n",
        "import android.app.Application\nimport dev.nooir.backend.security.VerifiedInstallIdentity\n"
        "import kotlinx.coroutines.sync.Mutex\nimport kotlinx.coroutines.sync.withLock\n"
        "import java.nio.file.Files\n")
    s = replace_once(s, "    private val applicationDirs: ApplicationDirs by injectLazy()\n",
        "    private val applicationDirs: ApplicationDirs by injectLazy()\n"
        "    private val installMutationMutex = Mutex()\n")
    # The old public update paths never receive independently reviewed bytes.
    # Refuse before fetch; keep initial installs and uninstall API available.
    s = replace_once(s, '        logger.debug { "Installing $pkgName" }',
        '        check(!isUpdate) { "Reviewed extension update execution is not available" }\n'
        '        logger.debug { "Installing $pkgName" }')
    s = replace_once(s, """                    val jar = fetchExtensionFile(jarUrl)
                    val manifest = extractAndParseAndroidManifest(jar)
                    ExtensionPackage.Jar(jar, manifest)
""", """                    val jar = fetchExtensionFile(jarUrl)
                    val manifest = extractAndParseAndroidManifest(jar)
                    check(manifest.packageName == pkgName) { "Catalog package mismatch" }
                    ExtensionPackage.Jar(jar, manifest)
""")
    s = replace_once(s, """                    val apk = fetchExtensionFile(apkUrl)
                    val packageInfo = getPackageInfo(apk)
                    ExtensionPackage.Apk(apk, packageInfo)
""", """                    val apk = fetchExtensionFile(apkUrl)
                    val packageInfo = getPackageInfo(apk)
                    check(packageInfo.packageName == pkgName) { "Catalog package mismatch" }
                    ExtensionPackage.Apk(apk, packageInfo)
""")
    s = replace_once(s, """    ): String {
        val extPackage = fetchPackage()
        val metadata = extPackage.metadata
""", """    ): String = installMutationMutex.withLock {
        check(!isUpdate) { "Reviewed extension update execution is not available" }
        val fetched = fetchPackage()
        if (fetched is ExtensionPackage.Apk) {
            installFromVerifiedSnapshot(fetched)
        } else {
            // Keep legacy JAR first installs compatible, but never infer APK signer provenance.
            installPreparedPackage(fetched, null)
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private suspend fun installFromVerifiedSnapshot(fetched: ExtensionPackage.Apk): String {
        val directory = Files.createTempDirectory(fetched.file.parent, "nooir-install-")
        try {
            val snapshot = directory.resolve(fetched.file.name)
            VerifiedInstallIdentity.copyBounded(fetched.file, snapshot)
            val identity = VerifiedInstallIdentity.inspect(snapshot)
            val parsed = getPackageInfo(snapshot)
            check(identity.packageName() == fetched.metadata.packageName &&
                identity.packageName() == parsed.packageName &&
                identity.versionCode() == fetched.metadata.versionCode.toLong() &&
                identity.versionName() == fetched.metadata.versionName &&
                identity.versionCode() == parsed.versionCode.toLong() &&
                identity.versionName() == parsed.versionName) { "APK identity changed before installation" }
            return installPreparedPackage(ExtensionPackage.Apk(snapshot, parsed), identity)
        } finally {
            directory.deleteRecursively()
            fetched.file.deleteIfExists()
        }
    }

    private suspend fun installPreparedPackage(
        extPackage: ExtensionPackage,
        identity: VerifiedInstallIdentity.Identity?,
    ): String {
        val metadata = extPackage.metadata
""")
    s = replace_once(s, """        val isInstalled = extension?.get(ExtensionTable.isInstalled) ?: isUpdate
        val isExternalUpdate = isExternal && metadata.versionCode > (extension?.get(ExtensionTable.versionCode) ?: -1)

        if (isInstalled && !isExternalUpdate && !isUpdate) {
""", """        val isInstalled = extension?.get(ExtensionTable.isInstalled) ?: false

        if (isInstalled) {
""")
    s = replace_once(s, """        val extensionsRoot = Path(applicationDirs.extensionsRoot)
        val jarFile = extPackage.prepareJarAndIcons(extensionsRoot)
""", """        val extensionsRoot = Path(applicationDirs.extensionsRoot)
        val provenanceRoot = extensionsRoot / ".nooir-verified-install"
        // A new install must never inherit an older record, even at the same version.
        VerifiedInstallIdentity.forget(provenanceRoot, pkgName)
        val jarFile = extPackage.prepareJarAndIcons(extensionsRoot)
""")
    s = replace_once(s, """        return PackageTools.blockJarUsageWhile(listOfNotNull(oldJarFile, jarFile)) { loadExtensionSources ->""",
        """        val installedPackage = PackageTools.blockJarUsageWhile(listOfNotNull(oldJarFile, jarFile)) { loadExtensionSources ->""")
    s = replace_once(s, """            pkgName
        }
    }

    private fun setupJar(""", """            pkgName
        }
        // Persist only after successful installation; failure leaves no verified record.
        // Do not report a committed installation as failed and encourage a retry.
        if (identity != null) {
            try {
                VerifiedInstallIdentity.record(provenanceRoot, identity, jarFile)
            } catch (e: Exception) {
                logger.warn(e) { "Verified install provenance unavailable; updates remain disabled" }
            }
        }
        return installedPackage
    }

    private fun setupJar(""")
    # Do not expose a successful-looking update response to older API callers.
    a = s.index("    suspend fun updateExtension(pkgName: String): String {")
    b = s.index("    suspend fun getExtensionIcon", a)
    s = s[:a] + """    @Suppress("UNUSED_PARAMETER")
    suspend fun updateExtension(pkgName: String): String =
        throw IllegalStateException("Reviewed extension update execution is not available")

""" + s[b:]
    p.write_text(s, encoding="utf-8", newline="\n")
    p = root / BUILD
    s = replace_once(p.read_text(encoding="utf-8"), "    implementation(libs.bundles.shared)\n",
        "    implementation(libs.bundles.shared)\n    implementation(libs.apksig)\n")
    p.write_text(s, encoding="utf-8", newline="\n")
    p = root / STUB
    s = replace_once(p.read_text(encoding="utf-8"), "    implementation(libs.android.stubs)",
        '    implementation(files("lib/android.jar"))')
    p.write_text(s, encoding="utf-8", newline="\n")
    p = root / JAVA
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text((here / "VerifiedInstallIdentity.java").read_text(encoding="utf-8"), encoding="utf-8", newline="\n")
    subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
    print("PASS: exact pinned catalog and install provenance source reconstructed")

if __name__ == "__main__":
    main()
