package dev.nooir.desktop.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.DialogProperties
import dev.nooir.bridge.GrayscalePng
import dev.nooir.bridge.XtcBookPreview
import javax.imageio.ImageIO
import dev.nooir.bridge.ExportFormat
import dev.nooir.bridge.SmartArchiveCompression
import dev.nooir.bridge.NooirDeviceProfiles
import dev.nooir.desktop.suwayomi.SuwayomiMangaCard
import dev.nooir.desktop.suwayomi.SuwayomiChapter
import dev.nooir.desktop.suwayomi.SuwayomiClient
import dev.nooir.desktop.suwayomi.SuwayomiToNooir
import dev.nooir.mangabridge.MangaConversionOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser

internal fun desktopOutputFolder():File {
    val home=File(System.getProperty("user.home")).absoluteFile
    return File(home,"Downloads").takeIf{it.isDirectory} ?: home
}

/** Resolve a simple name relative to the displayed default folder, or an
 * absolute path. Append the chosen extension only when no extension is given.
 * Existing output and invalid names are never accepted.
 */
internal fun resolveDesktopOutput(raw:String,extension:String,folder:File=desktopOutputFolder()):File? {
    val value=raw.trim()
    if(value.isEmpty() || extension.isEmpty())return null
    val input=File(value)
    val path=if(input.isAbsolute)input else {
        if(value.contains('/') || value.contains('\\') || value.contains(':'))return null
        File(folder,value)
    }
    val name=path.name
    if(name.isBlank() || name=="." || name==".." || name.endsWith('.') ||
        name.any{it.isISOControl() || it in "<>:\"/\\|?*"})return null
    val stem=name.substringBefore('.').uppercase()
    if(stem in setOf("CON","PRN","AUX","NUL") || stem.matches(Regex("(COM|LPT)[1-9]")))return null
    val file=if(path.extension.isEmpty())File(path.parentFile,name+"."+extension) else path
    return file.takeIf{it.isAbsolute && it.extension.equals(extension,true) && it.parentFile?.isDirectory==true && !it.exists()}
}

// Contextual links are desktop-only and have fixed, trusted destinations.
// Official builds use their version tag. QA builds use a validated source commit.
// Never depend on a temporary branch name or arbitrary external URL.
internal enum class DesktopGuide(val page:String,val anchor:String=""){
    FORMATS("CONVERSION.md","pick-an-output"),
    SETTINGS("CONVERSION.md","conversion-adjustments"),
    MANGA("CONVERSION.md","recommended-settings-for-japanese-manga"),
    PANELS("PANEL_AUTO_FIT.md","user-facing-behavior"),
    ORIENTATION("ORIENTATION_OVERLAP.md","choose-the-settings"),
    RENDER("CONVERSION.md","visual-comparison-four-rendering-styles"),
    METADATA("XTC_METADATA.md"),
    EPUB("EXPORT_FORMATS_EPUB2.md"),
    DEVICE("DEVICE_PROFILES.md","choose-a-reader"),
    FIRMWARE("DEVICE_PROFILES.md","v1022-firmware-picker"),
    LIVE("CONVERSION.md","nooir-hub-candidate-live-preview"),
    INSPECT("CONVERSION.md","inspect-real-exported-pages"),
    OUTPUT("CONVERSION.md","windows-selected-chapters-and-export"),
    PDF("PDF_TO_EPUB.md","steps"),
    WEB("WEB_TO_READER.md","windows-compose-web-editor"),
    NOVELS("WEB_NOVELS.md"),
    QUEUE("DEVICE_FILES_AND_QUEUE.md","track-conversions-and-transfers-in-activity-queue"),
    SEND("SEND_TO_DEVICE.md"),
    WIFI("SEND_TO_DEVICE.md","3-direct-wi-fi-compatible-firmware-only"),
    RESTORE("WINDOWS_COMPOSE_PREVIEW_GUIDE.md","2-restore-your-library-and-extensions"),
    LIBRARY("WINDOWS_COMPOSE_PREVIEW_GUIDE.md","3-library-browse-and-reading"),
    CHAPTERS("CHAPTER_SELECTION.md","select-exactly-the-chapters-you-want"),
    READER("READING.md","candidate-reader-controls"),
    EXTENSIONS("WINDOWS_COMPOSE_PREVIEW_GUIDE.md","2-restore-your-library-and-extensions"),
    DOWNLOADS("CHAPTER_SELECTION.md","where-to-check-progress"),
    UPDATES("UPDATES.md","in-app-updates-since-v1021"),
    SETUP("WINDOWS_COMPOSE_PREVIEW_GUIDE.md","1-download-and-launch"),
    TOOLS("NOOIR_TOOLS_QUICK_START.md");
    val url:String get()="https://github.com/toshio2011/mihon-nooir/blob/"+desktopGuideRef()+"/docs/"+page+
        if(anchor.isEmpty())"" else "#"+anchor
}

internal fun desktopGuideRef():String {
    val ref=DesktopGuide::class.java.getResourceAsStream("/nooir-guide-ref.txt")
        ?.bufferedReader()?.use{it.readText().trim()}
        ?: error("Missing bundled guide reference")
    require(ref.matches(Regex("v[0-9]+[.][0-9]+[.][0-9]+")) || ref.matches(Regex("[0-9a-f]{40}")))
    return ref
}

@Composable
internal fun DesktopGuideLink(guide:DesktopGuide,label:String="Help ↗",enabled:Boolean=true) {
    val scope=rememberCoroutineScope()
    var error by remember(guide){mutableStateOf(false)}
    Column {
        Text(label,color=if(enabled)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            style=MaterialTheme.typography.bodySmall.copy(textDecoration=TextDecoration.Underline),
            modifier=Modifier.clickable(enabled=enabled,role=Role.Button,onClickLabel="Open "+label){
                scope.launch{
                    try{
                        withContext(Dispatchers.IO){java.awt.Desktop.getDesktop().browse(java.net.URI(guide.url))}
                        error=false
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){error=true}
                }
            }.padding(vertical=4.dp,horizontal=4.dp))
        if(error)Text("Browser unavailable. See "+guide.page+" in the project guides.",style=MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun DesktopHelpLabel(label:String,guide:DesktopGuide,help:String="Help ↗",enabled:Boolean=true) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
        Text(label,Modifier.weight(1f))
        DesktopGuideLink(guide,help,enabled)
    }
}

@Composable
internal fun DesktopOutputHelp(raw:String,extension:String,target:File?,web:Boolean=false,enabled:Boolean=true) {
    val folder=remember{desktopOutputFolder()}
    Column {
        Text("Type a name (e.g. Conan or Conan."+extension+"), or Browse to choose another folder. The extension is added automatically if omitted.",style=MaterialTheme.typography.bodySmall)
        Text(if(target!=null)"Will save to: "+target.absolutePath else "Default folder: "+folder.absolutePath,style=MaterialTheme.typography.bodySmall)
        if(raw.isNotBlank() && target==null)Text("Use a new name with the selected extension in an existing folder. Existing files are not overwritten.",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        DesktopGuideLink(if(web)DesktopGuide.WEB else DesktopGuide.OUTPUT,"Filename & export guide ↗",enabled)
    }
}

/** An owned native Windows file dialog, scheduled on AWT rather than opened
 * inline in the Compose click handler. Cancel never changes the current path.
 * Capture the active owner before posting so it cannot appear behind the modal.
 */
internal fun chooseDesktopBookFile(save:Boolean,suggested:String,extensions:Set<String>,done:(File?,String?)->Unit) {
    val owner=java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
    java.awt.EventQueue.invokeLater {
        var dialog:java.awt.FileDialog?=null
        try {
            val mode=if(save)java.awt.FileDialog.SAVE else java.awt.FileDialog.LOAD
            val title=if(save)"Choose output file" else "Choose finished book"
            val picker=when(owner){
                is java.awt.Dialog->java.awt.FileDialog(owner,title,mode)
                is java.awt.Frame->java.awt.FileDialog(owner,title,mode)
                else->error("No active Nooir window. Close and reopen this tool.")
            }
            dialog=picker
            picker.directory=desktopOutputFolder().absolutePath
            if(suggested.isNotBlank())picker.file=suggested
            picker.filenameFilter=java.io.FilenameFilter{_,name->name.substringAfterLast('.',"").lowercase() in extensions}
            picker.isVisible=true
            val name=picker.file
            val dir=picker.directory
            val selected=if(name!=null && dir!=null)File(dir,name).absoluteFile else null
            val file=if(save && selected!=null && selected.extension.isEmpty() && extensions.size==1)
                File(selected.parentFile,selected.name+"."+extensions.single()) else selected
            val valid=file==null || (file.extension.lowercase() in extensions &&
                (if(save)!file.exists() && file.parentFile?.isDirectory==true else file.isFile))
            if(valid)done(file,null)
            else done(null,if(save)"Choose a new file with the selected extension in an existing folder." else "Choose an existing supported book.")
        }catch(e:Exception){done(null,(e.message?:"File chooser unavailable").take(200))}
        finally{dialog?.dispose()}
    }
}

/** Initial native export slice. Shares the exact existing converter and options token. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComposeExport(client:SuwayomiClient, card: SuwayomiMangaCard, chapters: List<SuwayomiChapter>, close: () -> Unit) {
    var device by remember { mutableStateOf(NooirDeviceProfiles.builtins.first()) }
    var format by remember { mutableStateOf(ExportFormat.XTC) }
    val defaults=rememberMangaDefaults() ?: return
    var options by remember { mutableStateOf(defaults.options) }
    var compression by remember { mutableStateOf(SmartArchiveCompression.Mode.ORIGINAL) }
    val compressionLabels = linkedMapOf(
        SmartArchiveCompression.Mode.ORIGINAL to "Original",
        SmartArchiveCompression.Mode.HIGH to "High Quality",
        SmartArchiveCompression.Mode.BALANCED to "Balanced",
        SmartArchiveCompression.Mode.SMALL to "Small File",
    )
    fun effectiveCompression() = if (!options.epubColor && format in setOf(ExportFormat.CBZ,ExportFormat.EPUB,ExportFormat.EPUB2))
        compression else SmartArchiveCompression.Mode.ORIGINAL
    var allowDownload by remember { mutableStateOf(false) }
    var outputText by remember { mutableStateOf("") }
    val output = remember(outputText, format) {
        resolveDesktopOutput(outputText,format.extension)
    }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var pickingOutput by remember { mutableStateOf(false) }
    var finishedBook by remember { mutableStateOf<File?>(null) }
    var showPreview by remember { mutableStateOf(false) }
    var sendApproval by remember{mutableStateOf(false)}
    LaunchedEffect(Unit) {
        // Opt-in CI diagnostic only: no title, source IDs or user paths.
        if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") {
            println("QA_EXPORT_DIALOG chapters=${chapters.size}")
        }
    }
    LaunchedEffect(output != null) {
        if (output != null && System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") println("QA_OUTPUT_READY")
    }
    val qaCapture = System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1"
    val qaPathFocus = remember { FocusRequester() }
    val qaExportFocus = remember { FocusRequester() }
    val qaPreviewFocus = remember { FocusRequester() }
    val operations = LocalOperations.current
    val sessionConversions = LocalSessionConversions.current
    val scope = rememberCoroutineScope()
    val missing = chapters.count { !it.downloaded }
    val valid = chapters.isNotEmpty() && chapters.size <= 500 && (missing == 0 || allowDownload)
    if(sendApproval && output!=null)ComposeConvertSendApproval(output,{sendApproval=false}){dest->
        val target=output
        val args=arrayOf("--mode","export","--manga-id",card.id.toString(),"--chapters",chapters.joinToString(","){it.id.toString()},"--format",format.name,"--device",device.id,"--output",target.absolutePath,"--options-token",options.token(),"--compression",effectiveCompression().name,"--download-missing",allowDownload.toString())
        sessionConversions.submitWithTransfer(target,card.title,dest::send){runComposeExport(args,target)}
        sendApproval=false;close()
    }
    BasicAlertDialog(onDismissRequest = { if (!busy && !pickingOutput) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(0.85f)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Export manga", style = MaterialTheme.typography.headlineSmall)
                if (showPreview && finishedBook != null) {
                    ConvertedBookPreview(finishedBook!!) { showPreview = false }
                } else {
            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium)
                Text("${chapters.size} chapters selected · $missing not downloaded")
                Text("Device", style = MaterialTheme.typography.titleSmall)
                ComposeDeviceChoice(device,!busy) { chosen ->
                    device = chosen
                    if (!device.accepts(format)) format = device.autoFormat
                    outputText = ""
                }
                DesktopHelpLabel("Output format",DesktopGuide.FORMATS,"Compare formats ↗",!busy)
                ExportChoice(format.name, ExportFormat.entries.filter { it != ExportFormat.AUTO && device.accepts(it) }.map { it.name }, !busy) {
                    format = ExportFormat.valueOf(it); outputText = ""
                }
                if(device.xteinkWifi && valid && output!=null)OutlinedButton(onClick={sendApproval=true},enabled=!busy){Text("Convert & send to Device")}
                MangaPreferenceActions(options,!busy,defaults.warning) { options = it }
                ComposeMangaSettings(options,format,!busy) { options = it }
                if (format in setOf(ExportFormat.CBZ,ExportFormat.EPUB,ExportFormat.EPUB2)) {
                    Text("Compression (experimental)",style=MaterialTheme.typography.titleMedium)
                    if (options.epubColor) {
                        Text("Color compression is not yet qualified; Original output is retained.",style=MaterialTheme.typography.bodySmall)
                    } else {
                        ExportChoice(compressionLabels.getValue(compression),compressionLabels.values.toList(),!busy) { label ->
                            compression=compressionLabels.entries.first { it.value==label }.key
                        }
                        Text("Keeps resolution and layout; chooses smaller images only when quality checks pass.",style=MaterialTheme.typography.bodySmall)
                    }
                }
                ComposeLiveSample(device.id,format,options,!busy,client=client,mangaId=card.id,chapters=chapters){id,f,o->
                    if(device.id!=id||format!=f)outputText=""
                    device=NooirDeviceProfiles.forId(id);format=f;options=o
                }
                if (missing > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(allowDownload, { allowDownload = it }, enabled = !busy)
                    Text("Download selected missing chapters")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                // Test-only keyboard focus observation; actual text entry is still
                // performed by the native UI driver. No path or click is injected.
                LaunchedEffect(qaCapture) {
                    if (qaCapture) {
                        kotlinx.coroutines.delay(500)
                        qaPathFocus.requestFocus()
                    }
                }
                OutlinedTextField(value = outputText, onValueChange = { outputText = it },
                    modifier = Modifier.weight(1f).then(if (qaCapture)
                        Modifier.focusRequester(qaPathFocus).onFocusChanged {
                            if (it.isFocused) println("QA_EXPORT_PATH_FOCUSED")
                        } else Modifier), enabled = !busy, singleLine = true,
                    label = { Text("Output name or path (.${format.extension})") }, placeholder={Text("Conan")})
                OutlinedButton(onClick = {
                    pickingOutput=true
                    chooseDesktopBookFile(true,"manga.${format.extension}",setOf(format.extension.lowercase())) { file,error->
                        pickingOutput=false
                        if(file!=null){outputText=file.absolutePath;result=null}
                        if(error!=null)result=error
                    }
                }, enabled = !busy && !pickingOutput) { Text(if(pickingOutput)"Choosing…" else "Browse") }
            }
            DesktopOutputHelp(outputText,format.extension,output,enabled=!busy&&!pickingOutput)
            Box(Modifier.fillMaxWidth().height(40.dp)) {
                if (busy) Column {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Exporting… keep this window open.", style = MaterialTheme.typography.bodySmall)
                } else Text(result ?: when {
                    pickingOutput -> "Choose the destination in the file dialog, or cancel to return."
                    chapters.isEmpty() -> "Select at least one chapter."
                    chapters.size>500 -> "Choose at most 500 chapters."
                    missing>0 && !allowDownload -> "Enable Download selected missing chapters, or select downloaded chapters."
                    output==null -> "Enter a new filename or choose an output location."
                    sessionConversions.active -> "Another conversion is running. Queue & close to run this one next."
                    else -> "Ready to export or queue."
                }, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LaunchedEffect(qaCapture, output != null, busy, finishedBook != null, valid, sessionConversions.active) {
                if (qaCapture && !busy) {
                    kotlinx.coroutines.delay(300)
                    if (finishedBook != null) qaPreviewFocus.requestFocus()
                    else if (output != null && valid && !sessionConversions.active) qaExportFocus.requestFocus()
                }
            }
            TextButton(onClick = { showPreview = true }, enabled = !busy && finishedBook != null,
                modifier = if (qaCapture) Modifier.focusRequester(qaPreviewFocus).onFocusChanged {
                    if (it.isFocused) println("QA_EXPORT_PREVIEW_FOCUSED")
                } else Modifier) { Text("Preview converted book") }
            Spacer(Modifier.weight(1f))
            if(System.getenv("NOOIR_COMPOSE_QA_CAPTURE")!="1") TextButton(enabled=!busy && !pickingOutput && valid && output!=null,onClick={
                val target=output ?: return@TextButton
                val args=arrayOf("--mode","export","--manga-id",card.id.toString(),
                    "--chapters",chapters.joinToString(","){it.id.toString()},"--format",format.name,
                    "--device",device.id,"--output",target.absolutePath,"--options-token",options.token(),
                    "--compression",effectiveCompression().name,"--download-missing",allowDownload.toString())
                try {
                    sessionConversions.submit(target,card.title){runComposeExport(args,target)}
                    close()
                }catch(e:Exception){result=e.message ?: "Unable to queue export"}
            }){Text("Queue & close")}
            TextButton(onClick = close, enabled = !busy && !pickingOutput) { Text("Close") }
            Button(enabled = !busy && !pickingOutput && !sessionConversions.active && valid && output != null,
                modifier = if (qaCapture) Modifier.focusRequester(qaExportFocus).onFocusChanged {
                    if (it.isFocused) println("QA_EXPORT_ACTION_FOCUSED")
                } else Modifier, onClick = {
                val target = output ?: return@Button
                val args = arrayOf("--mode", "export", "--manga-id", card.id.toString(),
                    "--chapters", chapters.joinToString(",") { it.id.toString() }, "--format", format.name,
                    "--device", device.id, "--output", target.absolutePath, "--options-token", options.token(),
                    "--compression", effectiveCompression().name, "--download-missing", allowDownload.toString())
                busy = true
                result = null
                finishedBook = null
                scope.launchProtected(operations) {
                    try {
                        withContext(Dispatchers.IO) {
                            runComposeExport(args, target)
                        }
                        result = "Exported: ${target.name}"
                        finishedBook = target.takeIf { it.extension.lowercase() in setOf("xtc", "xtch") }
                        outputText = ""
                        if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") println("QA_EXPORT_COMPLETE")
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        result = "Export failed. Check the selected chapters, output and local server before retrying."
                    } finally { busy = false }
                }
            }) { Text("Export") }
            }
                }
            }
        }
    }
}

private data class DecodedFrame(val count: Int, val image: ImageBitmap)

@Composable
internal fun ConvertedBookPreview(file: File, back: () -> Unit) {
    var page by remember(file) { mutableStateOf(0) }
    var frame by remember(file, page) { mutableStateOf<DecodedFrame?>(null) }
    var failed by remember(file, page) { mutableStateOf(false) }
    LaunchedEffect(file, page) {
        try {
            frame = withContext(Dispatchers.IO) {
                val book = XtcBookPreview(file)
                val png = GrayscalePng.encode(book.page(page))
                val decoded = png.inputStream().use { ImageIO.read(it) } ?: error("Cannot decode exported page")
                DecodedFrame(book.pageCount, decoded.toComposeImageBitmap())
            }
            if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") println("QA_CONVERTED_FRAME page=${page + 1} count=${frame?.count}")
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failed = true }
    }
    var sendOpen by remember(file) { mutableStateOf(false) }
    val previewFocus=remember{FocusRequester()}
    LaunchedEffect(file,sendOpen){if(!sendOpen)previewFocus.requestFocus()}
    Column(Modifier.fillMaxWidth().focusRequester(previewFocus).onPreviewKeyEvent{event->
        if(event.type!=KeyEventType.KeyUp || sendOpen || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) false
        else if(event.key==Key.Escape){back();true}
        else {
            val count=frame?.count
            val target=if(count==null)null else when(event.key){
                Key.DirectionRight,Key.PageDown->(page+1).coerceAtMost(count-1)
                Key.DirectionLeft,Key.PageUp->(page-1).coerceAtLeast(0)
                Key.MoveHome->0
                Key.MoveEnd->count-1
                Key.Spacebar->if(event.isShiftPressed)(page-1).coerceAtLeast(0) else (page+1).coerceAtMost(count-1)
                else->null
            }
            if(target!=null){page=target;true}else false
        }
    }.focusable(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(file.name, style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment=Alignment.CenterVertically){Text("Actual converted output", style = MaterialTheme.typography.labelMedium);DesktopGuideLink(DesktopGuide.INSPECT,"Inspector guide ↗")}
        Box(Modifier.fillMaxWidth().height(390.dp), contentAlignment = Alignment.Center) {
            val current = frame
            when {
                failed -> Text("Unable to decode this page. The exported file has not been modified.")
                current == null -> CircularProgressIndicator()
                else -> Image(current.image, contentDescription = "Converted page ${page + 1}",
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { page-- }, enabled = frame != null && page > 0) { Text("Previous") }
            Text("${page + 1} / ${frame?.count ?: "…"}")
            TextButton(onClick = { page++ }, enabled = frame?.let { page + 1 < it.count } == true) { Text("Next") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = back) { Text("Back to export") }
            TextButton(onClick = { sendOpen = true }) { Text("Send to Device") }
        }
        if (sendOpen) ComposeReaderTransferHub(initialFile = file) { sendOpen = false }
    }
}


@Composable
internal fun ExportChoice(value: String, choices: List<String>, enabled: Boolean, select: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) { Text(value) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { item ->
                DropdownMenuItem(text = { Text(item) }, onClick = { expanded = false; select(item) })
            }
        }
    }
}

/** Shared production entry point; the QA fixture exercises this exact function. */
internal fun runComposeExport(args: Array<String>, target: File) {
    require(target.isAbsolute && target.parentFile.isDirectory && !target.exists()) { "Choose a new output file in an existing folder" }
    SuwayomiToNooir.main(args)
    check(target.isFile && target.length() > 0) { "No output created" }
}
