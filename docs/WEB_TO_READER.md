# Web link → EPUB

> **Version scope:** Nooir Hub is the forthcoming name of MihonNooir. This guide describes public v1.0.22 unless a candidate feature is explicitly marked. For the corrected signed Android and isolated Windows test builds, see [Nooir Hub testing](NOOIR_HUB_TESTING.md). Platform and firmware support vary; do not assume Android-only workflows or device profiles imply Windows feature parity.

> **Current Android release:** [MihonNooir v1.0.20](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.20) (24 November 2026). This guide describes shipped features; see [release notes](releases/v1.0.20.md). Individual inputs, sources and reader firmware may behave differently. Windows is not publicly released.

> Conversion runs locally on Android, without AI or OCR services; specific sites may not expose readable public HTML.


**Visual walkthrough:** [Android v1.0.20 visual walkthrough](ANDROID_VISUAL_GUIDE.md) — actual release-source Android emulator screenshots and current web book settings.

## Convert a website link to EPUB

1. Open **MihonNooir → More → Nooir Tools → Universal Book Converter → Web link**.
2. Paste a **public HTTPS** web article URL in **Article URL**.
3. Tap **Save article EPUB to phone**. Pick the file location in Android's save dialog.
4. Wait for the background notification/phase to say **Article EPUB saved successfully**.
5. Open the saved EPUB in a compatible reader; font size and line flow remain adjustable.

### Windows Compose: web editor

**Candidate update:** type a book name such as `My novel` or `My novel.epub`, or use Browse to choose another folder. An omitted `.epub` extension is added automatically. The displayed full destination tells you exactly where the book will be saved; existing files are not overwritten. The editor explains missing prerequisites and links to this guide.


*Windows screenshots: actual earlier Compose application captures using a synthetic library on a Linux virtual desktop; native Windows EXE launch was separately verified in the same [CI run](https://github.com/toshio2011/mihon-nooir/actions/runs/46284412615). Not new Nooir Hub candidate screenshots.*

**Web to EPUB initial editor on Windows Compose**

<a href="screenshots/windows-preview/compose-web-editor.png"><img src="screenshots/windows-preview/compose-web-editor.png" alt="Web to EPUB initial editor on Windows Compose" width="760"></a>

The Android single-link editor is not pictured; use the Android steps above.

## Send the resulting article to XTEink

1. Put your XTEink in **Folio Nooir → File Transfer** and connect your phone to the same trusted local network (or use the XTEink hotspot).
2. In **Web link → EPUB**, paste the URL and enter the XTEink **IP address without `http://`**, e.g. `192.168.4.1` (use the address your device displays).
3. Enter an existing destination folder (e.g. `/Books`), then tap **Convert article & send to XTEink**.
4. Keep Wi-Fi connected; the worker runs in the background. **100% upload** is not success until the reader acknowledges the file.
5. Check the reader library for the uploaded EPUB.

## Combine multiple webpage links into one EPUB

The **Web link → EPUB** screen also has a **Multiple web links → one EPUB** action. Tap it to open the shared combined-book editor (also available via **Web novels · Batch EPUB**).

1. Paste one publicly readable **webpage/article/chapter URL per line**, in reading order.
2. Optionally supply book title, author, EPUB filename and one title per chapter.
3. Save the combined EPUB to your phone or send it to XTEink. Every URL becomes one EPUB chapter and one TOC entry.
4. If a chapter is unreadable or requires JavaScript/login, this **one combined book fails** without saving a misleading partial EPUB; other queued jobs continue.

This is not just for web novels: ordinary public webpage links work too. For a public Wattpad story overview, use the Universal Book Converter's Web novels tool and analyze chapters first. The story's metadata can be imported; chapters must still be publicly readable.

[Full multi-link and web-novel guide →](WEB_NOVELS.md)

### Android: combined-link example

*Android screenshots: actual v1.0.20 release-source emulator captures using synthetic test data; not screenshots of the new signed Nooir Hub candidate.*

**Multiple webpages combined into one book**

<a href="screenshots/android-v1.0.20/02-combined-book.png"><img src="screenshots/android-v1.0.20/02-combined-book.png" alt="Multiple webpages combined into one book" width="320"></a>


## What the extractor preserves

- Article title, byline/author where available, description, source URL and language.
- Readable paragraphs, headings, lists, quotes, links and supported inline **JPEG/PNG/GIF images**.
- Real EPUB XHTML text, not screenshots. Images are embedded locally for offline reading.
- Up to **25 article images**, with conservative per-image file-size caps and a 3 MB HTML cap.

## Current limitations

- Manual **paste URL** first. Browser-share integration is a separate upcoming improvement.
- No JavaScript execution. Some social feeds, dynamic sites, paywalled/login-only articles, and sites with strict anti-scraping rules may not work.
- Public **HTTPS only** in this first iteration; private/local/intranet addresses are rejected.
- Source markup varies widely; headers, captions, galleries, interactive elements and complex multi-column layouts won't always be reconstructed perfectly. Missing images can be skipped rather than preventing the entire EPUB.
- Does **not** bypass access restrictions, recover paid content you lack rights to view, or download a full website.
- You can edit the EPUB output filename in the tool before converting or choose another name in Android's Save dialog. On XTEink, an existing filename is checked before conversion and again before upload.
- Automated format and Android build checks do not prove EPUB rendering on actual Folio Nooir hardware.

## Not the same as Quick Export or PDF conversion

- **Quick Export** works with Mihon's manga chapter list via the installed online source extension.
- **Web to E-reader** converts an article **from a pasted link**.
- **PDF → mixed-content EPUB** is a separate experimental converter. It extracts actual text when available and keeps difficult/scanned pages as images. [PDF guide](PDF_TO_EPUB.md).

See [all documentation](https://github.com/toshio2011/mihon-nooir/blob/main/docs/README.md) and the [roadmap](https://github.com/toshio2011/mihon-nooir/issues/8).

## A webpage shows text in the browser, but EPUB extraction fails

A site such as `https://syazwandaniial.com/rengkang` may look readable in a normal browser while a direct public-HTML request to the converter contains very little text. This can happen when the content lives inside JavaScript-rendered components, a logged-in session, a separate embedded frame, or a site-builder layout the generic parser doesn't recognize. **Seeing text in your browser doesn't by itself establish that the same text is available in public HTML.**

The extractor has automated coverage, but specific Rengkang layouts still need phone-side verification. [Merged PR #21](https://github.com/toshio2011/mihon-nooir/pull/21) includes the earlier work to expand the public HTML extractor with ordinary mobile-browser request headers, additional site-builder article containers and openly supplied structured `articleBody` text. It also reports approximately how much readable HTML text arrived, which helps separate "missing content" from a conversion defect. These changes need a fresh phone-side test; the live Rengkang page could not be independently inspected from the development environment.

No sign-in session, site protection or paid access is bypassed. If a provider offers an authorized EPUB, save it and use **Send & Convert files** instead. If the current app still cannot read an ordinary publicly visible article, send a screenshot showing its page layout and the **copied error message** (not its private content or cookies), so a specific extractor can be tested.


## v1.0.20 chapter and book settings

Open **More → Nooir Tools → Universal Book Converter → Web novels**, paste a public story URL and tap **Analyze chapters before export**. Review detected title, author, cover and synopsis, select/reorder chapters and preview text. Choose **Use selected chapters in one EPUB** to edit book metadata, choose automatic/custom or combined covers, select EPUB2/3, adjust text styling and illustration sizes, save a local project or check for new chapters. Wattpad metadata can populate the cover and a Synopsis page plus EPUB description metadata. Public chapter listings do not guarantee readable text; no login or paywall bypass.
