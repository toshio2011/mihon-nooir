"""Guard the Compose preview ownership boundary against premature Bitmap.recycle()."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PREVIEWS = ROOT / 'overlay/app/src/main/java/dev/nooir/mangabridge'

class PreviewBitmapLifetimeTest(unittest.TestCase):
    def test_displayed_bitmaps_are_never_explicitly_recycled_in_preview_dialogs(self):
        # Android's asImageBitmap() is a wrapper, not a pixel copy. Disposing
        # composition state does not guarantee a recorded draw has completed.
        for name in ('NooirExportDialog.kt', 'NooirFinishedBookPreviewDialog.kt',
                     'NooirXtcBinaryPreviewDialog.kt'):
            with self.subTest(dialog=name):
                source = (PREVIEWS / name).read_text(encoding='utf-8')
                code = re.sub(r'//[^\n]*|/\*[\s\S]*?\*/', '', source)
                self.assertIn('.asImageBitmap()', code)
                self.assertNotRegex(code, r'\.\s*recycle\s*\(')

    def test_converter_still_releases_non_displayed_working_bitmaps(self):
        source = (PREVIEWS / 'AndroidPageSource.kt').read_text(encoding='utf-8')
        self.assertIn('finally{image.recycle()}', source)

if __name__ == '__main__':
    unittest.main()
