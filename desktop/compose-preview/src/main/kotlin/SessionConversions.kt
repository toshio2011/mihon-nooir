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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import dev.nooir.desktop.ui.DesktopConversionQueue

internal enum class SessionJobState { QUEUED, RUNNING, COMPLETED, FAILED, TRANSFER_UNCONFIRMED, CANCELED }
internal data class SessionConversionJob(val id:String,val target:File,val label:String,
    val state:SessionJobState,val detail:String="")
internal class SessionConversions(private val scope:CoroutineScope) {
    private data class Task(val job:SessionConversionJob,val convert:()->Unit,val send:((File)->Unit)?=null)
    private val pending=ArrayDeque<Task>()
    private val records=mutableStateListOf<SessionConversionJob>()
    val jobs:List<SessionConversionJob> get()=records.toList()
    var running by mutableStateOf(false)
        private set
    var batchRunning by mutableStateOf(false)
        private set
    var batchPausing by mutableStateOf(false)
        private set
    var batchStatus by mutableStateOf("")
        private set
    private val batchStop=AtomicBoolean(false)
    val active:Boolean get()=running || batchRunning || pending.isNotEmpty()
    fun startBatch(queue:DesktopConversionQueue) {
        require(!active){"Another conversion is active; finish it first"}
        batchStop.set(false);batchPausing=false;batchRunning=true
        batchStatus="Running local jobs…"
        scope.launch {
            try {
                withContext(Dispatchers.IO){queue.runPending({batchStop.get()})}
                batchStatus=if(batchStop.get())"Paused after current conversion." else "Batch finished. Review individual results."
            }catch(e:CancellationException){throw e}
            catch(e:Exception){batchStatus="Batch not confirmed: "+(e.message ?: "Unknown error").take(160)}
            finally{batchRunning=false;batchPausing=false;startPending()}
        }
    }
    fun pauseBatch(){
        if(batchRunning){batchStop.set(true);batchPausing=true;batchStatus="Pausing after current conversion…"}
    }
    private fun replace(id:String,state:SessionJobState,detail:String=""){
        val i=records.indexOfFirst{it.id==id}
        if(i>=0)records[i]=records[i].copy(state=state,detail=detail)
    }
    fun submit(target:File,label:String,convert:()->Unit):String = enqueue(target,label,null,convert)
    fun submitWithTransfer(target:File,label:String,send:(File)->Unit,convert:()->Unit):String =
        enqueue(target,label,send,convert)
    private fun enqueue(target:File,label:String,send:((File)->Unit)?,convert:()->Unit):String {
        require(target.isAbsolute){"Choose an absolute output path"}
        val out=target.canonicalFile
        require(out.isAbsolute && out.parentFile.isDirectory && !out.exists()){"Choose a new output file in an existing folder"}
        require(records.none{it.state in setOf(SessionJobState.QUEUED,SessionJobState.RUNNING) && it.target.path.equals(out.path,true)}){"Output already reserved by an active job"}
        require(records.size<500){"Clear finished activity records before adding jobs"}
        val job=SessionConversionJob(UUID.randomUUID().toString(),out,label,SessionJobState.QUEUED)
        records.add(job);pending.addLast(Task(job,convert,send))
        startPending()
        return job.id
    }
    private fun startPending(){
        if(!running && !batchRunning && pending.isNotEmpty()){
            running=true
            scope.launch {
                try {
                    while(pending.isNotEmpty()){
                        val task=pending.removeFirst()
                        replace(task.job.id,SessionJobState.RUNNING,"Converting…")
                        try {
                            withContext(Dispatchers.IO){
                                require(!task.job.target.exists()){"Output already exists"}
                                task.convert()
                                check(task.job.target.isFile && task.job.target.length()>0){"No output created"}
                            }
                            val send=task.send
                            if(send==null) replace(task.job.id,SessionJobState.COMPLETED)
                            else {
                                replace(task.job.id,SessionJobState.RUNNING,"Local book saved · sending to reader…")
                                try{
                                    withContext(Dispatchers.IO){send(task.job.target)}
                                    replace(task.job.id,SessionJobState.COMPLETED,"Local book saved · reader confirmed upload and size")
                                }catch(e:CancellationException){throw e}
                                catch(e:Exception){
                                    replace(task.job.id,SessionJobState.TRANSFER_UNCONFIRMED,
                                        "Local book saved. Transfer not confirmed: "+(e.message?:"Unknown error").take(150)+". Inspect reader before retrying.")
                                }
                            }
                        }catch(e:CancellationException){throw e}
                        catch(e:Exception){replace(task.job.id,SessionJobState.FAILED,(e.message ?: "Conversion failed").take(240))}
                    }
                }finally{running=false}
            }
        }
    }
    fun cancel(id:String){
        val task=pending.firstOrNull{it.job.id==id} ?: return
        pending.remove(task);replace(id,SessionJobState.CANCELED)
    }
    fun clearFinished(){records.removeAll{it.state in setOf(SessionJobState.COMPLETED,SessionJobState.FAILED,SessionJobState.TRANSFER_UNCONFIRMED,SessionJobState.CANCELED)}}
}
internal val LocalSessionConversions=staticCompositionLocalOf<SessionConversions>{error("Missing session conversion owner")}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionActivity(close:()->Unit,openBatch:()->Unit){
    val controller=LocalSessionConversions.current
    var preview by remember{mutableStateOf<File?>(null)}
    var sendBook by remember{mutableStateOf<File?>(null)}
    LaunchedEffect(Unit) {
        if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") println("QA_ACTIVITY_DIALOG_OPEN")
    }
    val jobs=controller.jobs
    if(sendBook!=null)ComposeReaderTransferHub(initialFile=sendBook){sendBook=null}
    BasicAlertDialog(onDismissRequest={if(sendBook==null)close()},properties=DialogProperties(usePlatformDefaultWidth=false),
        modifier=Modifier.widthIn(max=840.dp).fillMaxWidth(.9f)){
        Surface(shape=MaterialTheme.shapes.extraLarge,tonalElevation=6.dp){
            Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text("Activity Queue",style=MaterialTheme.typography.headlineSmall)
                val book=preview
                if(book!=null) ConvertedBookPreview(book){preview=null}
                else {
                    Text("Conversions continue while you read or browse. Close this dialog whenever you like.")
                    Text("Single-export activity is session-only; completed files stay on disk. Durable local batches are available separately.",style=MaterialTheme.typography.bodySmall)
                    if(controller.running || controller.batchRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(controller.batchRunning || controller.batchStatus.isNotBlank()) Text(controller.batchStatus,style=MaterialTheme.typography.bodySmall)
                    Text(jobs.count{it.state==SessionJobState.QUEUED}.toString()+" queued · "+jobs.count{it.state==SessionJobState.RUNNING}+" running · "+jobs.count{it.state==SessionJobState.COMPLETED}+" completed")
                    LazyColumn(Modifier.fillMaxWidth().heightIn(min=160.dp,max=370.dp)){
                        if(jobs.isEmpty())item{Text("No conversions in this session.")}
                        items(jobs,key={it.id}){job->
                            ListItem(headlineContent={Text(job.label)},supportingContent={Column{
                                Text(job.target.name+" · "+job.state.name.lowercase())
                                if(job.detail.isNotBlank())Text(job.detail,style=MaterialTheme.typography.bodySmall)
                            }},trailingContent={
                                if(job.state==SessionJobState.QUEUED)TextButton(onClick={controller.cancel(job.id)}){Text("Cancel")}
                                if(job.state in setOf(SessionJobState.COMPLETED,SessionJobState.TRANSFER_UNCONFIRMED)){
                                    Row{
                                        if(job.target.extension.lowercase() in setOf("xtc","xtch"))
                                            TextButton(onClick={preview=job.target}){Text("Preview")}
                                        if(job.target.isFile)TextButton(onClick={sendBook=job.target}){Text("Send")}
                                    }
                                }
                            })
                            HorizontalDivider()
                        }
                    }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        TextButton(onClick={controller.clearFinished()}){Text("Clear finished")}
                        TextButton(onClick=openBatch){Text("Local batch queue")}
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick=close){Text("Close")}
                    }
                }
            }
        }
    }
}
