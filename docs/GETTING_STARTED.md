# MihonNooir — Android user guide

> **Release status (30 November 2026):** [MihonNooir v1.0.22](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22) is the latest official Android release. It uses the same persistent signing certificate as official v1.0.18 and v1.0.17. [Release notes and verification](releases/v1.0.22.md). Windows x64 portable preview is available.

[← Homepage](../README.md) · [All guides](README.md) · [Nooir Tools quick start](NOOIR_TOOLS_QUICK_START.md) · [Wi-Fi guide](WIFI_TRANSFER.md)

MihonNooir is an **independent, unofficial Android app based on the full Mihon reader**. Browse, organize and read manga as usual; MihonNooir adds ways to prepare and send books to e-ink readers.


*Screenshots are displayed at a comfortable size. Click or tap any image to open the original full-resolution capture.*

**On this page:** [Install](#step-1--choose-the-correct-apk) · [Manga export](#step-3--export-your-first-manga) · [Wi-Fi](#step-4--connect-your-xteink-over-wi-fi) · [Local conversion](#c-local-epub-cbzzip-or-images) · [PDF](#e-convert-a-pdf) · [Web novels](#2-create-one-epub-per-public-story) · [Help](#step-6--read-progress-and-handle-errors)

The 18 images are actual v1.0.20 release-source Android emulator captures from [CI run 45352687891](https://github.com/toshio2011/mihon-nooir/actions/runs/45352687891), not screenshots of the signed APK or a personal device. All use synthetic test data. Unpictured steps remain described in text.

## Step 1 — Choose the correct APK

Download from the [official v1.0.22 release](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22), not an Actions/debug artifact or the separate QA app.

| Android device | APK |
|---|---|
| Most modern phones (ARM64) | [app-arm64-v8a-foss.apk](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/app-arm64-v8a-foss.apk) |
| Architecture uncertain | [app-universal-foss.apk](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/app-universal-foss.apk) |
| Other supported devices | [All APKs and checksums](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22) |

1. Download the APK and optionally verify its SHA-256 against [SHA256SUMS.txt](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/SHA256SUMS.txt).
2. Back up your existing MihonNooir library and important downloads before updating. From official v1.0.19 or v1.0.18, use the in-app updater or the manual download. From v1.0.17, use the manual download above because the old updater may select an incompatible APK.
3. Open the APK from Android's file manager; no ZIP extraction is required. Allow installation from the chosen file manager if prompted.
4. If updating the official app, install **over** the existing installation. Do not uninstall or clear storage.
5. Open MihonNooir and confirm About shows **FOSS v1.0.22**; verify your library and reading progress. It can coexist with ordinary Mihon.

> [!WARNING]
> Older temporary-key builds, such as v1.0.12, may not update in place. If Android reports a signature or package conflict, stop and report it rather than deleting app data. No manga or source extensions are bundled.

[Current release notes](releases/v1.0.22.md) · [Build/update details](UPDATES.md)

## Upcoming fullscreen preview

The development candidate opens a fullscreen **Live preview** with Original and Converted views. Use **Previous/Next Page** to select the source image in a CBZ/ZIP, and **Previous/Next screen** to inspect individual converted panels or splits. Back returns to the export settings; reopen the preview after changing settings. Superseded preview work cooperatively cancels during archive scanning and frame generation. Large archives above 512 MiB or 5,000 images require a smaller archive or individual page image. The published v1.0.22 Android flow is unchanged; device performance and new screenshots remain to be verified.

## Select reader and firmware

In v1.0.22, choose the hardware model once. For BOOX Picco and the six additional CrossPoint-capable readers, choose **Stock** or **CrossPoint** separately. New choices default to Stock. Select CrossPoint only when the compatible firmware is already installed. See [device profiles](DEVICE_PROFILES.md) for format and transfer restrictions.

## Updating MihonNooir

v1.0.21 introduces in-app verified self-updates on Android 9 and later. v1.0.20 and earlier use the browser download flow.

For future compatible official updates from v1.0.21:

1. Open the app's update notification or update check. Review the release notes.
2. Tap **Download update** and wait for the official APK download and verification.
3. Tap **Install**. If Android asks to allow MihonNooir as an installation source, approve only if you wish to install the official update, return to the app and tap **Install** again.
4. Confirm the system installation dialog. Do not uninstall the existing application or clear its data.
5. If verification or installation fails, use the official release page and retain your backup.

The updater checks the official download address, architecture, checksum, package identity, version and installed signing certificate. It does not silently install or restore the privileged extension installer. The normal Android installation permission is broader than self-updates; the app's code restricts this path. A public release-to-release update through the new UI and physical library migration remain unverified. Updater screenshots are pending.

## Upcoming database update — development candidate only

The published v1.0.22 app is unchanged. The isolated Mihon backport candidate adds migrations for the optional extension-store icon field and unnamed scanlators. Do not install a CI/debug APK over the official app. Before a future verified signed update, create a library backup, copy it outside the app's storage, and separately preserve important downloaded chapter files. Keep legacy `.tachibk` backups as well as current backups. After updating, verify library, categories, bookmarks, progress, extensions and existing downloads before deleting any backup. An older APK may not open a newer database; do not downgrade or clear data to troubleshoot. Report problems with the version and error, not private backups or credentials. The signed development candidate passed an Android 16 in-place upgrade check retaining the existing package UID. Full real-library migration and restore acceptance remain pending.

## Reading and resuming chapters

Open a manga from Library or Browse, then tap a chapter to read it. The manga details Resume button selects the next unread chapter; after jumping ahead, earlier unread chapters can take priority. Reopen the chapter directly or find recent reading in History. If you deliberately skipped earlier chapters, select the later chapter and choose **Mark previous as read**. This is optional and changes your reading status.

If a source reports HTTP 502, Cloudflare or failed page loading, try a different source and check its website in WebView before changing your installation. See [reading troubleshooting and Resume questions](FAQ.md#why-does-online-reading-fail-with-http-502-cloudflare-or-failed-to-load-pages). Never clear app storage/data to troubleshoot a source outage.

## First launch and local book conversion

### A. Finish first-run setup

Install the official APK using [installation instructions](#step-1--choose-the-correct-apk). Choose your theme and tap **Next**. When asked for a storage folder, choose or create a dedicated app folder rather than the entire Downloads root, grant access, complete onboarding and tap **Get started**. This screenshot shows the theme step; folder creation and later onboarding screens are not pictured.

<a href="screenshots/android-v1.0.20/universal/00-launch-state.png"><img src="screenshots/android-v1.0.20/universal/00-launch-state.png" alt="First launch theme selection and Next button" width="320"></a>

## Step 2 — Locate the features

In v1.0.20 open **More → Nooir Tools**:

| Tool | What it does |
|---|---|
| **Activity Queue** | Running, waiting, finished and failed conversion/transfer jobs |
| **Universal Book Converter → Local files** | Choose EPUB, CBZ/ZIP or images; choose compatible output, save/send |
| **Universal Book Converter → Web link** | One public article **or multiple public pages into one EPUB** |
| **Universal Book Converter → Web novels** | Separate stories, discover **All chapters**, or combine selected chapter URLs |
| **Universal Book Converter → PDF files** | One or more PDFs into EPUB 2/3 or XTC/XTCH; selectable text in EPUB where supported |
| **Browse XTEink files** | Read-only folder browser and link to Folio Nooir's full file manager |

**Where is manga export?** The **Export** icon is on the **manga details screen**, not under Nooir Tools. In the older **v1.0.1 APK**, the Nooir Tools hub **won't be there**. This is the fastest way to tell the builds apart.

### B. Choose a converter

Open **More → Nooir Tools → Universal Book Converter**. Choose **Local files**, **Preview finished XTC / XTCH book**, or the dedicated **PDF files** converter; scroll for web options. The available routes depend on the selected source type.

<a href="screenshots/android-v1.0.20/universal/01-universal-source-menu.png"><img src="screenshots/android-v1.0.20/universal/01-universal-source-menu.png" alt="Actual Universal Book Converter source menu" width="320"></a>

[Nooir Tools task reference](NOOIR_TOOLS_QUICK_START.md)

## Step 3 — Export your first manga

1. Open a manga from your Library or a working installed source extension.
2. To select specific chapters, **long-press** the first chapter and **tap** the others. Check the highlighted selection count.
3. Press the **Export/Save** action in the manga toolbar.
4. Choose the **X4/X3** device preset and **XTC / XTCH / EPUB / CBZ** (or Auto).
5. In **More conversion settings**, tap **Apply recommended manga panel settings** for Japanese manga (Panel by Panel + Auto Fit, ordinary overlap 0%). Check **Enlarge oversized splits** is on and Minimum screen fill is 50% if you want the recommended enlargement behavior. Choose Row by Row or Page if you prefer larger groups or intact pages. Use **Preview first page** after choosing a manga image or CBZ, then **Save file**. For XTC/XTCH use **Inspect an exported XTC / XTCH file** to verify the actual saved book. [Settings walkthrough](PANEL_AUTO_FIT.md).

**Normal Export:** Only *already downloaded* selected chapters are exported. If no chapters are selected, Normal Export exports **all downloaded chapters**.

**Quick Export (experimental):** Select one or more chapters first, then enable **Quick Export · fetch missing pages**. It temporarily retrieves missing page images through the installed online source; it does not add those images to your permanent Mihon downloads.

See [chapter selection examples](CHAPTER_SELECTION.md), [formats](CONVERSION.md) and [landscape/overlap settings](ORIENTATION_OVERLAP.md).

### D. Inspect a finished XTC/XTCH

Choose **Preview finished XTC / XTCH book → Choose finished XTC / XTCH book**. Pick your actual saved file in Android's file picker. Use First, Prev, Next or Last to inspect decoded output. This does not reconvert the file or send it to the reader. The synthetic fixture deliberately has a black square on page one and reflowed prose on page two.

<a href="screenshots/android-v1.0.20/universal/01a-finished-book-preview-entry.png"><img src="screenshots/android-v1.0.20/universal/01a-finished-book-preview-entry.png" alt="Finished book preview entry" width="320"></a>

<a href="screenshots/android-v1.0.20/universal/01b-android-file-picker.png"><img src="screenshots/android-v1.0.20/universal/01b-android-file-picker.png" alt="Android document picker with synthetic XTCH fixture" width="320"></a>

<a href="screenshots/android-v1.0.20/universal/01c-actual-decoded-xtch-page.png"><img src="screenshots/android-v1.0.20/universal/01c-actual-decoded-xtch-page.png" alt="Decoded synthetic XTCH page one" width="320"></a>

<a href="screenshots/android-v1.0.20/universal/01d-actual-decoded-xtch-next-page.png"><img src="screenshots/android-v1.0.20/universal/01d-actual-decoded-xtch-next-page.png" alt="Decoded synthetic XTCH page two" width="320"></a>

## Step 4 — Connect your XTEink over Wi-Fi

1. On Folio Nooir open **Home → File Transfer → Join Network** (home Wi-Fi) or **Create Hotspot**.
2. Connect your phone to the same reachable network. With the hotspot, Android may say **no internet**; stay connected for local transfer.
3. Open the reader's on-screen HTTP URL in your phone browser. You should see its file manager.
4. In the MihonNooir transfer dialog type **only the reader's IP/hostname** (e.g. `192.168.1.102`, *not* `http://192.168.1.102/`) and an existing folder such as `/Books` or `/`.
5. Start **Send to XTEink**; wait for **reader acknowledgement** after the upload reaches 100%.

The XTEink local server does **not** have authentication. Use trusted networks, turn off File Transfer when done, and don't start repeated uploads while one may still be processing.

[Complete Wi-Fi walkthrough](WIFI_TRANSFER.md)

## Step 5 — Try books from phone, web or PDF

**From phone:** **More → Nooir Tools → Universal Book Converter → Local files**, select up to 25 local documents per batch. Choose an original transfer or convert supported EPUB, CBZ/ZIP and images.

**One webpage:** **More → Nooir Tools → Universal Book Converter → Web link**, paste one public HTTPS article and save it as reflowable EPUB.

**Several webpages in one book:** On the **Web link → EPUB** screen tap **Multiple web links → one EPUB**, paste direct public article/chapter URLs **one per line in reading order**, then name and export your combined EPUB.

**Full public web novel:** **Web novels · Batch EPUB**, paste a public story URL; use **Download all chapters** if the source exposes its chapter list in public HTML. Up to 10 *separate stories* per batch. JavaScript-only chapter lists, inaccessible chapters and paywalls may not work.

**PDF:** **PDF → EPUB · Text + illustrations**; choose one or more source PDFs. EPUB supports reflowable text + illustrations or original page images; XTC/XTCH render pages to the selected device dimensions. Save separate books to a folder for batch conversion. PDFs without actual text stay image-based; no OCR or AI. Large local PDFs have no arbitrary source-page cutoff, but storage, processing and actual file-format limits apply. For large manga or PDFs, save to phone and copy to SD card; Wi-Fi has a separate 180 MiB per-file limit.

[Web article guide](WEB_TO_READER.md) · [Web novels and multi-link guide](WEB_NOVELS.md) · [PDF converter guide](PDF_TO_EPUB.md)

### C. Local EPUB, CBZ/ZIP or images

Select **Local files**. Choose the input type first so Android's file picker filters matching documents. Select **EPUB** then **Choose EPUB files**. Review device profile, output format and conversion settings after selecting a file; select the destination before starting. For EPUB to XTC/XTCH, choose the appropriate supported reader and typography settings. The captures show the selection screen before a file is picked, not a completed conversion.

<a href="screenshots/android-v1.0.20/universal/02-local-input-types.png"><img src="screenshots/android-v1.0.20/universal/02-local-input-types.png" alt="Input type selector in Send and Convert files" width="320"></a>

<a href="screenshots/android-v1.0.20/universal/03-epub-source-and-outputs.png"><img src="screenshots/android-v1.0.20/universal/03-epub-source-and-outputs.png" alt="EPUB selected and Choose EPUB files button" width="320"></a>

### E. Convert a PDF

Open **Universal Book Converter → PDF files**, or select **PDF** under Local files and tap **Open PDF converter**. Choose one or more PDFs, enter optional title/author and a new output name. Scroll to select EPUB2/3, XTC or XTCH, review applicable settings and save or send. Use original page mode if complex layouts do not reflow well. See the [PDF guide](PDF_TO_EPUB.md) for the different output modes and limitations. These screenshots show the actual pre-selection form, not a finished PDF conversion.

<a href="screenshots/android-v1.0.20/universal/04-pdf-source.png"><img src="screenshots/android-v1.0.20/universal/04-pdf-source.png" alt="PDF input selection and Open PDF converter button" width="320"></a>

<a href="screenshots/android-v1.0.20/universal/05-dedicated-pdf-converter.png"><img src="screenshots/android-v1.0.20/universal/05-dedicated-pdf-converter.png" alt="Dedicated PDF to e-reader form" width="320"></a>

## 1. Find Nooir Tools

Open MihonNooir. Tap **More** (bottom-right) → **Nooir Tools** → **Universal Book Converter** → **Web novels**. The captured emulator followed these actual navigation labels. The library is deliberately empty in the test profile.

<a href="screenshots/android-v1.0.20/00-launch-state.png"><img src="screenshots/android-v1.0.20/00-launch-state.png" alt="Android v1.0.20 release-source emulator — launch state" width="320"></a>

## 2. Create one EPUB per public story

Paste public HTTPS story URLs, one per line. With **Combine pasted webpages into ONE EPUB** unchecked, each story produces its own EPUB. The visible editor supports up to ten separate stories per batch. For a story overview, use **Analyze chapters before export** where available and review chapter titles, cover and synopsis before choosing selected chapters. The captures show the initial editor, not a completed chapter analysis.

<a href="screenshots/android-v1.0.20/01-web-novel-editor.png"><img src="screenshots/android-v1.0.20/01-web-novel-editor.png" alt="Android v1.0.20 release-source emulator — web novel editor" width="320"></a>

## 3. Combine public chapters into one book

Check **Combine pasted webpages into ONE EPUB**. Paste direct readable chapter/page URLs in the intended reading order, one per line. The editor shows selected chapter count and a 128 KiB URL-list budget; there is no fixed chapter count in this mode. Each URL becomes one chapter. Reorder the URL lines before exporting.

<a href="screenshots/android-v1.0.20/02-combined-book.png"><img src="screenshots/android-v1.0.20/02-combined-book.png" alt="Android v1.0.20 release-source emulator — combined book" width="320"></a>

## 4. Book details and covers

Scroll down to set combined book title, author, language (for example en or ms), description and **Cover options · auto-detect source cover**. Choose a supported cover when needed. Public Wattpad metadata can populate the title, cover, author and synopsis; only readable public chapters are supported. Specify a new combined EPUB filename without .epub.

<a href="screenshots/android-v1.0.20/03-combined-settings-1.png"><img src="screenshots/android-v1.0.20/03-combined-settings-1.png" alt="Android v1.0.20 release-source emulator — combined settings 1" width="320"></a>

<a href="screenshots/android-v1.0.20/03-combined-settings-2.png"><img src="screenshots/android-v1.0.20/03-combined-settings-2.png" alt="Android v1.0.20 release-source emulator — combined settings 2" width="320"></a>

## 5. Chapter titles and saved projects

Optionally enter chapter titles in the same line order as the URLs. Enter a project name and save a completed setup to reuse later. Use **Check new chapters** for a saved project as appropriate. Projects are on this phone, not cloud-synced. The screenshot shows the buttons disabled before a valid setup is supplied.

<a href="screenshots/android-v1.0.20/03-combined-settings-3.png"><img src="screenshots/android-v1.0.20/03-combined-settings-3.png" alt="Android v1.0.20 release-source emulator — combined settings 3" width="320"></a>

<a href="screenshots/android-v1.0.20/03-combined-settings-4.png"><img src="screenshots/android-v1.0.20/03-combined-settings-4.png" alt="Android v1.0.20 release-source emulator — combined settings 4" width="320"></a>

## 6. EPUB compatibility and reading style

Leave **EPUB 2 compatibility** unchecked for EPUB3, or enable it for EPUB2. Choose whether to include inline illustrations, select Standard, Compact or Large EPUB text style, and use the optional safe custom EPUB text CSS only if needed. Scroll for illustration size and the save/send action. Choose a new output filename, inspect the resulting book, and use the [Wi-Fi transfer guide](WIFI_TRANSFER.md) if your reader supports it.

<a href="screenshots/android-v1.0.20/03-combined-settings-5.png"><img src="screenshots/android-v1.0.20/03-combined-settings-5.png" alt="Android v1.0.20 release-source emulator — combined settings 5" width="320"></a>

## Step 6 — Read progress and handle errors

The current release uses a **shared sequential WorkManager queue** for manga, file, web and PDF conversion/sending. Open **Nooir Tools → Activity Queue**; choose **History** to see finished or failed tasks. An ordinary failed book should not block the next queued job.

**Destination filename already exists?** Enter a different name before starting; the preview checks names before expensive processing and again at upload. It should not silently overwrite a book.

**XTC/XTCH cover missing on the reader shelf?** First inspect page 1 of the actual book; then on Folio Nooir use **Retrieve All Book Details** if that first page contains the cover but its shelf thumbnail hasn't been generated.

**Cancel:** Activity Queue offers a confirmed **Cancel entire Nooir queue**. It stops waiting jobs as well; cancelling individual WorkManager chain dependencies can cascade, so the current preview doesn't offer that action.

[Reader files, Activity Queue and cover troubleshooting](DEVICE_FILES_AND_QUEUE.md) · [FAQ](FAQ.md)

## Still experimental

Please verify the output on your own phone and XTEink. Automated CI does not test your installed source extensions, protected/dynamic websites, scan-heavy PDFs, reader SD-card reliability or cover cache behavior. If something goes wrong, collect your **build SHA, input/source, file type, phone version, XTEink firmware and exact error** without sharing private credentials or copyrighted book pages.

[v1.0.20 release notes](releases/v1.0.20.md) · [Roadmap](https://github.com/toshio2011/mihon-nooir/issues/8)

## Universal Book Converter in v1.0.20

Open **More → Nooir Tools → Universal Book Converter → Local files**. Choose the input type before browsing, then select compatible output and settings. EPUB → XTC/XTCH supports font family, font size, margin, line height and reading direction. CBZ/ZIP/images retain supported manga settings. Save to phone or send to compatible XTEink. Inspect actual output using **Universal Book Converter → Preview finished XTC / XTCH book**.

Open **More → Nooir Tools → Universal Book Converter → Web novels**, paste a public story URL and tap **Analyze chapters before export**. Review detected title, author, cover and synopsis, select/reorder chapters and preview text. Choose **Use selected chapters in one EPUB** to edit book metadata, choose automatic/custom or combined covers, select EPUB2/3, adjust text styling and illustration sizes, save a local project or check for new chapters. Wattpad metadata can populate the cover and a Synopsis page plus EPUB description metadata. Public chapter listings do not guarantee readable text; no login or paywall bypass.

## More Android walkthroughs

The existing [installation instructions](#step-1--choose-the-correct-apk), [Nooir Tools](NOOIR_TOOLS_QUICK_START.md), [Manga conversion](CONVERSION.md), [PDF](PDF_TO_EPUB.md), [Web novels](WEB_NOVELS.md), [Wi-Fi transfer](WIFI_TRANSFER.md) and [FAQ](FAQ.md) guides remain available. First launch, local input selection, actual XTCH viewer and initial PDF form are now pictured using the release-source QA build. Further captures are needed for full onboarding, extension repository setup, manga selection and export settings, PDF settings and completed output, transfers, backup/restore and other menus. Final signed-APK verification remains separate. No personal backups, manga library or credentials should appear in documentation. Android/Desktop backup migration is still in development; this guide does not promise it in v1.0.20.

## Screenshot coverage by task

The 18 embedded screenshots are from the v1.0.20 release-source emulator QA, not the final signed APK. Every captured screen uses test data. The other guides remain usable as text instructions while their corresponding captures are pending.

| Task | Guide | Visual evidence |
|---|---|---|
| Installation and first launch | [installation instructions](#step-1--choose-the-correct-apk) | Theme selection only; remaining onboarding and installation pending |
| Nooir Tools and local file selection | [Quick start](NOOIR_TOOLS_QUICK_START.md) | [Converter menu and EPUB input](#first-launch-and-local-book-conversion) |
| Chapter selection and manga conversion | [Chapter selection](CHAPTER_SELECTION.md), [Conversion](CONVERSION.md) | Manga export screen and settings pending |
| Device, orientation and Auto Fit | [Device profiles](DEVICE_PROFILES.md), [Orientation](ORIENTATION_OVERLAP.md), [Auto Fit](PANEL_AUTO_FIT.md) | Settings and comparison captures pending |
| Saved book and format options | [Export formats](EXPORT_FORMATS_EPUB2.md), [XTC metadata](XTC_METADATA.md) | [Actual finished XTCH viewer](#d-inspect-a-finished-xtcxtch); metadata and format selector pending |
| PDF | [PDF conversion](PDF_TO_EPUB.md) | [Initial form](#e-convert-a-pdf); output settings and result pending |
| Public web stories, covers and projects | [Web novels](WEB_NOVELS.md), [Web link](WEB_TO_READER.md) | [Web editor and book options](#2-create-one-epub-per-public-story); successful story analysis and export result pending |
| Transfer and queue | [Wi-Fi](WIFI_TRANSFER.md), [Device files and queue](DEVICE_FILES_AND_QUEUE.md) | Pending; use synthetic filenames and redact network addresses |
| Backup and updates | [installation instructions](#step-1--choose-the-correct-apk), [Updates](UPDATES.md) | Pending; use clean test profile and synthetic backup only |

Android desktop migration remains a desktop development feature, not a new Android v1.0.20 release. Never upload private backups or credentials to documentation.
