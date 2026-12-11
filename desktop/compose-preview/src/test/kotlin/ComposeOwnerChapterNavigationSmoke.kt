package dev.nooir.desktop.compose
import dev.nooir.desktop.suwayomi.SuwayomiChapter
import kotlinx.coroutines.runBlocking
import dev.nooir.desktop.ui.OnlineReadingPositionStore
import dev.nooir.desktop.suwayomi.SuwayomiOnlineChapter
import java.nio.file.Files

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
    println("PASS: online traversal, stale boundaries, persistent monotonic local resume and wheel edges")
}
