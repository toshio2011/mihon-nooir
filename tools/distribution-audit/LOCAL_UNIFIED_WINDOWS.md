# Local unified Windows fallback (source-only)

While the final downloadable package is gated on distribution review, a Windows owner can build a separate local QA installation from the exact pinned integration source. This is not a public release or a replacement for the normal library.

Prerequisites: Windows x64, JDK 21 with JAVA_HOME set, Gradle 8.12.1, Python 3, Git for Windows Bash and Info-ZIP. The script downloads and builds dependencies locally; no separate Suwayomi installation is needed. Allow sufficient disk space for both source trees, Gradle caches and the two Java images.

Run from PowerShell with a new directory, e.g.:

```powershell
.\build-local-unified-windows.ps1 -BuildRoot D:\nooir-unified-private-qa
```

Then run the generated Start-Nooir-Hub-QA.ps1. The app will offer verified backend setup. It has a separate explicitly marked test data root. Never point it at a normal MihonNooir library. Close any existing service on port 4567 before starting; the script will not stop other processes. The local package is not for redistribution. This wrapper is new and has not itself been executed on Windows; the underlying native acceptance sequence passed on hosted Windows at 6837220 and 5b45e91. The newer stub retry wrapper is being validated by workflow 48690834095. Exact final package legal review is still pending. The SDK prebuilt metadata explicitly flags special licensing conditions (https://android.googlesource.com/platform/prebuilts/sdk/+/master/Android.bp); the exact pinned notice has not yet been retrieved. MPL-covered backend modifications require source access and notices (https://www.mozilla.org/en-US/MPL/2.0/ section 3). No public promotion is authorized.
