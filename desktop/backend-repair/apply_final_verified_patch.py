#!/usr/bin/env python3
"""Reconstruct the final bounded diagnostic source tested in CI 46614944464.

Not a binary trust grant or a distribution approval. The original diagnostic
recipe remains unchanged. Run on a clean, disposable pinned upstream checkout.
"""
import pathlib
import subprocess
import sys

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Pass a clean disposable pinned upstream checkout")
    root = pathlib.Path(sys.argv[1]).resolve(strict=True)
    original = pathlib.Path(__file__).with_name("apply_verified_patch.py")
    subprocess.run([sys.executable, str(original), str(root)], check=True)
    path = root / "server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/BackupMutation.kt"
    source = path.read_text(encoding="utf-8")
    def replace_once(old, new):
        nonlocal source
        if source.count(old) != 1:
            raise SystemExit("Unexpected final patch anchor: " + old)
        source = source.replace(old, new)
    replace_once("state != null && state != ProtoBackupImport.BackupRestoreState.Idle", "state != null")
    replace_once("            val restoreId =\n",
        '            java.util.zip.GZIPInputStream(owned.inputStream()).use { expanded ->\n'
        '                val buffer = ByteArray(64 * 1024)\n'
        '                var total = 0L\n'
        '                while (true) {\n'
        '                    val n = expanded.read(buffer)\n'
        '                    if (n < 0) break\n'
        '                    total += n\n'
        '                    require(total <= 64L * 1024 * 1024) { "Expanded backup exceeds diagnostic limit" }\n'
        '                }\n'
        '                require(total > 0) { "Expanded backup is empty" }\n'
        '            }\n'
        '            val restoreId =\n')
    path.write_text(source, encoding="utf-8", newline="\n")
    subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
    print("Final bounded diagnostic source reconstructed; verify full source blobs against the retained original build patch.")

if __name__ == "__main__":
    main()
