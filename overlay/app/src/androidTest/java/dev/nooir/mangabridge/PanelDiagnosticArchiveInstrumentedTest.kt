package dev.nooir.mangabridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt
import kotlin.math.abs

/**
 * Android-device verification, not an image-only host fixture: decodes a real
 * CBZ through ContentResolver -> AndroidPageSource -> detector -> quantizer,
 * saves the ZIP privately, reopens it and checks exact source/frame mapping.
 * Artwork is generated geometry; no manga copyright material is bundled.
 */
@RunWith(AndroidJUnit4::class)
class PanelDiagnosticArchiveInstrumentedTest {
    private fun image(right: Boolean): ByteArray {
        val bitmap = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.WHITE)
            val canvas = Canvas(bitmap)
            val paint = Paint().apply { color = Color.rgb(90, 90, 90) }
            // An artificial two-column page separated by a white gutter.
            canvas.drawRect(Rect(15, 20, 220, 360), paint)
            canvas.drawRect(Rect(250, 20, 465, 360), paint)
            paint.color = if (right) Color.rgb(120, 120, 120) else Color.rgb(140, 140, 140)
            canvas.drawRect(Rect(15, 410, 465, 770), paint)
            val out = ByteArrayOutputStream()
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            return out.toByteArray()
        } finally { bitmap.recycle() }
    }

    private fun scratch(context: Context, key: String): File =
        File(context.cacheDir, "nooir-panel-instrumented-$key-${System.nanoTime()}")
            .apply { check(mkdirs()) }

    // Exercise the actual Android bitmap renderer before enabling >3 MP
    // built-in profiles. Stream consecutive frames without accumulating them.
    @Test fun largeReaderRasterMemoryAndColor() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val temp=scratch(context,"large-reader")
        try{
            val input=File(temp,"synthetic.png").apply{writeBytes(image(true))}
            val uris=listOf(Uri.fromFile(input),Uri.fromFile(input))
            val source=AndroidPageSource(context)
            for((width,height) in listOf(1860 to 2480,2400 to 3200)){
                for(color in listOf(false,true)){
                    val options=MangaConversionOptions(layout="PAGED",panelMode="OFF",
                        orientation="PORTRAIT",cropWhiteMargins=false,splitSpreads=false,
                        epubColor=color,renderAlgorithm="FLOYD_STEINBERG")
                    var count=0
                    source.pages(uris,width,height,2,options,fixedFramebuffer=false).forEach{frame->
                        assertEquals(width,frame.width);assertEquals(height,frame.height)
                        assertEquals(width*height,frame.levels.size)
                        assertTrue(frame.levels.any{it.toInt()!=0})
                        if(color){
                            val png=requireNotNull(frame.colorPng)
                            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                            BitmapFactory.decodeByteArray(png,0,png.size,bounds)
                            assertEquals(width,bounds.outWidth);assertEquals(height,bounds.outHeight)
                        }else assertNull(frame.colorPng)
                        count++
                    }
                    assertEquals(2,count)
                }
            }
        }finally{temp.deleteRecursively()}
    }

    /** Actual Android compression at reader canvas sizes, not host ImageIO. */
    @Test fun largeReaderArchiveCompression() {
        for ((width,height) in listOf(1860 to 2480,2400 to 3200)) {
            // Deterministic four-gray texture plus dark and white regions.
            val levels=ByteArray(width*height) { i ->
                val x=i%width; val y=i/width
                if (y<128 || x<32) 3
                else if (y%240<8) 0
                else ((x*17+y*31+(x xor y)*7) and 3).toByte()
            }
            val png=dev.nooir.bridge.GrayscalePng.encode(
                dev.nooir.bridge.QuantizedPage(width,height,levels,2))
            val page=dev.nooir.bridge.ArchivePage("Synthetic",png,width,height)
            val baseline=dev.nooir.bridge.SmartArchiveCompression.zipPayloadSize(png)
            val original=AndroidArchiveCompression.encode(page,dev.nooir.bridge.SmartArchiveCompression.Mode.ORIGINAL)
            assertSame(page,original)
            val source=checkNotNull(BitmapFactory.decodeByteArray(png,0,png.size))
            try {
                val start=android.os.SystemClock.elapsedRealtime()
                val result=AndroidArchiveCompression.encode(page,dev.nooir.bridge.SmartArchiveCompression.Mode.BALANCED)
                val elapsed=android.os.SystemClock.elapsedRealtime()-start
                val size=dev.nooir.bridge.SmartArchiveCompression.zipPayloadSize(result.imagePng)
                assertTrue("ZIP payload must not grow",size<=baseline)
                val decoded=checkNotNull(BitmapFactory.decodeByteArray(result.imagePng,0,result.imagePng.size))
                try {
                    assertEquals(width,decoded.width);assertEquals(height,decoded.height)
                    val quality=dev.nooir.bridge.SmartArchiveCompression.compare(width,height,
                        { y,row -> source.getPixels(row,0,width,0,y,width,1) },
                        { y,row -> decoded.getPixels(row,0,width,0,y,width,1) })
                    assertTrue(quality.alphaMatches)
                    if(result.imageType==dev.nooir.bridge.ArchiveImageType.PNG) assertTrue(quality.exact)
                    else {
                        assertTrue(quality.psnr>=36)
                        assertTrue(quality.darkRecall>=.995)
                        assertTrue(quality.worstTileMse<=225)
                    }
                    android.util.Log.i("NooirCompressionQA",
                        "canvas="+width+"x"+height+" original="+baseline+" selected="+size+
                            " type="+result.imageType+" elapsedMs="+elapsed+" psnr="+quality.psnr)
                } finally { decoded.recycle() }
            } finally { source.recycle() }
        }
    }

    private fun makeCbz(folder: File): File {
        val cbz = File(folder, "synthetic-sources.cbz")
        ZipOutputStream(cbz.outputStream()).use { zip ->
            // Intentionally add entries out of order; parser must use natural order.
            for ((name, data) in listOf("page10.png" to image(false), "page2.png" to image(true))) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return cbz
    }

    /**
     * The host detector can safely join a short terminal ruled footer, but
     * that alone does not prove Android will respect the decision. Landscape
     * output is intentionally used here: the old PAGED fallback would cut
     * this portrait source into several vertically paginated screens.
     *
     * This is fully synthetic gray geometry, not copyrighted manga artwork.
     */
    @Test fun shortRuledFooterStaysOneFrameThroughAndroidRender() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val temp = scratch(context, "merged-footer")
        try {
            val bitmap = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
            val input = File(temp, "ruled-footer.png")
            try {
                bitmap.eraseColor(Color.WHITE)
                val canvas = Canvas(bitmap)
                val ink = Paint().apply { color = Color.rgb(100, 100, 100) }
                canvas.drawRect(Rect(12, 12, 468, 720), ink)
                ink.color = Color.rgb(30, 30, 30)
                canvas.drawRect(Rect(30, 768, 451, 772), ink)
                ByteArrayOutputStream().use { bytes ->
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
                    input.writeBytes(bytes.toByteArray())
                }
            } finally { bitmap.recycle() }

            val uri = Uri.fromFile(input)
            val pages = AndroidPageSource(context)
            val settings = MangaConversionOptions(
                panelMode = "PANEL_BY_PANEL",
                layout = "PAGED", orientation = "LANDSCAPE",
                rightToLeft = true, cropWhiteMargins = true,
                overlapPercent = 8, showFullPageBeforeSplits = true,
                keepChapterFirstPageWhole = false, panelDiagnostics = true,
            )
            // Proof that an unprotected landscape PAGED full source would
            // really create unwanted extra slices, not merely one page.
            val unsafeBaseline = pages.pages(listOf(uri), 480, 800, 1,
                settings.copy(panelMode = "OFF", panelDiagnostics = false,
                    cropWhiteMargins = false)).toList()
            assertTrue("Fixture must expose the landscape pagination trap",
                unsafeBaseline.size > 1)

            val archiveDir = scratch(context, "merged-footer-diagnostics")
            try {
                val diagnostic = PanelDiagnosticArchive(archiveDir)
                val exported = pages.pages(listOf(uri), 480, 800, 1,
                    settings, diagnostics = diagnostic).toList()
                assertEquals("Merged footer must never become a blank reading frame",
                    1, exported.size)
                assertEquals(480, exported[0].width)
                assertEquals(800, exported[0].height)
                assertTrue("The rendered frame must still contain artwork",
                    exported[0].levels.any { (it.toInt() and 255) == 0 })

                val status = diagnostic.publish(context)
                assertTrue(status, status.startsWith("Ready:"))
                ZipFile(PanelDiagnosticArchive.latestFile(context)).use { zip ->
                    val report = JSONObject(zip.getInputStream(zip.getEntry("pages/00001.json"))
                        .bufferedReader().use { it.readText() })
                    assertTrue("Detector must join the short footer itself",
                        report.getBoolean("detectorPreserveSingleFrame"))
                    assertFalse("Joined footer is NOT an uncertain detector fallback",
                        report.getBoolean("detectorFallback"))
                    assertEquals(1, report.getInt("outputFrameCount"))
                    assertEquals(1, report.getJSONArray("preOverviewSlicesSource").length())
                    assertEquals(1, report.getJSONArray("outputSlicesSource").length())
                    val rect = report.getJSONArray("outputSlicesSource").getJSONArray(0)
                    assertEquals(listOf(0, 0, 480, 800),
                        (0..3).map { rect.getInt(it) })
                    assertTrue("Landscape Auto Fit is not required for this manual mode",
                        report.getJSONArray("outputRotated").getBoolean(0))
                }
            } finally { archiveDir.deleteRecursively() }
        } finally { temp.deleteRecursively() }
    }

    /**
     * This is a real Android ContentResolver stream and the actual saved-file
     * decoder, NOT the older pre-encode bitmap preview. The UI picker itself
     * still needs separate manual/device acceptance.
     */
    @Test fun savedBinaryPreviewReadsActualSafBytes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = scratch(context, "xtc-saf-preview")
        try {
            for ((device, dimensions) in listOf("X4" to (480 to 800), "X3" to (528 to 792))) {
                val (width, height) = dimensions
                for (format in dev.nooir.bridge.XtcFormat.entries) {
                    val count = if (format == dev.nooir.bridge.XtcFormat.XTC) 2 else 4
                    val samples = (0..2).map { index ->
                        dev.nooir.bridge.QuantizedPage(
                            width, height, ByteArray(width * height) { pixel ->
                                val x = pixel % width
                                val y = pixel / width
                                ((x / 31 + y / 47 + index) % count).toByte()
                            }, format.depth)
                    }
                    val source = File(folder, "source-$device.${format.extension}")
                    source.outputStream().use { stream ->
                        dev.nooir.bridge.XtcCodec.write(
                            format, samples.asSequence(), stream, folder,
                            dev.nooir.bridge.BookMetadata("Android SAF synthetic test")
                        )
                    }
                    val bytesBefore = source.readBytes()
                    val temporary = File(folder, "inspected-$device.${format.extension}")
                    try {
                        kotlinx.coroutines.runBlocking {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                copyNooirXtcPreviewDocument(context, Uri.fromFile(source), temporary)
                            }
                        }
                        assertArrayEquals("SAF copy must retain exact on-disk bytes",
                            bytesBefore, temporary.readBytes())
                        val reader = dev.nooir.bridge.XtcBookPreview(temporary)
                        assertEquals(format, reader.format)
                        assertEquals(3, reader.pageCount)
                        for (index in listOf(2, 0, 1, 2)) {
                            val decoded = reader.page(index)
                            assertEquals(width, decoded.width)
                            assertEquals(height, decoded.height)
                            assertEquals(format.depth, decoded.depth)
                            assertArrayEquals("Saved $device $format page $index",
                                samples[index].levels, decoded.levels)
                        }
                        assertTrue(runCatching { reader.page(3) }.isFailure)
                        assertTrue(runCatching { reader.page(-1) }.isFailure)
                        val corrupt = File(folder, "broken-$device.${format.extension}")
                        corrupt.writeBytes(bytesBefore.copyOf(30))
                        try {
                            assertTrue("Truncated completed file must be rejected",
                                runCatching { dev.nooir.bridge.XtcBookPreview(corrupt) }.isFailure)
                        } finally { corrupt.delete() }
                    } finally {
                        temporary.delete()
                    }
                    assertArrayEquals("Preview must not change selected source",
                        bytesBefore, source.readBytes())
                }
            }
            val missing = File(folder, "does-not-exist.xtc")
            val failedTarget = File(folder, "failed-copy.bin")
            try {
                assertTrue(runCatching {
                    kotlinx.coroutines.runBlocking {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            copyNooirXtcPreviewDocument(context, Uri.fromFile(missing), failedTarget)
                        }
                    }
                }.isFailure)
            } finally { failedTarget.delete() }
            assertFalse("Read-only SAF inspection cannot create a missing source", missing.exists())
        } finally { folder.deleteRecursively() }
    }


    /** Synthetic geometry identical to the desktop fixture; real encoded books. */
    @Test fun oversizedRowZoomRespectsToggleAndAutoFit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = scratch(context, "oversized-row")
        try {
            val input = File(folder, "oversized.png")
            val pixels = IntArray(600 * 1400) { i ->
                val x = i % 600
                val y = i / 600
                val art = x in 45..554 && (y in 20..1010 || y in 1080..1380)
                val shade = if (art && (x*13+y*31)%97 < 45) 65 else 255
                Color.rgb(shade, shade, shade)
            }
            val bitmap = Bitmap.createBitmap(pixels, 600, 1400, Bitmap.Config.ARGB_8888)
            try { input.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) } }
            finally { bitmap.recycle() }
            val original = input.readBytes()
            val uri = Uri.fromFile(input)
            val source = AndroidPageSource(context)
            val settings = MangaConversionOptions(
                panelMode = "ROW_BY_ROW", layout = "PAGED", orientation = "LANDSCAPE",
                cropWhiteMargins = false, overlapPercent = 0, splitSpreads = false,
                dither = false, includeCover = false, keepChapterFirstPageWhole = false,
                minimumScreenFillPercent = 50,
            )
            for ((device, dims) in listOf("X4" to (480 to 800), "X3" to (528 to 792))) {
                val (w,h) = dims
                for (format in dev.nooir.bridge.XtcFormat.entries) {
                    val off = source.pages(listOf(uri),w,h,format.depth,
                        settings.copy(enlargeOversizedSplits=false)).toList()
                    val on = source.pages(listOf(uri),w,h,format.depth,
                        settings.copy(enlargeOversizedSplits=true)).toList()
                    assertEquals("$device $format disabled",2,off.size)
                    assertEquals("$device $format enabled",3,on.size)
                    assertArrayEquals("Unrelated final row unchanged",off.last().levels,on.last().levels)
                    assertFalse(off.first().levels.contentEquals(on.first().levels))
                    val auto = settings.copy(orientation="AUTO_FIT")
                    val autoOff = source.pages(listOf(uri),w,h,format.depth,
                        auto.copy(enlargeOversizedSplits=false)).toList()
                    val autoOn = source.pages(listOf(uri),w,h,format.depth,
                        auto.copy(enlargeOversizedSplits=true)).toList()
                    assertEquals("Auto Fit already readable",2,autoOff.size)
                    assertEquals("No redundant crop",2,autoOn.size)
                    for (i in autoOff.indices) assertArrayEquals(autoOff[i].levels,autoOn[i].levels)
                    val result = File(folder,device+"-zoom."+format.extension)
                    result.outputStream().use { stream ->
                        dev.nooir.bridge.XtcCodec.write(format,on.asSequence(),stream,folder,
                            dev.nooir.bridge.BookMetadata("Oversized row QA"))
                    }
                    val book = dev.nooir.bridge.XtcBookPreview(result)
                    assertEquals(3,book.pageCount)
                    for (i in 0 until book.pageCount) {
                        val page = book.page(i)
                        assertEquals(w,page.width)
                        assertEquals(h,page.height)
                        assertArrayEquals(on[i].levels,page.levels)
                    }
                }
            }
            assertArrayEquals(original,input.readBytes())
        } finally { folder.deleteRecursively() }
    }

    /** Original synthetic framed geometry, through the real Android page
     * source, Auto Fit, quantizer and actual saved-binary reader. No manga
     * imagery is embedded or retrieved by CI.
     */
    @Test fun mixedSlantedRowsAndPanelsThroughAndroidExport() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = scratch(context, "mixed-slanted")
        try {
            val sw = 560
            val sh = 900
            val pixels = IntArray(sw * sh) { Color.WHITE }
            fun offset(x: Int, slope: Int) = ((x - sw / 2.0) * slope / 100.0).roundToInt()
            for (y in 0 until sh) for (x in sw / 14 until sw - sw / 14) {
                val a = 280 + offset(x, 6)
                val b = 520 + offset(x, -9)
                val tier = if (y < a - 13) 0 else if (y > a + 13 && y < b - 13) 1
                    else if (y > b + 13 && y < 842) 2 else -1
                val axis = 220 + ((y - 410) * 0.12).roundToInt()
                val c1 = abs(x - axis)
                val c2 = abs(x - 180)
                val c3 = abs(x - 370)
                val gap = (tier == 1 && c1 <= 6) ||
                    (tier == 2 && (c2 <= 5 || c3 <= 5))
                if (tier >= 0 && !gap && (x * 17 + y * 23) % 103 < 34)
                    pixels[y * sw + x] = Color.rgb(80, 80, 80)
                if ((tier == 1 && abs(c1 - 6) <= 1) ||
                    (tier == 2 && (abs(c2 - 5) <= 1 || abs(c3 - 5) <= 1)) ||
                    abs(y - a + 13) <= 1 || abs(y - a - 13) <= 1 ||
                    abs(y - b + 13) <= 1 || abs(y - b - 13) <= 1)
                    pixels[y * sw + x] = Color.BLACK
            }
            // Small terminal rule gives the original row partition a
            // realistic shallow footer rather than a completely blank tail.
            for (y in 862..863) for (x in 32 until 520)
                pixels[y * sw + x] = Color.BLACK
            val input = File(folder, "mixed.png")
            val bitmap = Bitmap.createBitmap(pixels, sw, sh, Bitmap.Config.ARGB_8888)
            try { input.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
            finally { bitmap.recycle() }
            val original = input.readBytes()
            val source = AndroidPageSource(context)
            val settings = MangaConversionOptions(
                layout = "PAGED", orientation = "AUTO_FIT", rightToLeft = true,
                cropWhiteMargins = true, splitSpreads = true, overlapPercent = 8,
                dither = true, includeCover = false, keepChapterFirstPageWhole = false,
                enlargeOversizedSplits = true, minimumScreenFillPercent = 50,
            )
            for (format in dev.nooir.bridge.XtcFormat.entries) {
                val row = source.pages(listOf(Uri.fromFile(input)), 480, 800, format.depth,
                    settings.copy(panelMode = "ROW_BY_ROW")).toList()
                val panel = source.pages(listOf(Uri.fromFile(input)), 480, 800, format.depth,
                    settings.copy(panelMode = "PANEL_BY_PANEL")).toList()
                assertEquals("$format real rows", 3, row.size)
                assertEquals("$format individual panels", 6, panel.size)
                assertArrayEquals("Readable top illustration must stay intact in both modes",
                    row.first().levels, panel.first().levels)
                for ((mode, frames) in listOf("row" to row, "panel" to panel)) {
                    val output = File(folder, "$mode.${format.extension}")
                    output.outputStream().use { stream ->
                        dev.nooir.bridge.XtcCodec.write(format, frames.asSequence(), stream, folder,
                            dev.nooir.bridge.BookMetadata("Mixed layout QA"))
                    }
                    val book = dev.nooir.bridge.XtcBookPreview(output)
                    assertEquals(frames.size, book.pageCount)
                    for (i in frames.indices) {
                        val page = book.page(i)
                        assertEquals(480, page.width)
                        assertEquals(800, page.height)
                        assertArrayEquals("$mode $format frame $i", frames[i].levels, page.levels)
                    }
                }
            }
            assertArrayEquals(original, input.readBytes())
        } finally { folder.deleteRecursively() }
    }

    @Test fun realAndroidCbzZipAndRenderParity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val temp = scratch(context, "cbz")
        try {
            val source = AndroidPageSource(context)
            val cbz = makeCbz(temp)
            val options = MangaConversionOptions(
                panelMode = "PANEL_BY_PANEL", panelDiagnostics = true,
                orientation = "AUTO_FIT", rightToLeft = true,
                showFullPageBeforeSplits = true,
                keepChapterFirstPageWhole = false,
                overlapPercent = 8,
            )
            val uri = Uri.fromFile(cbz)
            for (depth in listOf(1, 2)) {
                val plain = source.pages(listOf(uri), 480, 800, depth, options.copy(panelDiagnostics = false))
                    .toList()
                val archiveDir = scratch(context, "zip-$depth")
                try {
                    val debug = PanelDiagnosticArchive(archiveDir)
                    debug.setHasSeparateCover(true)
                    val traced = source.pages(listOf(uri), 480, 800, depth, options,
                        diagnostics = debug, chapterOrdinal = 3).toList()
                    assertEquals("Diagnostics cannot add or remove book frames", plain.size, traced.size)
                    for (index in plain.indices) {
                        assertEquals(plain[index].width, traced[index].width)
                        assertEquals(plain[index].height, traced[index].height)
                        assertEquals(plain[index].depth, traced[index].depth)
                        assertArrayEquals("book pixels changed for depth $depth, frame $index",
                            plain[index].levels, traced[index].levels)
                    }
                    val status = debug.publish(context)
                    assertTrue(status, status.startsWith("Ready:"))
                    val latest = PanelDiagnosticArchive.latestFile(context)
                    assertTrue(latest.isFile)
                    ZipFile(latest).use { zip ->
                        val summary = JSONObject(zip.getInputStream(zip.getEntry("summary.json"))
                            .bufferedReader().use { it.readText() })
                        assertTrue(summary.getBoolean("complete"))
                        assertEquals(2, summary.getInt("sourcePageCount"))
                        assertEquals(1, summary.getInt("separateCoverFrameCount"))
                        assertEquals(traced.size, summary.getInt("outputFrameCountExcludingCover"))
                        assertEquals(traced.size + 1, summary.getInt("outputFrameCountIncludingCover"))
                        var nextFrame = 2
                        for (n in 1..2) {
                            val id = n.toString().padStart(5, '0')
                            val page = JSONObject(zip.getInputStream(zip.getEntry("pages/$id.json"))
                                .bufferedReader().use { it.readText() })
                            assertEquals(3, page.getInt("chapterOrdinal"))
                            assertEquals(n, page.getInt("chapterPageOrdinal"))
                            assertEquals(n, page.getInt("sourceOrdinal"))
                            assertEquals(480, page.getInt("thumbWidth"))
                            assertEquals(800, page.getInt("thumbHeight"))
                            assertTrue(page.getBoolean("rtl"))
                            assertTrue(page.getBoolean("showFullPageBeforeSplits"))
                            assertEquals(nextFrame, page.getInt("outputFrameStartOneBased"))
                            val count = page.getInt("outputFrameCount")
                            assertTrue(count >= 1)
                            assertEquals(count, page.getJSONArray("outputSlicesSource").length())
                            assertEquals(count, page.getJSONArray("outputRotated").length())
                            assertFalse(page.has("mangaTitle"))
                            assertFalse(page.has("sourceUrl"))
                            val thumb = BitmapFactory.decodeStream(
                                zip.getInputStream(zip.getEntry("thumbnails/$id.png")))
                            assertNotNull(thumb)
                            try {
                                assertEquals(480, thumb.width)
                                assertEquals(800, thumb.height)
                                // The detector observes unquantized source pixels.
                                assertEquals(Color.rgb(90, 90, 90), thumb.getPixel(80, 80))
                                assertEquals(Color.WHITE, thumb.getPixel(235, 100))
                                // page2.png must precede page10.png regardless of ZIP insertion order.
                                val expectedGray = if (n == 1) 120 else 140
                                assertEquals(Color.rgb(expectedGray, expectedGray, expectedGray),
                                    thumb.getPixel(80, 500))
                            } finally { thumb.recycle() }
                            nextFrame += count
                        }
                        assertEquals(traced.size + 2, nextFrame)
                    }
                    // A partial second diagnostic MUST NOT replace a good one.
                    val goodBytes = latest.readBytes()
                    val incompleteDir = scratch(context, "incomplete-$depth")
                    try {
                        val bad = PanelDiagnosticArchive(incompleteDir)
                        val sourceBitmap = Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888)
                        try {
                            assertNotNull(bad.beginPage(1, 0, sourceBitmap))
                            assertTrue(bad.publish(context).contains("incomplete"))
                        } finally { sourceBitmap.recycle() }
                        assertArrayEquals(goodBytes, latest.readBytes())
                    } finally { incompleteDir.deleteRecursively() }
                } finally { archiveDir.deleteRecursively() }
            }
        } finally { temp.deleteRecursively() }
    }
}
