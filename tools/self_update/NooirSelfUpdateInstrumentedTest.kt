package eu.kanade.tachiyomi.ui.more

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Actual Android package inspection and offline negative tests, no update installation. */
@RunWith(AndroidJUnit4::class)
class NooirSelfUpdateInstrumentedTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val context = instrument.targetContext
    private val root = "https://github.com/toshio2011/mihon-nooir/releases/download/"
    private val name = "app-universal-foss.apk"
    private fun link(version: String) = root+"v"+version+"/"+name

    @Test fun officialReleaseAndArchitectureOnly() {
        assertEquals("1.0.22" to name, NooirSelfUpdate.release(link("1.0.22")))
        for (bad in listOf(link("01.0.22"),link("1.0.10000"),link("1.0.22")+"?x=1",
            link("1.0.22").replace("github.com","example.invalid"),
            link("1.0.22").replace("toshio2011/mihon-nooir","mihonapp/mihon"),
            root+"v1.0.22/app-debug.apk")) {
            assertTrue(bad, runCatching { NooirSelfUpdate.release(bad) }.isFailure)
        }
        val abi = listOf("arm64-v8a","armeabi-v7a","x86","x86_64").firstOrNull { it !in android.os.Build.SUPPORTED_ABIS }
        if (abi != null) assertTrue(runCatching { NooirSelfUpdate.release(root+"v1.0.22/app-"+abi+"-foss.apk") }.isFailure)
    }

    @Test fun checksumManifestRequiresOneExactEntry() {
        val hash = "a".repeat(64)
        val line = "$hash  ./$name"
        assertEquals(hash, NooirSelfUpdate.checksumFor(line,name))
        assertEquals(hash, NooirSelfUpdate.checksumFor("b".repeat(64)+"  app-x86-foss.apk\n"+line,name))
        for (bad in listOf("",line+"\n"+line,"abc  $name", "$hash  other.apk", "x".repeat(17000))) {
            assertTrue(runCatching { NooirSelfUpdate.checksumFor(bad,name) }.isFailure)
        }
    }

    @Suppress("DEPRECATION")
    @Test fun installedApkCannotBeReinstalledAsUpdate() {
        val version = requireNotNull(context.packageManager.getPackageInfo(context.packageName,0).versionName)
        val apk = File(context.applicationInfo.sourceDir)
        val failure = runCatching { NooirSelfUpdate.checkIdentity(context,link(version),apk) }.exceptionOrNull()
        assertEquals("Update is not newer",failure?.message)
        val mismatch = runCatching { NooirSelfUpdate.checkIdentity(context,link("20.99.9999"),apk) }.exceptionOrNull()
        assertEquals("APK release version mismatch",mismatch?.message)
    }

    @Test fun foreignAndCorruptApksRejected() {
        val foreign = File(instrument.context.applicationInfo.sourceDir)
        val failure = runCatching { NooirSelfUpdate.checkIdentity(context,link("1.0.22"),foreign) }.exceptionOrNull()
        assertEquals("APK package identity mismatch",failure?.message)
        val broken = File.createTempFile("bad-update-", ".apk",context.cacheDir)
        try {
            broken.writeText("not an APK")
            assertTrue(runCatching { NooirSelfUpdate.checkIdentity(context,link("1.0.22"),broken) }.isFailure)
        } finally { broken.delete() }
    }
}
