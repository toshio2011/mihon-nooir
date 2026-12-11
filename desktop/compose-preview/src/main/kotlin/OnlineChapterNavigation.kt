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

/** A cached list can be stale when new chapters arrive. Read the current list
 * once at an apparent boundary or if the current chapter has disappeared. */
internal suspend fun resolveAdjacentOnlineChapter(
    cached:List<SuwayomiChapter>?, currentId:Int, direction:Int,
    load:suspend ()->List<SuwayomiChapter>
):Pair<List<SuwayomiChapter>,SuwayomiChapter?> {
    require(direction == -1 || direction == 1)
    if(cached!=null && cached.any{it.id==currentId}) {
        val next=adjacentOnlineChapter(cached,currentId,direction)
        if(next!=null)return cached to next
    }
    val fresh=load()
    return fresh to adjacentOnlineChapter(fresh,currentId,direction)
}
