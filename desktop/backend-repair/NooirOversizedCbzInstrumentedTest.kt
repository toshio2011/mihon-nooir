package dev.nooir.mangabridge

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class NooirOversizedCbzInstrumentedTest {
    // Stream synthetic 8-bit grayscale PNG scanlines; never allocate the full
    // 33.9MP bitmap to construct the fixture. No copyrighted manga in CI.
    private fun spread():ByteArray {
        val w=6900; val h=4913
        val compressed=ByteArrayOutputStream()
        DeflaterOutputStream(compressed).use { z ->
            val line=ByteArray(w+1)
            repeat(h) { y ->
                line[0]=0
                for(x in 0 until w) {
                    val panelX=x%(w/2);val panelY=y%(h/3)
                    line[x+1]=if(panelX in 120..(w/2-120)&&panelY in 120..(h/3-120)) 0 else 255.toByte()
                }
                z.write(line)
            }
        }
        val out=ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.write(byteArrayOf(137.toByte(),80,78,71,13,10,26,10))
            fun chunk(name:String,payload:ByteArray) {
                val t=name.toByteArray(Charsets.US_ASCII)
                val crc=CRC32().apply { update(t);update(payload) }
                d.writeInt(payload.size);d.write(t);d.write(payload);d.writeInt(crc.value.toInt())
            }
            val header=ByteArrayOutputStream().also { b ->
                DataOutputStream(b).use { v ->
                    v.writeInt(w);v.writeInt(h);v.writeByte(8);v.writeByte(0);v.writeByte(0);v.writeByte(0);v.writeByte(0)
                }
            }
            chunk("IHDR",header.toByteArray());chunk("IDAT",compressed.toByteArray());chunk("IEND",byteArrayOf())
        }
        return out.toByteArray()
    }
    @Test fun oversizedSpreadPreviewAndExportPreserveContent() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=File(context.cacheDir,"large-spread-"+System.nanoTime()).apply{check(mkdirs())}
        try {
            val input=File(folder,"synthetic-oversized.cbz")
            ZipOutputStream(input.outputStream()).use{zip->
                zip.putNextEntry(ZipEntry("page 1.png"));zip.write(spread());zip.closeEntry()
            }
            val original=input.readBytes()
            val uri=Uri.fromFile(input)
            val source=AndroidPageSource(context)
            assertEquals(1,source.previewSourceCount(uri))
            val opts=MangaConversionOptions(layout="PAGED",panelMode="PANEL_BY_PANEL",orientation="AUTO_FIT",
                keepChapterFirstPageWhole=false,includeCover=false)
            for(depth in listOf(1,2)) {
                val preview=source.previewFirstPage(uri,480,800,depth,opts,maxFrames=64)
                val exported=source.pages(listOf(uri),480,800,depth,opts).toList()
                assertTrue(exported.isNotEmpty())
                assertEquals(exported.size,preview.size)
                assertTrue(exported.any{p->p.levels.any{it!=p.levels.first()}})
                for(i in exported.indices) {
                    assertEquals(480,exported[i].width);assertEquals(800,exported[i].height)
                    assertArrayEquals(exported[i].levels,preview[i].levels)
                }
            }
            assertArrayEquals(original,input.readBytes())
        } finally { folder.deleteRecursively() }
    }
}
