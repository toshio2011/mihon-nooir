# Native desktop previews — v1.0.22

> **Scope:** the legacy Swing previews remain public v1.0.22. The new Nooir Hub test candidate is Windows x64 Compose only, not a new Swing, ARM64, macOS or Linux release. [Candidate testing](NOOIR_HUB_TESTING.md).

[All release downloads](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22) · [SHA-256 checksums](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/SHA256SUMS-native-desktop.txt)

These packages use the earlier Swing desktop interface, not the Android-inspired Compose interface. For Windows x64, the [Compose guide](WINDOWS_COMPOSE_PREVIEW_GUIDE.md) describes the recommended newer interface. All native previews are unsigned or not notarized. Java 21 is bundled; compatible extensions and Suwayomi setup are separate.

| Platform | Packages |
|---|---|
| windows-x64 | [MSI](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Windows-1.0.22-x64.msi) · [ZIP](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Windows-1.0.22-x64.zip) |
| windows-arm64 | [ZIP](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-windows-arm64.zip) |
| macos-x64 | [DMG](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-macos-x64.dmg) · [Portable TAR.GZ](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-macos-x64.tar.gz) |
| macos-arm64 | [DMG](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-macos-arm64.dmg) · [Portable TAR.GZ](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-macos-arm64.tar.gz) |
| linux-x64 | [DEB](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-linux-x64.deb) · [RPM](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-linux-x64.rpm) · [Portable TAR.GZ](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-linux-x64.tar.gz) |
| linux-arm64 | [DEB](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-linux-arm64.deb) · [RPM](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-linux-arm64.rpm) · [Portable TAR.GZ](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Desktop-1.0.22-linux-arm64.tar.gz) |

## Install and run

The hardware chooser now separates Stock and CrossPoint firmware for the seven supported hardware models. The format menu follows the selected firmware profile. See [device profiles](DEVICE_PROFILES.md).

- Windows: extract the matching ZIP and launch the EXE, keeping its runtime and app files together; x64 also has a per-user MSI. Windows ARM64 has only a portable ZIP.
- macOS: choose the correct Apple Silicon or Intel package. Open the DMG or extract the TAR.GZ and move the app to an appropriate applications folder. Check the official checksum first; unsigned/notarized status may trigger Gatekeeper restrictions. Do not disable system security protections.
- Linux: use the package matching your architecture and distribution (DEB or RPM), or extract TAR.GZ with a tool preserving executable permissions. Launch from the extracted app's bin directory. Installation dependencies may vary by distribution.

Verify downloads using the published native checksum manifest. On macOS/Linux use `shasum -a 256 filename` or `sha256sum filename`; on Windows use PowerShell `Get-FileHash -Algorithm SHA256 filename`. Compare the full digest.

Back up the existing library, downloads, settings and server data. Do not run multiple desktop instances against the same data folder or local server concurrently. The default data directory is `~/.mihonnooir`; an explicit absolute `MIHONNOOIR_DATA_DIR` can isolate a test. No migration or merging is automatic. Use the existing native [desktop development instructions](../desktop/README.md) for the legacy interface and optional Suwayomi setup. Native updates are manual; do not install the Compose archive over a Swing installation.

## Verification and limitations

The [native acceptance workflow](https://github.com/toshio2011/mihon-nooir/actions/runs/46368451272) passed all native matrix jobs, including packaged runtime conversion, Swing GUI QA, architecture, copied portable app and pinned real Suwayomi tests. Linux installer payloads were extracted, macOS DMGs mounted, and the Windows x64 MSI synthetic upgrade tested. Full real-device installation/extension/library acceptance is not certified. These packages are alternatives, not Compose ports.
