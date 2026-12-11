# Personal Windows build fallback — exact tested recipe

The public executable distribution review is still open. A Windows owner can independently build the accepted Windows-only recipe for personal testing. This does not grant permission to redistribute any resulting binary. The pinned underlying recipe passed actual Windows launcher, same-binary signed extension tests, and portable ZIP staging in [48717666153](https://github.com/toshio2011/mihon-nooir/actions/runs/48717666153). The PowerShell wrapper itself is not yet end-to-end tested.

Requirements: Windows x64; PowerShell 7; Git for Windows (including Bash); Python 3.12; Gradle 8.12.1; JDK 21 (JAVA_HOME and PATH). Internet and free disk space are required. Do not use an existing data directory.

The source-only script needs the metadata-only prior inventory ZIP, SHA-256 553f3069ab4e69ab32c4302705c24793b3c94a18fb9f3af7b4f22f086641dcac, Actions artifact 15560562217. Place it beside the script as prior-inventory.zip.

Run:

```powershell
.\build-local-unified-windows.ps1 -BuildRoot D:\NooirHub-local-QA
```

The script clones pinned application 062040ea1de7c885caf7399057d4baa362c43b18 and audited Windows-only generator recipe 2777e0f0168cabdad2dc099b5070f492c96a078f, recreates the backend from pinned Suwayomi source, excludes the Linux-only GNOME archive, builds the desktop app with the exact locally generated backend hash and stages a separate portable image and ZIP. No separately installed Suwayomi or Android SDK prebuilt stub is required. Run the generated Start-Nooir-Hub-QA.ps1, not the executable by itself, for isolated managed-backend testing. Never use an existing library as the QA root. Local compilation and testing are distinct from the approved CI binary and may produce different bytes. No official release or public distribution is authorized.
