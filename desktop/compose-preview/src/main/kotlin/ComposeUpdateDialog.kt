package dev.nooir.desktop.compose

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import dev.nooir.desktop.ui.WindowsReleaseVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.nio.file.Path
import javax.swing.JFileChooser

@Composable
internal fun ComposeUpdateDialog(currentVersion: String, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Check for a newer official Windows Compose release.") }
    var found by remember { mutableStateOf<ComposeUpdate?>(null) }
    var saved by remember { mutableStateOf<Path?>(null) }
    var progress by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("MihonNooir updates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Installed version: $currentVersion")
                Text(status)
                if (busy) {
                    val value = progress
                    if (value == null) LinearProgressIndicator()
                    else { LinearProgressIndicator(progress = { value / 100f }); Text("$value%") }
                }
                if (saved != null) Text("Close MihonNooir when ready, extract the verified archive into a new folder, and launch it. Keep the existing app and data folder until verified. No files were replaced or executed.")
                else if (found != null) Text("Download the official portable ZIP, check its SHA-256, and save it to a folder you choose. The current app and library stay untouched.")
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val update = found
                val file = saved
                if (file != null) {
                    try {
                        require(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
                        Desktop.getDesktop().open(file.parent.toFile())
                    } catch (_: Exception) { status = "Saved at: $file" }
                } else if (update != null) {
                    val chooser = JFileChooser().apply {
                        dialogTitle = "Choose update download folder"
                        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    }
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        val dest = chooser.selectedFile.toPath().resolve(ComposeUpdateDownload.filename(update))
                        busy = true; progress = 0; status = "Downloading and verifying update…"
                        scope.launch {
                            try {
                                saved = withContext(Dispatchers.IO) {
                                    val job = kotlinx.coroutines.currentCoroutineContext()
                                    ComposeUpdateDownload.download(update,dest) {
                                        job.ensureActive()
                                        progress = it
                                    }
                                }
                                status = "Verified download saved: " + saved
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { status = "Download or verification failed. No existing file was replaced. Retry or open the official release." }
                            finally { busy = false; progress = null }
                        }
                    }
                } else {
                    busy = true
                    scope.launch {
                        try {
                            val version = requireNotNull(WindowsReleaseVersion.parse(currentVersion))
                            found = withContext(Dispatchers.IO) { ComposeWindowsUpdates.check(version) }
                            status = found?.let { "Version " + it.version + " is available." }
                                ?: "No newer compatible official Windows Compose package found."
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = "Unable to check for updates. Please retry." }
                        finally { busy = false }
                    }
                }
            }) { Text(if (saved != null) "Open folder" else if (found != null) "Download update" else "Check for updates") }
        },
        dismissButton = {
            Row {
                val update = found
                if (update != null) TextButton(enabled = !busy, onClick = {
                    try { Desktop.getDesktop().browse(update.page) }
                    catch (_: Exception) { status = "Visit the official MihonNooir GitHub releases page." }
                }) { Text("Release page") }
                TextButton(enabled = !busy, onClick = onClose) { Text("Close") }
            }
        }
    )
}
