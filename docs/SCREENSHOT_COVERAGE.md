# Visual guide coverage — release preparation

**6 December 2026.** Actual existing screenshots are embedded in the task guides alongside relevant instructions. No new candidate screenshots have been generated or fabricated. The current images depict synthetic fixtures.

- Android source: real v1.0.20 release-source emulator captures from [run 45352687891](https://github.com/toshio2011/mihon-nooir/actions/runs/45352687891), committed image directories under `screenshots/android-v1.0.20/`. Not signed candidate captures.
- Windows source: real Compose captures from [run 46284412615](https://github.com/toshio2011/mihon-nooir/actions/runs/46284412615), earlier Linux virtual desktop capture with separate native Windows EXE test. [Provenance](screenshots/windows-preview/PROVENANCE.txt).

| Task | Existing illustrated guide | Missing fresh candidate captures |
|---|---|---|
| Read manga | [Reading](READING.md): Windows library/details/reader | Android library/details/reader, new branding, Windows reader modes/fullscreen |
| Select chapters | [Chapter selection](CHAPTER_SELECTION.md): Windows chapter selection/export | Android chapter selection, selected-count toolbar, export dialog |
| Convert / preview | [Conversion](CONVERSION.md): Android local input/output and saved XTCH, Windows export and saved XTC | Android fullscreen and Windows live preview (Original/Converted, page/split navigation) |
| Panel Auto Fit | [Auto Fit](PANEL_AUTO_FIT.md): saved-output viewer context only | Actual controls, before/after on owned or synthetic manga |
| Orientation/overlap | [Orientation](ORIENTATION_OVERLAP.md): saved-output viewer context only | Actual portrait/landscape/Auto Fit and overlap comparison |
| Universal Converter | [Quick start](NOOIR_TOOLS_QUICK_START.md): Android source/input/output and PDF | New candidate UI, compression and complete format choices |
| Web conversion | [Web links](WEB_TO_READER.md), [Web novels](WEB_NOVELS.md): earlier editors/settings | Populated permitted-source example, selected chapters, finished output |
| PDF | [PDF guide](PDF_TO_EPUB.md): source and form | Finished output modes on synthetic PDF |
| Formats | [Export formats](EXPORT_FORMATS_EPUB2.md): actual saved XTCH navigation | New candidate viewer and representative XTC/EPUB outputs |

Capture from the exact accepted candidates on owner devices or a targeted screenshot session; do not initiate a full application rebuild simply to relabel screenshots. Use synthetic or permitted non-private inputs, remove credentials and private library details, and verify visible UI and version before committing original images. Keep historical images labeled or replace them with reviewed captures. Final release review must explicitly approve any remaining illustrative older captures; no fake or generated app UI.

## Additional reviewed visual assets

Imported original PNGs with verified outer artifact and individual SHA-256 identities. [Reading](READING.md#visual-examples-windows-reader-modes) now includes real earlier Compose library search, double-page, continuous, zoom and fullscreen captures. [Conversion](CONVERSION.md#visual-comparison-four-rendering-styles) includes an actual four-style XTC/XTCH comparison, original synthetic source and sample renderer output. These close earlier illustrative reader-mode/rendering gaps, not fresh candidate-branding, Android chapter selection, live-preview controls or panel-segmentation screenshot gaps. New accepted-binary capture artifacts must be visually reviewed before embedding.
