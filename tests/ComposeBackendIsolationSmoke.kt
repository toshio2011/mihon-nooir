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
    } finally {
        Files.walk(sandbox).use { paths -> paths.sorted(java.util.Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
    }
}
