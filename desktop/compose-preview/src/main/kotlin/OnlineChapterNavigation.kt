package dev.nooir.desktop.compose

import dev.nooir.desktop.suwayomi.SuwayomiChapter

/** Suwayomi assigns increasing sourceOrder from oldest to newest.
 * Never infer order from chapter titles, filtered rows, or chapter numbers. */
internal fun adjacentOnlineChapter(chapters:List<SuwayomiChapter>,currentId:Int,direction:Int):SuwayomiChapter?{
    require(direction == -1 || direction == 1)
    require(chapters.map{it.id}.distinct().size==chapters.size)
    val ordered=chapters.sortedWith(compareBy<SuwayomiChapter>{it.sourceOrder}.thenBy{it.id})
    val at=ordered.indexOfFirst{it.id==currentId}
    require(at>=0){"Current chapter not found"}
    return ordered.getOrNull(at+direction)
}
