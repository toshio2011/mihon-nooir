package dev.nooir.desktop.compose

import com.sun.net.httpserver.HttpServer
import dev.nooir.desktop.suwayomi.SuwayomiClient
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

fun main() {
    val guideRef=desktopGuideRef()
    for(guide in DesktopGuide.entries){
        val uri=java.net.URI(guide.url)
        check(uri.scheme=="https" && uri.host=="github.com")
        check(uri.path=="/toshio2011/mihon-nooir/blob/"+guideRef+"/docs/"+guide.page)
        check(uri.fragment==guide.anchor.ifEmpty{null})
    }
    println("PASS: contextual help uses only fixed documentation paths and the packaged version/commit ref")
    val folder=java.nio.file.Files.createTempDirectory("nooir-output").toFile()
    try{
        check(resolveDesktopOutput("Conan","xtc",folder)==java.io.File(folder,"Conan.xtc"))
        check(resolveDesktopOutput("Conan.xtc","xtc",folder)==java.io.File(folder,"Conan.xtc"))
        check(resolveDesktopOutput("Conan.XTC","xtc",folder)==java.io.File(folder,"Conan.XTC"))
        check(resolveDesktopOutput(java.io.File(folder,"Conan").absolutePath,"xtch",folder)==java.io.File(folder,"Conan.xtch"))
        check(resolveDesktopOutput("My novel","epub",folder)==java.io.File(folder,"My novel.epub"))
        check(resolveDesktopOutput("Conan.epub","xtc",folder)==null)
        check(resolveDesktopOutput("../Conan","xtc",folder)==null)
        check(resolveDesktopOutput("CON","xtc",folder)==null)
        check(resolveDesktopOutput("","xtc",folder)==null)
        java.io.File(folder,"Conan.xtc").writeText("existing")
        check(resolveDesktopOutput("Conan","xtc",folder)==null)
        check(java.io.File(folder,"Conan.xtc").readText()=="existing")
        println("PASS: simple names, appended extension, explicit path, wrong extension and existing-file refusal")
    }finally{folder.deleteRecursively()}
    val chapters=listOf(
        dev.nooir.desktop.suwayomi.SuwayomiChapter(30,"Chapter 3",3.0,3,false),
        dev.nooir.desktop.suwayomi.SuwayomiChapter(10,"Prologue",-1.0,1,false),
        dev.nooir.desktop.suwayomi.SuwayomiChapter(20,"Chapter 2",2.0,2,false))
    check(readerAdjacentChapter(chapters,10,1)?.id==20)
    check(readerAdjacentChapter(chapters,20,1)?.id==30)
    check(readerAdjacentChapter(chapters,30,-1)?.id==20)
    check(readerAdjacentChapter(chapters,10,-1)==null && readerAdjacentChapter(chapters,30,1)==null)
    check(readerAdjacentChapter(chapters,99,1)==null)
    check(readerAdjacentChapter(chapters+chapters[0].copy(id=40),20,1)==null)
    check(readerSpreadEnd(1,3,true)==2 && readerSpreadEnd(3,4,true)==3)
    println("PASS: source-order chapter transitions, reverse navigation, first/last boundaries and ambiguous ordering refusal")
    val page = AtomicInteger(0)
    val writes = AtomicInteger(0)
    val conflict = AtomicBoolean(false)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
    server.createContext("/api/graphql") { ex ->
        try {
            val q = ex.requestBody.readNBytes(100001).toString(Charsets.UTF_8)
            val record = """{"id":101,"mangaId":1,"sourceOrder":1,"pageCount":3,"lastPageRead":${page.get()}}"""
            val data = when {
                "NooirChapterPages" in q -> {
                    val sync = if (conflict.get()) """{"deviceName":"QA other reader","remotePage":2}""" else "null"
                    """{"data":{"fetchChapterPages":{"chapter":$record,"pages":["/api/v1/manga/1/chapter/1/page/0","/api/v1/manga/1/chapter/1/page/1","/api/v1/manga/1/chapter/1/page/2"],"syncConflict":$sync}}}"""
                }
                "NooirCurrentPosition" in q -> """{"data":{"chapter":$record}}"""
                "NooirSavePosition" in q -> {
                    check("lastPageRead: 1" in q)
                    writes.incrementAndGet()
                    page.set(1)
                    """{"data":{"updateChapter":{"chapter":{"id":101,"mangaId":1,"lastPageRead":1}}}}"""
                }
                else -> error("Unexpected request")
            }.toByteArray()
            ex.sendResponseHeaders(200,data.size.toLong())
            ex.responseBody.use { it.write(data) }
        } finally { ex.close() }
    }
    server.start()
    try {
        val api=SuwayomiClient("http://127.0.0.1:"+server.address.port)
        val chapter=api.openOnlineChapter(1,101)
        check(chapter.lastPageRead==0 && writes.get()==0)
        check(api.saveOnlinePosition(chapter,1)==1 && writes.get()==1)
        check(api.openOnlineChapter(1,101).lastPageRead==1)
        check(api.saveOnlinePosition(chapter,1)==1 && writes.get()==1)
        check(runCatching { api.saveOnlinePosition(chapter,0) }.isFailure && writes.get()==1)
        conflict.set(true)
        val other=api.openOnlineChapter(1,101)
        check(other.syncConflict!=null)
        check(runCatching { api.saveOnlinePosition(other,2) }.isFailure && writes.get()==1)
        println("PASS: explicit position save, reopen, conflict and rewind refusal")
    } finally { server.stop(0) }
}
