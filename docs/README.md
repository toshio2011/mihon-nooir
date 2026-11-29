# MihonNooir — user guides

**Developer handover:** [Historical development checkpoints](PROJECT_HANDOVER.md). Historical snapshots describe their own dated branches, not the latest public app.

[← Repository homepage](../README.md) · [Reader diagnostic samples](READER_INTEROP_DIAGNOSTICS.md) · [Start with Nooir Tools](NOOIR_TOOLS_QUICK_START.md) · [Frequently asked questions](FAQ.md)

> [!IMPORTANT]
> **The latest official Android release is [v1.0.20](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.20)** (24 November 2026). See [release notes](releases/v1.0.20.md) for Universal Book Converter, EPUB → XTC/XTCH, Web → EPUB and signed upgrade verification. Existing manga and PDF tools are retained. Windows remains in development.


**Visual walkthrough:** [Android v1.0.20 visual walkthrough](ANDROID_VISUAL_GUIDE.md) — actual release-source Android emulator screenshots and current web book settings.

[View the real Android screenshots for this workflow](ANDROID_VISUAL_GUIDE.md#first-launch-and-local-book-conversion) (v1.0.20 release-source emulator).

## Upcoming combined Android + Windows release

The current combined acceptance candidate is [PR #158](https://github.com/toshio2011/mihon-nooir/pull/158). The official release remains v1.0.20; no new release has been published.

| Task | Guide |
|---|---|
| Windows reading, export and conversion | [Visual quick start (13 real captures)](WINDOWS_VISUAL_QUICK_START.md) |
| Firmware-aware transfers on both platforms | [Send to Device](SEND_TO_DEVICE.md) |
| Supported reader profiles | [Device compatibility](DEVICE_PROFILES.md) |
| Android stable workflow | [Android visual guide](ANDROID_VISUAL_GUIDE.md) |
| Android development tester | [Isolated test APKs](https://github.com/toshio2011/mihon-nooir/actions/runs/46267426347/artifacts/15313230299) |

Android production code is frozen at the verified integrated candidate while desktop acceptance and documentation are completed. The full desktop acceptance and packaged Compose launch checks passed on their independently tested snapshots; combined-head verification, actual source/extension migration, physical reader checks and remaining visual coverage are not certified. Larger BOOX profiles and color compression are not promised for this release. Preserve original backups and the stable installation.

## Windows preview testers

[**Windows Compose preview guide**](WINDOWS_COMPOSE_PREVIEW_GUIDE.md) — download, setup, backup and extension migration, native navigation, reader/export, Universal Converter, Web to EPUB, queue, Wi-Fi transfer and actual screenshot evidence. Experimental; Android guides below remain for v1.0.20.

## If this is your first time

1. [**Install MihonNooir and export your first book**](GETTING_STARTED.md) — APK download, Android installation, selection.
2. [**Nooir Tools: quick start**](NOOIR_TOOLS_QUICK_START.md) — walkthrough of the Universal Book Converter, queue and reader tools.
3. [**Connect your phone and XTEink over Wi-Fi**](WIFI_TRANSFER.md) — trusted LAN/hotspot and recipient confirmation.
4. [**FAQ and troubleshooting**](FAQ.md) — solve common mistakes without digging through code.

## Guides by what you want to do

| I want to… | Read this |
|---|---|
| Pick certain manga chapters instead of the entire series | [Chapter selection and Quick Export](CHAPTER_SELECTION.md) |
| Convert manga into XTC, XTCH, EPUB or CBZ | [Formats and conversion](CONVERSION.md) |
| Read individual Japanese manga panels | [Recommended manga settings and Auto Fit](PANEL_AUTO_FIT.md) |
| Read portrait/landscape and overlapping manga pages | [Orientation and overlap](ORIENTATION_OVERLAP.md) |
| Convert one public webpage/article to EPUB | [Web link → EPUB](WEB_TO_READER.md) |
| **Combine multiple webpages into one EPUB** | [Multi-link EPUB / web novels](WEB_NOVELS.md#combine-individual-webpages-into-one-epub) |
| Turn all discoverable public web-novel chapters into EPUB | [Web novels, batch import and All chapters](WEB_NOVELS.md) |
| Convert PDFs with **selectable text + illustrations**, or original pages to XTC/XTCH | [PDF guide](PDF_TO_EPUB.md) · [v1.0.20 notes](releases/v1.0.20.md) |
| Compare e-ink rendering styles and inspect saved XTC/XTCH files | [Conversion and both previews](CONVERSION.md#two-different-previews) |
| Send phone files or monitor conversions | [Nooir Tools quick start](NOOIR_TOOLS_QUICK_START.md) |
| See queue history, rename an existing destination file, fix missing cover | [Queue / XTEink files / covers](DEVICE_FILES_AND_QUEUE.md) |
| Understand XTC/XTCH cover and synopsis fields | [XTC/XTCH metadata and Folio Nooir](XTC_METADATA.md) |

## For contributors and testers

| Document | Purpose |
|---|---|
| [Build/update policy](UPDATES.md) | Pinned Mihon, Android signatures, release constraints |
| [Developer handover](PROJECT_HANDOVER.md) | Project architecture and the next development steps |
| [Illustrated-novel PDF QA checklist](PDF_ILLUSTRATED_NOVEL_QA.md) | Privacy-safe representative test requirements (not test source files) |
| [v1.0.20 release](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.20) · [Release notes and test evidence](releases/v1.0.20.md) | Current official Android APKs, changes and upgrade verification |
| [Automatic Panel-by-Panel implementation status](PANEL_IMPLEMENTATION_STATUS.md) | Historical panel implementation notes; see current release notes for shipped behavior |
| [Panel EPUB comparison QA](PANEL_EXPORT_QA.md) | Offline frame-by-frame content matching for old versus new exports, without uploading manga artwork |
| [Roadmap #8](https://github.com/toshio2011/mihon-nooir/issues/8) | Upcoming improvements and incomplete items |

**Reminder:** A successful CI build doesn't establish that an individual public website exposes readable chapters, that PDF text reflows flawlessly, or that XTC/XTCH covers behave identically on every XTEink firmware. The app contains no manga, bundled manga extensions, AI OCR or access-control bypass.
