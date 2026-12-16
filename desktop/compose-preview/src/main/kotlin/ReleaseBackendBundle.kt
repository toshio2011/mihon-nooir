package dev.nooir.desktop.compose

import java.nio.file.Path

/** The digest lives in the built application, not a sidecar next to the server. */
internal object ReleaseBackendBundle {
    fun pinnedDigest(resource: String?): String? {
        val value = resource?.trim().orEmpty()
        if (value.isEmpty()) return null
        require(value.matches(Regex("[a-f0-9]{64}"))) { "Invalid pinned release backend digest" }
        return value
    }

    fun imageFromJavaHome(osName: String, javaHome: Path): Path? =
        javaHome.parent.takeIf { osName.startsWith("Windows") && javaHome.fileName?.toString() == "runtime" }
}
