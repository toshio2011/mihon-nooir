# Nooir Hub personal Windows source-build kit

This is the source-only kit for the exact Windows build wrapper that passed CI on 15 December 2026 (run 49437698624). It is not an installer and contains no prebuilt app or backend.

Requirements: Windows x64, PowerShell 7, Git for Windows including Bash, Python 3.12, Gradle 8.12.1, JDK 21 (JAVA_HOME and PATH), internet and sufficient disk space.

Extract the entire kit to a folder, open PowerShell 7 in that folder, and run:

    .\build-local-unified-windows.ps1 -BuildRoot D:\NooirHub-local-QA -VerifyLauncher

Choose a new build directory; change the drive/path as necessary. The supplied prior-inventory.zip is metadata only and the wrapper checks its SHA-256. GitHub CLI authentication is not needed for that input. The build retrieves pinned public source and dependencies; it does not require a separately installed Suwayomi service.

When finished, use the generated Start-Nooir-Hub-QA.ps1 in the build root. The local portable ZIP is Nooir-Hub-Windows-local-QA.zip. Keep the isolated test library separate from your normal library. Close any existing service using port 4567 first. Do not redistribute. Production WebView and final public distribution are not cleared.

Validated source wrapper revision: 37fea93fe9c1db8cfd8a7b8e3a0942e0c7702c98
Application revision: 6284639cf45395006c2b0250ce922aad8ceb95d3
Validation: https://github.com/toshio2011/mihon-nooir/actions/runs/49437698624
