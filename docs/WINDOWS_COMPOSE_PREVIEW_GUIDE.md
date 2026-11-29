# MihonNooir — Windows Compose preview guide (0.1.0)

> **Experimental, not an official release.** Android v1.0.20 is unchanged. Keep the existing Swing preview and your original backup. The native Compose preview passed its CI regression and packaging gates, but physical Windows and XTEink acceptance remain open.

**Current visual walkthrough:** [Windows visual quick start](WINDOWS_VISUAL_QUICK_START.md) links the latest reviewed real capture archive and distinguishes the remaining release gates. [Send to Device guide](SEND_TO_DEVICE.md) covers the firmware-aware transfer workflow. Historical checkpoints below remain dated evidence, not the current feature matrix.

## 1. Download and launch

- [Windows portable ZIP (~305 MB)](https://github.com/toshio2011/mihon-nooir/actions/runs/45952282235/artifacts/15177533204) (GitHub sign-in required; CI artifacts expire).
- [Build and test evidence](https://github.com/toshio2011/mihon-nooir/actions/runs/45952282235)
- [Actual screenshots and decoded sample books](https://github.com/toshio2011/mihon-nooir/actions/runs/45952282235/artifacts/15176679885)

Extract the downloaded archive and the inner ZIP if present. Open the MihonNooir-Compose-Preview folder and run MihonNooir-Compose-Preview.exe. Keep the entire folder together: the UI runtime and backend-java folder are required. No separate Java installation is intended. This is an unsigned experimental portable build, not an installer or in-place upgrade.

For an isolated first test, open PowerShell in the extracted application folder and run:

```powershell
$env:MIHONNOOIR_DATA_DIR = 'D:\MihonNooirComposeTest'
.\MihonNooir-Compose-Preview.exe
```

Choose a new directory on an available drive. Close any existing local Suwayomi server first if you want a fully separate test: the app connects to an already running compatible service on port 4567, regardless of the data-directory override. Do not stop unrelated processes.

On first launch, choose **Set up MihonNooir** and explicitly approve the pinned official reading service download. Subsequent starts can reuse the verified cached server. No need to open the separate browser interface for the implemented workflows. If setup fails, keep your data and report the error. Local tools currently require the app to reach its main interface.

## 2. Restore your library and extensions

1. Open **More → Backup & restore → Choose backup** and select your Android Mihon/Nooir backup (.tachibk).
2. Review counts of library titles, categories, chapters, progress, history and missing sources.
3. Choose **Restore library**, then save the separate recovery backup when prompted. Restore merges records into the connected server; existing records may change.
4. Open **Browse → Extensions → Repositories** to add only trusted repository index URLs. Review signing identity and refresh the catalogue explicitly.
5. Return to backup recovery, choose **Review extensions**, select compatible packages and approve installation. Exact reviewed matches only; failures are reported separately. Missing or changed packages may need manual installation. Library restore is not dependent on every extension succeeding.

Android app preferences, downloaded chapter files, and Nooir-specific settings are not automatically restored as part of the library backup. Keep the original backup. Never disable certificate checks to install extensions. If PKIX errors occur, report the exact message; the prior Windows certificate workaround is not yet automated in this preview.

## 3. Library, Browse and reading

Use the left navigation: Library, Updates, History, Browse and More.

- **Library:** All or a restored category; title filter applies to the current page. Unread badges use server data. Click a cover to open chapter details.
- **Browse:** choose an installed source, then Popular, Latest (when supported) or Search. Use Extensions to manage available/installed packages and repositories.
- **Details:** Continue reading opens the first unread chapter when known, at its saved page. Choose Read for a specific chapter. Chapter details show download/read status.
- **Reader:** Previous and Next turn pages. Save position is explicit and only enabled for a successfully displayed later page, without a reported conflict. It does not automatically mark a chapter read. Concurrent clients can still race.
- **Updates:** recently fetched local chapter records, not a remote refresh of all sources.
- **History:** saved chapter reading timestamps, not a complete per-session event log.

Actual captures in the evidence ZIP: **compose-library.png**, **compose-manga-details.png**, **compose-reader-page2.png**, **compose-updates.png**, **compose-history.png**. The original sample artwork and book names are synthetic; these are real application screenshots, not mockups.

## 4. Export manga for an e-reader

1. Open a manga in Library or Browse. Choose **Select chapters** and tick the chapters you want. Choose **Export**.
2. Select your device and format. For a typical X4 manga export, start with **Apply manga settings**, XTC, Panel by Panel, Auto Fit. Review the actual option values rather than assuming defaults. For four-level grayscale use XTCH when appropriate.
3. Choose a new output file in an existing folder. Export does not replace an existing file.
4. Start Export. A missing chapter may need an explicit download approval.
5. Choose **Preview converted book** for XTC/XTCH; browse actual decoded pages, including the content page after a cover. Use **Send to XTEink** if appropriate.

Evidence: **compose-chapter-selection.png**, **compose-export-ready.png**, **compose-export-complete.png**, **compose-converted-manga-page.png**, and decoded sample XTC/XTCH PNGs.

## 5. Universal Converter: local manga, PDF and EPUB

Open **More → Universal Converter**. Choose the local input and compatible conversion mode, reader profile and output format. The interface offers manga/image archive and folder inputs, PDF original-page conversion, PDF reflow/companion EPUB, and image/text EPUB modes. Available output formats depend on the input and device. Text EPUB offers typography controls; manga offers panel/orientation and rendering controls. Apply manga settings for manga, not ordinary prose. Browse to a new output file and Convert. Preview actual XTC/XTCH when available. For large books, save the full file locally.

Evidence: **compose-more.png**, **compose-universal-converter.png** and local conversion output files in the ZIP. Synthetic local manga, PDF, image EPUB and prose EPUB conversion/decoding passed the headless smoke test.

### Experimental compression (development branch only)

The [successful Compose build from 28 November](https://github.com/toshio2011/mihon-nooir/actions/runs/46191116388) includes local manga compression. Its [unsigned Windows portable ZIP](https://github.com/toshio2011/mihon-nooir/actions/runs/46191116388/artifacts/15281668079) and [actual UI QA archive](https://github.com/toshio2011/mihon-nooir/actions/runs/46191116388/artifacts/15281314743) correspond to head [3bc6751](https://github.com/toshio2011/mihon-nooir/commit/3bc6751ad8b1e2b25337c24d874aa65ae9c46f4a), not the subsequent direct chapter export changes. The dedicated [CLI regression and EPUBCheck run](https://github.com/toshio2011/mihon-nooir/actions/runs/46191116358) passed. A synthetic four-page CBZ was 44,124 bytes in Original and 38,632 bytes in Balanced; savings vary with artwork. Physical-reader and real manga readability testing remain outstanding.

For local manga archives, choose CBZ, EPUB 2 or EPUB 3, grayscale and the experimental Compression option. Original retains existing output; High Quality, Balanced and Small File select from qualifying lossless PNG and JPEG alternatives. Dimensions and the chosen page layout remain unchanged. XTC/XTCH and color compression are excluded. The next candidate also wires the same choice into direct chapter export, but that integration is not yet verified by the above build. The screenshot archive has not been individually inspected for the compression control; do not represent it as a captured compression walkthrough. Capture the actual dropdown, completed export and size/quality comparison before release.

## 6. Web to EPUB

Open **More → Web to EPUB**. Paste one public story overview URL and Analyze story, or paste individual chapter links and choose Use pasted links. Review selected chapters, edit titles/order and preview content. In Book details, check title, author, synopsis, language and cover. Choose a detected/custom cover URL, local JPEG/PNG, or combined covers. In Settings, review EPUB2/3, reading style, illustration quality and optional extraction/CSS rules. Choose a new .epub file and Export EPUB. If canceling, wait for the active bounded operation to finish.

Only public accessible chapters are supported; no login/cookies/paywall bypass. The underlying shared engine is reused, but the new editor needs live-site acceptance, including Wattpad cover/synopsis. Saved web projects, chapter update checks and cover preview are not yet integrated in Compose; keep the existing editor for those features. No verified native web-editor screenshot yet.

## 7. Activity Queue

Open **More → Activity Queue → Add books**. Choose input type, supported files, device, format and an existing output folder. The first native batch interface uses default manga/typography presets. Choose Run / recover to start, Pause after current to stop between books, Retry for failed/interrupted records, or Cancel for eligible pending/failed records. Completed XTC/XTCH records can open the real preview. Clear finished removes records only, not output files. Persistent local queue uses the existing storage and no-overwrite policy. Remote chapter/download queues still require the existing preview. Native queue GUI acceptance and screenshot remain pending.

## 8. Send to Device

**Development update:** The firmware-aware candidate renames this entry to Send to Device and offers direct Wi-Fi only for compatible firmware profiles; the new [Send to Device walkthrough](SEND_TO_DEVICE.md) explains Picco Stock versus CrossPoint, BOOXDrop, Tiles, Kindle and USB alternatives. The historical XTEink walkthrough below describes older preview builds.

### Earlier preview: Send to XTEink

Open **More → Send to XTEink**, or Send to XTEink in the actual converted-book preview. Enable File Transfer on a compatible Folio Nooir reader on a trusted local network. Enter the private IPv4 displayed by the device, an existing folder such as /Books, and a safe filename with the original extension. Review and confirm. Transfer uses unencrypted local HTTP, checks for an existing filename, verifies the exact acknowledgement and re-lists file size. Avoid concurrent uploads to the same name. If not confirmed, inspect the reader before retrying; a partial file may exist. Over 180 MiB: save locally and copy via SD card or supported USB transfer, or split into smaller volumes. Real reader acceptance and native transfer screenshot still pending.

## 9. Test checklist and reporting

- [ ] Launch on Windows and check first-time reading service setup.
- [ ] Restore a copy of an Android backup; compare library/category counts.
- [ ] Recover compatible extensions, note unsupported packages, browse and read.
- [ ] Try Continue Reading and Save position; reopen and compare.
- [ ] Export manga to XTC and preview content; compare with Android.
- [ ] Convert local EPUB/PDF and test a small queue batch.
- [ ] Analyze a public web novel; verify cover, synopsis and EPUB contents.
- [ ] Send one small book to a compatible reader; open it on the device.
- [ ] Check window scaling, navigation responsiveness and close protection.
- [ ] Report build commit, Windows version, workflow, reproducible steps, expected/actual behavior, and a privacy-safe screenshot. Never include credentials, private backup data or copyrighted chapter archives in public reports.

## Screenshot provenance and verification

The screenshot bundle is artifact 15176679885, produced by successful Compose run 45952282235 from the PR merge checkout recorded in provenance.txt (15c584b5b92c52e733b0aa35f5bb5bca816881cb). The PR head used for this build is 9bfdf525bb13e138f74c5546fc3f503fb3c767df. Captures are from Linux Xvfb at 1040×720, with separate modal captures on a 1440×900 virtual desktop, using a loopback synthetic library. Do not treat them as physical Windows screenshots. The same run passed compilation on Windows/Linux/macOS, actual reader and export click-through, decoded output tests, local converters, synthetic backup recovery, extension install, position persistence and reader transfer contract tests, plus Windows package creation. Native backup/extension/queue/web/transfer click-through, full UI parity, real source/reader testing, and performance acceptance are outstanding. No official Windows release has been published.
