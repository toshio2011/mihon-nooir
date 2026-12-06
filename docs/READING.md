# Reading in Nooir Hub / MihonNooir

> **Version scope:** public v1.0.22 remains MihonNooir. The Nooir Hub Android and Windows test candidates are available for controlled testing; see [installation and acceptance](NOOIR_HUB_TESTING.md). Existing screenshots are older genuine captures, not new candidate images.

[All guides](README.md) · [Android getting started](GETTING_STARTED.md) · [Windows guide](WINDOWS_COMPOSE_PREVIEW_GUIDE.md)

## Android — open and resume a chapter

1. Open Library or browse an installed trusted source. Choose a manga.
2. Open a chapter or continue reading from the manga details screen.
3. Use Mihon's reader controls and reading-mode preferences to choose your layout and navigation. Changes to reader display do not modify the downloaded chapter images.
4. Return to Library and reopen the manga to verify that progress is saved. Keep a backup before trying the corrected signed candidate.

Direct Android library, manga details, reader and reader-settings captures are still missing. The existing Android finished-book viewer below is a different feature: it reads the actual exported XTC/XTCH file, not a manga source chapter.

*Android screenshots: actual v1.0.20 release-source emulator captures using synthetic test data; not screenshots of the new signed Nooir Hub candidate.*

**Inspect a saved XTCH file in the Android output viewer**

<a href="screenshots/android-v1.0.20/universal/01c-actual-decoded-xtch-page.png"><img src="screenshots/android-v1.0.20/universal/01c-actual-decoded-xtch-page.png" alt="Inspect a saved XTCH file in the Android output viewer" width="320"></a>

## Windows — library and chapter reading

*Windows screenshots: actual earlier Compose application captures using a synthetic library on a Linux virtual desktop; native Windows EXE launch was separately verified in the same [CI run](https://github.com/toshio2011/mihon-nooir/actions/runs/46284412615). Not new Nooir Hub candidate screenshots.*

1. Open Library and select a manga or browse an installed source.

**Library**

<a href="screenshots/windows-preview/compose-library.png"><img src="screenshots/windows-preview/compose-library.png" alt="Library" width="760"></a>

2. Choose a chapter or Continue reading from manga details.

**Manga details and chapter list**

<a href="screenshots/windows-preview/compose-manga-details.png"><img src="screenshots/windows-preview/compose-manga-details.png" alt="Manga details and chapter list" width="760"></a>

3. Navigate pages in the reader. Use the available viewing controls and explicitly save a later reading position when offered; verify it after a normal restart.

**Reader displaying a synthetic QA chapter**

<a href="screenshots/windows-preview/compose-reader-page1.png"><img src="screenshots/windows-preview/compose-reader-page1.png" alt="Reader displaying a synthetic QA chapter" width="760"></a>

## Candidate reader controls

The Windows Nooir Hub candidate offers fit page/width/height, LTR/RTL navigation, single/double/continuous views, zoom and fullscreen as described in the [Windows reader guide](WINDOWS_COMPOSE_PREVIEW_GUIDE.md#3-library-browse-and-reading). F11 enters fullscreen; H or Controls reveals the toolbar; Escape leaves fullscreen. F6 cycles reading modes. Check the actual settings and physical touchpad behavior during acceptance. No new screenshots of these controls have been captured yet.

## Read exported books on an e-reader

Export using the [conversion guide](CONVERSION.md), inspect the actual XTC/XTCH result if supported, and [transfer to compatible firmware](SEND_TO_DEVICE.md). Reading on an external device is not automatically synchronized with Android or Windows chapter progress.

## Visual examples: Windows reader modes

*Real earlier Compose captures from [run 46885801017](https://github.com/toshio2011/mihon-nooir/actions/runs/46885801017), synthetic test library. These demonstrate actual reader controls before final rebranding; not screenshots of the retained Windows candidate.*

**Library search, sorting and unread filter**

<a href="screenshots/compose-reviewed-202612/compose-library.png"><img src="screenshots/compose-reviewed-202612/compose-library.png" alt="Library search, sorting and unread filter" width="760"></a>

**Double-page view — two pages side by side**

<a href="screenshots/compose-reviewed-202612/compose-reader-double-page.png"><img src="screenshots/compose-reviewed-202612/compose-reader-double-page.png" alt="Double-page view — two pages side by side" width="760"></a>

**Continuous view — scroll vertically**

<a href="screenshots/compose-reviewed-202612/compose-reader-continuous.png"><img src="screenshots/compose-reviewed-202612/compose-reader-continuous.png" alt="Continuous view — scroll vertically" width="760"></a>

**Continuous view at 110% zoom**

<a href="screenshots/compose-reviewed-202612/compose-reader-continuous-zoom.png"><img src="screenshots/compose-reviewed-202612/compose-reader-continuous-zoom.png" alt="Continuous view at 110% zoom" width="760"></a>

**Fullscreen view — normal navigation chrome hidden**

<a href="screenshots/compose-reviewed-202612/compose-reader-fullscreen.png"><img src="screenshots/compose-reviewed-202612/compose-reader-fullscreen.png" alt="Fullscreen view — normal navigation chrome hidden" width="760"></a>

For current candidate shortcuts and limitations, see the reader section above. Physical touchpad and final branded UI review remain pending.
