package dev.nooir.mangabridge

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import dev.nooir.bridge.QuantizedPage
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nooir.bridge.ExportFormat
import dev.nooir.bridge.SmartArchiveCompression
import dev.nooir.bridge.NooirDeviceProfiles

/** Lightweight settings dialog; always preserves Mihon's original downloads. */
@Composable
fun NooirExportDialog(
    mangaTitle: String,
    selectedChapterCount: Int,
    onlineSource: Boolean,
    previewSourceUri: Uri? = null,
    onDismiss: () -> Unit,
    onSave: (ExportFormat, String, Boolean, MangaConversionOptions, SmartArchiveCompression.Mode) -> Unit,
    onSend: (ExportFormat, String, String, String, Boolean, MangaConversionOptions, String, SmartArchiveCompression.Mode) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("manganooir_export", Context.MODE_PRIVATE) }
    var selectedFormat by remember {
        mutableStateOf(runCatching { ExportFormat.valueOf(prefs.getString("format", "AUTO")!!) }
            .getOrDefault(ExportFormat.AUTO))
    }
    var device by remember { mutableStateOf(prefs.getString("device", "X4") ?: "X4") }
    var host by remember { mutableStateOf(prefs.getString("host", "crosspoint.local") ?: "crosspoint.local") }
    var destination by remember { mutableStateOf(prefs.getString("destination", "/Books") ?: "/Books") }
    var quickExport by remember { mutableStateOf(false) }
    var outputName by remember(mangaTitle) { mutableStateOf(mangaTitle) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }
    var showActualBinaryPreview by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableStateOf(0) }
    var chosenPreviewUri by remember { mutableStateOf<Uri?>(null) }
    var previewFrameLimit by remember { mutableStateOf(24) }
    var previewRefresh by remember { mutableStateOf(0) }
    val previewPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            chosenPreviewUri = uri
            showPreview = true
            previewIndex = 0
            previewFrameLimit = 24
        }
    }
    val activePreviewUri = chosenPreviewUri ?: previewSourceUri
    var previewSourceIndex by remember(activePreviewUri){mutableStateOf(0)}
    var options by remember { mutableStateOf(MangaConversionOptions.load(prefs)) }
    var compression by remember {
        mutableStateOf(SmartArchiveCompression.Mode.values().firstOrNull {
            it.name == prefs.getString("manga_archive_compression", null)
        } ?: SmartArchiveCompression.Mode.ORIGINAL)
    }
    var compressionExpanded by remember { mutableStateOf(false) }
    val compressionLabels = linkedMapOf(
        SmartArchiveCompression.Mode.ORIGINAL to "Original",
        SmartArchiveCompression.Mode.HIGH to "High Quality",
        SmartArchiveCompression.Mode.BALANCED to "Balanced",
        SmartArchiveCompression.Mode.SMALL to "Small File",
    )
    fun effectiveCompression() = if (!options.epubColor &&
        selectedFormat.resolved(device) in setOf(ExportFormat.CBZ, ExportFormat.EPUB, ExportFormat.EPUB2))
        compression else SmartArchiveCompression.Mode.ORIGINAL
    val diagnosticsFile = PanelDiagnosticArchive.latestFile(context)
    var diagnosticsSaveStatus by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val diagnosticsPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            diagnosticsSaveStatus = "Saving diagnostic ZIP…"
            diagnosticsSaveStatus = withContext(Dispatchers.IO) {
                runCatching {
                    check(diagnosticsFile.isFile && diagnosticsFile.length() > 0L) {
                        "No completed panel diagnostics found"
                    }
                    context.contentResolver.openOutputStream(uri, "w")?.use { output ->
                        diagnosticsFile.inputStream().use { input ->
                            input.copyTo(output, 64 * 1024)
                        }
                    } ?: error("Cannot create selected diagnostic file")
                    "Diagnostic ZIP saved. It contains manga images; review before sharing."
                }.getOrElse { "Could not save ZIP: " + it.message.orEmpty().take(120) }
            }
        }
    }

    fun saveSettings() {
        prefs.edit()
            .putString("format", selectedFormat.name)
            .putString("device", device)
            .putString("host", host.trim())
            .putString("destination", destination.trim())
            .putString("manga_archive_compression", compression.name)
            .apply()
        // Diagnostics may contain copyrighted pages. Do not leave the capture
        // toggle enabled for the user's next ordinary export: the current
        // work request still receives the explicitly chosen options below.
        options.copy(panelDiagnostics = false).save(prefs)
    }
    val canExport = !quickExport || (onlineSource && selectedChapterCount >= 1)
    val profile = NooirDeviceProfiles.forId(device)
    val canSend = canExport && profile.xteinkWifi && outputName.isNotBlank() && host.trim().isNotEmpty() &&
        destination.trim().startsWith("/") && !destination.contains("..")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export to e-reader") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Manga: $mangaTitle")
                NooirDevicePicker(device) { id ->
                    device = id
                    if (!NooirDeviceProfiles.forId(id).accepts(selectedFormat)) selectedFormat = ExportFormat.AUTO
                }
                Text("Chapter source")
                Row {
                    Checkbox(checked = quickExport, enabled = onlineSource, onCheckedChange = { quickExport = it })
                    TextButton(enabled = onlineSource, onClick = { quickExport = !quickExport }) {
                        Text("Quick Export · fetch missing pages")
                    }
                }
                Text(
                    if (!onlineSource) "Quick Export requires an online manga source."
                    else if (quickExport) "Select any number of chapters first, even a whole volume. MihonNooir fetches and converts one chapter at a time, cleaning temporary images after each."
                    else "Use Mihon's permanent downloads. If no chapters are selected, all downloaded chapters are exported."
                )
                if (quickExport) Text("Selected chapters: $selectedChapterCount")
                Text("Output format")
                ExportFormat.entries.filter(profile::accepts).forEach { choice ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        RadioButton(
                            selected = selectedFormat == choice,
                            onClick = { selectedFormat = choice },
                        )
                        TextButton(onClick = { selectedFormat = choice }) {
                            Text(choice.label)
                        }
                    }
                }
                TextButton(onClick = { showAdvanced = !showAdvanced }) {
                    Text(if (showAdvanced) "Hide advanced conversion" else "More conversion settings")
                }
                if (showAdvanced) MangaConversionSettings(options, selectedFormat.resolved(device), onChange = { updated ->
                    options = updated
                    previewIndex = 0
                })
                if (showAdvanced && selectedFormat.resolved(device) in setOf(ExportFormat.CBZ, ExportFormat.EPUB, ExportFormat.EPUB2)) {
                    Text("Compression (experimental)")
                    if (options.epubColor) {
                        Text("Original output retained for color until color compression is verified.")
                    } else {
                        androidx.compose.foundation.layout.Box {
                            TextButton(onClick = { compressionExpanded = true }) {
                                Text(compressionLabels.getValue(compression) + " ▾")
                            }
                            DropdownMenu(expanded = compressionExpanded, onDismissRequest = { compressionExpanded = false }) {
                                compressionLabels.forEach { (mode, label) ->
                                    DropdownMenuItem(text = { Text(label) }, onClick = {
                                        compression = mode
                                        compressionExpanded = false
                                    })
                                }
                            }
                        }
                        Text("Keeps resolution and layout. Smaller images are chosen only when quality checks pass.")
                    }
                }
                if (diagnosticsFile.isFile && diagnosticsFile.length() > 0L) {
                    TextButton(onClick = { diagnosticsPicker.launch("MihonNooir-panel-diagnostics.zip") }) {
                        Text("Save latest panel diagnostics ZIP")
                    }
                    Text("Last diagnostic ZIP created: " +
                        java.text.DateFormat.getDateTimeInstance().format(
                            java.util.Date(diagnosticsFile.lastModified())) +
                        ". Stored privately; no automatic sharing or upload.")
                }
                if (diagnosticsSaveStatus.isNotBlank()) Text(diagnosticsSaveStatus)
                TextButton(onClick = { showActualBinaryPreview = true }) {
                    Text("Inspect an exported XTC / XTCH file")
                }
                Text("Live preview shows the selected source page and its converted screens. Inspect exported file verifies the actual saved 1-bit/2-bit page data.")
                TextButton(onClick = { previewPicker.launch(arrayOf("image/*", "application/zip", "application/x-cbz", "application/vnd.comicbook+zip")) }) {
                    Text("Choose manga image or CBZ for preview")
                }
                if (activePreviewUri != null) {
                    TextButton(onClick = { showPreview = !showPreview; previewIndex = 0 }) {
                        Text("Live preview")
                    }
                    if (showPreview) Dialog(onDismissRequest={showPreview=false},properties=DialogProperties(usePlatformDefaultWidth=false)) {
                        Surface(modifier=Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.surface) {
                        Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        var originalView by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={showPreview=false}){Text("‹ Back")}
                            Text("Live preview",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center){
                            TextButton(onClick={originalView=true},enabled=!originalView){Text("Original")}
                            TextButton(onClick={originalView=false},enabled=originalView){Text("Converted")}
                        }
                        val sourceCount by produceState<Result<Int>?>(null,activePreviewUri,previewRefresh){
                            value=null
                            value=withContext(Dispatchers.IO){
                                try { Result.success(AndroidPageSource(context).previewSourceCount(activePreviewUri){ensureActive()}) }
                                catch(e:CancellationException){throw e}
                                catch(e:Exception){Result.failure(e)}
                            }
                        }
                        val count=sourceCount?.getOrNull()
                        LaunchedEffect(count){
                            if(count!=null)previewSourceIndex=previewSourceIndex.coerceIn(0,count-1)
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                            TextButton(enabled=count!=null&&previewSourceIndex>0,onClick={previewSourceIndex--;previewIndex=0;previewFrameLimit=24}){Text("‹ Page")}
                            Text(if(count!=null)"Page ${previewSourceIndex+1} / $count" else if(sourceCount==null)"Counting pages…" else "Page count unavailable")
                            TextButton(enabled=count!=null&&previewSourceIndex<count-1,onClick={previewSourceIndex++;previewIndex=0;previewFrameLimit=24}){Text("Page ›")}
                        }
                        val original by produceState<Result<Bitmap>?>(null,activePreviewUri,previewSourceIndex,previewRefresh,originalView){
                            value=null
                            if(originalView){
                                value=withContext(Dispatchers.IO){
                                    try { Result.success(AndroidPageSource(context).previewOriginal(activePreviewUri,previewSourceIndex){ensureActive()}) }
                                    catch(e:CancellationException){throw e}
                                    catch(e:Exception){Result.failure(e)}
                                }
                            }
                        }
                        val originalBitmap=original?.getOrNull()
                        // ImageBitmap wraps the Android Bitmap. Compose may draw it after an effect
                        // is disposed, so displayed bitmaps must be reclaimed by GC, not recycle().
                        Text("Back to conversion settings to adjust; reopen preview to see the updated result.")
                        TextButton(onClick = { previewRefresh++; previewIndex = 0 }) {
                            Text("Refresh preview")
                        }
                        val actualFormat = selectedFormat.resolved(device)
                        val depth = if (actualFormat == ExportFormat.XTC) 1 else 2
                        val fixed = actualFormat == ExportFormat.XTC || actualFormat == ExportFormat.XTCH
                        val preview by produceState<Result<List<QuantizedPage>>?>(initialValue = null,
                            activePreviewUri, device, actualFormat, options, previewFrameLimit, previewRefresh, previewSourceIndex, originalView) {
                            value = null
                            if(!originalView)value = withContext(Dispatchers.IO) {
                                try {
                                    Result.success(AndroidPageSource(context).previewFirstPage(
                                        activePreviewUri, profile.width, profile.height,
                                        depth, options.copy(epubColor = false), fixed, maxFrames = previewFrameLimit, sourceIndex = previewSourceIndex,
                                        checkCancelled = { ensureActive() },
                                    ))
                                }catch(e:CancellationException){throw e}
                                catch(e:Exception){Result.failure(e)}
                            }
                        }
                        LaunchedEffect(activePreviewUri, device, actualFormat, options, previewRefresh, previewSourceIndex) {
                            previewIndex = 0
                        }
                        val frames = preview?.getOrNull()
                        val selectedFrame=if(originalView)null else frames?.let{it.getOrNull(previewIndex.coerceIn(0,(it.size-1).coerceAtLeast(0)))}
                        // Only materialize the currently visible screen as a display bitmap.
                        val displayBitmap by produceState<Bitmap?>(null,selectedFrame){
                            value=null
                            if(selectedFrame!=null){
                                value=withContext(Dispatchers.Default){
                                    val pixels=IntArray(selectedFrame.width*selectedFrame.height){i->
                                        val level=selectedFrame.levels[i].toInt() and 255
                                        val lum=if(selectedFrame.depth==1)level*255 else level*85
                                        Color.rgb(lum,lum,lum)
                                    }
                                    Bitmap.createBitmap(pixels,selectedFrame.width,selectedFrame.height,Bitmap.Config.ARGB_8888)
                                }
                            }
                        }
                        // Keep only the visible display bitmap in state; let rendering release old references.
                        if(originalView){
                            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                                if(originalBitmap!=null)Image(originalBitmap.asImageBitmap(),"Original manga page",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
                                else Text(if(original==null)"Loading original…" else "Unable to load original page.")
                            }
                        }else when {
                            preview == null -> Text("Rendering preview…")
                            preview?.isFailure == true -> Text("Preview failed: " +
                                (preview?.exceptionOrNull()?.message ?: "Unable to decode selected page"))
                            frames.isNullOrEmpty() -> Text("No readable preview frames.")
                            else -> {
                                val current = previewIndex.coerceIn(0, frames.lastIndex)
                                Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center){
                                    val bitmap=displayBitmap
                                    if(bitmap!=null)Image(
                                        bitmap=bitmap.asImageBitmap(),
                                        contentDescription="Converted selected page, screen ${current+1}",
                                        modifier=Modifier.fillMaxSize(),
                                        contentScale=ContentScale.Fit,
                                    )else Text("Loading screen…")
                                }
                                if (frames.size == previewFrameLimit && previewFrameLimit < 64) {
                                    TextButton(onClick = { previewFrameLimit = minOf(64, previewFrameLimit + 8) }) {
                                        Text("Show more preview screens")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    TextButton(enabled = current > 0, onClick = { previewIndex = current - 1 }) {
                                        Text("Previous screen")
                                    }
                                    Text("Screen ${current + 1} of ${frames.size}" +
                                        if (frames.size == previewFrameLimit) " (first $previewFrameLimit)" else "")
                                    TextButton(enabled = current < frames.lastIndex,
                                        onClick = { previewIndex = current + 1 }) {
                                        Text("Next screen")
                                    }
                                }
                            }
                        }
                        }
                        }
                    }
                } else {
                    Text("Choose a page image or CBZ above to test the conversion preview.")
                }
                Text(NooirDeviceProfiles.transferHint(device))
                if (profile.xteinkWifi) OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Device hostname or IP") },
                    singleLine = true,
                    supportingText = { Text("Use crosspoint.local or the IP shown on your reader") },
                )
                if (profile.xteinkWifi) OutlinedTextField(
                    value = destination,
                    onValueChange = { destination = it },
                    label = { Text("Destination folder") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it.take(70) },
                    label = { Text("Output filename (without extension)") },
                    singleLine = true,
                    supportingText = { Text("Change this name if the book already exists on the reader. The format extension is added automatically.") },
                )
                Text("MihonNooir checks the destination filename before converting. If it exists, this book fails safely and the next queued book continues.")
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(enabled = canExport, onClick = {
                    saveSettings()
                    onDismiss()
                    onSave(selectedFormat, device, quickExport, options, effectiveCompression())
                }) { Text("Save file") }
                Button(enabled = canSend, onClick = {
                    saveSettings()
                    onDismiss()
                    onSend(selectedFormat, device, host.trim(), destination.trim(), quickExport, options, outputName.trim(), effectiveCompression())
                }) { Text("Send to Device") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (showActualBinaryPreview) {
        NooirXtcBinaryPreviewDialog(onDismiss = { showActualBinaryPreview = false })
    }
}
