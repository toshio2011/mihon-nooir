package dev.nooir.desktop.compose

import java.nio.file.Path
import dev.nooir.desktop.suwayomi.SuwayomiProcessManager

fun main() {
    val p = ReleaseBackendBundle
    check(p.pinnedDigest(null) == null && p.pinnedDigest("\n") == null)
    val sha = "b".repeat(64)
    check(p.pinnedDigest(sha + "\n") == sha)
    for (invalid in listOf("sha256=" + sha, sha.uppercase(), sha + "b", "sha" + sha)) {
        check(runCatching { p.pinnedDigest(invalid) }.isFailure)
    }
    check(p.imageFromJavaHome("Windows 11", Path.of("NooirHub/runtime")) == Path.of("NooirHub"))
    check(p.imageFromJavaHome("Linux", Path.of("NooirHub/runtime")) == null)
    check(p.imageFromJavaHome("Windows 11", Path.of("somewhere/jre")) == null)
    val j = Path.of(SuwayomiProcessManager.PINNED_JAR)
    val preview = SuwayomiProcessManager.command(Path.of("java"), j, Path.of("data"), 4567)
    val release = SuwayomiProcessManager.command(Path.of("java"), j, Path.of("data"), 4567, releaseBackend = true)
    check("-Dnooir.owned.release=true" !in preview)
    check(release.count { it == "-Dnooir.owned.release=true" } == 1)
    check(release.indexOf("-Dnooir.owned.release=true") < release.indexOf("-jar"))
    check(release.filterNot { it == "-Dnooir.owned.release=true" } == preview)
    println("PASS: release digest validation and Windows app-image path; preview remains off by default")
}
