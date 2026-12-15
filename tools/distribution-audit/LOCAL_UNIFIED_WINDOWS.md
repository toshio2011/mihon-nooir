# Personal Windows test build — consolidated application

The exact consolidated app 6284639 passed actual same-package Windows launcher, restart, signed extension and concurrent download/reader/conversion tests in [48984043734](https://github.com/toshio2011/mihon-nooir/actions/runs/48984043734). Public executable distribution is not cleared. This local source-build path is for the owner's own isolated testing; it does not publish or authorize redistribution.

Requirements: Windows x64; PowerShell 7; Git for Windows with Bash; Python 3.12; Gradle 8.12.1; JDK 21 (JAVA_HOME and PATH). Internet and free disk space required. GitHub CLI authenticated via `gh auth login` is required only if the metadata-only class-name inventory has not been supplied. The script verifies its exact SHA-256 before using it; it contains no SDK binary. Artifact 15560562217 must remain available.

From a PowerShell 7 window, with the prerequisites available:

```powershell
git clone --branch audit/nooir-owner-combined-delivery-20261211 --single-branch https://github.com/toshio2011/mihon-nooir.git nooir-test-recipe
cd nooir-test-recipe
.\tools\distribution-audit\build-local-unified-windows.ps1 -BuildRoot D:\NooirHub-local-QA -VerifyLauncher
```

Use a new directory (change the drive/path if required). If you have the original metadata ZIP, pass `-PriorInventoryZip C:\path\prior-inventory.zip` instead of using GitHub CLI. The script independently builds the pinned source-generated backend, includes the accepted progress regression suite, builds the app and checks the actual native launcher setup/cancellation/restart in a separate smoke library. It retains a local ZIP and `Start-Nooir-Hub-QA.ps1`. Start with that script, not the executable directly. No standalone Suwayomi install is necessary; close an existing service on port 4567 first. Do not point the QA build at your existing reading library. The local binary need not match the CI byte hash.

The exact wrapper validation workflow runs on Windows and retains only evidence, not the executable. Until that run passes, the wrapper is unvalidated end-to-end; underlying application staging is already green. Production WebView and distribution clearance are separate.

Wrapper run [49200909218](https://github.com/toshio2011/mihon-nooir/actions/runs/49200909218) built the app and backend and passed cache import, but launcher verification correctly rejected a smoke library outside the wrapper's RUNNER_TEMP (logs) root. The wrapper now creates a fresh dedicated descendant of that root; the verifier's isolation check is unchanged. Inventory warnings remain distribution review items. Exact wrapper acceptance is still pending.

Run [49203950522](https://github.com/toshio2011/mihon-nooir/actions/runs/49203950522) passed actual launcher cancellation and reached the installation confirmation, then failed GraphQL readiness. No server diagnostic was retained, so root cause is not established. Wrapper now checks the copied Java runtime, uses the exact previously accepted synthetic persistence fixture, verifies restart/normal shutdown, uses a shorter dedicated smoke directory, and preserves only bounded synthetic log and cache identity diagnostics even on failure. The original application and isolation verifier are unchanged. Empty-library first startup remains a separate acceptance case if the fixture passes.

Run [49272924689](https://github.com/toshio2011/mihon-nooir/actions/runs/49272924689) proved the correct backend JAR was installed and the real CEF download finished, but the readiness predicate still timed out. Source inspection found a concrete verifier incompatibility: the wrapper enables Set-StrictMode Latest; the frozen verifier reads optional GraphQL `errors` directly and silently catches exceptions while polling. A normal success response can omit that property. The wrapper now runs only the legacy verifier in a scoped non-strict context (as in the accepted consolidated workflow) while retaining strict mode everywhere else. A small preflight reproduces the missing-property failure, verifies the non-strict predicate accepts the same response and asserts wrapper strict mode remains active. This is a targeted fix for the observed failure; full native acceptance is required before declaring it resolved. No core changes, no relaxed backend digest or isolation gate, and no binary artifact is uploaded by this workflow.
