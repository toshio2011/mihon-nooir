package dev.nooir.desktop.compose
import dev.nooir.desktop.suwayomi.SuwayomiChapter
import kotlinx.coroutines.runBlocking
import dev.nooir.desktop.ui.OnlineReadingPositionStore
import dev.nooir.desktop.suwayomi.SuwayomiOnlineChapter
import java.nio.file.Files
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import dev.nooir.desktop.suwayomi.SuwayomiClient

fun main(){
    val first=SuwayomiChapter(10,"Prologue",0.0,0,false)
    val second=SuwayomiChapter(11,"Special",0.0,1,false)
    val third=SuwayomiChapter(12,"Chapter 1",1.0,2,true)
    val chapters=listOf(third,first,second)
    check(adjacentOnlineChapter(chapters,10,1)==second)
    check(adjacentOnlineChapter(chapters,11,1)==third)
    check(adjacentOnlineChapter(chapters,12,-1)==second)
    check(adjacentOnlineChapter(chapters,10,-1)==null)
    check(adjacentOnlineChapter(chapters,12,1)==null)
    check(runCatching{adjacentOnlineChapter(chapters,999,1)}.isFailure)
    check(runCatching{adjacentOnlineChapter(chapters,10,0)}.isFailure)
    check(runCatching{adjacentOnlineChapter(chapters+first,10,1)}.isFailure)
    runBlocking {
        var reads=0
        val fourth=SuwayomiChapter(13,"Chapter 2",2.0,3,false)
        val load:suspend ()->List<SuwayomiChapter> = {reads++;chapters+fourth}
        check(resolveAdjacentOnlineChapter(chapters,10,1,load).second==second)
        check(reads==0)
        check(resolveAdjacentOnlineChapter(chapters,12,1,load).second==fourth)
        check(reads==1)
        check(resolveAdjacentOnlineChapter(null,13,-1,load).second==third)
        check(reads==2)
        check(resolveAdjacentOnlineChapter(chapters,13,-1,load).second==third)
        check(reads==3)
        check(resolveAdjacentOnlineChapter(chapters,10,-1,load).second==null)
        check(reads==4)
        check(runCatching{resolveAdjacentOnlineChapter(chapters,12,1){error("offline")}}.isFailure)
    }
    check(resumeOnlinePage(1,3,5)==3)
    check(resumeOnlinePage(3,1,5)==3)
    check(resumeOnlinePage(5,1,5)==4)
    check(resumeOnlinePage(0,99,5)==0)
    check(continuousWheelDirection(1f,true,false,true,false)==1)
    check(continuousWheelDirection(-1f,false,true,true,false)==-1)
    check(continuousWheelDirection(1f,true,true,true,false)==0)
    check(continuousWheelDirection(1f,false,false,false,false)==0)
    check(continuousWheelDirection(1f,true,false,true,true)==0)
    check(continuousWheelDirection(Float.NaN,true,false,true,false)==0)
    check(resumeManagedOnlinePage(1,4,5,true)==1)
    check(resumeManagedOnlinePage(1,4,5,false)==4)
    check(chapterCompletionEligible(1,true,true,true))
    verifySessionProgressPublisher()
    check(!chapterCompletionEligible(-1,true,true,true))
    check(!chapterCompletionEligible(1,false,true,true))
    check(!chapterCompletionEligible(1,true,false,true))
    check(!chapterCompletionEligible(1,true,true,false))
    val root=Files.createTempDirectory("nooir-local-resume-")
    try {
        val manifest=SuwayomiOnlineChapter(12,1,2,5,0,null)
        val store=OnlineReadingPositionStore(root)
        check(store.load("managed-loopback",manifest,"Manga","Chapter 1")==null)
        store.saveFurthest("managed-loopback",manifest,"Manga","Chapter 1",3)
        store.saveFurthest("managed-loopback",manifest,"Manga","Chapter 1",1)
        check(OnlineReadingPositionStore(root).load("managed-loopback",manifest,"Manga","Chapter 1")==3)
        check(store.load("managed-loopback",manifest.copy(pageCount=6),"Manga","Chapter 1")==null)
        check(store.load("managed-loopback",manifest,"Other manga","Chapter 1")==null)
        check(runCatching{store.saveFurthest("managed-loopback",manifest,"Manga","Chapter 1",5)}.isFailure)
    }finally{root.toFile().deleteRecursively()}
    verifyDownloadReceipts()
    println("PASS: online traversal, stale boundaries, persistent monotonic local resume and wheel edges")
}

/** Deterministic transport evidence: no network or external extension. */
private fun verifyDownloadReceipts(){
    val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
    val writes=AtomicInteger()
    val mode=java.util.concurrent.atomic.AtomicReference("empty")
    server.createContext("/api/graphql"){ex->
        try{
            val q=ex.requestBody.readNBytes(100001).toString(Charsets.UTF_8)
            val response=when{
                "query NooirManga" in q -> """{"data":{"manga":{"id":1,"title":"Fixture","chapters":{"nodes":[{"id":10,"name":"Chapter 1","chapterNumber":1,"sourceOrder":1,"isDownloaded":${mode.get()=="complete"}},{"id":11,"name":"Chapter 2","chapterNumber":2,"sourceOrder":2,"isDownloaded":false}]}}}}"""
                "NooirDownloadStatus" in q -> {
                    val state=if(mode.get()=="queued")"QUEUED" else if(mode.get()=="error")"ERROR" else null
                    val row=if(state==null)"" else """{"state":"$state","tries":0,"position":0,"progress":0.0,"chapter":{"id":10,"mangaId":1,"name":"Chapter 1"},"manga":{"id":1,"title":"Fixture"}}"""
                    """{"data":{"downloadStatus":{"state":"STOPPED","queue":[$row]}}}"""
                }
                "NooirEnqueue" in q -> {
                    check("ids: [10]" in q)
                    writes.incrementAndGet()
                    mode.set(when(mode.get()){"empty"->"queued";"lost"->"complete";"error"->"queued";else->mode.get()})
                    if(mode.get()=="complete")"""{"errors":[{"message":"fixture response lost"}]}"""
                    else """{"data":{"enqueueChapterDownloads":{"clientMutationId":null}}}"""
                }
                else -> error("Unexpected download operation")
            }.toByteArray()
            ex.sendResponseHeaders(200,response.size.toLong())
            ex.responseBody.use{it.write(response)}
        }finally{ex.close()}
    }
    server.start()
    try{
        val api=SuwayomiClient("http://127.0.0.1:${server.address.port}")
        val queued=api.enqueueVerified(1,listOf(10))
        check(queued.status.state=="STOPPED" && queued.status.queue.single().state=="QUEUED" && queued.unconfirmed.isEmpty())
        api.enqueueVerified(1,listOf(10))
        check(writes.get()==1)
        mode.set("lost")
        val fast=api.enqueueVerified(1,listOf(10))
        check(fast.downloaded==setOf(10) && fast.unconfirmed.isEmpty() && writes.get()==2)
        check(api.enqueueVerified(1,listOf(10)).downloaded==setOf(10)&&writes.get()==2)
        mode.set("error")
        check(api.verifyDownloads(1,listOf(10)).failed==setOf(10))
        check(api.enqueueVerified(1,listOf(10)).status.queue.single().state=="QUEUED"&&writes.get()==3)
        check(runCatching{api.enqueueVerified(1,listOf(999))}.isFailure&&writes.get()==3)
        println("PASS: paused queue, duplicate suppression, lost response reconciliation, retry and foreign chapter refusal")
    }finally{server.stop(0)}
}


private fun verifySessionProgressPublisher()=kotlinx.coroutines.runBlocking {
    val session=SessionProgressPublisher(this)
    val chapter=dev.nooir.desktop.suwayomi.SuwayomiOnlineChapter(1,2,3,5,4,null,true)
    val entered=java.util.concurrent.CountDownLatch(1)
    val release=java.util.concurrent.CountDownLatch(1)
    var calls=0
    check(!session.submit(chapter,4){_,_->error("must not send by default")})
    session.setAvailable(true)
    session.changeOptIn(true)
    check(!session.submit(chapter,3){_,_->error("not final page")})
    check(!session.submit(chapter.copy(managedRemoteSyncConfigured=false),4){_,_->error("not configured")})
    check(session.submit(chapter,4){_,_->calls++;entered.countDown();check(release.await(10,java.util.concurrent.TimeUnit.SECONDS));"PUBLISHED"})
    try {
        kotlinx.coroutines.withTimeout(10000){while(entered.count!=0L)kotlinx.coroutines.delay(10)}
        check(session.active)
        check(!session.submit(chapter,4){_,_->error("no overlapping publish")})
    }finally{release.countDown()}
    kotlinx.coroutines.withTimeout(10000){while(session.active)kotlinx.coroutines.delay(10)}
    check(calls==1 && session.status.contains("published"))
    check(session.submit(chapter,4){_,_->calls++;"POLICY_BLOCKED"})
    kotlinx.coroutines.withTimeout(10000){while(session.active)kotlinx.coroutines.delay(10)}
    check(!session.enabled && calls==2)
    session.setAvailable(false)
    check(!session.submit(chapter,4){_,_->error("disconnected")})
}
