package dev.nooir.desktop.compose

import androidx.compose.foundation.Image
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
        File(outputText).takeIf { outputText.isNotBlank() && it.isAbsolute && it.extension.equals(format.extension, true) }
    }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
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
    BasicAlertDialog(onDismissRequest = { if (!busy) close() },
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
                Text("Output format", style = MaterialTheme.typography.titleSmall)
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
                    label = { Text("Output file (.${format.extension})") })
                OutlinedButton(onClick = {
                    val picker = JFileChooser().apply {
                        dialogTitle = "Choose export destination"
                        selectedFile = File("manga.${format.extension}")
                        fileFilter = javax.swing.filechooser.FileNameExtensionFilter(format.name, format.extension)
                    }
                    if (picker.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                        val f = picker.selectedFile
                        if (f.extension.equals(format.extension, true) && !f.exists() && f.absoluteFile.parentFile.isDirectory) {
                            outputText = f.absolutePath
                            result = null
                        } else {
                            outputText = ""
                            result = "Choose a new .${format.extension} file in an existing folder."
                        }
                    }
                }, enabled = !busy) { Text("Browse") }
            }
            Box(Modifier.fillMaxWidth().height(40.dp)) {
                if (busy) Column {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Exporting… keep this window open.", style = MaterialTheme.typography.bodySmall)
                } else Text(result ?: "Choose a new file in an existing folder.", style = MaterialTheme.typography.bodySmall, maxLines = 2)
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
            if(System.getenv("NOOIR_COMPOSE_QA_CAPTURE")!="1") TextButton(enabled=!busy && valid && output!=null,onClick={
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
            TextButton(onClick = close, enabled = !busy) { Text("Close") }
            Button(enabled = !busy && !sessionConversions.active && valid && output != null,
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
        Text("Actual converted output", style = MaterialTheme.typography.labelMedium)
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
