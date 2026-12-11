# Nooir Hub — current candidate visual guide (11 December 2026)

This guide describes the **unreleased** Nooir Hub development candidate, not the published MihonNooir v1.0.22. For ordinary installation, use the existing [Android guide](https://github.com/toshio2011/mihon-nooir/blob/062040ea1de7c885caf7399057d4baa362c43b18/docs/GETTING_STARTED.md) and [Windows preview guide](https://github.com/toshio2011/mihon-nooir/blob/062040ea1de7c885caf7399057d4baa362c43b18/docs/WINDOWS_COMPOSE_PREVIEW_GUIDE.md). Do not install a debug APK over the signed app or uninstall your existing app. Keep a backup and original files.

## Actual screenshots — current integration candidate

These captures use synthetic QA content, not a real user's library. The desktop capture is the Compose application on a Linux virtual display, not an actual Windows screenshot. The separate native Windows test verified launcher, setup/cancellation, persistent reading progress and shutdown. Android captures are emulator results. All three screenshot archives come from CI at integration head 062040ea1de7c885caf7399057d4baa362c43b18.

| Task | Actual capture archive / filenames |
| --- | --- |
| Desktop library and details | [Desktop screenshots](https://github.com/toshio2011/mihon-nooir/actions/runs/48696773238/artifacts/16479834306): compose-library.png, compose-manga-details.png |
| Desktop reading | Same archive: compose-reader-page1.png, compose-reader-double-page.png, compose-reader-continuous.png, compose-reader-continuous-zoom.png, compose-reader-fullscreen.png |
| Desktop manga export and preview | Same archive: compose-chapter-selection.png, compose-export-ready.png, compose-export-dialog.png, compose-converted-book-preview.png, compose-export-complete.png, selected-chapter-live-preview.png |
| Desktop universal conversion and transfer | Same archive: compose-universal-hub.png, compose-universal-converter.png, compose-send-to-device.png, compose-activity-queue.png |
| Desktop backup, history and updates | Same archive: compose-backup.png, compose-history.png, compose-updates.png |
| Desktop web-to-EPUB | Same archive: compose-web-editor.png |
| Android web-to-EPUB | [Android editor captures](https://github.com/toshio2011/mihon-nooir/actions/runs/48696773532/artifacts/16481365331): 01-web-novel-editor.png, 02-combined-book.png, 03-combined-settings-1.png through 03-combined-settings-5.png |
| Android universal converter and actual exported pages | [Android converter and panel ZIP QA](https://github.com/toshio2011/mihon-nooir/actions/runs/48696773532/artifacts/16481070638): android-universal-converter-screenshots/01-universal-source-menu.png, 01c-actual-decoded-xtch-page.png, 03-epub-source-and-outputs.png, 05-dedicated-pdf-converter.png; android-epub-xtc-previews/ |

GitHub authentication and artifact retention apply. These are capture archives, not installable packages.

## Windows first launch (candidate only)

The managed backend is intended to be internal to Nooir Hub, with no separate Suwayomi installation. For the source-generated backend, [native Windows packaged acceptance](https://github.com/toshio2011/mihon-nooir/actions/runs/48705228955) passed in an isolated fixture library. The new package is not available for installation yet; do not substitute the review-only evidence ZIP. The shipped v1.0.22 preview still uses its original setup and official backend download.

When a reviewed test package is available: use the supplied isolated test-data instructions, keep the bundled Java and application folders together, ensure no unrelated service occupies port 4567, launch the app, explicitly approve managed setup, and verify the library and reading progress across a normal close/restart. Never delete your production library to resolve setup errors.

## Convert manga on Windows

Open a manga from the library, select the chapters, open the export workflow, choose a reader/device profile and output format, adjust manga/panel settings and use the preview before export. Save to a new local output location, then inspect the finished file before transferring. Keep original chapters. See [conversion and formats](https://github.com/toshio2011/mihon-nooir/blob/062040ea1de7c885caf7399057d4baa362c43b18/docs/CONVERSION.md) and the Windows guide for released UI labels.

## Android conversion

Open Nooir Tools / Universal Book Converter, choose the source type, select files and destination format, apply the reader profile and preview, then export. For manga chapter export use the chapter selection workflow. See the existing [Android user guide](https://github.com/toshio2011/mihon-nooir/blob/062040ea1de7c885caf7399057d4baa362c43b18/docs/GETTING_STARTED.md).

## What still needs visual documentation

- Native Windows setup, managed backend status and errors.
- Current extension store selection, trust/review and update confirmation; actual signed fixture still pending on the generated backend.
- Integrated source WebView UI is not shipped; do not promise embedded browser login.
- Full Android-to-Windows backup interchange and physical device transfer.
- Updated screenshots of actual released APK / portable Windows build after the owner accepts them.

The existing release guides remain valid for their stated versions. Replace historical images only with independently reviewed current captures, retain accessible alt text, and distinguish development from public release. No public release or distribution clearance is asserted here.
