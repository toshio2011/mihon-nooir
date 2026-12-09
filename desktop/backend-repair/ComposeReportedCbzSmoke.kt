package dev.nooir.desktop.compose

import dev.nooir.bridge.ExportFormat
import dev.nooir.desktop.DesktopImageDecoder
import dev.nooir.desktop.NooirDesktopCli
import dev.nooir.bridge.XtcBookPreview
import dev.nooir.bridge.XtcFormat
import dev.nooir.desktop.ui.DesktopTextEpubImport
import dev.nooir.mangabridge.MangaConversionOptions
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

// Reported Windows local CBZ failure; synthetic artwork only, no user manga.
fun main(args: Array<String>) {
    val root = Files.createTempDirectory("nooir-reported-cbz-").toFile()
    fun hash(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).toList()
    try {
        val input = root.resolve("Manga chapter 01 - test (local).cbz")
        ZipOutputStream(input.outputStream()).use { zip ->
            listOf(800 to 1200, 1600 to 1000, 900 to 1800, 6900 to 4913).forEachIndexed { i, (w,h) ->
                val image = BufferedImage(w,h,if(i==3) BufferedImage.TYPE_BYTE_GRAY else BufferedImage.TYPE_INT_RGB)
                val g = image.createGraphics()
                try {
                    g.color = Color.WHITE; g.fillRect(0,0,w,h)
                    g.color = Color.BLACK
                    for (row in 0..2) for (col in 0..1) {
                        val x=20+col*(w/2); val y=20+row*(h/3)
                        g.drawRect(x,y,w/2-40,h/3-40)
                        g.fillRect(x+40,y+40,w/3-20,h/6)
                        g.drawString("Synthetic panel ${row*2+col}",x+45,y+h/3-60)
                    }
                } finally { g.dispose() }
                val kind = if (i==1) "jpg" else "png"
                val bytes = ByteArrayOutputStream().also { check(ImageIO.write(image,kind,it)) }.toByteArray()
                zip.putNextEntry(ZipEntry("Chapter 01/page ${i+1}.$kind"))
                zip.write(bytes); zip.closeEntry(); image.flush()
            }
        }
        val oversized = java.util.zip.ZipFile(input).use { zip ->
            zip.getInputStream(zip.getEntry("Chapter 01/page 4.png")).use { it.readBytes() }
        }
        check(runCatching { DesktopImageDecoder.decode(oversized) }.isFailure) { "Strict decode lost its existing safety limit" }
        val reduced = DesktopImageDecoder.decode(oversized, allowSubsampling = true)
        try { check(reduced.width==3450 && reduced.height==2457) } finally { reduced.flush() }
        println("PASS: 33.9 MP spread sampled to 3450x2457 before raster allocation; strict decode unchanged")
        val original = hash(input)
        check(UniversalInput.COMIC.accepts(input))
        val opts = MangaConversionOptions().copy(layout="PAGED",panelMode="PANEL_BY_PANEL",
            orientation="AUTO_FIT",rightToLeft=true,includeCover=false)
        for (fmt in listOf(ExportFormat.XTC,ExportFormat.XTCH)) {
            val preview = NooirDesktopCli.previewImage(oversized,"X4",fmt,opts)
            check(preview.frames.isNotEmpty())
            val target = root.resolve("Converted chapter.${fmt.extension}")
            convertLocalFile(input,target,LocalConversionMode.MANGA,fmt,"X4",opts,DesktopTextEpubImport.Settings())
            val book = XtcBookPreview(target)
            check(book.format == if(fmt==ExportFormat.XTC) XtcFormat.XTC else XtcFormat.XTCH)
            check(book.pageCount >= 4)
            var nonblank=false
            for (i in 0 until book.pageCount) {
                val p=book.page(i)
                check(p.width==480 && p.height==800 && p.depth==book.format.depth)
                if (p.levels.toSet().size>1) nonblank=true
            }
            check(nonblank)
            val saved=hash(target)
            check(runCatching { convertLocalFile(input,target,LocalConversionMode.MANGA,fmt,"X4",opts,DesktopTextEpubImport.Settings()) }.isFailure)
            check(hash(target)==saved && hash(input)==original)
            println("PASS: local CBZ PAGED PANEL_BY_PANEL AUTO_FIT ${fmt.name}; ${book.pageCount} decoded frames, collision safe")
        }
    } finally { root.deleteRecursively() }
}
