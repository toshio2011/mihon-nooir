# E-reader device profiles

> **Version scope:** Nooir Hub is the forthcoming name of MihonNooir. This guide describes public v1.0.22 unless a candidate feature is explicitly marked. For the corrected signed Android and isolated Windows test builds, see [Nooir Hub testing](NOOIR_HUB_TESTING.md). Platform and firmware support vary; do not assume Android-only workflows or device profiles imply Windows feature parity.

> **Screenshot guide:** Device-profile screenshots are pending. See [actual saved-book viewer captures](ANDROID_VISUAL_GUIDE.md#d-inspect-a-finished-xtcxtch) for the separate output-inspection workflow.

> **Current release:** [MihonNooir v1.0.22](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22) (30 November 2026). Android is officially signed; Windows x64 is an unsigned Compose portable preview. See [release notes](releases/v1.0.22.md). Individual inputs, sources and reader firmware may behave differently.

MihonNooir now separates **export output profiles** from **network-transfer capabilities**. Presets choose the image canvas size and `Auto` format; they **do not** make all formats compatible with all reader firmware.

## Choose a reader

In a manga's **Export** dialog, or in **More → Nooir Tools → Universal Book Converter → Local files**, open the **Target e-reader** chooser.

| Reader preset | Canvas (portrait) | Auto format | Direct XTEink Wi-Fi |
|---|---:|---|---|
| XTEink X3 | 528×792 | XTCH (4 grays) | Only on compatible firmware |
| XTEink X4 | 480×800 | XTCH | Only on compatible firmware |
| XTEink X4 Pro | 480×800 | XTCH | Only on compatible firmware; stock firmware not assumed |
| Kindle Paperwhite 12 | 1264×1680 | EPUB | No — send EPUB via Send to Kindle |
| Kindle Paperwhite 11 | 1236×1648 | EPUB | No |
| Kindle 11 | 1072×1448 | EPUB | No |
| Kobo Clara BW | 1072×1448 | CBZ | No |
| Kobo Libra 2 / Colour | 1264×1680 | CBZ | No |
| Boox Palma | 824×1648 | CBZ | No |
| Boox Page | 1264×1680 | CBZ | No |
| PocketBook Verse Pro | 1072×1448 | CBZ | No |
| Custom | Your entered dimensions | EPUB | No |

For custom profiles, enter width and height in pixels. Each edge must be **64–4096 px**, with **3,000,000 pixels maximum** total. Unknown device IDs are rejected rather than silently using the X4 size.

### Android and Windows v1.0.21 device order

The v1.0.21 release groups the shared picker as **XTEink → BOOX → Kindle → Kobo → PocketBook → Custom**. Existing saved device IDs, dimensions and output formats have not changed. The table above lists legacy baseline presets; the expanded catalog below adds new options.

| BOOX preset (picker order) | Canvas | Auto format |
|---|---:|---|
| Go 6 | 1072×1448 | CBZ |
| Palma | 824×1648 | CBZ |
| Palma 2 | 824×1648 | CBZ |
| Palma 2 Pro | 824×1648 | CBZ |
| Page | 1264×1680 | CBZ |
| Leaf | 1264×1680 | CBZ |
| Go Color 7 | 1264×1680 | CBZ |
| Go Color 7 (Gen II) | 1264×1680 | CBZ |
| Picco | 480×800 | EPUB |

These are the released preset values, not a new hardware certification. Picco offers EPUB 2 and EPUB 3 only. Other listed BOOX presets offer EPUB 2, EPUB 3 and CBZ. Color devices use the native monochrome canvas; color display resolution can differ. BOOX transfer is external via supported methods (Tiles for Picco, BOOXDrop where supported, or USB), not the XTEink Wi-Fi protocol. Larger BOOX profiles are still being qualified and are not selectable here.

The reordered candidate passed [Android CI](https://github.com/toshio2011/mihon-nooir/actions/runs/46227300991) and [Compose CI](https://github.com/toshio2011/mihon-nooir/actions/runs/46227301006). Real screenshots of this updated picker and physical-device acceptance are pending. The previously distributed MihonNooirTest APK still uses its earlier ordering.

### v1.0.22 firmware picker

Select the hardware model once, then select **Stock** or **CrossPoint** for Picco, X4 Classic, Sticky, PaperMono, Metalio E-Ink 4, EEGOREAD A4 and OnePage. New hardware choices default to Stock. Existing saved CrossPoint IDs retain their firmware choice and existing output dimensions, formats and compatible Wi-Fi behavior. For the six previously CrossPoint-only devices, Stock offers generic local EPUB 2/3 export without claiming stock playback compatibility, and does not enable direct Wi-Fi. The stock Picco retains its existing EPUB/Tiles route. Other device profiles are unchanged.

### Firmware and Send to Device (experimental preview)

Select the hardware first. For the seven hardware models listed above, choose Stock or CrossPoint under Reader firmware. Leave Stock selected unless compatible CrossPoint firmware is already installed. MihonNooir does not install or flash firmware.

| Selected profile | Export choices | How to transfer |
|---|---|---|
| BOOX Picco (Stock) | EPUB 2 / EPUB 3 | Save the EPUB; use [BOOX Tiles](https://booxtiles.com/) or a supported file-copy method |
| BOOX Picco (CrossPoint) | XTC / XTCH / EPUB 2 / EPUB 3 | Open File Transfer on reader; connect both devices to the same trusted local network; enter displayed address; Send to Device |
| XTEink (existing compatible profiles) | Existing formats retained | Direct Wi-Fi requires compatible Folio Nooir or CrossPoint-style server |
| Other BOOX | Existing formats retained | Save book; use BOOXDrop where supported or USB |
| Kindle | EPUB 2 / EPUB 3 | Save EPUB; use [Send to Kindle](https://www.amazon.com/sendtokindle) |
| Kobo / PocketBook | Existing formats retained | Save book; use USB or supported reader transfer method |

CrossPoint's [supported hardware list](https://github.com/crosspoint-reader/crosspoint-reader) and [file-transfer API](https://github.com/crosspoint-reader/crosspoint-reader/blob/develop/docs/webserver-endpoints.md) describe the firmware capabilities. The Picco CrossPoint variant is experimental until physical-reader XTC/XTCH playback and direct upload are confirmed. Other BOOX hardware is not assumed to support CrossPoint. Other brands/models listed upstream require separate profile qualification. Existing saved device IDs remain valid; the Picco firmware choice travels with its distinct profile ID. External transfer instructions do not imply automatic upload.

### Additional hardware with CrossPoint choice

CrossPoint's [hardware list](https://github.com/crosspoint-reader/crosspoint-reader) includes the following six additional models. Each hardware appears once. Selecting CrossPoint requires compatible firmware already installed; it does not install firmware or promise stock firmware compatibility.

| Reader | Portrait canvas |
|---|---:|
| XTEink X4 Classic | 480×800 |
| Seeed reTerminal Sticky | 480×800 |
| M5Stack PaperMono | 480×800 |
| Metalio E-Ink 4 | 480×800 |
| EEGOREAD A4 | 552×768 |
| OnePage Reader (ESP32-C61) | 480×800 |

When CrossPoint is selected, each offers XTC, XTCH, EPUB 2 and EPUB 3, with XTCH as Auto, and the compatible-firmware Wi-Fi transfer route. Actual playback and upload on these individual models are not yet verified. For stock firmware consult the reader's own format and transfer instructions; use a compatible saved book rather than the CrossPoint upload route. Existing BOOX stock profiles and Picco's separate firmware selector are unchanged.

Resolution references: [FreeInk hardware table](https://github.com/Free-Ink/freeink-sdk), [Seeed Sticky hardware](https://www.seeedstudio.com/sticky/docs/en/device-guide/hardware-overview/), [M5Stack PaperMono](https://docs.m5stack.com/en/core/PaperMono), [Metalio E-Ink 4 hardware](https://github.com/CloudZao/Metalio-E-INK4), [EEGOREAD A4](https://www.eegoread.com/products/eegoread-a4), [OnePage BSP](https://components.espressif.com/components/movecall/bsp_onepage_c61). Landscape panel specifications are expressed as portrait width × height here.

### Delivery is different from conversion

- **XTEink:** XTC/XTCH output is intended for firmware that supports the format. The built-in Wi-Fi transfer uses the Folio Nooir/CrossPoint-style local protocol and **requires a compatible server**, not just XTEink hardware.
- **Kindle:** Save an EPUB file to your phone and send via **Send to Kindle**. Do not assume copying an EPUB over USB works or that every fixed-layout EPUB converts perfectly.
- **Kobo, Boox, PocketBook:** Save EPUB or CBZ and transfer using the reader's supported file-management method. No direct XTEink Wi-Fi upload is offered for these presets.
- **Custom:** EPUB/CBZ are the conservative defaults; XTC/XTCH remain available only when manually selected, **without any promise** that your device opens them.

The user can still send **original unchanged files** using Android's Share sheet. This does not convert a file or verify the receiving reader can open it.

## Compatibility notes

The X3 and X4 legacy IDs and resolutions are preserved so existing queued jobs still select the same canvas and XTCH output. X4 Pro uses X4 dimensions; it is **not** a guarantee that its stock firmware supports XTC/XTCH or a local Wi-Fi server.

XTCH custom dimensions require a **height divisible by 8 pixels** (for example 800 or 792, not 801). This is a safety check: Folio/CrossPoint bitmap-reading conventions would otherwise disagree with the XTCH column-major plane sizes. Choose XTC, EPUB or CBZ for an irregular custom height. Built-in X3/X4 sizes are unaffected.

The larger non-XTEink EPUB/CBZ pages consume more Android memory during conversion. Try a short volume first. Device dimensions and basic format guidance were crosschecked with [MangaPoint's public device profiles](https://github.com/W1seGit/MangaPoint/blob/main/crates/device-profiles/src/lib.rs), but this UI is independently implemented and real-device validation is still required.

**Status:** These profiles are included in v1.0.22 Android and desktop previews; profiles describe output dimensions, not firmware support.
