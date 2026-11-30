package dev.nooir.desktop.compose
import dev.nooir.desktop.ui.WindowsReleaseVersion
fun main() {
    val root = "https://github.com/toshio2011/mihon-nooir"
    fun release(tag: String, version: String, draft: Boolean = false, preview: Boolean = false,
                legacy: Boolean = false, bad: Boolean = false, duplicate: Boolean = false): String {
        val name = if (legacy) "MihonNooir-Windows-$version-x64.zip" else "MihonNooir-Compose-Windows-$version-x64.zip"
        fun asset(n: String, url: String = "$root/releases/download/$tag/$n") =
            """{"name":"$n","state":"uploaded","size":123,"browser_download_url":"$url"}"""
        val portable = asset(name, if (bad) "https://example.invalid/$name" else "$root/releases/download/$tag/$name")
        val assets = listOf(portable, asset("SHA256SUMS-compose-windows.txt")) + if (duplicate) listOf(portable) else emptyList()
        return """{"tag_name":"$tag","draft":$draft,"prerelease":$preview,"html_url":"$root/releases/tag/$tag","assets":[${assets.joinToString(",")}]}"""
    }
    val current = requireNotNull(WindowsReleaseVersion.parse("1.0.21"))
    fun select(vararg json: String) = ComposeWindowsUpdates.select(json.joinToString(",", "[", "]"), current)
    check(select(release("v1.0.22","1.0.22"))?.version.toString() == "1.0.22")
    check(select(release("v1.0.21","1.0.21"), release("v1.0.20","1.0.20")) == null)
    check(select(release("v1.0.22","1.0.22",legacy=true),release("windows-v1.0.22","1.0.22")) == null)
    check(select(release("v1.0.22","1.0.22",draft=true),release("v1.0.22","1.0.22",preview=true)) == null)
    check(select(release("v1.0.22","1.0.22",bad=true),release("v1.0.22","1.0.22",duplicate=true)) == null)
    check(select(release("v1.0.22","1.0.22"),release("v1.0.30","1.0.30"))?.version.toString() == "1.0.30")
    val temp = java.nio.file.Files.createTempDirectory("nooir-update-test-")
    try {
        fun archive(path: String): ByteArray {
            val bytes = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(bytes).use { zip ->
                for (name in listOf("MihonNooir-Compose-Preview/MihonNooir-Compose-Preview.exe",
                    "MihonNooir-Compose-Preview/backend-java/bin/java.exe", path)) {
                    zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(byteArrayOf(1,2,3)); zip.closeEntry()
                }
            }
            return bytes.toByteArray()
        }
        fun hash(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val good = archive("MihonNooir-Compose-Preview/PREVIEW.txt")
        val target = temp.resolve("verified.zip")
        val expected = hash(good)
        check(ComposeUpdateDownload.expectedHash("$expected  ./verified.zip","verified.zip") == expected)
        check(runCatching { ComposeUpdateDownload.expectedHash("$expected  verified.zip\n$expected  verified.zip","verified.zip") }.isFailure)
        fun stage(bytes: ByteArray, checksum: String, path: java.nio.file.Path, length: Long = bytes.size.toLong()) =
            ComposeUpdateDownload.stage(bytes.inputStream(),length,checksum,path) {}
        check(stage(good,expected,target) == target)
        check(java.nio.file.Files.readAllBytes(target).contentEquals(good))
        check(runCatching { stage(good,expected,target) }.isFailure)
        check(runCatching { stage(good,"0".repeat(64),temp.resolve("wrong.zip")) }.isFailure)
        check(runCatching { stage(good,expected,temp.resolve("short.zip"),good.size.toLong()+1) }.isFailure)
        val traversal = archive("MihonNooir-Compose-Preview/../outside.exe")
        check(runCatching { stage(traversal,hash(traversal),temp.resolve("unsafe.zip")) }.isFailure)
        check(java.nio.file.Files.list(temp).use { it.count() } == 1L)
        val oldApp = java.nio.file.Files.createDirectory(temp.resolve("old-app"))
        val state = java.nio.file.Files.writeString(oldApp.resolve("library.marker"), "preserve")
        val newApp = temp.resolve("new-app")
        check(ComposePortableInstall.prepare(target,expected,newApp) {} == newApp)
        check(java.nio.file.Files.isRegularFile(newApp.resolve("MihonNooir-Compose-Preview.exe")))
        check(java.nio.file.Files.readString(state) == "preserve")
        check(runCatching { ComposePortableInstall.prepare(target,expected,newApp) {} }.isFailure)
        check(runCatching { ComposePortableInstall.prepare(target,"0".repeat(64),temp.resolve("modified")) {} }.isFailure)
        val bad = java.nio.file.Files.write(temp.resolve("bad.zip"),traversal)
        check(runCatching { ComposePortableInstall.prepare(bad,hash(traversal),temp.resolve("unsafe")) {} }.isFailure)
        val device = archive("MihonNooir-Compose-Preview/NUL.txt")
        val deviceFile = java.nio.file.Files.write(temp.resolve("device.zip"),device)
        check(runCatching { ComposePortableInstall.prepare(deviceFile,hash(device),temp.resolve("reserved")) {} }.isFailure)
        check(java.nio.file.Files.readString(state) == "preserve")
        check(!java.nio.file.Files.exists(temp.resolve("modified")) && !java.nio.file.Files.exists(temp.resolve("unsafe")))
        check(java.nio.file.Files.list(temp).use { list -> list.noneMatch { it.fileName.toString().startsWith(".nooir-install-") } })
        println("PASS: verified side-by-side portable preparation preserves old installation and rejects unsafe Windows paths")
        check(java.nio.file.Files.readAllBytes(target).contentEquals(good))
    } finally { temp.toFile().deleteRecursively() }
    println("PASS: Compose-only release selection, checksum verification, truncated/unsafe ZIP rejection, no overwrite or partial files")
}
