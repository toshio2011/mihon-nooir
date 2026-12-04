# Local Windows repaired-backend testing fallback

This is a **source build recipe**, not a downloadable desktop installer. It is an alternative to publicly redistributing the currently unresolved third-party runtime components. It reuses the accepted Windows workflow at 813e496fd3267052bad99ea301acc7fdd841c79b (run 47146120345), including actual migration, rollback, external synthetic JAR, extracted app setup, persistence and shutdown tests. No production trust change. The ordinary Windows library is never used for patched testing. The exact signed Android artifact remains 15786473349.

Prerequisites: Windows x64, Git Bash, Git, authenticated gh CLI (read access only), Python 3.12, Temurin JDK 21 with JAVA_HOME, Gradle 8.12.1, PowerShell 7, sufficient disk/network, an interactive Windows session and a free localhost port 4567. Close the existing desktop application. Use a **new short directory** outside all existing libraries/checkouts. The recipe downloads pinned previous artifacts and verifies their SHA-256; if any expires, stop and recover the same verified inputs, do not substitute arbitrary files. Java runtime and dependencies are obtained locally from their original providers/build infrastructure, not redistributed by this script.

From Git Bash run:

```bash
bash desktop/backend-repair/build-local-nooir-windows.sh D:/nooir-local-qa-20261204
````

After all tests pass, `delivery/Nooir-Hub-Windows-Isolated-QA` contains the reconstructed application and locally built repaired backend. Run `delivery/Start-Nooir-Hub-Isolated-QA.ps1` using PowerShell 7. It sets a separate data directory and explicit QA marker; do not point it at your existing library. Matching generated source and evidence remain beside the local package. The wrapper is newly authored from previously successful workflow blocks; it has not yet been executed on a local Windows machine and is not a confirmed installer. The binary is rebuilt and checked locally rather than asserted byte-identical to an earlier runner. Do not publish it. Public distribution review remains separate.
