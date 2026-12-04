package dev.nooir.desktop.compose

import java.nio.file.Files

fun main() {
    val sandbox = Files.createTempDirectory("nooir-isolation-smoke")
    try {
        val home = Files.createDirectory(sandbox.resolve("home"))
        val normal = Files.createDirectory(home.resolve(".mihonnooir"))
        val candidate = Files.createDirectory(sandbox.resolve("candidate"))
        val markerName = ".nooir-isolated-backend-qa"
        fun marked(path: java.nio.file.Path) = Files.writeString(path.resolve(markerName), "NOOIR_ISOLATED_BACKEND_QA_V1")
        fun reject(raw: String?) {
            check(runCatching { validateIsolatedBackendQaRoot(raw, home.toString()) }.isFailure) {
                "Unsafe QA root accepted: $raw"
            }
        }
        reject(null)
        reject("relative/path")
        reject(sandbox.resolve("missing").toString())
        reject(candidate.toString())
        marked(normal)
        reject(normal.toString())
        marked(home)
        reject(home.toString())
        val nested = Files.createDirectory(normal.resolve("nested"))
        marked(nested)
        reject(nested.toString())
        marked(candidate)
        check(validateIsolatedBackendQaRoot(candidate.toString(), home.toString()) == candidate.toRealPath())
        val external = candidate.resolve("external")
        if (runCatching { Files.createSymbolicLink(external, normal) }.isSuccess) {
            reject(candidate.toString())
            Files.delete(external)
        } else println("SKIP: platform does not allow symbolic link creation")
        check(validateIsolatedBackendQaRoot(candidate.toString(), home.toString()) == candidate.toRealPath())
        println("PASS: explicitly marked QA root accepted; missing, unmarked, relative, normal and overlapping roots refused")
        val image = Files.createDirectory(sandbox.resolve("image"))
        val jdk = Files.createDirectory(sandbox.resolve("jdk"))
        val externalJava = Files.createFile(jdk.resolve("java.exe"))
        val bundled = Files.createFile(image.resolve("java.exe"))
        val wrong = Files.createFile(jdk.resolve("not-java.exe"))
        check(resolveExternalQaJava(externalJava.toString(), image) == externalJava.toRealPath())
        for (raw in listOf("relative/java.exe", jdk.resolve("missing/java.exe").toString(),
            bundled.toString(), wrong.toString(), jdk.toString())) {
            check(runCatching { resolveExternalQaJava(raw, image) }.isFailure) { "Unsafe QA Java accepted: $raw" }
        }
        val alias = image.resolve("external-link")
        if (runCatching { Files.createSymbolicLink(alias, externalJava) }.isSuccess) {
            check(resolveExternalQaJava(alias.toString(), image) == externalJava.toRealPath())
        }
        println("PASS: external Java path accepted; relative, missing, bundled, wrong-name and directory paths refused")
        val pin = "0123456789abcdef".repeat(4)
        check(parseEmbeddedQaBackendDigest(pin.toByteArray(Charsets.US_ASCII)) == pin)
        for (bytes in listOf(null, ByteArray(0), "official-only".toByteArray(),
            pin.dropLast(1).toByteArray(), (pin + "\n").toByteArray(),
            pin.uppercase().toByteArray(), ("g" + pin.drop(1)).toByteArray(),
            ByteArray(64) { 0xff.toByte() })) {
            check(runCatching { parseEmbeddedQaBackendDigest(bytes) }.isFailure) {
                "Invalid or absent embedded QA pin accepted"
            }
        }
        println("PASS: exact embedded SHA-256 accepted; missing, malformed and official-only pins refused")


    } finally {
        Files.walk(sandbox).use { paths -> paths.sorted(java.util.Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
    }
}
