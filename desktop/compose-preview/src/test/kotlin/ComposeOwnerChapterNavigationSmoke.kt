package dev.nooir.desktop.compose
import dev.nooir.desktop.suwayomi.SuwayomiChapter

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
    println("PASS: online chapter traversal uses canonical source order, not displayed sort or chapter number")
}
