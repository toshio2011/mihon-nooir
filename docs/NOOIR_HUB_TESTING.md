# Nooir Hub — Android and Windows test candidate

**6 December 2026: ready for maintainer hands-on testing, not a public release.**

Nooir Hub is the forthcoming name of MihonNooir. The latest public release remains [MihonNooir v1.0.22](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22). This guide describes the exact accepted test packages only. Windows displays 1.0.22-preview; the successor public version and date have not been selected.

[All guides](README.md) · [Public Android installation](GETTING_STARTED.md) · [Public Windows guide](WINDOWS_COMPOSE_PREVIEW_GUIDE.md) · [Release readiness](NOOIR_HUB_RELEASE_READINESS.md)

## Download the exact candidates

| Platform | Artifact and verification | Retention deadline (MYT) |
|---|---|---|
| Android | [Corrected signed APKs](https://github.com/toshio2011/mihon-nooir/actions/runs/47254563026/artifacts/15806395635), [successful run](https://github.com/toshio2011/mihon-nooir/actions/runs/47254563026) | 11 December 2026, 11:36 AM |
| Windows x64 | [Isolated test ZIP](https://github.com/toshio2011/mihon-nooir/actions/runs/47498286535/artifacts/15924031877), [successful run](https://github.com/toshio2011/mihon-nooir/actions/runs/47498286535) | 19 December 2026, 4:31 PM |

GitHub login required. The Windows outer artifact is approximately 453 MB. These are temporary Actions artifacts, not permanent release assets. Do not use the superseded Android preview-crash APK, a debug APK, or an older Windows evidence-only artifact.

Outer artifact SHA-256:
- Android: `293509260bdc60142d023727ae290bac0179b73a784bda5ef17404c3c3199d25`
- Windows: `0594f8442e44c0b22fa018959b79cd189b8671d0e478882b41ed8011723b401b`

Windows inner ZIP SHA-256: `37219381b0754aa863e1c730adea24dc942e9a1540a895037b94008e916dbe29`. Compare the included SHA256SUMS.txt. The outer digest does not apply to an individual APK or the inner ZIP. Preserve original APKs and use included checksums where provided.

## Android: install and check the corrected candidate

1. Back up the existing library and settings; separately preserve important downloaded chapter files. Use a spare device or profile if you do not want to risk your daily library.
2. Extract the Actions archive. Choose the matching ABI APK (most modern phones use ARM64; universal is an alternative).
3. Install the **corrected signed candidate** over the official app if Android accepts it. Android 16 in-place upgrade and signing identity were verified. If version/package/signature installation fails, stop. Do not uninstall, clear data, force a downgrade or substitute a debug APK.
4. Check the new Nooir Hub label, icon and About, then library, extensions, categories, preferences, downloads, history and progress. Backups do not automatically include every downloaded image or credential.
5. Test selected chapter Export and **Live preview**: Original/Converted, source-page and converted-screen navigation, changed settings and reopening, rapid page changes and dismissal. Inspect actual finished XTC/XTCH. The corrected candidate addresses premature bitmap recycling causing the reported Android 16 crash.

This is controlled testing, not a recommendation for public users to install arbitrary Actions artifacts.

## Windows: isolated candidate installation

This package is not the public v1.0.22 preview, normal production upgrade, or legacy Swing desktop app.

1. Extract the outer Actions ZIP. Verify the inner `Nooir-Hub-Windows-x64-Isolated-Test.zip` against SHA256SUMS.txt, then extract it to a new writable folder. Keep the entire tree, including source and notices.
2. Install a trusted **Java 21 JDK** separately (for example [Eclipse Temurin](https://adoptium.net/temurin/releases/?version=21)) and [PowerShell 7](https://learn.microsoft.com/powershell/scripting/install/installing-powershell-on-windows). Set JAVA_HOME to the actual JDK root, not its bin directory. The UI runtime is bundled; the backend JDK is not.
3. Close the existing desktop app and its own managed server normally. If another application occupies localhost port 4567, resolve the conflict without terminating unrelated processes.
4. Open PowerShell 7 in the extracted folder containing START-HERE.txt and the launcher. Run:

```powershell
& "$env:JAVA_HOME\bin\java.exe" -version
.\Start-Nooir-Hub-Isolated-QA.ps1
```

To verify the inner ZIP before extraction, run `Get-FileHash .\Nooir-Hub-Windows-x64-Isolated-Test.zip -Algorithm SHA256` in its containing folder. If JAVA_HOME is missing, configure it with your actual installed path. If execution policy or Windows security blocks the script, verify the download and report the message; do not disable security protections.

The launcher creates `isolated-test-data` beside the package, marks the dedicated QA root, selects external Java 21, and restores its environment flags on exit. The original EXE filename `MihonNooir-Compose-Preview.exe` is intentional compatibility naming. Do not launch the raw EXE for this isolated test, change its backend pin, or point the launcher at production data.

Choose the managed-backend setup when prompted. Approve the verified local packaged backend, or cancel and confirm it does not start. On relaunch, the same isolated root should preserve test data. Do not delete it between restart tests.

## Hands-on acceptance checklist

| Task | Expected result |
|---|---|
| Branding | New NH icon and label; light/dark themes; note unexpected old-brand labels. |
| Reader | Open chapters, navigate, save and resume; Windows fit modes, direction, fullscreen and page layouts. Test keyboard, zoom and physical touchpad. |
| Manga export and preview | Select chapters; Original/Converted, source-page and split navigation, adjust settings, cancel/reopen; inspect actual XTC/XTCH. |
| Local conversion | CBZ/ZIP, image/prose EPUB and small PDF; verify actual output and no overwrite. [Conversion](CONVERSION.md). |
| Web and queue | Permitted public URLs and small files; cover, chapter order, queue failure/retry. [Nooir Tools](NOOIR_TOOLS_QUICK_START.md). |
| Backup round trip | Use copies and isolated Windows data; review Android backup and restore, create desktop backup, test Android restore only in a recoverable test profile. Compare categories, pages, bookmarks, history, missing source IDs. |
| Extensions | Configure a trusted repository, review signing identity and explicitly approve compatible packages; test legacy sources without forcing untrusted installations. |
| Windows persistence | Save later page and bookmark; close normally and relaunch via script; compare retained manga/chapter/page/bookmark. |
| Reader transfer | Test actual compatible reader firmware, small file with new name, receiver confirmation and actual book readability. [Transfer](SEND_TO_DEVICE.md). |

CI verified native Windows launch/close, setup/cancel, managed backend persistence and two normal child exits; a synthetic external legacy 1.4 extension executed on official and generated backend variants. It did not prove all real sources, gestures, physical reader firmware, personal-library migration or production upgrade.

## Report a problem

Record platform, artifact ID, OS/device, task, expected/actual behavior and steps. Include screenshots or bounded logs only after removing private library names, credentials, private URLs and personal information. Keep backups and test inputs separate. [Report an issue](https://github.com/toshio2011/mihon-nooir/issues).

Existing visual guides use older real captures, not candidate screenshots. See [remaining release gates](NOOIR_HUB_RELEASE_READINESS.md).
