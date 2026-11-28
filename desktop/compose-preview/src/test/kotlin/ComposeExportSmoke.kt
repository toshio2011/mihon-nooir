package dev.nooir.desktop.compose

import dev.nooir.bridge.GrayscalePng
import dev.nooir.bridge.XtcBookPreview
import dev.nooir.bridge.XtcFormat
import dev.nooir.mangabridge.MangaConversionOptions
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO

fun main(args: Array<String>) {
    require(args.size == 1 && args[0].isNotBlank())
    val folder = File(args[0]).canonicalFile
    require(folder.isDirectory)
    val options = MangaConversionOptions.preset("Manga").copy(
        includeCover = false, panelMode = "PANEL_BY_PANEL", orientation = "AUTO_FIT",
        keepChapterFirstPageWhole = false,
    )
    for (format in listOf(XtcFormat.XTC, XtcFormat.XTCH)) {
        val target = File(folder, "compose-export-test.${format.extension}")
        val request = arrayOf("--mode", "export", "--base-url", "http://127.0.0.1:4567",
            "--manga-id", "1", "--chapters", "101", "--format", format.name,
            "--device", "X4", "--output", target.absolutePath,
            "--options-token", options.token(), "--download-missing", "false")
        runComposeExport(request, target)
        val book = XtcBookPreview(target)
        check(book.format == format && book.pageCount >= 3)
        for (i in 0 until book.pageCount) {
            val page = book.page(i)
            check(page.width == 480 && page.height == 800 && page.depth == format.depth)
            check(page.levels.toSet().size > 1) { "Unexpected blank page" }
            if (i == 0) File(folder, "decoded-${format.extension}-page1.png").writeBytes(GrayscalePng.encode(page))
        }
        check(runCatching { runComposeExport(request, target) }.isFailure) { "Existing output was accepted" }
        println("${format.name}: ${book.pageCount} decoded frames, ${target.length()} bytes")
    }
    // Exercise the real selected-chapter export route, including Suwayomi's
    // argument forwarding. Use the same fixture, renderer and chapter selection.
    for (format in listOf("CBZ", "EPUB")) {
        val extension = format.lowercase()
        fun export(mode: String): File {
            val file = File(folder, "compose-chapter-"+mode.lowercase()+"."+extension)
            runComposeExport(arrayOf("--mode","export","--base-url","http://127.0.0.1:4567",
                "--manga-id","1","--chapters","101","--format",format,
                "--device","X4","--output",file.absolutePath,
                "--options-token",options.token(),"--download-missing","false",
                "--compression",mode),file)
            return file
        }
        val original=export("ORIGINAL")
        val balanced=export("BALANCED")
        val prefix=if(format=="CBZ") "pages/" else "OEBPS/images/"
        ZipFile(original).use { a -> ZipFile(balanced).use { b ->
            val before=a.entries().asSequence().filter { it.name.startsWith(prefix) }.toList()
            val after=b.entries().asSequence().filter { it.name.startsWith(prefix) }.toList()
            check(before.size>=3 && before.size==after.size)
            for((old,new) in before.zip(after)) {
                check(old.name.substringBeforeLast('.')==new.name.substringBeforeLast('.'))
                check(new.compressedSize<=old.compressedSize)
                val x=a.getInputStream(old).use { ImageIO.read(it) }
                val y=b.getInputStream(new).use { ImageIO.read(it) }
                try { check(x.width==y.width && x.height==y.height) }
                finally { x.flush(); y.flush() }
                if(format=="EPUB") {
                    val opf=b.getInputStream(b.getEntry("OEBPS/package.opf")).bufferedReader().use { it.readText() }
                    check(opf.contains(new.name.removePrefix("OEBPS/")))
                }
            }
        }}
        check(balanced.length()<=original.length()) { "Complete book grew" }
        println("PASS: direct chapter "+format+" Original="+original.length()+" Balanced="+balanced.length())
    }
    val guiFile = File(folder, "compose-gui-export.xtc")
    val guiBook = XtcBookPreview(guiFile)
    check(guiBook.format == XtcFormat.XTC && guiBook.pageCount >= 3)
    for (i in 0 until guiBook.pageCount) {
        val page = guiBook.page(i)
        check(page.width == 480 && page.height == 800 && page.depth == 1)
        if (i == 0) File(folder, "decoded-gui-xtc-page1.png").writeBytes(GrayscalePng.encode(page))
    }
    println("PASS: GUI-triggered XTC decoded successfully")
    println("PASS: Compose export XTC and XTCH decoded successfully")
}
