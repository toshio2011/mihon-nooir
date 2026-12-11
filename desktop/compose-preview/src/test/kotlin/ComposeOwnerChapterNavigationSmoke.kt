package dev.nooir.desktop.compose
import dev.nooir.desktop.suwayomi.SuwayomiChapter
import kotlinx.coroutines.runBlocking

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
    println("PASS: online traversal uses canonical source order and refreshes stale boundaries")
}
