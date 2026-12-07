package dev.nooir.desktop.compose

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
    init {
        if (patchedQa) validateIsolatedBackendQaRoot(
            System.getenv(DesktopDataHome.ENV_NAME),
            System.getProperty("user.home") ?: error("Missing home directory"),
        )
    }
    // A build-time resource is required for isolated repaired-backend mode.
    // Environment variables and adjacent provenance files cannot select the digest.
    private val qaDigest = if (patchedQa) {
        parseEmbeddedQaBackendDigest(ComposeBackendSession::class.java
            .getResourceAsStream("/nooir-qa-backend.sha256")?.use { it.readNBytes(65) })
    } else null
    private val manager = SuwayomiProcessManager(
        javaExecutable = backendJava(),
        expectedJarSha256 = if (patchedQa) requireNotNull(qaDigest) else SuwayomiProcessManager.OFFICIAL_JAR_SHA256,
        gracefulOwnedShutdown = patchedQa,
    )

    // jpackage can strip native launch commands from its UI runtime.
    // The portable Windows image includes a sibling, full Java 21 runtime.
    private fun backendJava(): java.nio.file.Path {
        val home = java.nio.file.Path.of(System.getProperty("java.home")).toAbsolutePath().normalize()
        val windows = System.getProperty("os.name").startsWith("Windows")
        val name = if (windows) "java.exe" else "java"
        // The tested isolated Windows package selects an external JDK explicitly.
        // Unset preserves the older bundled QA and ordinary application paths.
        if (patchedQa && windows) {
            System.getenv("NOOIR_QA_BACKEND_JAVA")?.let { return resolveExternalQaJava(it, home.parent) }
        }
        val own = home.resolve("bin").resolve(name)
        if (windows && home.fileName.toString() == "runtime") {
            val bundled = home.parent.resolve("backend-java").resolve("bin").resolve(name)
            if (java.nio.file.Files.isRegularFile(bundled)) return bundled
        }
        return own
    }
    private val cache = if (patchedQa) OfficialSuwayomiCache(
        directory = DesktopDataHome.root().resolve("server-cache").resolve("nooir-owned-upload-qa"),
        expectedDigest = requireNotNull(qaDigest),
    ) else OfficialSuwayomiCache()
    // In the packaged QA image the JVM's runtime is next to the optional
    // verified backend-repair directory. Never fall back to a random JAR.
    private val bundledQaJar = java.nio.file.Path.of(System.getProperty("java.home"))
        .toAbsolutePath().normalize().parent.resolve("backend-repair")
        .resolve(SuwayomiProcessManager.PINNED_JAR).toFile()
    val isPatchedQa: Boolean get() = patchedQa
    val hasBundledQaJar: Boolean get() = patchedQa && bundledQaJar.isFile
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
        if (patchedQa) {
            require(hasBundledQaJar) { "QA backend bundle is missing" }
            cache.importVerified(bundledQaJar)
        } else cache.obtain()
        check(!closed.get())
        return connectOrStartCached()
    }

    override fun close() {
        closed.set(true)
        manager.close()
    }
}

internal fun parseEmbeddedQaBackendDigest(bytes: ByteArray?): String {
    require(bytes != null && bytes.size == 64) { "No verified repaired-backend pin in this build" }
    val digest = String(bytes, Charsets.US_ASCII)
    require(digest.matches(Regex("[0-9a-f]{64}"))) { "Invalid embedded repaired-backend SHA-256" }
    return digest
}

internal fun resolveExternalQaJava(raw: String, packageRoot: java.nio.file.Path): java.nio.file.Path {
    val external = java.nio.file.Path.of(raw)
    require(external.isAbsolute) { "QA Java path must be absolute" }
    val real = external.toRealPath()
    require(real.fileName.toString().equals("java.exe", ignoreCase = true) &&
        java.nio.file.Files.isRegularFile(real)) { "QA Java executable is invalid" }
    require(!real.startsWith(packageRoot.toRealPath())) { "QA Java must be external to the packaged image" }
    return real
}

// Explicit, pre-created isolation marker: never create it automatically in a
// caller-selected folder. Canonicalize both roots so an alias cannot target
// the default library, its descendants, or an ancestor of it.
internal fun validateIsolatedBackendQaRoot(overrideRoot: String?, userHome: String): java.nio.file.Path {
    require(!overrideRoot.isNullOrBlank()) { "Patched backend QA requires a dedicated explicit data directory" }
    val root = DesktopDataHome.rootFor(overrideRoot, userHome)
    require(java.nio.file.Files.isDirectory(root, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
        !java.nio.file.Files.isSymbolicLink(root)) { "QA data directory must be an existing non-symlink folder" }
    val actual = root.toRealPath()
    val legacy = DesktopDataHome.rootFor(null, userHome)
    // Resolve the nearest existing ancestor even if the legacy library does not yet exist.
    var ancestor = legacy
    while (!java.nio.file.Files.exists(ancestor, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
        ancestor = ancestor.parent ?: error("Cannot resolve the normal library root")
    }
    val normal = ancestor.toRealPath().resolve(ancestor.relativize(legacy)).normalize()
    require(!actual.startsWith(normal) && !normal.startsWith(actual)) {
        "QA data directory must not overlap the normal MihonNooir library"
    }
    val marker = actual.resolve(".nooir-isolated-backend-qa")
    require(java.nio.file.Files.isRegularFile(marker, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
        java.nio.file.Files.size(marker) in 1..128 &&
        java.nio.file.Files.readString(marker).trim() == "NOOIR_ISOLATED_BACKEND_QA_V1") {
        "QA data directory requires an explicit isolation marker"
    }
    // Existing candidate-owned folders may be reused, but never follow links
    // to a different root when the app opens its data/cache folders.
    java.nio.file.Files.newDirectoryStream(actual).use { children ->
        for (child in children) {
            require(!java.nio.file.Files.isSymbolicLink(child) &&
                child.toRealPath().startsWith(actual)) { "QA root contains an external link" }
        }
    }
    return actual
}

// Candidate-only focus evidence lets the native keyboard acceptance verify
// actual focused controls without guessing screen coordinates. No actions are
// triggered by this observer; the runner sends real keyboard input.
private fun setupFocusEvidence(name: String) {
    if (System.getenv("MIHONNOOIR_PATCHED_BACKEND_QA") != "1") return
    val raw = System.getenv("MIHONNOOIR_SETUP_FOCUS_LOG") ?: return
    val root = DesktopDataHome.root().toAbsolutePath().normalize()
    val path = java.nio.file.Path.of(raw).toAbsolutePath().normalize()
    if (path.parent != root || path.fileName.toString() != "setup-focus.log") return
    java.nio.file.Files.writeString(path, "$name\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND)
}

@Composable
private fun qaSetupFocus(name: String, enabled: Boolean, request: Boolean): Modifier {
    val requester = remember { FocusRequester() }
    LaunchedEffect(enabled, request) {
        if (enabled && request) {
            // On desktop the modal can still own native focus during disposal.
            // Allow the next UI frames to settle before returning keyboard focus.
            kotlinx.coroutines.delay(300)
            requester.requestFocus()
        }
    }
    return if (enabled) Modifier.focusRequester(requester).onFocusChanged {
        if (it.isFocused) setupFocusEvidence(name)
    } else Modifier
}

@Composable
internal fun ComposeBackendSetup(session: ComposeBackendSession, state: BackendState,
                                 update: (BackendState) -> Unit, retry: () -> Unit) {
    val operations = LocalOperations.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    fun dismissSetup() {
        setupFocusEvidence("dismissed")
        confirm = false
    }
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
                    Text("QA only: install the verified bundled reading service into the dedicated test cache. No download or replacement of your official cache is performed.")
                } else Text("First-time setup downloads the pinned official Suwayomi server. Once verified and cached, it can start automatically.")
                Text("Existing library data remains in the configured data folder.", style = MaterialTheme.typography.bodySmall)
                DesktopGuideLink(DesktopGuide.SETUP,"Setup guide ↗")
                Spacer(Modifier.height(12.dp))
                if (!session.isPatchedQa || session.hasBundledQaJar) Button(onClick = { confirm = true }, modifier = qaSetupFocus("install", session.isPatchedQa, !confirm)) { Text(if (session.isPatchedQa) "Install test reading service" else "Set up MihonNooir") }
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
    if (confirm) AlertDialog(onDismissRequest = { dismissSetup() },
        title = { Text(if (session.isPatchedQa) "Install verified test reading service?" else "Download reading service?") },
        text = {
            if (session.isPatchedQa) Text("Verify the bundled patched server against the pinned SHA-256, copy it into the dedicated QA cache and start it on localhost. The official cache is not changed. Use only an isolated test data directory.")
            else Text("Download official Suwayomi ${SuwayomiProcessManager.PINNED_VERSION} from GitHub and verify its pinned SHA-256 before starting it. The backend listens only on localhost. No extensions are installed automatically. Existing data is not moved or deleted.")
        },
        confirmButton = { Button(modifier = qaSetupFocus("confirm", session.isPatchedQa, false), onClick = {
            confirm = false
            update(BackendState.Checking)
            scope.launchProtected(operations) {
                try { update(withContext(Dispatchers.IO) { session.downloadAndStart() }) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { update(BackendState.Unavailable(if (session.isPatchedQa) "Test service setup failed. Check the bundled JAR and dedicated cache; no unverified backend will be started." else "Setup failed. Check the official server cache, network and local service before retrying.")) }
            }
        }) { Text(if (session.isPatchedQa) "Verify, install & start" else "Download & start") } },
        dismissButton = { TextButton(modifier = qaSetupFocus("cancel", session.isPatchedQa, true), onClick = { dismissSetup() }) { Text("Cancel") } })
}
