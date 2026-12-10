package suwayomi.tachidesk.manga.impl.extension

import suwayomi.tachidesk.manga.model.dataclass.ExtensionInfo

/**
 * Select catalog candidates without silently moving an installed package to a
 * different repository. The stored URL is a continuity hint, NOT signer proof.
 * Conflicts remain unavailable until an explicit repository selection exists.
 */
internal object CatalogCandidatePolicy {
    data class Installed(val storeIndexUrl: String?)

    fun select(
        found: List<ExtensionInfo>,
        installed: Map<String, Installed>,
    ): List<ExtensionInfo> =
        found.groupBy { it.pkgName }.mapNotNull { (pkgName, entries) ->
            val current = installed[pkgName]
            val eligible =
                if (current != null) {
                    val store = current.storeIndexUrl
                    if (store == null) emptyList() else entries.filter { it.storeIndexUrl == store }
                } else {
                    // Do not collapse different repositories into a highest-version winner.
                    if (entries.map { it.storeIndexUrl }.distinct().size == 1) entries else emptyList()
                }
            val newest = eligible.maxOfOrNull { it.versionCode }
            eligible.filter { it.versionCode == newest }.distinct().singleOrNull()
        }
}
