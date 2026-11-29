# Windows visual quick start — combined release candidate

**Status:** development preview, not an official release. Android remains frozen at the separately tested integrated source 0c04f1e. This guide is based on the real Compose application captured in [CI run 46270856990](https://github.com/toshio2011/mihon-nooir/actions/runs/46270856990), merge checkout d1f2cbf1479f4d95a74e74034a9de0f61c115553. The fixture contains original synthetic art and library records, not a user's library. Captured on Linux virtual desktop; the Windows portable image was packaged separately by Windows CI.

[Download the current preview](https://github.com/toshio2011/mihon-nooir/actions/runs/46270856990/artifacts/15314765271) · [Download actual screenshots and test logs](https://github.com/toshio2011/mihon-nooir/actions/runs/46270856990/artifacts/15313973946)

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

## Evidence and outstanding coverage

The screenshot archive includes passed reader position, transfer preflight, local converter, backup partial recovery, catalogue review, conversion ordering, project persistence and decoded output tests. These are synthetic/loopback checks; actual third-party extension recovery and physical Android/Windows round-trip are not certified.

Still capture: initial setup and managed reading service; extension recovery and backup; firmware selector and stock transfer method; compression dropdown and archive size comparison; web chapter extraction/metadata; activity queue and completion. Real Windows GUI/installation and physical reader validation remain release gates. Use the historical Swing guide only for the corresponding older interface.

Actions artifacts require GitHub login and expire. Permanent screenshot assets need publication from the reviewed archive. Do not substitute concept screenshots.
