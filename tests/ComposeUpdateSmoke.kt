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
    println("PASS: Compose-only stable Windows release selection")
}
