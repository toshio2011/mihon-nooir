package dev.nooir.desktop.compose

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.nooir.desktop.suwayomi.SuwayomiClient
import dev.nooir.desktop.suwayomi.SuwayomiDownloads
import dev.nooir.desktop.suwayomi.SuwayomiDownload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock


/** Poll once for the app session, not once per screen. The backend owns actual
 * download execution; leaving a view never cancels an accepted download. */
internal class SessionDownloads(private val scope:CoroutineScope,private val client:SuwayomiClient){
    var status by mutableStateOf<SuwayomiDownloads?>(null)
        private set
    var error by mutableStateOf("")
        private set
    var pending by mutableStateOf(emptySet<Int>())
        private set
    var message by mutableStateOf("")
        private set
    private var monitor:kotlinx.coroutines.Job?=null
    private val gate=Mutex()
    private val watch=linkedMapOf<Int,MutableSet<Int>>()
    var completionRevision by mutableStateOf(0)
        private set
    var lastCompletedManga by mutableStateOf<Int?>(null)
        private set
    private val completedByManga=mutableStateMapOf<Int,Int>()
    fun revisionFor(mangaId:Int)=completedByManga[mangaId]?:0
    private fun recordCompletion(mangaId:Int,ids:Set<Int>){
        if(ids.isNotEmpty()){
            completedByManga[mangaId]=revisionFor(mangaId)+1
            lastCompletedManga=mangaId;completionRevision++
        }
    }
    fun start(){
        if(monitor?.isActive==true)return
        monitor=scope.launch{
            while(true){
                refresh()
                delay(2500)
            }
        }
    }
    fun stop(){monitor?.cancel();monitor=null;status=null}
    private suspend fun refresh()=gate.withLock{
        try{
            val updated=withContext(Dispatchers.IO){client.downloadStatus()}
            status=updated;error=""
            // Reconcile chapters that disappeared (or finished) even if no
            // active queue row was ever seen by the screen.
            for((mangaId,ids) in watch.toList()){
                val verify=ids.filter{id->updated.queue.none{it.chapterId==id && it.state in setOf("QUEUED","DOWNLOADING")}}.take(500)
                if(verify.isEmpty())continue
                val result=withContext(Dispatchers.IO){client.verifyDownloads(mangaId,verify)}
                status=result.status
                recordCompletion(mangaId,result.downloaded)
                if(result.downloaded.isNotEmpty())message="${result.downloaded.size} chapter(s) downloaded."
                if(result.failed.isNotEmpty())message="Download failed. Retry the chapter."
                if(result.unconfirmed.isNotEmpty())message="Download not confirmed. Check the chapter and source before retrying."
                ids.removeAll(result.downloaded+result.failed+result.unconfirmed)
                if(ids.isEmpty())watch.remove(mangaId)
            }
        }
        catch(e:CancellationException){throw e}
        catch(e:Exception){error="Download status unavailable. Check the reading service."}
    }
    fun enqueue(mangaId:Int,ids:List<Int>){
        val fresh=ids.distinct().filter{it !in pending}
        if(fresh.isEmpty())return
        pending=pending+fresh
        message="Requesting downloads…"
        scope.launch{
            try{
                gate.withLock{
                    val receipt=withContext(Dispatchers.IO){client.enqueueVerified(mangaId,fresh)}
                    status=receipt.status;error=""
                    recordCompletion(mangaId,receipt.downloaded)
                    val remaining=fresh.toSet()-receipt.downloaded-receipt.failed-receipt.unconfirmed
                    if(remaining.isNotEmpty())watch.getOrPut(mangaId){linkedSetOf()}.addAll(remaining)
                    message=when{
                        receipt.failed.isNotEmpty()->"${receipt.failed.size} download(s) failed. Retry from the chapter."
                        receipt.unconfirmed.isNotEmpty()->"${receipt.unconfirmed.size} download(s) not confirmed. Check the source and retry if needed."
                        remaining.isEmpty()->"${receipt.downloaded.size} chapter(s) downloaded."
                        receipt.status.state=="STOPPED"->"Downloads queued but paused. Resume downloads to continue."
                        else->"${remaining.size} chapter(s) queued or downloading."
                    }
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){message="Download request not confirmed. Check the queue before retrying."}
            finally{pending=pending-fresh.toSet()}
        }
    }
    fun resume(){
        scope.launch{
            try{
                gate.withLock{
                    val latest=withContext(Dispatchers.IO){client.downloadStatus()}
                    status=latest
                    if(latest.state=="STOPPED" && latest.queue.any{it.state=="QUEUED"}){
                        try{withContext(Dispatchers.IO){client.setDownloaderRunning(true)}}catch(e:CancellationException){throw e}catch(_:Exception){}
                        status=withContext(Dispatchers.IO){client.downloadStatus()}
                    }
                    message=if(status?.state=="STARTED")"Downloads resumed." else if(status?.queue?.none{it.state=="QUEUED"}==true)"No paused chapters remain." else "Downloader still paused. Check the reading service."
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){message="Could not confirm downloader resume."}
        }
    }
    fun row(chapterId:Int)=status?.queue?.firstOrNull{it.chapterId==chapterId}
    fun label(row:SuwayomiDownload):String=when(row.state){
        "DOWNLOADING"->"Downloading"+(row.progress?.let{" "+(it*100).toInt()+"%"}?:"…")
        "ERROR"->"Download failed · retry from chapter"
        "FINISHED"->"Verifying download"
        else->if(status?.state=="STOPPED")"Paused · resume downloads" else "Queued"
    }
}
internal val LocalSessionDownloads=staticCompositionLocalOf<SessionDownloads>{error("Missing download session")}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComposeDownloads(client:SuwayomiClient,close:()->Unit) {
    val operations=LocalOperations.current
    val scope=rememberCoroutineScope()
    var status by remember{mutableStateOf<SuwayomiDownloads?>(null)}
    var error by remember{mutableStateOf("")}
    var revision by remember{mutableIntStateOf(0)}
    var busy by remember{mutableStateOf(false)}
    var confirmRunning by remember{mutableStateOf<Boolean?>(null)}
    var remove by remember{mutableStateOf<SuwayomiDownload?>(null)}
    LaunchedEffect(client,revision,busy) {
        if(busy)return@LaunchedEffect
        while(true) {
            try{status=withContext(Dispatchers.IO){client.downloadStatus()};error=""}
            catch(e:CancellationException){throw e}
            catch(e:Exception){error="Could not refresh download queue. Previous status may be stale."}
            delay(5000)
        }
    }
    fun action(work:()->Unit) {
        busy=true
        scope.launchProtected(operations){
            try{withContext(Dispatchers.IO){work()};error=""}
            catch(e:CancellationException){throw e}
            catch(e:Exception){error="Operation not confirmed. Inspect refreshed queue before retrying."}
            finally{busy=false;revision++}
        }
    }
    BasicAlertDialog(onDismissRequest={if(!busy)close()},properties=DialogProperties(usePlatformDefaultWidth=false),
        modifier=Modifier.widthIn(max=840.dp).fillMaxWidth(0.9f)){
        Surface(shape=MaterialTheme.shapes.extraLarge,tonalElevation=6.dp){
            Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("Chapter download queue",style=MaterialTheme.typography.headlineSmall)
                Text("Live reading-service queue. Status is refreshed every five seconds while open.")
                val data=status
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(data?.let{"Downloader: "+it.state.lowercase()} ?: "Loading",Modifier.weight(1f))
                    OutlinedButton(onClick={confirmRunning=true},enabled=!busy && error.isBlank() && data?.state=="STOPPED"){Text("Start")}
                    OutlinedButton(onClick={confirmRunning=false},enabled=!busy && error.isBlank() && data?.state=="STARTED"){Text("Stop")}
                    TextButton(onClick={revision++},enabled=!busy){Text("Reload")}
                }
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
                LazyColumn(Modifier.fillMaxWidth().heightIn(min=160.dp,max=400.dp)){
                    if(data?.queue?.isEmpty()==true)item{Text("No queued chapter downloads.")}
                    items(data?.queue.orEmpty(),key={it.chapterId}){row->
                        ListItem(headlineContent={Text(row.mangaTitle)},supportingContent={Column{
                            Text(row.chapterName+" · "+row.state.lowercase()+" · tries "+row.tries)
                            if(row.state=="DOWNLOADING"){
                                val progress=row.progress
                                if(progress!=null){LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth());Text((progress*100).toInt().toString()+"%")}
                                else LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }},
                            trailingContent={
                                if(row.state in setOf("QUEUED","ERROR"))TextButton(onClick={remove=row},enabled=!busy && error.isBlank()){Text("Remove")}
                            })
                        HorizontalDivider()
                    }
                }
                Text("Removing a queued request does not delete downloaded books. Finished chapters are confirmed in manga details.",style=MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){TextButton(onClick=close,enabled=!busy){Text("Close")}}
            }
        }
    }
    val target=confirmRunning
    if(target!=null)AlertDialog(onDismissRequest={confirmRunning=null},title={Text(if(target)"Start downloader?" else "Stop downloader?")},
        text={Text("This affects the entire connected reading service, including its other clients.")},
        confirmButton={Button(onClick={confirmRunning=null;action{client.setDownloaderRunning(target)}}){Text("Confirm")}},
        dismissButton={TextButton(onClick={confirmRunning=null}){Text("Cancel")}})
    val row=remove
    if(row!=null)AlertDialog(onDismissRequest={remove=null},title={Text("Remove queued chapter?")},text={Text(row.mangaTitle+" · "+row.chapterName)},
        confirmButton={Button(onClick={remove=null;action{client.removeQueuedChapter(row.mangaId,row.chapterId)}}){Text("Remove")}},
        dismissButton={TextButton(onClick={remove=null}){Text("Cancel")}})
}
