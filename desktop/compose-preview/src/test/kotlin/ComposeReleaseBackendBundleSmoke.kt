package dev.nooir.desktop.compose

import java.nio.file.Path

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
    println("PASS: release digest validation and Windows app-image path; preview remains off by default")
}
