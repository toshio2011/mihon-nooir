package dev.nooir.desktop.compose

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.nooir.bridge.XteinkTransferPolicy
import dev.nooir.desktop.ui.DesktopReaderTransfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

private data class TransferApproval(val file: File, val address: String, val folder: String, val name: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComposeTransfer(initialFile: File? = null, close: () -> Unit) {
    val operations = LocalOperations.current
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf(initialFile) }
    var address by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("/Books") }
    var name by remember { mutableStateOf(initialFile?.name.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("Enable File Transfer on your compatible CrossPoint or Folio Nooir reader.") }
    var approval by remember { mutableStateOf<TransferApproval?>(null) }
    val tooLarge = file?.takeIf { it.isFile && it.length() > XteinkTransferPolicy.MAX_UPLOAD_BYTES } != null
    LaunchedEffect(Unit) {
        if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") println("QA_READER_TRANSFER_OPEN")
    }

    BasicAlertDialog(onDismissRequest = { if (!busy) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth(0.85f)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DesktopHelpLabel("Send to Device",DesktopGuide.WIFI,"Wi-Fi guide ↗",!busy)
                Text("Compatible CrossPoint / Folio Nooir Wi-Fi transfer · trusted local network only",
                    style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(file?.name ?: "No book selected", Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        val picker = JFileChooser().apply {
                            dialogTitle = "Choose a local book"
                            fileFilter = FileNameExtensionFilter("Books", "epub","cbz","xtc","xtch","pdf","txt")
                            isAcceptAllFileFilterUsed = false
                        }
                        if (picker.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            file = picker.selectedFile.absoluteFile
                            name = picker.selectedFile.name
                            status = "Review destination before sending."
                            progress = 0
                        }
                    }, enabled = !busy) { Text("Choose book") }
                }
                file?.let { selected ->
                    Text("File size: " + String.format(java.util.Locale.ROOT, "%.2f MiB", selected.length() / 1048576.0))
                }
                if (tooLarge) Text("Over 180 MiB. Keep the full book and copy it via SD card or USB where supported, or split it into smaller volumes.",
                    color = MaterialTheme.colorScheme.error)
                OutlinedTextField(address,{ address = it.take(15) },label={Text("Reader private IPv4 address")},
                    placeholder={Text("192.168.4.1")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy)
                OutlinedTextField(folder,{ folder = it.take(240) },label={Text("Existing reader folder")},
                    singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy)
                OutlinedTextField(name,{ name = it.take(120) },label={Text("Destination filename")},
                    singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy)
                if (busy) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                Text(status,style=MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                    TextButton(onClick=close,enabled=!busy){Text("Close")}
                    Button(enabled=!busy && !tooLarge && file!=null && address.isNotBlank() && name.isNotBlank(),
                        onClick={
                            try {
                                val chosen=checkNotNull(file)
                                require(chosen.isFile && chosen.canRead() && chosen.length()>0) { "Choose a readable nonempty book" }
                                DesktopReaderTransfer.privateReader(address)
                                val dest=DesktopReaderTransfer.folder(folder)
                                val filename=DesktopReaderTransfer.filename(name)
                                require(chosen.extension.equals(filename.substringAfterLast('.'),true)) { "Keep the book's original extension" }
                                require(chosen.length()<=XteinkTransferPolicy.MAX_UPLOAD_BYTES) { "Book exceeds the Wi-Fi transfer limit" }
                                approval=TransferApproval(chosen,address.trim(),dest,filename)
                            } catch(e:Exception){status=(e.message ?: "Invalid transfer settings").take(200)}
                        }) {Text("Send")}
                }
            }
        }
    }
    val pending=approval
    if(pending!=null) AlertDialog(onDismissRequest={approval=null},title={Text("Confirm Wi-Fi transfer")},
        text={Text("Send ${pending.file.name} to ${pending.address}${pending.folder}/${pending.name}?\n\nThis local HTTP connection is unencrypted. Avoid simultaneous uploads to the same destination. If transfer is not confirmed, inspect the reader before retrying.")},
        confirmButton={Button(onClick={
            approval=null;busy=true;progress=0;status="Checking reader destination…"
            scope.launchProtected(operations) {
                try {
                    withContext(Dispatchers.IO) {
                        var last=-1
                        DesktopReaderTransfer.privateReader(pending.address).send(pending.file,pending.folder,pending.name) { sent,total ->
                            val percent=(sent*100L/total).toInt()
                            if(percent!=last) {
                                last=percent
                                scope.launch {
                                    if(busy) {
                                        progress=percent
                                        status=if(percent==100) "Waiting for reader confirmation…" else "Sending $percent%"
                                    }
                                }
                            }
                        }
                    }
                    status="Reader confirmed upload and matching file size. Open the book on your reader to check readability."
                    progress=100
                }catch(e:CancellationException){throw e}
                catch(e:Exception){status=(e.message ?: "Transfer not confirmed").take(180)+". Inspect the reader before retrying; a partial file may exist."}
                finally{busy=false}
            }
        }){Text("Confirm send")}},
        dismissButton={TextButton(onClick={approval=null}){Text("Cancel")}})
}


internal data class QueuedReaderDestination(val address:String,val folder:String,val filename:String) {
    fun send(book:File) {
        DesktopReaderTransfer.privateReader(address).send(book,folder,filename)
    }
}

/** Explicitly approve both the local conversion and subsequent upload before queueing.
 * Existing local output is retained if the reader is unreachable or rejects the file. */
@Composable
internal fun ComposeConvertSendApproval(target:File,close:()->Unit,approve:(QueuedReaderDestination)->Unit){
    var address by remember(target){mutableStateOf("")}
    var folder by remember(target){mutableStateOf("/Books")}
    var name by remember(target){mutableStateOf(target.name)}
    var error by remember(target){mutableStateOf("")}
    AlertDialog(onDismissRequest=close,title={Text("Convert & send to Device")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Save a new local book, then send it over Wi-Fi. The local copy is retained even if transfer fails.")
            DesktopGuideLink(DesktopGuide.WIFI,"Set up Wi-Fi transfer ↗")
            Text(target.name,style=MaterialTheme.typography.titleSmall)
            OutlinedTextField(address,{address=it.take(15)},label={Text("Reader private IPv4")},singleLine=true)
            OutlinedTextField(folder,{folder=it.take(240)},label={Text("Existing reader folder")},singleLine=true)
            OutlinedTextField(name,{name=it.take(120)},label={Text("Destination filename")},singleLine=true)
            Text("Trusted local network only; HTTP is unencrypted. Existing destination names are refused, and uploads over 180 MiB are not sent. Leave File Transfer enabled. Avoid concurrent uploads.",style=MaterialTheme.typography.bodySmall)
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }},
        confirmButton={Button(onClick={
            try{
                require(target.isAbsolute && target.parentFile.isDirectory && !target.exists()){"Choose a new local output file"}
                DesktopReaderTransfer.privateReader(address)
                val dest=DesktopReaderTransfer.folder(folder)
                val filename=DesktopReaderTransfer.filename(name)
                require(target.extension.equals(filename.substringAfterLast('.'),true)){"Keep the output extension"}
                approve(QueuedReaderDestination(address.trim(),dest,filename))
            }catch(e:Exception){error=(e.message?:"Invalid conversion or destination").take(200)}
        }){Text("Confirm & queue")}},
        dismissButton={TextButton(onClick=close){Text("Cancel")}})
}


internal enum class ReaderHandoff(val label:String,val instructions:String,val website:String?=null) {
    XTEINK("Compatible firmware · Direct Wi-Fi","Use only with compatible installed CrossPoint or Folio Nooir firmware. Enable File Transfer on your reader, then use the displayed private IP address."),
    BOOX("BOOX · BOOXDrop","Open BOOXDrop on your reader, connect both devices to the same Wi-Fi and enter the displayed URL in your browser. Select the book there, or use USB.","https://help.boox.com/653d4/f9a30/7ee72"),
    PICCO("BOOX Picco · Stock firmware (Tiles)","Use BOOX Tiles or USB-C for a compatible EPUB. Stock Picco uses EPUB. For Picco with CrossPoint installed, choose Compatible firmware · Direct Wi-Fi instead.","https://booxtiles.com/"),
    KINDLE("Kindle · Send to Kindle","Upload a compatible EPUB or PDF using Send to Kindle; EPUB is not copied directly to Kindle over USB.","https://www.amazon.com/sendtokindle"),
    OTHER("Other eReaders · file copy","Use your reader's supported USB, SD card or wireless transfer method.");
    fun accepts(file:File):Boolean=when(this){
        BOOX->file.extension.lowercase() in setOf("epub","cbz","pdf","txt")
        PICCO->file.extension.equals("epub",true)
        KINDLE->file.extension.lowercase() in setOf("epub","pdf","txt")
        else->file.extension.lowercase() in setOf("epub","cbz","xtc","xtch","pdf","txt")
    }
}
@Composable
internal fun ComposeReaderTransferHub(initialFile:File?=null,close:()->Unit){
    var chosen by remember(initialFile){mutableStateOf(initialFile)}
    var method by remember{mutableStateOf(ReaderHandoff.XTEINK)}
    var direct by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    LaunchedEffect(Unit) {
        if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") println("QA_DEVICE_TRANSFER_HUB_OPEN")
    }
    if(direct){ComposeTransfer(initialFile=chosen){direct=false};return}
    val file=chosen
    val compatible=file!=null && method.accepts(file)
    fun launch(action:()->Unit){
        try{action();status="Opened external application. Finish transfer there; upload is not verified by MihonNooir."}
        catch(e:Exception){status="Unable to open external application: "+(e.message?:"Unknown error").take(150)}
    }
    AlertDialog(onDismissRequest=close,title={Text("Send to Device")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            ExportChoice(method.label,ReaderHandoff.entries.map{it.label},true){label->
                method=ReaderHandoff.entries.first{it.label==label};status=""
            }
            Text(method.instructions,style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick={
                val picker=JFileChooser().apply{
                    fileFilter=FileNameExtensionFilter("Books","epub","cbz","xtc","xtch","pdf","txt")
                    isAcceptAllFileFilterUsed=false
                }
                if(picker.showOpenDialog(null)==JFileChooser.APPROVE_OPTION){chosen=picker.selectedFile.absoluteFile;status=""}
            }){Text(file?.name ?: "Choose saved book")}
            if(file!=null && !compatible)Text("Choose a compatible book format first.",color=MaterialTheme.colorScheme.error)
            if(method!=ReaderHandoff.XTEINK){
                Text("External transfer is manual. MihonNooir does not upload your file to the vendor automatically.",style=MaterialTheme.typography.bodySmall)
                method.website?.let{url->OutlinedButton(onClick={launch{java.awt.Desktop.getDesktop().browse(java.net.URI(url))}}){Text(if(method==ReaderHandoff.BOOX)"Open BOOXDrop instructions" else "Open transfer website")}}
                OutlinedButton(enabled=compatible && file?.isFile==true,onClick={launch{
                    val book=checkNotNull(file);require(book.isFile)
                    java.awt.Desktop.getDesktop().open(book.canonicalFile.parentFile)
                }}){Text("Open book folder")}
            }
            if(status.isNotBlank())Text(status,style=MaterialTheme.typography.bodySmall)
        }},
        confirmButton={if(method==ReaderHandoff.XTEINK)Button(enabled=file==null || compatible,onClick={direct=true}){Text("Open Wi-Fi transfer")} else TextButton(onClick=close){Text("Done")}},
        dismissButton={TextButton(onClick=close){Text("Close")}})
}
