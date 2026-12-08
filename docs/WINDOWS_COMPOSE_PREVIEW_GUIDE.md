# MihonNooir — Windows user guide

> **Development preview:** App display version 1.0.22-preview; Windows package version 1.0.22. Public unsigned Windows x64 portable preview. Keep your existing app and original backups.

[Download Windows v1.0.22 portable preview](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/MihonNooir-Compose-Windows-1.0.22-x64.zip) · [SHA-256 checksum](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/SHA256SUMS-compose-windows.txt) · [Download actual screenshots and test logs](https://github.com/toshio2011/mihon-nooir/actions/runs/46284412615/artifacts/15319777055)

The screenshot ZIP contains the real application captures referenced beside each step. They use synthetic sample artwork and a loopback library, captured on a Linux virtual desktop. The same CI run passed the native Windows packaged-EXE launch test. The reviewed PNGs are embedded directly below; the archive is optional. GitHub login and artifact retention apply.

*Screenshots are displayed at a comfortable size. Click or tap any image to open the original full-resolution capture.*

**On this page:** [Install](#1-download-and-launch) · [Update](#update-mihonnooir) · [Backup](#2-restore-your-library-and-extensions) · [Read](#3-library-browse-and-reading) · [Export](#4-export-manga-for-an-e-reader) · [Convert](#5-universal-converter-local-manga-pdf-and-epub) · [Web](#6-web-to-epub) · [Queue](#7-activity-queue) · [Transfer](#8-send-to-device)

## Upcoming Nooir Hub isolated Windows test (not the public download)

The repaired-backend development candidate has passed native Windows synthetic tests for launch, setup, chapter/bookmark/page persistence across restart and normal shutdown. The final downloadable test package is not available yet. The public v1.0.22 preview linked above is unchanged.

Once an authorized isolated test package is delivered:

1. Extract it into a **new, dedicated folder**. Keep your normal installation and original backups.
2. Install a trusted Java 21 JDK separately and set `JAVA_HOME` to its installation directory. The test backend uses this external Java installation; the desktop app retains its own runtime.
3. Close your own existing local backend/application before testing. Port 4567 must be free; never terminate unrelated processes.
4. Open `Start-Nooir-Hub-Isolated-QA.ps1` with PowerShell 7 from the delivery directory. The launcher sets a dedicated marked `isolated-test-data` folder and the QA-only backend settings. Do not launch the EXE directly for this isolated test or point it at your normal library.
5. Test with a disposable library/backup copy: setup, browse and read, save reading position, close normally, reopen, and verify the saved state. Also test backup interchange, extensions, conversion and transfers with material you are entitled to use.

Keep the provided matching source, notices and checksums with the test build. This procedure is not a production migration or updater instruction. Final package distribution review and physical acceptance are still pending. [Engineering delivery notes](../desktop/backend-repair/LOCAL_WINDOWS_TEST_BUILD.md).

## 1. Download and launch

Extract the ZIP (and the inner ZIP if present), then open the application folder and run **MihonNooir-Compose-Preview.exe**. Keep the UI runtime and backend-java folders together. No separate Java installation is intended. This is an unsigned portable preview, not an installer or in-place upgrade.

To test with a separate data folder, open PowerShell in the extracted application folder:

```powershell
$env:MIHONNOOIR_DATA_DIR = 'D:\MihonNooirComposeTest'
.\MihonNooir-Compose-Preview.exe
```

Choose an available drive and a dedicated new folder. If a compatible local Suwayomi service already occupies port 4567, the app connects to it regardless of the data-folder override. Close your own existing service first if you intend an isolated test; never terminate unrelated processes.

On first launch, choose **Set up MihonNooir**, then explicitly approve the pinned official Suwayomi download. Later launches can start the verified cached service automatically. If setup fails, report the error without deleting existing data.

### Update MihonNooir

In the Windows x64 Compose preview, open **More → Check for updates**. This checks newer official combined release tags for a matching Compose package and its checksum; legacy Swing packages and Android APKs are not offered.

1. Select **Check for updates** in the dialog.
2. If a compatible update is found, select **Download update** and choose a folder. An existing ZIP is never overwritten.
3. Wait for checksum and archive verification to finish. Select **Install side by side**, then choose a parent folder for the new application.
4. When preparation succeeds, choose **Open new app folder**. Close the old application normally before launching **MihonNooir-Compose-Preview.exe** from the new folder.
5. Keep the same data-directory configuration, including any custom `MIHONNOIR_DATA_DIR` value, and confirm your library and settings before removing the old application. Retain a separate backup of important data.

The old application folder is not replaced and no new executable is launched automatically. If verification fails, retry the download or use **Release page**. The Windows preview is unsigned; SHA-256 verifies the archive against the official release checksum but is not an Authenticode signature.

v1.0.21 introduced the first public Windows Compose preview. v1.0.22 is its first patch update; end-to-end public updater UI acceptance remains pending. The [Windows candidate QA run](https://github.com/toshio2011/mihon-nooir/actions/runs/46349042365) exercised actual package preparation by the updater, a native launcher, fixture library loading and normal closure. [Actual updater dialog capture and test logs](https://github.com/toshio2011/mihon-nooir/actions/runs/46354294361/artifacts/15347731582) are available as separate visual QA evidence. The capture has not yet been embedded; physical user-library acceptance remains pending.

## 2. Restore your library and extensions

1. Open **More → Backup & restore → Choose backup**, and choose a copy of your Android Mihon/Nooir .tachibk backup.
2. Review title, category, chapter, progress, history and missing-source counts.
3. Choose **Restore library** and save a separate recovery backup when prompted. Existing server records may change.
4. In **Browse → Extensions → Repositories**, configure only trusted repositories and review their signing identities.
5. Return to backup recovery and choose **Review extensions**. Approve compatible packages individually; unsupported entries can remain missing without preventing library restoration.

**Backup and restore — initial dialog**

<a href="screenshots/windows-preview/compose-backup.png"><img src="screenshots/windows-preview/compose-backup.png" alt="Backup and restore — initial dialog" width="760"></a>

Android preferences, downloaded chapter images, credentials and Nooir settings are not automatically migrated. Do not disable TLS certificate checks; report certificate errors. Real third-party extension and physical Android↔Windows backup compatibility remain acceptance tasks.

## 3. Library, Browse and reading

Use the navigation rail for Library, Updates, History, Browse and More. Select a category or a manga, then **Read** or **Continue reading**. Installed sources offer Popular, Latest where supported, and Search. Use Previous/Next or keyboard navigation. Explicitly save a successfully displayed later reading position when available. Concurrent clients can still race; saving position does not automatically mark the chapter read.

Updates shows recently fetched local chapter records; History shows saved reading timestamps.

**Library**

<a href="screenshots/windows-preview/compose-library.png"><img src="screenshots/windows-preview/compose-library.png" alt="Library" width="760"></a>

**Manga details and chapters**

<a href="screenshots/windows-preview/compose-manga-details.png"><img src="screenshots/windows-preview/compose-manga-details.png" alt="Manga details and chapters" width="760"></a>

**Reader displaying the synthetic QA chapter**

<a href="screenshots/windows-preview/compose-reader-page1.png"><img src="screenshots/windows-preview/compose-reader-page1.png" alt="Reader displaying the synthetic QA chapter" width="760"></a>

**Upcoming library improvements (development):** Search all titles in the selected category by title or author (up to 5,000 entries), sort by title or unread count, and filter unread titles. Without an all-library search, sorting and filtering apply to the current 100-title page. Existing category and pagination behavior remains available.

## 4. Export manga for an e-reader

1. Open manga details, choose **Select chapters**, tick the desired chapters and select **Export**.
2. Choose your device, supported firmware and output format. For a typical XTEink manga export, start with Apply manga settings, XTC, Panel by Panel and Auto Fit; review the actual values. XTCH provides four grayscale levels where supported.
3. Choose a new output filename. Export does not replace existing files; a missing downloaded chapter may require approval.
4. In the upcoming selected-manga preview improvement, open **Live conversion preview** to launch a separate resizable adjustment window with Original and Converted views, page and split-screen navigation, device and conversion settings, and Apply settings or Cancel. Rendering refreshes after changes. Reader pages and preview images offer zoom controls, double-click, drag-to-pan and Ctrl + mouse wheel. Touchpad pinch is handled when Windows delivers Ctrl+wheel or native multi-pointer gestures; physical touchpad compatibility is pending. The current v1.0.22 release still uses **Choose sample page** for chapter export and **Preview selected book** for local comics.
5. Export or queue the task. Preview the actual saved XTC/XTCH pages and inspect the artwork before transferring.

**Select chapters**

<a href="screenshots/windows-preview/compose-chapter-selection.png"><img src="screenshots/windows-preview/compose-chapter-selection.png" alt="Select chapters" width="760"></a>

**Export dialog**

<a href="screenshots/windows-preview/compose-export-dialog.png"><img src="screenshots/windows-preview/compose-export-dialog.png" alt="Export dialog" width="760"></a>

**Output path and export confirmation**

<a href="screenshots/windows-preview/compose-export-ready.png"><img src="screenshots/windows-preview/compose-export-ready.png" alt="Output path and export confirmation" width="760"></a>

**Completed export**

<a href="screenshots/windows-preview/compose-export-complete.png"><img src="screenshots/windows-preview/compose-export-complete.png" alt="Completed export" width="760"></a>

**Upcoming immersive manga reader (development)**

In the development candidate, **F11** or the Fullscreen button enters true fullscreen, hiding the navigation rail and ordinary reader chrome. **H** or Controls reveals the reader toolbar; Escape exits fullscreen before going back to chapter details. Previous/next, zoom, and explicit Save position remain available. Fullscreen preserves the current chapter and page and restores the previous window placement when leaving. Fit page, Fit width and Fit height change only the viewing scale; LTR/RTL changes left/right navigation without changing the logical chapter order. PageUp/PageDown still move backward/forward. Drag to pan oversized artwork. Choose **Single page**, **Double page** or **Continuous** in the reader toolbar. Press **F6** to cycle these modes without leaving the chapter. Double page keeps the first page separate, pairs subsequent pages, and follows the selected left-to-right or right-to-left order. Continuous mode uses a vertically scrolling, fit-width list with lazy page loading, retry on individual failures, and the current visible page as the explicit save target. Arrow Up/Down, PageUp/PageDown and the mouse wheel navigate the continuous view. Paged modes retain fit and zoom controls. Continuous mode also supports 50–200% width zoom using the − / + controls or Ctrl + mouse wheel, with horizontal scrolling for wider artwork. Choose **Save reader defaults** to reuse fit, direction, reading mode and continuous zoom when opening chapters later. Preferences are stored separately from the library, conversion settings and reading positions. Physical gesture testing is pending. No reading position is written without confirmation. These changes are not part of the published v1.0.22 yet.

**Actual saved XTC preview**

<a href="screenshots/windows-preview/compose-converted-book-preview.png"><img src="screenshots/windows-preview/compose-converted-book-preview.png" alt="Actual saved XTC preview" width="760"></a>

These captures show a synthetic XTC export, not the compression dropdown.

## 5. Universal Converter: local manga, PDF and EPUB

Open **More → Universal Converter**. Choose Local files, PDF files, Web link, Web novels or the finished-book inspector. Pick the input type before browsing. Select a compatible output and reader profile, review conversion settings, and choose a new destination file. For image manga, use panel and orientation options; for text EPUB, review typography. PDFs can use original-page rendering or supported reflow/companion EPUB options. Inspect actual saved XTC/XTCH when available.

Development candidate: drag a supported local file or image folder from Windows Explorer onto the converter drop target. The input type is detected automatically; review conversion settings and choose the output before starting. Multiple files can be dropped in Activity Queue after choosing the matching batch input type. Repeated drops append unique canonical paths; output names are retained for existing selections. Search and status filters in Activity Queue change the displayed records only, not conversion order or state.

**Universal converter source menu**

<a href="screenshots/windows-preview/compose-universal-hub.png"><img src="screenshots/windows-preview/compose-universal-hub.png" alt="Universal converter source menu" width="760"></a>

**Local converter**

<a href="screenshots/windows-preview/compose-universal-converter.png"><img src="screenshots/windows-preview/compose-universal-converter.png" alt="Local converter" width="760"></a>

### Smart compression (experimental)

Grayscale manga exported to CBZ, EPUB 2 or EPUB 3 can use Original, High Quality, Balanced or Small File where the compression control is offered. Original keeps the original encoder; the other modes select smaller qualifying PNG/JPEG images while retaining dimensions and page layout. XTC/XTCH and color compression are unchanged. Savings vary with artwork. The actual compression-control screenshot and real manga readability checks are still outstanding.

## 6. Web to EPUB

Open **More → Web to EPUB**. Paste a public story URL or individual chapter links, review the chapter list, order and preview, then check Book details (title, author, synopsis, language and cover). Choose EPUB 2/3 and reading settings, then export to a new file. Use projects to save your chapter inventory and book details where available. Only publicly accessible content is supported; no logins, cookies or paywall bypass.

**Web to EPUB — initial editor**

<a href="screenshots/windows-preview/compose-web-editor.png"><img src="screenshots/windows-preview/compose-web-editor.png" alt="Web to EPUB — initial editor" width="760"></a>

Populated web metadata and chapter-selection screenshots remain outstanding.

## 7. Activity Queue

Open **More → Activity Queue** to monitor single exports. These records are session-only; finished files remain on disk. Local batch queue supports durable local jobs: choose input, output, device and destination, then Run/recover, Pause after current, Retry or Cancel where eligible. Clear finished removes records, not books. Preview completed XTC/XTCH files or send a saved compatible book.

**Activity queue — empty session**

<a href="screenshots/windows-preview/compose-activity-queue.png"><img src="screenshots/windows-preview/compose-activity-queue.png" alt="Activity queue — empty session" width="760"></a>

Completed queue screenshots are still pending.

## 8. Send to Device

For BOOX Picco, X4 Classic, Sticky, PaperMono, Metalio E-Ink 4, EEGOREAD A4 and OnePage, choose the hardware and then Stock or CrossPoint separately. Select CrossPoint only if installed. Stock profiles without verified firmware compatibility permit generic local EPUB export, not direct Wi-Fi. See [device profiles](DEVICE_PROFILES.md).

Use **More → Send to Device**, or the completed-book preview. Direct Wi-Fi requires installed compatible CrossPoint or Folio Nooir firmware and an enabled file-transfer server. Select the correct hardware/firmware, enter the reader's displayed private IPv4 and existing folder, review filename and confirm. Transfer uses local HTTP on a trusted network, checks status and filename, verifies acknowledgement and re-lists file size. Do not retry an unconfirmed upload without inspecting the reader. Above the 180 MiB limit, save locally and use a compatible file-copy method.

Stock BOOX Picco uses EPUB and BOOX Tiles; other supported BOOX readers use BOOXDrop where available or USB. Kindle uses Send to Kindle; Kobo and PocketBook use USB or another supported reader method. Selecting a firmware profile does not install it.

**Send to Device**

<a href="screenshots/windows-preview/compose-send-to-device.png"><img src="screenshots/windows-preview/compose-send-to-device.png" alt="Send to Device" width="760"></a>

[Full device transfer instructions](SEND_TO_DEVICE.md) · [Device compatibility](DEVICE_PROFILES.md)

## 9. Test checklist and reporting

Keep original backups. Test your own extension sources, restore/export a backup copy, open actual converted books on your e-reader, verify orientation and quality, and check queue recovery. Report the build commit, Windows version, workflow and exact error without private data or copyrighted source pages.

## Screenshot provenance and verification

The [combined release Compose run](https://github.com/toshio2011/mihon-nooir/actions/runs/46353133877) passed all five jobs, including actual Windows EXE startup, synthetic library and covers, and normal close. The [full desktop acceptance run](https://github.com/toshio2011/mihon-nooir/actions/runs/46353133894) passed all nine jobs including real Suwayomi and live web acceptance. Real extension sources, physical backup migration, reader compatibility, and remaining screenshot coverage are not certified by CI. The public v1.0.22 Windows x64 package is an unsigned preview.
