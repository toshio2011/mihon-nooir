package dev.nooir.desktop.compose

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

/** Prepare a new portable app folder. Never replace the running installation or execute files. */
internal object ComposePortableInstall {
    private const val ROOT = "MihonNooir-Compose-Preview/"
    private const val MAX_EXPANDED = 3L * 1024 * 1024 * 1024
    private val reserved = Regex("(?i)^(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])(?:[.].*)?$")

    internal fun relative(name: String): String {
        require(name.startsWith(ROOT)) { "Unexpected archive root" }
        val relative = name.removePrefix(ROOT).removeSuffix("/")
        if (relative.isEmpty()) { require(name == ROOT); return relative }
        require(relative.length <= 220)
        for (part in relative.split('/')) {
            require(part.isNotEmpty() && part != "." && part != ".." &&
                !part.endsWith('.') && !part.endsWith(' ') && !reserved.matches(part) &&
                part.none { it.code < 32 || it in "\\:<>|?*\"" }) { "Unsafe Windows archive path" }
        }
        return relative
    }

    internal fun prepare(archive: Path, expectedHash: String, target: Path, progress: (Int) -> Unit): Path {
        val destination = target.toAbsolutePath().normalize()
        require(Files.isRegularFile(archive) && Files.size(archive) in 1L..(1024L*1024*1024))
        require(expectedHash.matches(Regex("[a-f0-9]{64}")))
        require(!Files.exists(destination, java.nio.file.LinkOption.NOFOLLOW_LINKS))
        val parent = requireNotNull(destination.parent)
        require(Files.isDirectory(parent))
        val temp = Files.createTempDirectory(parent, ".nooir-install-")
        try {
            // Copy a verified private snapshot, so a changed archive cannot be used
            // between hashing and extraction. Do not trust a downloaded path indefinitely.
            val snapshot = temp.resolve("verified-source.zip")
            val digest = MessageDigest.getInstance("SHA-256")
            Files.newInputStream(archive).use { input ->
                Files.newOutputStream(snapshot, StandardOpenOption.CREATE_NEW).use { output ->
                    val buf = ByteArray(65536)
                    var count = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        count += n
                        require(count <= 1024L*1024*1024)
                        digest.update(buf,0,n)
                        output.write(buf,0,n)
                        progress(0)
                    }
                }
            }
            require(digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == expectedHash) {
                "Saved archive has changed; download it again"
            }
            val image = Files.createDirectory(temp.resolve("app"))
            ZipFile(snapshot.toFile()).use { zip ->
                val entries = zip.entries().asSequence().toList()
                require(entries.size in 1..50000)
                val seen = mutableSetOf<String>()
                var total = 0L
                for (entry in entries) {
                    val rel = relative(entry.name)
                    require(seen.add(rel.lowercase(Locale.ROOT))) { "Duplicate Windows path" }
                    require(entry.size >= 0)
                    require(entry.size <= MAX_EXPANDED - total)
                    total += entry.size
                }
                require(total > 0)
                var written = 0L
                for (entry in entries) {
                    val rel = relative(entry.name)
                    if (rel.isEmpty()) { require(entry.isDirectory); continue }
                    val out = image.resolve(rel).normalize()
                    require(out.startsWith(image))
                    if (entry.isDirectory) Files.createDirectories(out)
                    else {
                        Files.createDirectories(out.parent)
                        Files.newOutputStream(out, StandardOpenOption.CREATE_NEW).use { dest ->
                            zip.getInputStream(entry).use { input ->
                                val buf = ByteArray(65536)
                                var size = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    size += n
                                    require(size <= entry.size)
                                    dest.write(buf,0,n)
                                    written += n
                                    progress((written*100/total).toInt().coerceIn(0,99))
                                }
                                require(size == entry.size)
                            }
                        }
                    }
                }
            }
            require(Files.isRegularFile(image.resolve("MihonNooir-Compose-Preview.exe")))
            require(Files.isRegularFile(image.resolve("backend-java/bin/java.exe")))
            // The final directory is new. No REPLACE_EXISTING, no in-place installation.
            Files.move(image,destination)
            progress(100)
            return destination
        } finally { temp.toFile().deleteRecursively() }
    }
}
