package eu.kanade.tachiyomi.ui.more

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.net.URI
import java.net.HttpURLConnection
import java.security.MessageDigest

/** Only official, newer, same-package, same-signer MihonNooir releases. */
internal object NooirSelfUpdate {
    private const val ROOT = "https://github.com/toshio2011/mihon-nooir/releases/download/"
    private const val PKG = "dev.nooir.mihontrial.foss"
    private const val MAX_APK = 200L * 1024 * 1024
    private val allowedHosts = setOf("github.com", "release-assets.githubusercontent.com",
        "objects.githubusercontent.com", "github-releases.githubusercontent.com")
    private val pattern = Regex("^" + Regex.escape(ROOT) +
        "v([0-9]+\\.[0-9]+\\.[0-9]+)/app-(arm64-v8a|armeabi-v7a|x86_64|x86|universal)-foss\\.apk$")
    internal fun release(link: String): Pair<String, String> {
        val match = requireNotNull(pattern.matchEntire(link)) { "Not an official MihonNooir APK URL" }
        val version = match.groupValues[1]
        val parts = version.split('.').map(String::toLong)
        require(parts[0] in 0L..20L && parts[1] in 0L..99L && parts[2] in 0L..9999L)
        require(parts.joinToString(".") == version) { "Invalid release version" }
        val abi = match.groupValues[2]
        require(abi == "universal" || abi in Build.SUPPORTED_ABIS) { "APK architecture mismatch" }
        return match.groupValues[1] to link.substringAfterLast('/')
    }
    private fun <T> request(url: String, read: (HttpURLConnection) -> T): T {
        var uri = URI(url)
        repeat(6) {
            require(uri.scheme == "https" && uri.host in allowedHosts &&
                uri.userInfo == null && uri.fragment == null && uri.port in listOf(-1,443))
            val c = uri.toURL().openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 15000; c.readTimeout = 30000
                c.setRequestProperty("Accept-Encoding", "identity")
                when (c.responseCode) {
                    200 -> return read(c)
                    301,302,303,307,308 -> {
                        uri = uri.resolve(requireNotNull(c.getHeaderField("Location")))
                    }
                    else -> error("Official download failed: HTTP " + c.responseCode)
                }
            } finally { c.disconnect() }
        }
        error("Too many download redirects")
    }
    private fun expectedHash(link: String): String {
        val (version, name) = release(link)
        val manifest = request(ROOT + "v" + version + "/SHA256SUMS.txt") { c ->
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= 16384) { "Checksum manifest too large" }
                    out.write(buffer,0,n)
                }
                out.toString("UTF-8")
            }
        }
        return checksumFor(manifest, name)
    }
    internal fun checksumFor(manifest: String, name: String): String {
        require(manifest.length <= 16384)
        val entries = manifest.lineSequence().mapNotNull {
            Regex("^([a-fA-F0-9]{64})[ \\t]+(?:\\./)?" + Regex.escape(name) + "$")
                .matchEntire(it.trim())?.groupValues?.get(1)
        }.toList()
        require(entries.size == 1) { "Missing or duplicate official APK checksum" }
        return entries.single().lowercase()
    }
    private fun sha(file: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val b = ByteArray(65536)
            while (true) { val n = input.read(b); if(n < 0) break; d.update(b,0,n) }
        }
        return d.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    @Suppress("DEPRECATION")
    internal fun checkIdentity(context: Context, link: String, file: File) {
        require(Build.VERSION.SDK_INT >= 28) { "Use the official release page on older Android" }
        val (version, _) = release(link)
        require(context.packageName == PKG && file.isFile && file.length() in 1L..MAX_APK)
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(PKG, flags)
        val candidate = requireNotNull(pm.getPackageArchiveInfo(file.absolutePath, flags))
        require(candidate.packageName == PKG) { "APK package identity mismatch" }
        require(candidate.versionName == version) { "APK release version mismatch" }
        val parts = version.split('.').map(String::toLong)
        require(parts[0] in 0L..20L && parts[1] in 0L..99L && parts[2] in 0L..9999L)
        require(candidate.longVersionCode == parts[0]*1000000 + parts[1]*10000 + parts[2])
        require(candidate.longVersionCode > installed.longVersionCode) { "Update is not newer" }
        fun signers(info: PackageInfo) = requireNotNull(info.signingInfo).apkContentsSigners.toSet()
        val current = signers(installed)
        require(current.size == 1 && signers(candidate) == current) { "APK signing certificate mismatch" }
    }
    fun download(context: Context, link: String, file: File, progress: (Int) -> Unit) {
        require(Build.VERSION.SDK_INT >= 28) { "Use the official release page on older Android" }
        val expected = expectedHash(link)
        val temp = File.createTempFile("nooir-update-", ".apk", context.cacheDir)
        try {
            request(link) { c ->
                val total = c.contentLengthLong
                require(total <= MAX_APK)
                c.inputStream.use { input ->
                    temp.outputStream().use { output ->
                        val b = ByteArray(65536)
                        var received = 0L
                        while (true) {
                            val n = input.read(b); if(n < 0) break
                            received += n
                            require(received <= MAX_APK)
                            output.write(b,0,n)
                            progress(if(total > 0) (received*100/total).toInt().coerceIn(0,99) else 0)
                        }
                        require(received > 0 && (total < 0 || received == total))
                    }
                }
            }
            require(sha(temp) == expected) { "Official APK checksum mismatch" }
            checkIdentity(context,link,temp)
            require(temp.renameTo(file)) { "Cannot stage verified update" }
        } finally { temp.delete() }
    }
    fun verify(context: Context, link: String, file: File) {
        checkIdentity(context,link,file)
        require(sha(file) == expectedHash(link)) { "APK checksum mismatch" }
    }
}
