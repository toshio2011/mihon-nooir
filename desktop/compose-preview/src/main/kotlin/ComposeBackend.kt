package dev.nooir.desktop.compose

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nooir.desktop.storage.DesktopDataHome
import dev.nooir.desktop.suwayomi.OfficialSuwayomiCache
import dev.nooir.desktop.suwayomi.SuwayomiClient
import dev.nooir.desktop.suwayomi.SuwayomiProcessManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

internal sealed interface BackendState {
    data object Checking : BackendState
    data class Ready(val owned: Boolean) : BackendState
    data object SetupRequired : BackendState
    data class Unavailable(val explanation: String) : BackendState
}

/** Reuses the verified pinned backend and existing data root; never takes ownership
 * of an already-bound service. Download is separate from automatic cached startup. */
internal class ComposeBackendSession : Closeable {
    // Candidate-only opt-in, never replace the official cache or trust pin.
    // A dedicated explicitly configured data directory is mandatory for QA.
    private val patchedQa = System.getenv("MIHONNOOIR_PATCHED_BACKEND_QA") == "1"
    private val qaDigest = "a6dbea658c7d8f8a0a386083ccf06ea2f3410ce099d6b444eb063eec24f591ee"
    init {
        if (patchedQa) require(!System.getenv(DesktopDataHome.ENV_NAME).isNullOrBlank()) {
            "Patched backend QA requires a dedicated explicit data directory"
        }
    }
    private val manager = SuwayomiProcessManager(
        javaExecutable = backendJava(),
        expectedJarSha256 = if (patchedQa) qaDigest else SuwayomiProcessManager.OFFICIAL_JAR_SHA256,
    )

    // jpackage can strip native launch commands from its UI runtime.
    // The portable Windows image includes a sibling, full Java 21 runtime.
    private fun backendJava(): java.nio.file.Path {
        val home = java.nio.file.Path.of(System.getProperty("java.home")).toAbsolutePath().normalize()
        val windows = System.getProperty("os.name").startsWith("Windows")
        val name = if (windows) "java.exe" else "java"
        val own = home.resolve("bin").resolve(name)
        if (windows && home.fileName.toString() == "runtime") {
            val bundled = home.parent.resolve("backend-java").resolve("bin").resolve(name)
            if (java.nio.file.Files.isRegularFile(bundled)) return bundled
        }
        return own
    }
    private val cache = if (patchedQa) OfficialSuwayomiCache(
        directory = DesktopDataHome.root().resolve("server-cache").resolve("nooir-owned-upload-qa"),
        expectedDigest = qaDigest,
    ) else OfficialSuwayomiCache()
    val isPatchedQa: Boolean get() = patchedQa
    private val closed = AtomicBoolean(false)
    fun connectOrStartCached(): BackendState {
        check(!closed.get())
        if (SuwayomiProcessManager.portOccupied(SuwayomiProcessManager.DEFAULT_PORT)) {
            if (patchedQa && !manager.running) return BackendState.Unavailable("QA requires an unoccupied loopback port; no existing service will be used.")
            return if (runCatching { SuwayomiClient().library(0, 1) }.isSuccess) {
                BackendState.Ready(manager.running)
            } else BackendState.Unavailable("Port 4567 is occupied, but the local library API is unavailable. MihonNooir will not terminate that service.")
        }
        val jar = cache.cachedOrNull() ?: return BackendState.SetupRequired
        check(!closed.get())
        manager.start(jar)
        return BackendState.Ready(true)
    }

    /** Must only be called following explicit first-time setup confirmation. */
    fun downloadAndStart(): BackendState {
        check(!closed.get())
        if (SuwayomiProcessManager.portOccupied(SuwayomiProcessManager.DEFAULT_PORT)) return connectOrStartCached()
        require(!patchedQa) { "QA backend must be preseeded with the exact verified diagnostic JAR" }
        cache.obtain()
        check(!closed.get())
        return connectOrStartCached()
    }

    override fun close() {
        closed.set(true)
        manager.close()
    }
}

@Composable
internal fun ComposeBackendSetup(session: ComposeBackendSession, state: BackendState,
                                 update: (BackendState) -> Unit, retry: () -> Unit) {
    val operations = LocalOperations.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text("MihonNooir", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(16.dp))
        when (state) {
            BackendState.Checking -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Preparing your library…")
            }
            BackendState.SetupRequired -> {
                Text("Set up your reading service", style = MaterialTheme.typography.titleLarge)
                if (session.isPatchedQa) {
                    Text("QA only: seed the dedicated cache with the verified patched diagnostic server. No download is available in this mode.")
                } else Text("First-time setup downloads the pinned official Suwayomi server. Once verified and cached, it can start automatically.")
                Text("Existing library data remains in the configured data folder.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                if (!session.isPatchedQa) Button(onClick = { confirm = true }) { Text("Set up MihonNooir") }
                TextButton(onClick = retry) { Text("Connect to existing service") }
            }
            is BackendState.Unavailable -> {
                Text(state.explanation, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(onClick = retry) { Text("Retry connection") }
            }
            is BackendState.Ready -> Unit
        }
    }
    if (confirm && !session.isPatchedQa) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Download reading service?") },
        text = {
            Text("Download official Suwayomi ${SuwayomiProcessManager.PINNED_VERSION} from GitHub and verify its pinned SHA-256 before starting it. The backend listens only on localhost. No extensions are installed automatically. Existing data is not moved or deleted.")
        },
        confirmButton = { Button(onClick = {
            confirm = false
            update(BackendState.Checking)
            scope.launchProtected(operations) {
                try { update(withContext(Dispatchers.IO) { session.downloadAndStart() }) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { update(BackendState.Unavailable("Setup failed. Check the official server cache, network and local service before retrying.")) }
            }
        }) { Text("Download & start") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}
