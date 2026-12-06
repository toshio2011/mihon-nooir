# Send to Device — Android and Windows v1.0.22

> **Version scope:** Nooir Hub is the forthcoming name of MihonNooir. This guide describes public v1.0.22 unless a candidate feature is explicitly marked. For the corrected signed Android and isolated Windows test builds, see [Nooir Hub testing](NOOIR_HUB_TESTING.md). Platform and firmware support vary; do not assume Android-only workflows or device profiles imply Windows feature parity.

> Included in v1.0.22 Android and Windows x64 Compose preview. Physical Picco acceptance remains pending; direct Wi-Fi requires compatible installed firmware. See the [Windows visual guide](WINDOWS_COMPOSE_PREVIEW_GUIDE.md#8-send-to-device).

## 1. Choose your reader and firmware

In manga export or Universal Book Converter → Local files, select your target e-reader. The list groups XTEink first, then BOOX, Kindle, Kobo and PocketBook.

For BOOX Picco, X4 Classic, Sticky, PaperMono, Metalio E-Ink 4, EEGOREAD A4 and OnePage, select **Stock** unless CrossPoint is already installed. Select **CrossPoint** only when your own device is running compatible CrossPoint firmware. MihonNooir does not install firmware, and CrossPoint support for Picco does not imply support for other BOOX models.

## 2. Choose a supported output format

| Profile | Output formats | Transfer |
|---|---|---|
| XTEink (existing presets) | Existing XTC, XTCH, EPUB, EPUB 2, CBZ options | Compatible file-transfer server required for direct Wi-Fi |
| BOOX Picco — Stock | EPUB 3, EPUB 2 | BOOX Tiles or supported file copy |
| Other six models — Stock | Generic EPUB 2/3 only; playback unverified | Save locally; supported external transfer only |
| Other six models — CrossPoint | XTC, XTCH, EPUB 3, EPUB 2 | Experimental direct Wi-Fi |
| BOOX Picco — CrossPoint | XTC, XTCH, EPUB 3, EPUB 2 | Experimental direct Wi-Fi |
| Other supported BOOX profiles | EPUB 3, EPUB 2, CBZ | BOOXDrop where supported, or USB |
| Kindle | EPUB 3, EPUB 2 | Send to Kindle |
| Kobo / PocketBook | EPUB 3, EPUB 2, CBZ | USB or the reader's supported transfer method |

Auto chooses a preset's default format. Stock Picco retains EPUB; CrossPoint Picco defaults to XTCH. A firmware selection does not certify playback on physical hardware.

## 3. Direct Wi-Fi: compatible firmware only

1. On the reader, open File Transfer, then join your trusted Wi-Fi network or use its hotspot where supported.
2. Connect your phone or Windows computer to the same network.
3. In MihonNooir, choose **Send to Device** or **Convert & send to Device**. Windows also offers a transfer-method chooser for an already saved book.
4. Enter the IP address displayed on the reader. On Android a supported local hostname can also be used. Windows expects a private IPv4 address.
5. Enter an existing folder, such as /Books or /, and a safe destination filename. Confirm the transfer.
6. Keep File Transfer open until the application confirms success. Open the book on the reader to verify readability.

The Android uploader checks the reader's status before queued conversion/upload. The new Windows QA branch adds a compatible status check before upload; it also retains existing filename, acknowledgement and post-upload size checks. Status responses are protocol checks, not authentication or automatic firmware detection. No firmware is flashed, no credentials are requested, and no existing book should be overwritten. Avoid concurrent uploads to the same name.

Use a trusted private network only; this transfer uses local HTTP. If confirmation fails, inspect the reader before retrying. Keep your original local book. Files above the direct-transfer limit can be saved and copied using another supported method.

## 4. Other devices: save first, transfer externally

- **Stock BOOX Picco:** save an EPUB. Open [BOOX Tiles](https://booxtiles.com/) and follow its import instructions, or use supported file-copy methods.
- **Other BOOX:** open BOOXDrop where available and follow the instructions displayed by your reader, or use USB.
- **Kindle:** save an EPUB and upload it through [Send to Kindle](https://www.amazon.com/sendtokindle). Do not assume a USB-copied EPUB will open natively.
- **Kobo / PocketBook:** connect over USB and copy a compatible book into the reader's book storage. Use other supported reader transfer methods if preferred.
- **Custom device:** consult its own file-format and transfer documentation.

These external steps are manual; MihonNooir does not automatically upload to a third-party service or verify that external upload. In Android local conversion, unsupported profiles hide direct Wi-Fi IP/folder fields and show save/transfer guidance.

## 5. If sending fails

- Confirm the actual installed firmware and target profile; selecting CrossPoint does not install it.
- Check that the reader's File Transfer mode is active and that the displayed IP is reachable on the same trusted network.
- Check the destination exists and the name is not already in use.
- If direct transfer is unavailable, save the book and follow the device-specific method above. A saved file is not proof that the reader supports its format.

## Verification

CrossPoint publishes its [supported hardware](https://github.com/crosspoint-reader/crosspoint-reader) and [file transfer endpoints](https://github.com/crosspoint-reader/crosspoint-reader/blob/develop/docs/webserver-endpoints.md). The MihonNooir integration is still experimental: physical Picco XTC/XTCH playback and upload, real user screenshot captures, and other CrossPoint device profiles remain open. Do not treat all BOOX devices as CrossPoint-compatible.
