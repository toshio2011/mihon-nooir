package dev.nooir.desktop.compose

import dev.nooir.desktop.suwayomi.MiniJson
import dev.nooir.desktop.suwayomi.asList
import dev.nooir.desktop.suwayomi.asObject
import dev.nooir.desktop.ui.WindowsReleaseVersion
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets

internal data class ComposeUpdate(val version: WindowsReleaseVersion, val page: URI)

internal object ComposeWindowsUpdates {
    private const val ROOT = "https://github.com/toshio2011/mihon-nooir"
    private const val API = "https://api.github.com/repos/toshio2011/mihon-nooir/releases?per_page=100"
    fun select(json: String, current: WindowsReleaseVersion): ComposeUpdate? =
        MiniJson.parse(json).asList().mapNotNull { item ->
            val release = item.asObject()
            if (release["draft"] != false || release["prerelease"] != false) return@mapNotNull null
            val tag = release["tag_name"] as? String ?: return@mapNotNull null
            if (!tag.startsWith("v")) return@mapNotNull null
            val version = WindowsReleaseVersion.parse(tag.removePrefix("v")) ?: return@mapNotNull null
            if (version <= current) return@mapNotNull null
            val page = "$ROOT/releases/tag/$tag"
            if (release["html_url"] != page) return@mapNotNull null
            val assets = (release["assets"] as? List<*>)?.map { it.asObject() } ?: return@mapNotNull null
            fun exact(name: String): Boolean {
                val matches = assets.filter { it["name"] == name }
                if (matches.size != 1) return false
                val asset = matches.single()
                return asset["state"] == "uploaded" &&
                    (asset["size"] as? Number)?.toLong()?.let { it > 0 } == true &&
                    asset["browser_download_url"] == "$ROOT/releases/download/$tag/$name"
            }
            if (!exact("MihonNooir-Compose-Windows-$version-x64.zip") ||
                !exact("SHA256SUMS-compose-windows.txt")) return@mapNotNull null
            ComposeUpdate(version, URI(page))
        }.maxByOrNull { it.version }

    fun check(current: WindowsReleaseVersion): ComposeUpdate? {
        val c = URI(API).toURL().openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 8000
            c.readTimeout = 15000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "MihonNooir-Compose/$current")
            require(c.responseCode == 200) { "Update check failed: HTTP " + c.responseCode }
            val bytes = c.inputStream.use { it.readNBytes(4_000_001) }
            require(bytes.size <= 4_000_000) { "Release response exceeds safe size limit" }
            return select(String(bytes, StandardCharsets.UTF_8), current)
        } finally { c.disconnect() }
    }
}
