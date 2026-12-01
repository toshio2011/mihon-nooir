package dev.nooir.desktop.compose

import dev.nooir.desktop.suwayomi.OfficialSuwayomiCache
import dev.nooir.desktop.suwayomi.SuwayomiProcessManager
import java.io.File
import java.nio.file.Files

/** Local bundle acceptance uses the actual tested backend, not a mock digest. */
fun main(args: Array<String>) {
    require(args.size == 1)
    val source = File(args.single()).canonicalFile
    val expected = "2257819dedbbec1b381a11bd9e1463ee150a829b763796e2b90ccf5a9d88abd1"
    check(SuwayomiProcessManager.sha256(source) == expected)
    val root = Files.createTempDirectory("nooir-local-backend-cache-")
    try {
        val legacy = root.resolve("server-cache").resolve(SuwayomiProcessManager.PINNED_JAR).toFile()
        legacy.parentFile.mkdirs()
        legacy.writeText("existing cache marker")
        val oldDigest = SuwayomiProcessManager.sha256(legacy)
        val folder = root.resolve("server-cache/nooir-owned-upload-qa")
        val cache = OfficialSuwayomiCache(directory = folder, expectedDigest = expected)
        check(cache.cachedOrNull() == null)
        val invalid = root.resolve("invalid.jar").toFile().apply { writeText("not a JAR") }
        check(runCatching { cache.importVerified(invalid) }.isFailure)
        check(cache.cachedOrNull() == null)
        val installed = cache.importVerified(source)
        check(installed == folder.resolve(SuwayomiProcessManager.PINNED_JAR).toFile())
        check(SuwayomiProcessManager.sha256(installed) == expected)
        check(cache.cachedOrNull() == installed)
        check(cache.importVerified(source) == installed)
        check(SuwayomiProcessManager.sha256(legacy) == oldDigest)
        check(SuwayomiProcessManager.sha256(source) == expected)
        check(folder.toFile().listFiles()!!.none { it.name.endsWith(".part") })
        installed.writeText("damaged existing entry")
        val damaged = installed.readBytes()
        check(runCatching { cache.importVerified(source) }.isFailure)
        check(installed.readBytes().contentEquals(damaged))
        check(cache.cachedOrNull() == null)
        check(SuwayomiProcessManager.sha256(legacy) == oldDigest)
        println("PASS: exact local backend install, idempotent cache reuse, tamper rejection, no overwrite and official cache preservation")
    } finally {
        root.toFile().deleteRecursively()
    }
}
