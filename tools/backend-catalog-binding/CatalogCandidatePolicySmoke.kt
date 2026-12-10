package suwayomi.tachidesk.manga.impl.extension

import suwayomi.tachidesk.manga.model.dataclass.ContentWarning
import suwayomi.tachidesk.manga.model.dataclass.ExtensionInfo

private const val A = "https://a.example/index"
private const val B = "https://b.example/index"
private const val PKG = "dev.nooir.qa"

private fun candidate(store: String, version: Long, apk: String = "$store/$version.apk", pkg: String = PKG) =
    ExtensionInfo(store, "Fixture", pkg, apk, null, "$store/icon", "1.6",
        version, "1.6.$version", "en", ContentWarning.SAFE, emptyList())

fun main() {
    val a = candidate(A, 2)
    val b = candidate(B, 99)
    val installed = mapOf(PKG to CatalogCandidatePolicy.Installed(A))
    val standalone = mapOf(PKG to CatalogCandidatePolicy.Installed(null))
    fun pick(items: List<ExtensionInfo>, owners: Map<String, CatalogCandidatePolicy.Installed> = emptyMap()) =
        CatalogCandidatePolicy.select(items, owners)

    check(pick(listOf(a, b), installed) == listOf(a))
    check(pick(listOf(b, a), installed) == listOf(a))
    check(pick(listOf(b), installed).isEmpty())
    check(pick(listOf(a, b), standalone).isEmpty())
    check(pick(listOf(a), standalone).isEmpty())
    check(pick(listOf(a, b)).isEmpty())
    check(pick(listOf(a, a)) == listOf(a))
    check(pick(listOf(a, a.copy(apkUrl = "$A/other.apk")), installed).isEmpty())
    check(pick(listOf(a, candidate(A, 3)), installed) == listOf(candidate(A, 3)))
    check(pick(listOf(a, candidate(A, 3))) == listOf(candidate(A, 3)))
    check(pick(emptyList(), installed).isEmpty())
    val independent = candidate(B, 1, pkg = "dev.nooir.other")
    check(pick(listOf(a, b, independent)) == listOf(independent))
    println("PASS: 12 catalog conflict cases; installed repository continuity, no implicit switch or ambiguous winner")
}
