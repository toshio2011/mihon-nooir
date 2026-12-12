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

/** Resume locally only at or ahead of the server's position. Never mutate the server. */
internal fun resumeOnlinePage(server:Int,local:Int?,count:Int):Int {
    require(count>0 && server in 0..count)
    return maxOf(server,local?.takeIf{it in 0 until count}?:0).coerceAtMost(count-1)
}

/** Only a deliberate nonzero vertical wheel event at an actual list edge can turn chapters. */
internal fun continuousWheelDirection(delta:Float,canBack:Boolean,canForward:Boolean,laidOut:Boolean,blocked:Boolean):Int = when {
    !laidOut || blocked || !delta.isFinite() -> 0
    delta>0f && !canForward -> 1
    delta<0f && !canBack -> -1
    else -> 0
}

/** Only a forward action from the actual end with decoded final content can finish. */
internal fun chapterCompletionEligible(direction:Int,atEnd:Boolean,laidOut:Boolean,finalDecoded:Boolean):Boolean =
    direction==1 && atEnd && laidOut && finalDecoded

/** A configured remote service can intentionally rewind. Server wins over stale desktop cache. */
internal fun resumeManagedOnlinePage(server:Int,local:Int?,count:Int,remoteConfigured:Boolean):Int =
    resumeOnlinePage(server,if(remoteConfigured)null else local,count)
