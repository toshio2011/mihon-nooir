package dev.nooir.desktop.compose

import dev.nooir.bridge.GrayscalePng
import dev.nooir.bridge.ExportFormat
import dev.nooir.desktop.NooirDesktopCli
import dev.nooir.desktop.suwayomi.SuwayomiClient
import dev.nooir.bridge.XtcBookPreview
import dev.nooir.bridge.XtcFormat
import dev.nooir.mangabridge.MangaConversionOptions
import java.io.File

fun main(args: Array<String>) {
    for (count in 1..20) {
        for (doublePage in listOf(false,true)) {
            var page=0
            val visited=mutableListOf<Int>()
            while(true) {
                val end=readerSpreadEnd(page,count,doublePage)
                check(end in page until count)
                visited.addAll(page..end)
                val next=readerStep(page,count,doublePage,1)
                if(next==page)break
                check(readerStep(next,count,doublePage,-1)==page)
                page=next
            }
            check(visited==(0 until count).toList())
            check(readerSpreadStart(count-1,doublePage)==page)
        }
    }
    check(readerSpreadStart(2,true)==1)
    check(readerSpreadEnd(3,4,true)==3)
    println("PASS: reader spreads cover all pages with reversible navigation")
    val preferenceDir=java.nio.file.Files.createTempDirectory("nooir-reader-prefs")
    try{
        val store=ReaderPreferenceStore(preferenceDir)
        check(store.load()==ReaderPreferences())
        val saved=ReaderPreferences(MangaFit.WIDTH,true,"Continuous",170)
        store.save(saved)
        check(ReaderPreferenceStore(preferenceDir).load()==saved)
        val metadata=preferenceDir.resolve("reader-preferences-v1.txt")
        java.nio.file.Files.writeString(metadata,"invalid")
        check(runCatching{store.load()}.isFailure)
        check(runCatching{store.save(saved)}.isFailure)
        check(java.nio.file.Files.readString(metadata)=="invalid")
        check(runCatching{ReaderPreferences(continuousZoom=201)}.isFailure)
    }finally{preferenceDir.toFile().deleteRecursively()}
    println("PASS: reader defaults persist and invalid settings are preserved")
    require(args.size == 1 && args[0].isNotBlank())
    val folder = File(args[0]).canonicalFile
    require(folder.isDirectory)
    val options = MangaConversionOptions.preset("Manga").copy(
        includeCover = false, panelMode = "PANEL_BY_PANEL", orientation = "AUTO_FIT",
        keepChapterFirstPageWhole = false,
    )
    val client=SuwayomiClient()
    val manifest=client.openOnlineChapter(1,101)
    check(manifest.pageCount==3)
    val opening=selectedChapterPreviewPage(client,manifest,0)
    val content=selectedChapterPreviewPage(client,manifest,1)
    check(opening.firstChapterPage && !content.firstChapterPage)
    check(opening.index==0 && content.index==1 && content.count==3 && !content.cover)
    check(runCatching { selectedChapterPreviewPage(client,manifest,3) }.isFailure)
    val frames=NooirDesktopCli.previewImage(content.bytes,"X4",ExportFormat.XTC,options,content.firstChapterPage)
    check(frames.frames.isNotEmpty())
    File(folder,"selected-chapter-live-preview.png").writeBytes(frames.frames.first())
    println("PASS: selected chapter preview uses actual source pages and shared renderer")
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
