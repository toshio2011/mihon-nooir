package dev.nooir.desktop.compose

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import dev.nooir.desktop.ui.WindowsReleaseVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop

@Composable
internal fun ComposeUpdateDialog(currentVersion: String, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Check for a newer official Windows Compose release.") }
    var found by remember { mutableStateOf<ComposeUpdate?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("MihonNooir updates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Installed version: $currentVersion")
                Text(status)
                if (busy) LinearProgressIndicator()
                if (found != null) Text("Open the official release page for the matching Compose ZIP and checksum. Keep your data folder and current app until the update is verified. Automatic replacement is not enabled.")
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val update = found
                if (update != null) {
                    try {
                        require(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))
                        Desktop.getDesktop().browse(update.page)
                    } catch (_: Exception) { status = "Could not open the browser. Visit the official MihonNooir GitHub releases page." }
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
            }) { Text(if (found != null) "Open release" else "Check for updates") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Close") } }
    )
}
