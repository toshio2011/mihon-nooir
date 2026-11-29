# Windows visual quick start — combined release candidate

**Status:** development preview, not an official release. Android remains frozen at the separately tested integrated source 0c04f1e. This guide is based on the real Compose application captured in [CI run 46283021044](https://github.com/toshio2011/mihon-nooir/actions/runs/46283021044), merge checkout beb2d10827edd7b64a19b0faffa4e6a729ab3f08. The fixture contains original synthetic art and library records, not a user's library. Captured on Linux virtual desktop; the Windows portable image was packaged separately by Windows CI.

[Download the packaged-launch-verified Windows preview](https://github.com/toshio2011/mihon-nooir/actions/runs/46282576793/artifacts/15318569380) · [Download actual screenshots and test logs](https://github.com/toshio2011/mihon-nooir/actions/runs/46283021044/artifacts/15318189975)

## Start and read

1. Extract the portable ZIP to a separate folder. Follow [preview setup instructions](WINDOWS_COMPOSE_PREVIEW_GUIDE.md#1-download-and-launch) for the compatible local reading service. Keep existing backups and installations.
2. Open Library, select a manga, then choose Read or Continue reading. The screenshots `compose-library.png`, `compose-manga-details.png` and `compose-reader-page1.png` show the actual path.
3. Use Previous/Next or keyboard controls; explicitly save server position when offered. Existing sources and backup recovery require a compatible reading service.

## Export manga

1. Open manga details → Select chapters. Tick chapters, then Export.
2. Select target reader, compatible firmware (if offered), output format and settings. Choose a new output file. Use XTC/XTCH for supported firmware or EPUB/CBZ where supported by the reader.
3. Export, or queue the task if offered. Preview converted book to check the actual saved XTC/XTCH pages.

Screenshots: `compose-chapter-selection.png`, `compose-export-dialog.png`, `compose-export-complete.png`, `compose-converted-book-preview.png`. These depict an actual synthetic XTC export, not a compression-specific capture.

## Convert existing books

Open More → Universal Converter. Choose Local files, PDF, Web link, Web novels or the finished-book inspector. Select an input and appropriate output, then set the reader and new destination. See `compose-universal-hub.png` and `compose-universal-converter.png`. The captured local converter is not evidence of every input/output combination.

For grayscale manga archive compression, Original retains the existing encoder; High Quality, Balanced and Small File offer experimental size reduction. XTC/XTCH are unchanged. Real manga readability and physical-device acceptance remain open.

## Transfer to your reader

Open More → Send to Device or the saved-book preview's Send to Device action. Select compatible firmware for direct Wi-Fi, or choose an external method. The actual chooser is pictured in `compose-send-to-device.png`.

See [Send to Device](SEND_TO_DEVICE.md) for stock Picco/BOOX Tiles, BOOXDrop, Send to Kindle and USB alternatives. Selecting a CrossPoint profile does not install firmware.

## Web books, queued conversions and backups

- Open More → Web to EPUB. Enter a public HTTPS story URL or paste chapter links, review chapter selection, book details and settings, then choose a new EPUB file. Screenshot: `compose-web-editor.png` (empty editor before adding a source).
- Open More → Activity Queue to check conversion status. Single-export jobs are session-only; completed files stay on disk. Local batch queue supports durable jobs. Screenshot: `compose-activity-queue.png` (empty session, not a completed-job capture).
- Open More → Backup & restore. Choose backup to inspect a copy or Create backup to export library metadata. Missing extensions do not prevent library restoration. Review missing sources separately; no automatic installation. Screenshot: `compose-backup.png` (initial dialog, not a successful restore capture).

## Evidence and outstanding coverage

The screenshot archive includes passed reader position, transfer preflight, local converter, backup partial recovery, catalogue review, conversion ordering, project persistence and decoded output tests. These are synthetic/loopback checks; actual third-party extension recovery and physical Android/Windows round-trip are not certified.

The full native desktop acceptance run [46282219245](https://github.com/toshio2011/mihon-nooir/actions/runs/46282219245) passed all nine jobs, including real Suwayomi and public web acceptance. The separate [packaged Compose launch run 46282576793](https://github.com/toshio2011/mihon-nooir/actions/runs/46282576793) passed actual Windows EXE startup, library load and normal close. These are independently verified branches; combined-head verification is still required. Still capture: initial setup and managed reading service; backup inspection/extension recovery; firmware selector and stock transfer method; compression dropdown and archive size comparison; populated web chapter extraction/metadata; completed queue. Physical reader and actual cross-platform migration remain release gates. Use the historical Swing guide only for the corresponding older interface.

Actions artifacts require GitHub login and expire. Permanent screenshot assets need publication from the reviewed archive. Do not substitute concept screenshots.
