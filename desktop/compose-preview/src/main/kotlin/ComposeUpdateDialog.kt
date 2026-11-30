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
    LaunchedEffect(Unit) {
        if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") println("QA_WINDOWS_UPDATE_DIALOG_OPEN")
    }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Check for a newer official Windows Compose release.") }
    var found by remember { mutableStateOf<ComposeUpdate?>(null) }
    var saved by remember { mutableStateOf<ComposeUpdateDownload.VerifiedArchive?>(null) }
    var installed by remember { mutableStateOf<Path?>(null) }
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
                if (installed != null) Text("The new portable app is ready in its own folder. Close this version before launching the new one. Keep the original app and the same data-folder setting. Nothing has been overwritten or executed.")
                else if (saved != null) Text("Install side by side to a new folder. Your existing app and library will not be changed.")
                else if (found != null) Text("Download the official portable ZIP, check its SHA-256, and save it to a folder you choose. The current app and library stay untouched.")
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val update = found
                val file = saved
                val ready = installed
                if (ready != null) {
                    try {
                        require(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
                        Desktop.getDesktop().open(ready.toFile())
                    } catch (_: Exception) { status = "New app folder: $ready" }
                } else if (file != null && update != null) {
                    val chooser = JFileChooser().apply {
                        dialogTitle = "Choose parent folder for the new portable application"
                        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    }
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        val dest = chooser.selectedFile.toPath().resolve("MihonNooir-Compose-Windows-" + update.version)
                        busy = true; progress = 0; status = "Preparing verified portable update…"
                        scope.launch {
                            try {
                                installed = withContext(Dispatchers.IO) {
                                    val job = kotlinx.coroutines.currentCoroutineContext()
                                    ComposePortableInstall.prepare(file.path,file.sha256,dest) {
                                        job.ensureActive()
                                        progress = it
                                    }
                                }
                                status = "New app prepared: " + installed
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { status = "Could not prepare update. Existing app and data were not replaced." }
                            finally { busy = false; progress = null }
                        }
                    }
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
                                status = "Verified download saved: " + saved?.path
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
            }) { Text(if (installed != null) "Open new app folder" else if (saved != null) "Install side by side" else if (found != null) "Download update" else "Check for updates") }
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
