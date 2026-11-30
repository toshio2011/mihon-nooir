package dev.nooir.mangabridge

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Synthetic pages only; real Android decoder and rendering pipeline. */
@RunWith(AndroidJUnit4::class)
class NooirSelectedPreviewInstrumentedTest {
    private fun fixture(folder: File): File {
        val archive = File(folder, "selected-pages.cbz")
        ZipOutputStream(archive.outputStream()).use { zip ->
            // Natural order should be page2 then page10, not ZIP insertion order.
            for ((name, left) in listOf("page10.png" to false, "page2.png" to true)) {
                val bitmap = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    val paint = Paint().apply { color = Color.BLACK }
                    val x = if (left) 30f else 270f
                    Canvas(bitmap).drawRect(x, 60f, x + 160f, 740f, paint)
                    zip.putNextEntry(ZipEntry(name))
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, zip))
                    zip.closeEntry()
                } finally { bitmap.recycle() }
            }
        }
        return archive
    }

    @Test fun selectedPageMatchesExportAndOriginalOrder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "selected-preview-" + System.nanoTime()).apply { check(mkdirs()) }
        try {
            val archive = fixture(folder)
            val originalBytes = archive.readBytes()
            val uri = Uri.fromFile(archive)
            val source = AndroidPageSource(context)
            assertEquals(2, source.previewSourceCount(uri))
            val settings = MangaConversionOptions(
                layout = "PAGED", panelMode = "OFF", orientation = "PORTRAIT",
                cropWhiteMargins = false, splitSpreads = false, dither = false,
                keepChapterFirstPageWhole = false, includeCover = false,
            )
            for (depth in listOf(1, 2)) {
                val exported = source.pages(listOf(uri), 480, 800, depth, settings).toList()
                assertEquals(2, exported.size)
                for (index in listOf(1, 0, 1)) {
                    val original = source.previewOriginal(uri, index)
                    try {
                        assertEquals(if (index == 0) Color.BLACK else Color.WHITE, original.getPixel(100, 400))
                        assertEquals(if (index == 1) Color.BLACK else Color.WHITE, original.getPixel(340, 400))
                    } finally { original.recycle() }
                    val converted = source.previewFirstPage(uri, 480, 800, depth, settings, sourceIndex = index)
                    assertEquals(1, converted.size)
                    assertEquals(exported[index].width, converted.single().width)
                    assertEquals(exported[index].height, converted.single().height)
                    assertArrayEquals(exported[index].levels, converted.single().levels)
                }
                assertFalse(exported[0].levels.contentEquals(exported[1].levels))
            }
            assertTrue(runCatching { source.previewOriginal(uri, 2) }.isFailure)
            assertArrayEquals(originalBytes, archive.readBytes())
        } finally { folder.deleteRecursively() }
    }

    @Test fun cancellationCleansTemporaryArchiveAndKeepsInput() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "cancel-preview-" + System.nanoTime()).apply { check(mkdirs()) }
        try {
            val archive = fixture(folder)
            val bytes = archive.readBytes()
            val uri = Uri.fromFile(archive)
            val source = AndroidPageSource(context)
            fun temps() = context.cacheDir.listFiles().orEmpty()
                .filter { it.name.startsWith("nooir-preview-") }.map { it.name }.toSet()
            val before = temps()
            var calls = 0
            val result = runCatching {
                source.previewSourceCount(uri) {
                    if (++calls == 2) throw CancellationException("Synthetic cancelled scan")
                }
            }
            assertTrue(result.exceptionOrNull() is CancellationException)
            assertEquals(2, calls)
            assertEquals(before, temps())
            assertArrayEquals(bytes, archive.readBytes())
            assertEquals(2, source.previewSourceCount(uri))
        } finally { folder.deleteRecursively() }
    }
}
