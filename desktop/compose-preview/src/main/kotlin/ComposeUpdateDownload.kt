package dev.nooir.desktop.compose

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Download a new verified archive; never extract or run untrusted update code. */
internal object ComposeUpdateDownload {
    private const val ROOT = "https://github.com/toshio2011/mihon-nooir/releases/download/"
    private const val LIMIT = 1024L * 1024 * 1024
    private val hosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com")
    fun filename(update: ComposeUpdate) = "MihonNooir-Compose-Windows-${update.version}-x64.zip"

    private fun <T> request(url: String, read: (HttpURLConnection) -> T): T {
        var uri = URI(url)
        repeat(6) {
            require(uri.scheme == "https" && uri.host in hosts && uri.userInfo == null &&
                uri.fragment == null && uri.port in listOf(-1,443)) { "Untrusted download redirect" }
            val c = uri.toURL().openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 15000
                c.readTimeout = 30000
                c.setRequestProperty("Accept-Encoding", "identity")
                when (c.responseCode) {
                    200 -> return read(c)
                    301,302,303,307,308 -> uri = uri.resolve(requireNotNull(c.getHeaderField("Location")))
                    else -> error("Download failed: HTTP " + c.responseCode)
                }
            } finally { c.disconnect() }
        }
        error("Too many redirects")
    }

    internal fun expectedHash(manifest: String, name: String): String {
        val pattern = Regex("^([a-fA-F0-9]{64})[ \\t]+(?:\\./)?" + Regex.escape(name) + "$")
        val matches = manifest.lineSequence().mapNotNull {
            pattern.matchEntire(it.trim())?.groupValues?.get(1)
        }.toList()
        require(matches.size == 1) { "Missing or duplicate archive checksum" }
        return matches.single().lowercase()
    }

    internal fun stage(input: InputStream, length: Long, expected: String, destination: Path,
                       progress: (Int) -> Unit): Path {
        require(length in -1L..LIMIT && expected.matches(Regex("[a-f0-9]{64}")))
        val target = destination.toAbsolutePath().normalize()
        require(!Files.exists(target)) { "Destination already exists" }
        val parent = requireNotNull(target.parent)
        require(Files.isDirectory(parent)) { "Choose an existing destination directory" }
        val temp = Files.createTempFile(parent, ".nooir-update-", ".part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            Files.newOutputStream(temp).use { output ->
                val buf = ByteArray(65536)
                var received = 0L
                var last = -1
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    received += n
                    require(received <= LIMIT) { "Archive exceeds download limit" }
                    digest.update(buf,0,n)
                    output.write(buf,0,n)
                    val percent = if (length > 0) (received*100/length).toInt().coerceIn(0,99) else 0
                    if (percent != last) { progress(percent); last = percent }
                }
                require(received > 0 && (length < 0 || received == length)) { "Incomplete download" }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            require(actual == expected) { "Archive checksum mismatch" }
            ZipFile(temp.toFile()).use { zip ->
                val root = "MihonNooir-Compose-Preview/"
                val entries = zip.entries().asSequence().toList()
                require(entries.size in 1..50000 && entries.map { it.name }.distinct().size == entries.size)
                require(entries.all { e ->
                    e.name.startsWith(root) && !e.name.contains('\\') && !e.name.contains(':') &&
                        e.name.split('/').none { it == ".." || it == "." }
                }) { "Unexpected archive path" }
                require(zip.getEntry(root+"MihonNooir-Compose-Preview.exe")?.let { !it.isDirectory && it.size > 0 } == true)
                require(zip.getEntry(root+"backend-java/bin/java.exe")?.let { !it.isDirectory && it.size > 0 } == true)
            }
            // No replacement option: never overwrite even if a file appears during the download.
            Files.move(temp,target)
            progress(100)
            return target
        } finally { Files.deleteIfExists(temp) }
    }

    data class VerifiedArchive(val path: Path, val sha256: String)

    fun download(update: ComposeUpdate, destination: Path, progress: (Int) -> Unit): VerifiedArchive {
        val root = ROOT + "v" + update.version + "/"
        val name = filename(update)
        require(destination.fileName.toString() == name) { "Keep the official archive filename" }
        val manifest = request(root+"SHA256SUMS-compose-windows.txt") { c ->
            val bytes = c.inputStream.use { it.readNBytes(16385) }
            require(bytes.size <= 16384)
            bytes.toString(Charsets.UTF_8)
        }
        val expected = expectedHash(manifest,name)
        return request(root+name) { c ->
            c.inputStream.use { VerifiedArchive(stage(it,c.contentLengthLong,expected,destination,progress),expected) }
        }
    }
}
