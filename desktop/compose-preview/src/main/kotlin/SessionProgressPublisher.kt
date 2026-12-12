package dev.nooir.desktop.compose

import androidx.compose.runtime.*
import dev.nooir.desktop.suwayomi.SuwayomiOnlineChapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Session-only opt-in. Sends only confirmed chapter-completion events, not
 * every page or old cached progress. One outstanding request; no hidden retry.
 * The service itself enforces configured send-only policy and local identity. */
internal class SessionProgressPublisher(private val scope:CoroutineScope){
    var enabled by mutableStateOf(false)
        private set
    var active by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    private var available=false
    fun setAvailable(value:Boolean){
        available=value
        if(!value){enabled=false;status=""}
    }
    fun changeOptIn(value:Boolean){
        enabled=value && available
        status=if(enabled)"Automatically publish completed chapters in send-only mode." else ""
    }
    fun submit(chapter:SuwayomiOnlineChapter,page:Int,publish:(SuwayomiOnlineChapter,Int)->String):Boolean{
        if(!available || !enabled || !chapter.managedRemoteSyncConfigured || chapter.syncConflict!=null ||
            page!=chapter.pageCount-1 || page<0)return false
        if(active){status="Another sync is active. This completed chapter was not sent; use manual sync.";return false}
        active=true
        status="Publishing completed chapter…"
        scope.launch{
            try{
                val result=withContext(Dispatchers.IO){publish(chapter,page)}
                if(available){
                    status=when(result){
                        "PUBLISHED"->"Completed chapter progress published."
                        "POLICY_BLOCKED"->"Automatic sync requires send-only mode."
                        "NOT_CONFIGURED"->"No sync account configured."
                        "HASH_UNAVAILABLE"->"Chapter sync hash unavailable."
                        "LOCAL_CHANGED"->"Position changed before sending; review manually."
                        "LOCAL_CHANGED_AFTER_SEND"->"Remote accepted an earlier position; review manually."
                        else->"Automatic sync not confirmed; review before retrying."
                    }
                    if(result in setOf("POLICY_BLOCKED","NOT_CONFIGURED"))enabled=false
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(available)status="Automatic sync not confirmed; review before retrying."}
            finally{active=false}
        }
        return true
    }
}
internal val LocalSessionProgressPublisher=staticCompositionLocalOf<SessionProgressPublisher>{error("Progress publisher unavailable")}
