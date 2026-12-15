package suwayomi.tachidesk.server.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Locale

/** The expected manifest digest is supplied by the trusted package builder.
 * This is guarded-mode integrity enforcement, not an OS-level sandbox. */
internal object NooirVerifiedCefRuntime {
    private fun hex(bytes: ByteArray) = HexFormat.of().formatHex(bytes)
    private fun digest(path: Path): String {
        val md = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                md.update(buffer, 0, n)
            }
        }
        return hex(md.digest())
    }

    fun verify(runtime: Path, layout: Path, expectedDigest: String?) {
        require(expectedDigest != null && expectedDigest.matches(Regex("[a-f0-9]{64}"))) {
            "Missing trusted CEF layout digest"
        }
        require(Files.isRegularFile(layout, NOFOLLOW_LINKS) && Files.size(layout) in 1L..2_000_000L)
        val bytes = Files.readAllBytes(layout)
        require(bytes.size in 1..2_000_000 &&
            hex(MessageDigest.getInstance("SHA-256").digest(bytes)) == expectedDigest) {
            "CEF layout digest mismatch"
        }
        val manifest = Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
        val entries = manifest.getValue("entries").jsonObject
        require(entries.size in 3..2000 &&
            entries.keys.containsAll(listOf("release", "libcef.dll", "jcef.dll")))
        val root = runtime.toAbsolutePath().normalize()
        require(Files.isDirectory(root, NOFOLLOW_LINKS) && root.toRealPath() == root)
        val expected = mutableSetOf<String>()
        for ((relative, value) in entries) {
            require(relative.isNotEmpty() && relative.length <= 512 &&
                relative.split('/').all { it.isNotEmpty() && it != "." && it != ".." &&
                    it.none { ch -> ch.code < 32 || ch == ':' || ch == 92.toChar() } })
            require(expected.add(relative.lowercase(Locale.ROOT)))
            val path = root.resolve(relative).normalize()
            require(path.startsWith(root) && Files.isRegularFile(path, NOFOLLOW_LINKS) &&
                path.toRealPath() == path)
            val record = value.jsonObject
            val size = record.getValue("bytes").jsonPrimitive.long
            val sha = record.getValue("sha256").jsonPrimitive.content
            require(size >= 0 && sha.matches(Regex("[a-f0-9]{64}")) &&
                Files.size(path) == size && digest(path) == sha) {
                "CEF runtime file does not match verified layout"
            }
        }
        val seen = mutableSetOf<String>()
        Files.walk(root).use { stream ->
            stream.forEach { path ->
                require(path.toRealPath() == path && !Files.isSymbolicLink(path))
                if (!Files.isDirectory(path, NOFOLLOW_LINKS)) {
                    require(Files.isRegularFile(path, NOFOLLOW_LINKS))
                    val name = root.relativize(path).joinToString("/") { it.toString() }
                    require(name in entries && seen.add(name.lowercase(Locale.ROOT))) {
                        "Unexpected CEF runtime file"
                    }
                }
            }
        }
        require(seen == expected)
    }
}
