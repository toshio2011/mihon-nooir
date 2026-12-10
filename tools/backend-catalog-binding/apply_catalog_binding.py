#!/usr/bin/env python3
"""Reconstruct the catalog continuity candidate on a disposable pinned checkout.
This is not a complete signature policy, installer, or distribution approval.
"""
import pathlib
import subprocess
import sys

UPSTREAM = "40bc5da57820324ed0ae724cbbc020cc4673b594"
EXT = "server/src/main/kotlin/suwayomi/tachidesk/manga/impl/extension"
TARGET = EXT + "/ExtensionsList.kt"
POLICY = EXT + "/CatalogCandidatePolicy.kt"
EXPECTED_BLOB = "880b850a0b291755d4dc46188fdf66c2a55c8a1a"

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Pass a disposable clean pinned upstream checkout")
    root = pathlib.Path(sys.argv[1]).resolve(strict=True)
    def git(*args):
        return subprocess.check_output(["git", "-C", str(root), *args], text=True).strip()
    if git("rev-parse", "HEAD") != UPSTREAM or git("status", "--porcelain"):
        raise SystemExit("Refusing non-clean or different upstream checkout")
    if git("hash-object", TARGET) != EXPECTED_BLOB or (root / POLICY).exists():
        raise SystemExit("Unexpected upstream source preimage")
    def replace_once(source, old, new):
        if source.count(old) != 1:
            raise ValueError("Source anchor mismatch: " + old)
        return source.replace(old, new)
    source = (root / TARGET).read_text(encoding="utf-8")
    source = replace_once(source, """            transaction {
                val uniqueExtensions =
                    foundExtensions
                        .groupBy { it.pkgName }
                        .mapValues { (_, extension) ->
                            extension.maxBy { it.versionCode }
                        }.values
                val installedExtensions =
                    ExtensionTable
                        .selectAll()
                        .toList()
                        .associateBy { it[ExtensionTable.pkgName] }
""", """            // Fail closed while refreshing. Never retain an old target from
            // a removed or now-ambiguous catalog.
            updateMap.clear()
            val nextUpdates = mutableMapOf<String, ExtensionInfo>()
            transaction {
                val installedExtensions =
                    ExtensionTable
                        .selectAll()
                        .toList()
                        .associateBy { it[ExtensionTable.pkgName] }
                val installedOwners = installedExtensions
                    .filterValues { it[ExtensionTable.isInstalled] }
                    .mapValues { CatalogCandidatePolicy.Installed(it.value[ExtensionTable.storeIndexUrl]) }
                val uniqueExtensions = CatalogCandidatePolicy.select(foundExtensions, installedOwners)
""")
    source = replace_once(source, """                                    // Always update icon url and repo
                                    this[ExtensionTable.iconUrl] = foundExtension.iconUrl
                                    this[ExtensionTable.storeIndexUrl] = foundExtension.storeIndexUrl
""", """                                    // The policy has already restricted this
                                    // candidate to the installed repository.
                                    this[ExtensionTable.iconUrl] = foundExtension.iconUrl
                                    this[ExtensionTable.storeIndexUrl] = extensionRecord[ExtensionTable.storeIndexUrl]
""")
    source = replace_once(source, "updateMap.putIfAbsent(foundExtension.pkgName, foundExtension)",
                          "nextUpdates[foundExtension.pkgName] = foundExtension")
    source = replace_once(source, """                        it[isObsolete] = true
                    }
                }

                // is not installed""", """                        it[isObsolete] = true
                        it[hasUpdate] = false
                    }
                }

                // is not installed""")
    # Standalone installs remain usable, but cannot gain an automatic catalog
    # target. Clear old flags without falsely marking them obsolete.
    source = replace_once(source, """                // deal with obsolete extensions
""", """                val standalonePackages = installedOwners.filterValues { it.storeIndexUrl == null }.keys
                if (standalonePackages.isNotEmpty()) {
                    ExtensionTable.update({ ExtensionTable.pkgName inList standalonePackages.toList() }) {
                        it[hasUpdate] = false
                    }
                }

                // deal with obsolete extensions
""")
    source = replace_once(source, """                if (removeExtensions.isNotEmpty()) {
                    ExtensionTable.deleteWhere { ExtensionTable.pkgName inList removeExtensions }
                }
            }
        }
    }
}
""", """                if (removeExtensions.isNotEmpty()) {
                    ExtensionTable.deleteWhere { ExtensionTable.pkgName inList removeExtensions }
                }
            }
            // Publish only targets from a successful DB transaction. This does
            // not replace the installer mutation lock or signer/byte checks.
            updateMap.putAll(nextUpdates)
        }
    }
}
""")
    (root / TARGET).write_text(source, encoding="utf-8", newline="\n")
    (root / POLICY).write_text(
        (pathlib.Path(__file__).resolve().parent / "CatalogCandidatePolicy.kt").read_text(encoding="utf-8"),
        encoding="utf-8", newline="\n")
    subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
    if set(git("diff", "--name-only").splitlines()) != {TARGET}:
        raise SystemExit("Unexpected changed tracked files")
    if set(git("ls-files", "--others", "--exclude-standard").splitlines()) != {POLICY}:
        raise SystemExit("Unexpected untracked files")
    print("PASS: exact pinned source reconstruction; no binary built or promoted")

if __name__ == "__main__":
    main()
