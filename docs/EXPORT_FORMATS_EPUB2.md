# MihonNooir: EPUB 2 Classic, EPUB 3 Modern, XTC Fast, XTCH High Quality

> **Version scope:** Nooir Hub is the forthcoming name of MihonNooir. This guide describes public v1.0.22 unless a candidate feature is explicitly marked. For the corrected signed Android and isolated Windows test builds, see [Nooir Hub testing](NOOIR_HUB_TESTING.md). Platform and firmware support vary; do not assume Android-only workflows or device profiles imply Windows feature parity.

> **Screenshot guide:** See the [actual finished XTCH viewer](ANDROID_VISUAL_GUIDE.md#d-inspect-a-finished-xtcxtch). The export format selector still needs its own capture.

> **Current release:** [MihonNooir v1.0.22](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22). Android is officially signed; Windows Compose and alternative native desktop packages are unsigned previews. See [release notes](releases/v1.0.22.md). Individual inputs, sources and reader firmware may behave differently.



## Choose a format

| Format | Container | Cover | Synopsis | Chapters |
| --- | --- | --- | --- | --- |
| **EPUB 2 Classic** | Genuine EPUB 2.0.1, OPF 2.0 / NCX | Native `meta name="cover"` referencing image/png, XHTML cover page and `guide` | Native `dc:description` | OPF spine + NCX navPoints |
| **EPUB 3 Modern** | Existing EPUB 3 fixed-image pages, nav XHTML | Image marked `cover-image` when dedicated artwork exists | Native `dc:description` | OPF spine + EPUB 3 nav |
| **XTC Fast** | Version-1 `XTC\\0`, `XTG\\0` one-bit 1-plane row-major pages | Reader renders and caches **page 0** | No standard synopsis consumed by Folio Nooir | 96-byte chapter records, 1-based indexes |
| **XTCH High Quality** | Version-1 `XTCH`, `XTH\\0` 2-bit 2-plane column-major pages | Reader renders and caches **page 0** | No standard synopsis consumed by Folio Nooir | Same chapter table |

**CBZ** remains available as an image archive. Web link and web novel converters produce reflowable EPUB. The dedicated PDF converter offers both EPUB 2 and EPUB 3, along with XTC/XTCH page-image output.

## Reader selection and transfer

XTEink X3 (528×792), X4 and X4 Pro (480×800) have presets. Further presets cover selected Kindle, Kobo, Boox and PocketBook readers. Users may specify custom image dimensions (64–4096 px each edge, up to three million pixels). These are output-canvas profiles, **not firmware compatibility guarantees**. X3/X4 Auto keeps XTCH; other Auto choices depend on the reader (Kindle EPUB 3, Kobo/Boox/PocketBook CBZ). Unsupported formats are hidden/rejected for a selected profile.

Only a compatible XTEink HTTP File Transfer implementation can receive the app's direct **Send to XTEink** action. For Kindle/Kobo/Boox/etc. select **Save file**, then transfer using the device's own supported method. Kindle EPUB import generally uses **Send to Kindle**, not direct USB file copying.

## Series-cover option and metadata

**More conversion settings → Include separate series cover** is enabled by default. For manga from Mihon, the exporter tries actual series artwork (custom/cached/source). If found, it becomes the first book page, while original chapter pages remain in order. An XTC/XTCH first chapter then begins at zero-based page 1 (on-disk record index 2). Disable the setting to begin directly with the first selected reading page; this does not discard any chapter pages.

When artwork is unavailable and a separate cover is required, XTC/XTCH stop with an explanatory error unless you allow export without it. If no cover is inserted, EPUB 2 deliberately omits fake cover metadata rather than treating the first reading page as a series cover. Local CBZ/image import likewise does not invent a separate series cover.

EPUB 2 writes real title, identifier, language and, when available, creator and description. Missing authors/descriptions are omitted. The OPF is capped at 512 KiB for Folio Nooir's parser; export smaller chapter selections if exceeded. Folio Nooir's manual bookshelf cover refresh guards source image sizes (3 MiB in the inspected source), so very large source covers should be avoided.

## XTC/XTCH portability and synopsis

Both formats use the 56-byte extended container header, 16-byte page table, 22-byte page headers and uncompressed image planes. At 480×800: **48,022 bytes/page for XTC**; **96,022 bytes/page for XTCH**. Folio Nooir reads title/author but **no standard XTC/XTCH synopsis field**. Portable exports omit the private `NOOIRMD1` JSON trailer by default. The optional extended-metadata setting is experimental and may add it; older or non-Nooir readers may ignore it. Direct Wi-Fi transfer may optionally sync a synopsis to Folio Nooir's existing **reader-side** `POST /api/book` API; SD/USB copies alone will not carry a readable synopsis.

A future optional, explicitly versioned `book.nooir.json` sidecar could carry synopsis linked to an exact book filename/identifier, but would require receiver support. **The current app does not create these sidecars or change firmware.**

## Inspect a saved book

In v1.0.20, open **More → Nooir Tools → Universal Book Converter → Preview finished XTC / XTCH book**, or **Export → Inspect an exported XTC / XTCH file** and select the completed book to inspect actual decoded page data. The existing live manga preview remains separate; neither is a substitute for checking the book on the physical reader.

### Android: actual saved-book preview

*Android screenshots: actual v1.0.20 release-source emulator captures using synthetic test data; not screenshots of the new signed Nooir Hub candidate.*

**Open the finished-book viewer**

<a href="screenshots/android-v1.0.20/universal/01a-finished-book-preview-entry.png"><img src="screenshots/android-v1.0.20/universal/01a-finished-book-preview-entry.png" alt="Open the finished-book viewer" width="320"></a>

**Decoded XTCH page**

<a href="screenshots/android-v1.0.20/universal/01c-actual-decoded-xtch-page.png"><img src="screenshots/android-v1.0.20/universal/01c-actual-decoded-xtch-page.png" alt="Decoded XTCH page" width="320"></a>

**Navigate to the next decoded XTCH page**

<a href="screenshots/android-v1.0.20/universal/01d-actual-decoded-xtch-next-page.png"><img src="screenshots/android-v1.0.20/universal/01d-actual-decoded-xtch-next-page.png" alt="Navigate to the next decoded XTCH page" width="320"></a>


## Test status and reconversion

The CI workflow builds synthetic, freely redistributable EPUB 2, XTC and XTCH books and tests EPUB XML/NCX/cover links, Folio-compatible binary layout, grayscale bit planes, chapter offsets, Unicode, malformed headers, and oversized limits. It also runs **EPUBCheck 5.4.0** on the produced EPUB 2 fixture. These host tests do not replace actual X3/X4 or third-party firmware tests.

Reconvert existing manga only to **obtain EPUB 2** or to strip a prior private XTC/XTCH JSON trailer for portability. EPUB 3 exports and otherwise working reader files need not automatically be regenerated. Existing MihonNooir preferences and web/PDF converters remain separate.

[Technical XTC synopsis and cover notes](XTC_METADATA.md) · [Orientation / overlap](ORIENTATION_OVERLAP.md) · [Release notes](releases/v1.0.20.md)

## EPUB section grouping (experimental option)

MihonNooir's **EPUB pages per XHTML** setting applies to EPUB 2 Classic and EPUB 3 only. The default is **1 page per XHTML**, preserving the previously device-tested layout. Select **5** to group up to five consecutive manga images into one XHTML document; groups always stop at chapter boundaries (for example, a 7-page chapter becomes 5 + 2, not 5 + 2 + pages from the next chapter). Images remain separate PNG assets. The OPF spine lists XHTML groups, while NCX (EPUB 2) or navigation XHTML (EPUB 3) links to the start of each chapter. Each image is wrapped in a page-break container.

This option is experimental: readers may paginate multi-image XHTML differently or take longer to process larger sections. Test page turning, chapter navigation, cover thumbnails and first-open latency on your actual reader before preferring 5 over the default 1. XTC, XTCH and CBZ are unaffected. Existing saved preferences migrate to 1 automatically.
