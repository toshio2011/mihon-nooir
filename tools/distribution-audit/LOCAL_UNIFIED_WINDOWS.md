# Local Nooir Hub Windows source build (optional fallback)

The native Windows launcher and signed-extension fixture passed against the same backend SHA-256 in [run 48712840535](https://github.com/toshio2011/mihon-nooir/actions/runs/48712840535). This is an optional source-only way to build the same pinned application and source-generated compatibility recipe for personal testing, while distribution review remains open. The wrapper itself has not been run on a Windows machine.

Prerequisites: Windows x64, JDK 21 (JAVA_HOME and PATH), Gradle 8.12.1, Python 3, Git for Windows Bash (curl/base64/sha256sum). No separately installed Suwayomi or Android SDK compatibility binary. Sufficient free disk space and internet access are required.

Download the metadata-only [prior class-name inventory](https://github.com/toshio2011/mihon-nooir/actions/runs/47295622919/artifacts/15560562217) from Actions. If that link is unavailable, obtain artifact 15560562217 via the GitHub Actions artifact API. Required ZIP SHA-256: 553f3069ab4e69ab32c4302705c24793b3c94a18fb9f3af7b4f22f086641dcac. Do not substitute a different inventory.

Run with PowerShell using a **new** build folder:

```powershell
.\build-local-unified-windows.ps1 -BuildRoot D:\nooir-unified-private-qa -PriorInventoryZip D:\Downloads\prior-inventory.zip
```

Then run the generated Start-Nooir-Hub-QA.ps1. The app explicitly offers managed setup and retains its own isolated test library. Close your own existing service on port 4567 before starting. Do not point this QA build at your normal library.

Exact application: 062040ea1de7c885caf7399057d4baa362c43b18; source-generation recipe: b2239f3f28fec913546a469723519c519ef43d2c; upstream: 40bc5da57820324ed0ae724cbbc020cc4673b594. The generator verifies the pinned public API signature and class-name metadata, compiles new compatibility declarations, and never uses the SDK prebuilt JAR. The local app's backend digest is derived from locally built bytes, not assumed byte-identical to hosted CI.

This fallback is not a downloadable prebuilt Windows ZIP, not an official release, and not clearance to redistribute third-party binaries. Final distribution review remains open.
