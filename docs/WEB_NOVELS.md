# Web novels, multiple webpages and batch EPUBs

> **Version scope:** Nooir Hub is the forthcoming name of MihonNooir. This guide describes public v1.0.22 unless a candidate feature is explicitly marked. For the corrected signed Android and isolated Windows test builds, see [Nooir Hub testing](NOOIR_HUB_TESTING.md). Platform and firmware support vary; do not assume Android-only workflows or device profiles imply Windows feature parity.

> **Current Android release:** [MihonNooir v1.0.20](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.20) (24 November 2026). This guide describes shipped features; see [release notes](releases/v1.0.20.md). Individual inputs, sources and reader firmware may behave differently. Windows is not publicly released.

MihonNooir's first **web novel importer** is an experimental extension of [Web to E-reader](WEB_TO_READER.md). The goal is to read longer publicly available web stories as **real, reflowable EPUB books**, keeping individual chapters, a table of contents, an available cover, and inline illustrations.

> This workflow runs locally on the phone. Website-specific and physical reader compatibility still varies.


**Visual walkthrough:** [Android v1.0.20 visual walkthrough](ANDROID_VISUAL_GUIDE.md) — actual release-source Android emulator screenshots and current web book settings.

## How to download several novels

1. In MihonNooir, go to **More → Nooir Tools → Universal Book Converter → Web novels**.
2. Paste **one public HTTPS story URL per line**, up to **10 stories**. Each story becomes its **own EPUB**.
3. Leave **Download all chapters** checked (default) to export every chapter discoverable in public HTML. Or uncheck it to supply **First / Last chapter** when you only want a range. There is no artificial 80-chapter cap. Large novels can take a long time and may exceed the 180 MiB XTEink upload limit; use Save to phone when needed.
4. Before starting, optionally type an output name for each story; the importer checks for collisions in the selected destination folder *before* fetching its chapters. If the name exists, that story is skipped with an error, and subsequent stories continue. Tap **Download EPUBs to phone folder** and choose an Android storage folder, or connect the XTEink to Folio Nooir File Transfer and tap **Convert novels & send to XTEink**.
5. The phone creates each EPUB **sequentially**. While uploading, MihonNooir shares one queue with manga, file, PDF, and article conversions—no simultaneous XTEink transfers.
6. Review the job's output and any failed links before assuming all books were exported. An invalid/locked chapter is an error, not a silently missing chapter.

### Android: web novel editor

*Android screenshots: actual v1.0.20 release-source emulator captures using synthetic test data; not screenshots of the new signed Nooir Hub candidate.*

**Web novel editor**

<a href="screenshots/android-v1.0.20/01-web-novel-editor.png"><img src="screenshots/android-v1.0.20/01-web-novel-editor.png" alt="Web novel editor" width="320"></a>


## Two entry points, same multi-link converter

- **More → Nooir Tools → Universal Book Converter → Web link:** for ordinary public webpages/articles. Tap **Multiple web links → one EPUB** to open the shared multi-link editor, prefilled with the current article URL if available. Paste multiple public HTTPS webpages (or novel chapter URLs), one per line, and export them as one EPUB.
- **More → Nooir Tools → Universal Book Converter → Web novels:** opens the same editor in separate-story mode by default; switch on **Combine pasted webpages into ONE EPUB** for a manual chapter list.

Both routes ultimately use **NooirWebPageBook + NooirNovelBatchWorker** for the combined export, the same sequential Nooir Activity Queue, destination filename preflight and optional phone/XTEink upload. The default **single web article** conversion remains available on the Web Link screen, and the usual **one EPUB per novel** workflow is unchanged.

<a id="new-combine-individual-webpages-into-one-epub-experimental-v1011"></a>

## Combine individual webpages into ONE EPUB

Inspired by [Genebook's multiple-webpage converter](https://genebook.de/en/converter/multiple-web-to-ebook/). Our implementation is independent and **runs on Android, processing downloaded public HTML locally**; it does not upload your book to Genebook or any external conversion provider.

1. Open **MihonNooir → More → Nooir Tools → Web novels / batch EPUB**.
2. Check **Combine pasted webpages into ONE EPUB**.
3. Paste each publicly readable **chapter URL on its own line**, in the order you want them in the book. You can reorder chapters by reordering the lines before processing.
4. Optionally set a combined **book title**, **author**, **EPUB filename**, and individual **chapter titles**. Otherwise webpage titles become TOC entries and the first page supplies book metadata.
5. Choose **Save combined EPUB to phone** or **Combine & send one EPUB to XTEink**. The app checks for a duplicate filename in the chosen destination **before downloading the rest of the chapters**, and once more before upload/save.
6. All pages become **one real reflowable EPUB** with a navigable table of contents and embedded public images. If a chapter cannot be read, conversion fails with an explanation; the app **does not silently save a partial book**. Other queued jobs continue.

The combined mode does **not automatically expand each submitted URL into an entire book**: a URL is treated as one chapter/page. For an automatically discoverable story with hundreds of chapters, leave combined mode off and use **Download all chapters** instead. Importing a Wattpad story landing page does not bypass its dynamically loaded or login-only chapters.

Combined mode has **no fixed number of pasted chapters**; the public URL list is stored privately in an app-local manifest (maximum 128 KiB of list metadata, individual URLs up to 600 characters). It avoids WorkManager's 10 KiB job-input restriction. Very large EPUBs still depend on network availability, Android background-work limits, storage, and the XTEink safe upload limit of 180 MiB. Separate-story mode keeps its 10-story-per-batch limit.

**Privacy:** URL manifests stay in the app's private storage and are removed when the associated worker finishes or fails. No EPUB content is committed to GitHub and no public conversion website receives your imported pages.

### Android: combined book and settings

*Android screenshots: actual v1.0.20 release-source emulator captures using synthetic test data; not screenshots of the new signed Nooir Hub candidate.*

**Combined book editor**

<a href="screenshots/android-v1.0.20/02-combined-book.png"><img src="screenshots/android-v1.0.20/02-combined-book.png" alt="Combined book editor" width="320"></a>

**Combined-book settings — first captured screen**

<a href="screenshots/android-v1.0.20/03-combined-settings-1.png"><img src="screenshots/android-v1.0.20/03-combined-settings-1.png" alt="Combined-book settings — first captured screen" width="320"></a>


## Combined mode acceptance checks

- [ ] Three public article/chapter URLs produce exactly one EPUB; TOC matches input order.
- [ ] Optional chapter titles override the source headings correctly.
- [ ] Output title/author and selected filename are applied.
- [ ] Broken/locked second chapter aborts the EPUB without saving an incomplete result.
- [ ] Destination duplicate fails before remaining chapter requests; rename works.
- [ ] 20+ public URLs work from a private manifest (without WorkManager input-data overflow).
- [ ] A combined-book failure does not poison the shared export queue.
- [x] Android FOSS APK CI checks pass.\n- [ ] Real phone/X4 tests pass.

## What works and what doesn't

The current implementation finds chapter links **already visible in a site's public HTML**, using common table-of-contents and chapter link markup. It then fetches each publicly accessible chapter, embeds supported images, and writes each chapter into an EPUB navigation section. Requests are spaced out; no high-concurrency crawling.

**Wattpad and similar services:** v1.0.20 can import public story metadata and discover/select chapters; cover and synopsis are supported. One story was tested on Android, but other stories may still fail if chapter text is inaccessible.

**No paywall, premium chapter, access-control, or DRM bypass.** Some sites sell paid chapters; MihonNooir only imports content made accessible to it without circumventing protections. If you've legitimately purchased a book, use an authorized file export or supplied EPUB and then send that EPUB through **More → Send & Convert files**.

## Inspiration and code credits

- [WebToEpub](https://github.com/dteviot/WebToEpub): inspiration for novel chapter listings, selecting ranges, visible download status, retries, and TOC/book metadata. Its source is **GPLv3**; we **do not copy its source code** into MihonNooir's MIT app.
- [WP Downloader / wpd.my](https://wpd.my/): inspiration for Wattpad/Inkitt/Royal Road story URLs, reading lists, EPUB/cover handling and flexible output naming. Their public website describes batch reading-list ZIP exports. We **do not use their hosted service or borrow unpublished/proprietary code** in MihonNooir.
- [MihonNooir roadmap](https://github.com/toshio2011/mihon-nooir/issues/8): future source connectors, automatic story-list discovery, saved chapter checklists, bulk import management, reading-list import, browser Share, retry/resume, and richer cover/synopsis handling.

## Current safety limits

- Up to 10 distinct public HTTPS story links per batch.
- No artificial chapter-count maximum: **All chapters** uses the complete list discoverable from public HTML. Missing/locked/dynamic content cannot be magically fetched, and every chapter must still be readable. Large EPUBs are constrained by the device/storage/runtime and XTEink upload safety limits.
- 1.3-second pause between chapter requests; no subscription bypass or credential harvesting.
- Existing Android extraction caps for HTML and image sizes.
- No recursive device scans, no additional XTEink firmware APIs, and one-at-a-time Wi-Fi transfers.
- Failures are shown individually; completed books remain saved. Local file conversion and XTEink upload may be interrupted by Wi-Fi or Android battery restrictions.

## Validation before merge

- [x] Build Android FOSS APK and pass overlay/smoke tests.
- [ ] Test public story website with 5–10 chapter links and a real cover.
- [ ] Test multiple independent novels to phone storage, with one failure between successful books and a name conflict before chapter download.
- [ ] Test chapter range 2–5, All chapters on a 100+ chapter publicly readable novel and interrupted conversions; ensure no silent truncation.
- [ ] Test sites where HTML is dynamic/locked; show clear non-success rather than fabricated content.
- [ ] Confirm cover, real text, inline illustrations and TOC in Folio Nooir.
- [ ] Confirm device receives a *single* upload at a time when manga and novel jobs are queued.

## Troubleshooting two real public links (20 October 2026)

**Wattpad story link** (`https://www.wattpad.com/story/350193740`, including optional sharing query parameters): a story URL is a **landing page**, not necessarily an HTML page containing its chapters. The importer now recognizes numeric Wattpad chapter URLs *when the public returned HTML visibly lists them*. If the site only provides its chapter list through JavaScript/login, MihonNooir reports that limitation and does not generate a misleading empty EPUB. This feature is **not a Wattpad login, scraping-bypass or premium unlock client**.

**Rengkang article/page** (`https://syazwandaniial.com/rengkang`): a page can have a readable title while the selected HTML contains no actual novel paragraphs. The web article tool now checks additional WordPress/Elementor and classic chapter containers, then explicitly says when a page appears to be a landing/catalog page. It cannot turn a preview, product listing or script-only page into full novel prose. For single-page conversion, open the page that actually **displays readable text** and paste that public chapter URL.

**Error display:** Nooir Tools → Activity Queue distinguishes a failed task from a failed queue. Older WorkManager records may say only `Failed` if the previous build did not save an error message. The current app records the per-story failure reason without aborting later queued books.

These are **code/diagnostic changes**, not a claim that both URLs are accessible or working. Direct live HTML was not retrievable from the development environment; phone-side testing is required.

## Why WebToEpub can find Wattpad chapters when MihonNooir cannot

**Reported during preview testing (20 October 2026):** The Firefox [WebToEpub extension](https://github.com/dteviot/WebToEpub) showed **54 chapters** for the user-tested public story `/story/416913803-the-malfory-heir`, while an earlier MihonNooir preview reported no public chapter links.

**Cause:** WebToEpub has a dedicated **WattpadParser** that can read story metadata separately from chapter links in the story webpage. Our earlier generic HTML-only parser had no equivalent. A **CI-tested but phone-unverified** improvement is implemented in the code on `main` via [merged PR #21](https://github.com/toshio2011/mihon-nooir/pull/21): a distinct public Wattpad story-metadata reader, falling back to page links where appropriate. It **does not use Firefox cookies, bypass sign-in, or request paid/unlocked chapter text**. WebToEpub is GPLv3, so MihonNooir implements its own code rather than copying that parser.

**Important:** Finding a full list of publicly described chapter titles does **not guarantee the Android app can retrieve full readable text** for every chapter. Wattpad may display additional content through browser-specific rendering or requests. If the public HTML does not contain the requested prose, the EPUB should fail with an actionable error rather than silently creating an incomplete book. For existing purchases or author-supplied files, use an authorized EPUB directly through **Send & Convert files**.

**How to report:** Retry the story in the current release. Use the **Copy error details** option on the web-novel screen and share the *error text only* (no cookies or chapter content). Please record whether the failure occurred during **chapter discovery** or **fetching a particular chapter**.


## v1.0.20 chapter and book settings

Open **More → Nooir Tools → Universal Book Converter → Web novels**, paste a public story URL and tap **Analyze chapters before export**. Review detected title, author, cover and synopsis, select/reorder chapters and preview text. Choose **Use selected chapters in one EPUB** to edit book metadata, choose automatic/custom or combined covers, select EPUB2/3, adjust text styling and illustration sizes, save a local project or check for new chapters. Wattpad metadata can populate the cover and a Synopsis page plus EPUB description metadata. Public chapter listings do not guarantee readable text; no login or paywall bypass.
