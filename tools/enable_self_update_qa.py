"""Opt-in QA only: restore the user-confirmed self-update path after hardening."""
from pathlib import Path
import sys

def replace(path, old, new):
    s=path.read_text(encoding="utf-8")
    if s.count(old)!=1: raise RuntimeError("Unexpected self-update anchor: "+str(path)+" "+old[:80])
    path.write_text(s.replace(old,new,1),encoding="utf-8")

def enable(root):
    app=root/"app/src/main"
    manifest=app/"AndroidManifest.xml"
    replace(manifest,'<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" tools:node="remove" />',
        '<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />')
    ui=app/"java/eu/kanade/tachiyomi/ui/more"
    replace(ui/"NewUpdateScreen.kt","            onAcceptUpdate = { viewModel.installUpdate() },",'''            onAcceptUpdate = {
                when (state.stage) {
                    NewUpdateScreenModel.Stage.Available, NewUpdateScreenModel.Stage.Failed -> viewModel.startDownload()
                    NewUpdateScreenModel.Stage.Downloaded -> viewModel.installUpdate()
                    else -> Unit
                }
            },''')
    model=ui/"NewUpdateScreenModel.kt"
    s=model.read_text(encoding="utf-8")
    a=s.index("    private suspend fun downloadApk() {")
    b=s.index("    fun skipUpdate(",a)
    s=s[:a]+'''    private suspend fun downloadApk() {
        val job = kotlinx.coroutines.currentCoroutineContext()[Job]
        NooirSelfUpdate.download(context, downloadLink, apkFile) { progress ->
            job?.ensureActive()
            state.update { it.copy(downloadProgress = progress) }
        }
    }

'''+s[b:]
    a=s.index("    fun installUpdate() {")
    b=s.index("    @Immutable",a)
    s=s[:a]+'''    fun installUpdate() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            state.update { it.copy(stage = Stage.Downloading) }
            try {
                withContext(Dispatchers.IO) { NooirSelfUpdate.verify(context, downloadLink, apkFile) }
                state.update { it.copy(downloadProgress = 100, stage = Stage.Downloaded) }
                if (!context.packageManager.canRequestPackageInstalls()) {
                    context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return@launch
                }
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkFile.getUriCompat(context), "application/vnd.android.package-archive")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                })
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                apkFile.delete()
                state.update { it.copy(stage = Stage.Failed) }
            }
        }
    }

'''+s[b:]
    s=s.replace("import kotlinx.coroutines.Job\n","import kotlinx.coroutines.Job\nimport kotlinx.coroutines.ensureActive\nimport eu.kanade.tachiyomi.util.storage.getUriCompat\n")
    s=s.replace('File(context.externalCacheDir, "update.apk")','File(context.cacheDir, "nooir-verified-update.apk")')
    for unused in ("eu.kanade.tachiyomi.network.GET","eu.kanade.tachiyomi.network.ProgressListener","eu.kanade.tachiyomi.network.awaitSuccess","eu.kanade.tachiyomi.network.newCachelessCallWithProgress","eu.kanade.tachiyomi.util.storage.saveTo"):
        s=s.replace("import "+unused+"\n","")
    model.write_text(s,encoding="utf-8")
    (ui/"NooirSelfUpdate.kt").write_text((Path(__file__).parent/"self_update/NooirSelfUpdate.kt").read_text(encoding="utf-8"),encoding="utf-8")
    # Keep this exact Kotlin object only in the explicitly enabled QA build.
    # Separate instrumentation APKs reference INSTANCE and its callable methods.
    rules=root/"app/proguard-rules.pro"
    if not rules.is_file(): raise RuntimeError("Missing upstream R8 rules")
    with rules.open("a",encoding="utf-8") as out:
        out.write("\n-keep class eu.kanade.tachiyomi.ui.more.NooirSelfUpdate { *; }\n")
    tests=root/"app/src/androidTest/java/eu/kanade/tachiyomi/ui/more"
    tests.mkdir(parents=True,exist_ok=True)
    (tests/"NooirSelfUpdateInstrumentedTest.kt").write_text((Path(__file__).parent/"self_update/NooirSelfUpdateInstrumentedTest.kt").read_text(encoding="utf-8"),encoding="utf-8")
    presentation=app/"java/eu/kanade/presentation/more/NewUpdateScreen.kt"
    replace(presentation,'"Download official APK in browser"','"Download update"')
    replace(presentation,'''                text = "Your browser will download the verified release APK. " +
                    "Install it over the current app with Android's confirmation; do not uninstall MihonNooir.",''',
        '''                text = "Download and verify the official update. Tap Install, allow MihonNooir as an installation source if prompted, then tap Install again and confirm in Android. " +
                    "If this fails, open the official release page. Never uninstall the existing app to update.",''')

if __name__=="__main__":
    enable(Path(sys.argv[1]).resolve())
