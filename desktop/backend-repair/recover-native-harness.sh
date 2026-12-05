#!/usr/bin/env bash
# Recover diagnostic harness after original Actions artifact expiry, from pinned source.
# Requires bash, git, Python 3, JDK 21, kotlinc and exact saved baseline ZIP.
# This is a recovery tool, not a distribution build, and never modifies app sources.
set -Eeuo pipefail
unset PYTHONOPTIMIZE
if [[ $# != 2 ]]; then echo 'Usage: recover-native-harness.sh BASELINE_ZIP NEW_EMPTY_DIRECTORY' >&2; exit 1; fi
baseline="$(cd "$(dirname "$1")" && pwd -P)/$(basename "$1")"
test -f "$baseline"
printf '%s  %s\n' 0e29b6e7fd3f8d210c3fa19ae09d70f2e4beb6d90ad86301b8fa2f0b8bfbbaec "$baseline" | sha256sum --strict -c -
test ! -e "$2"
mkdir -p "$2"
cd "$2"
root="$(pwd -P)"
git init -q source
git -C source config core.autocrlf false
git -C source remote add origin https://github.com/toshio2011/mihon-nooir.git
git -C source fetch --depth=1 origin ec041ec7258c1cd8ff73ae2baf3a33df0df8b2a5
git -C source checkout --detach FETCH_HEAD
test "$(git -C source rev-parse HEAD)" = "ec041ec7258c1cd8ff73ae2baf3a33df0df8b2a5"
test "$(git -C source rev-parse HEAD:desktop/suwayomi/RealSuwayomiServerSmoke.kt)" = 72a8dcc04422a5e65702d650a1cf3cae4428b57f
test "$(git -C source rev-parse HEAD:desktop/suwayomi/SuwayomiProcessManager.kt)" = a384cf598231b30e27a3e8469cd839943a86c5ae
export RUNNER_TEMP="$root/scratch"
mkdir -p "$RUNNER_TEMP" source/baseline
python3 - "$baseline" <<'PY'
import pathlib,sys,zipfile
root=pathlib.Path('source/baseline')
with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None
    name='mihonnooir-desktop-preview.jar'
    assert z.namelist().count(name)==1
    (root/name).write_bytes(z.read(name))
PY
java -version
kotlinc -version
java -version 2>&1 | grep -F '21.0.13.1'
kotlinc -version 2>&1 | grep -F 'kotlinc-jvm 2.4.0'
cd source
# Original compile step from exact-final-backend-native-qa.yml at pinned revision;
# diagnostic server path is unused at compilation, no server is executed here.
set -euo pipefail
mkdir -p "$RUNNER_TEMP/owned-upload/logs"
app="$PWD/baseline/mihonnooir-desktop-preview.jar"
jar="$PWD/diagnostic/Suwayomi-Server-v2.4.2366.jar"
test -s "$app"
python3 - <<'PY'
from pathlib import Path
import os
src=Path('desktop/suwayomi/RealSuwayomiServerSmoke.kt').read_text()
a='val manager = SuwayomiProcessManager(root = root)'
assert src.count(a)==1
src=src.replace(a,'val port = System.getProperty("nooir.qa.port", "4567").toInt()\n        val manager = SuwayomiProcessManager(root = root, port = port, expectedJarSha256 = SuwayomiProcessManager.sha256(jar))')
a='check(endpoint == "http://127.0.0.1:4567" && manager.running)'
assert src.count(a)==1
src=src.replace(a,'check(endpoint == "http://127.0.0.1:$port" && manager.running)')
a='check(!manager.running) { "Managed Suwayomi process survived close()" }'
assert src.count(a)==1
src=src.replace(a,a+'\n        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20)\n        while (SuwayomiProcessManager.portOccupied(port) && System.nanoTime() < deadline) Thread.sleep(250)\n        check(!SuwayomiProcessManager.portOccupied(port)) { "Isolated server port $port remained occupied after close" }\n        println("PASS: isolated server port $port released after shutdown")')
a='            verifyBackupRoundTrip(root, endpoint, api)'
assert src.count(a)==1
extra=r'''
            // Send invalid fixtures directly to the isolated GraphQL endpoint.
            fun rejectUpload(label: String, bytes: ByteArray) {
                val boundary = "nooir-boundary-" + java.util.UUID.randomUUID()
                val query = "mutation(\$file: Upload!) { restoreBackup(input: { backup: \$file }) { id status { state } } }"
                val ops = "{\"query\":" + MiniJson.quote(query) + ",\"variables\":{\"file\":null}}"
                val prefix = "--$boundary\r\nContent-Disposition: form-data; name=\"operations\"\r\n\r\n$ops\r\n" +
                    "--$boundary\r\nContent-Disposition: form-data; name=\"map\"\r\n\r\n{\"0\":[\"variables.file\"]}\r\n" +
                    "--$boundary\r\nContent-Disposition: form-data; name=\"0\"; filename=\"invalid.tachibk\"\r\nContent-Type: application/octet-stream\r\n\r\n"
                val request = java.net.http.HttpRequest.newBuilder(java.net.URI.create("$endpoint/api/graphql"))
                    .timeout(java.time.Duration.ofSeconds(60))
                    .header("Content-Type", "multipart/form-data; boundary=$boundary")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofByteArrays(listOf(prefix.toByteArray(), bytes, "\r\n--$boundary--\r\n".toByteArray()))).build()
                val response = java.net.http.HttpClient.newHttpClient().send(request, java.net.http.HttpResponse.BodyHandlers.ofString())
                check(response.statusCode() == 413 ||
                    (response.statusCode() == 200 && response.body().contains("\"errors\"") && !Regex("\"id\"\\s*:\\s*\"[0-9]+\"").containsMatchIn(response.body()))) {
                    "Invalid $label upload not explicitly rejected: HTTP " + response.statusCode()
                }
                println("PASS: rejected $label upload without restore ticket")
            }
            rejectUpload("empty", byteArrayOf())
            rejectUpload("oversized compressed", ByteArray(32 * 1024 * 1024 + 1))
            val expanded = java.io.ByteArrayOutputStream()
            java.util.zip.GZIPOutputStream(expanded).use { gz ->
                val block = ByteArray(1024 * 1024)
                repeat(64) { gz.write(block) }
                gz.write(0)
            }
            rejectUpload("oversized expanded", expanded.toByteArray())
            check(api.library(0,100).mangas.isEmpty()) { "Invalid upload mutated isolated library" }
'''
import textwrap
src=src.replace(a,textwrap.indent(textwrap.dedent(extra).strip(), '            ')+'\n'+a)
a='        val root = Files.createTempDirectory("nooir-suwayomi-ci-")'
assert src.count(a)==1
src=src.replace(a,'        verifyMigration(jar)\n'+a)
a='    private fun verifyBackupRoundTrip('
assert src.count(a)==1
helper=r'''
    private fun verifyMigration(candidate: File) {
        val official = File(System.getProperty("nooir.qa.official")).canonicalFile
        check(SuwayomiProcessManager.sha256(official) == SuwayomiProcessManager.OFFICIAL_JAR_SHA256)
        val root = Files.createTempDirectory("nooir-official-upgrade-qa-")
        createFixture(root)
        println("Migration synthetic root: $root")
        val port = System.getProperty("nooir.qa.port").toInt()
        fun <T> withBackend(phase: String, jar: File, digest: String, block: (SuwayomiClient, String) -> T): T {
            println("MIGRATION phase=$phase starting digest=$digest")
            val manager = SuwayomiProcessManager(root = root, port = port, expectedJarSha256 = digest)
            try {
                val endpoint = manager.start(jar, startupTimeoutSeconds = 150)
                println("MIGRATION phase=$phase GraphQL ready")
                val result = block(SuwayomiClient(endpoint), endpoint)
                println("MIGRATION phase=$phase verified before shutdown")
                return result
            } catch (failure: Throwable) {
                System.err.println("MIGRATION phase=$phase failed: ${failure.message}")
                throw failure
            } finally {
                manager.close()
                val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20)
                while (SuwayomiProcessManager.portOccupied(port) && System.nanoTime() < deadline) Thread.sleep(250)
                check(!SuwayomiProcessManager.portOccupied(port))
                println("MIGRATION phase=$phase listener released")
                // Synthetic-only diagnostics; no normal app data.
                runCatching {
                    val log = root.resolve("server-output.log").toFile()
                    if (log.isFile) {
                        val tail = java.io.RandomAccessFile(log, "r").use {
                            val size = minOf(it.length(), 32L * 1024).toInt()
                            it.seek(it.length() - size)
                            ByteArray(size).also { bytes -> it.readFully(bytes) }.toString(Charsets.UTF_8)
                        }
                        println("BEGIN migration phase=$phase server log tail")
                        println(tail)
                        println("END migration phase=$phase server log tail")
                    }
                    Files.walk(root, 3).use { paths ->
                        paths.filter { Files.isRegularFile(it) }.limit(80).forEach {
                            println("MIGRATION phase=$phase file=${root.relativize(it)} bytes=${Files.size(it)}")
                        }
                    }
                }.onFailure { System.err.println("Migration diagnostics unavailable: ${it.message}") }
            }
        }
        val officialDigest = SuwayomiProcessManager.OFFICIAL_JAR_SHA256
        val candidateDigest = SuwayomiProcessManager.sha256(candidate)
        val before = withBackend("official baseline", official, officialDigest) { api, endpoint ->
            val discovered = api.browse(0L, SuwayomiBrowseMode.SEARCH, searchTerm = TITLE).mangas
            println("MIGRATION baseline discovered: "+discovered.map { it.id to it.title })
            val card = discovered.single { it.title == TITLE }
            api.refreshManga(card.id)
            check(api.setMangaInLibrary(card.id, true))
            val chapters = api.manga(card.id).chapters
            println("MIGRATION baseline chapter IDs: "+chapters.map { it.id })
            check(chapters.size == 2) { "Baseline must discover both synthetic chapters" }
            val chapter = chapters.first()
            api.updateChapterFlags(card.id, listOf(chapter.id), bookmarked=true)
            val opened = api.openOnlineChapter(card.id, chapter.id)
            check(api.saveOnlinePosition(opened, 1) == 1)
            val file = root.resolve("official-before-upgrade.tachibk").toFile()
            DesktopBackupTransport(endpoint).export(file)
            val summary = DesktopBackupInspector.inspect(file)
            check(summary.favorites == 1 && summary.bookmarks == 1 && summary.progressed == 1)
            val persistedLibrary = api.library(0,100).mangas
            val persistedChapters = api.manga(card.id).chapters
            println("MIGRATION before stop expected manga=${card.id} chapter=${chapter.id}; library="+persistedLibrary.map { it.id to it.title }+" chapters="+persistedChapters.map { Triple(it.id,it.bookmarked,it.lastPageRead) })
            check(persistedLibrary.single { it.title == TITLE }.id == card.id)
            check(persistedChapters.single { it.id == chapter.id }.let { it.bookmarked == true && it.lastPageRead == 1 })
            Triple(card.id, chapter.id, summary)
        }
        for ((label, jar, digest) in listOf(Triple("patched", candidate, candidateDigest), Triple("official rollback", official, officialDigest))) {
            withBackend(label, jar, digest) { api, endpoint ->
                val library = api.library(0,100).mangas
                println("MIGRATION phase=$label expected manga=${before.first}; actual library="+library.map { it.id to it.title })
                val matching = library.filter { it.title == TITLE }
                check(matching.size == 1 && matching.single().id == before.first) { "Migration $label missing or changed expected manga identity" }
                val chapters = api.manga(before.first).chapters
                println("MIGRATION phase=$label expected chapter=${before.second}; actual chapters="+chapters.map { Triple(it.id,it.bookmarked,it.lastPageRead) })
                val chapter = chapters.singleOrNull { it.id == before.second } ?: error("Migration $label missing expected chapter identity")
                check(chapter.bookmarked == true && chapter.lastPageRead == 1)
                val file = root.resolve(if (label == "patched") "after-upgrade.tachibk" else "after-rollback.tachibk").toFile()
                DesktopBackupTransport(endpoint).export(file)
                check(DesktopBackupInspector.inspect(file) == before.third) { "Backup summary changed across $label" }
            }
            println("PASS: synthetic official-created database preserved through $label")
        }
    }

'''
src=src.replace(a,textwrap.indent(textwrap.dedent(helper).strip(), '    ')+'\n\n'+a)
Path(os.environ['RUNNER_TEMP'],'owned-upload','RealSuwayomiServerSmoke.kt').write_text(src)
PY
# Test-only private stdin lifecycle adapter. No HTTP shutdown endpoint,
# remote signal, arbitrary process lookup or external process termination.
cat > "$RUNNER_TEMP/owned-upload/NooirManagedQaLauncher.java" <<'JAVA'
import java.util.jar.JarFile;
public final class NooirManagedQaLauncher {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Exact server JAR required");
        String main;
        try (JarFile jar = new JarFile(args[0])) {
            main = jar.getManifest().getMainAttributes().getValue("Main-Class");
        }
        if (main == null || main.equals(NooirManagedQaLauncher.class.getName())) {
            throw new IllegalArgumentException("Missing server entrypoint");
        }
        Thread watcher = new Thread(() -> {
            try {
                while (System.in.read() != -1) { }
                System.out.println("NOOIR QA: owned parent pipe closed; requesting normal JVM shutdown");
                System.out.flush();
                System.exit(0);
            } catch (java.io.IOException failure) {
                System.err.println("NOOIR QA: parent pipe failed: " + failure);
                System.exit(1);
            }
        }, "nooir-owned-parent-pipe");
        watcher.setDaemon(true);
        watcher.start();
        Class.forName(main).getMethod("main", String[].class)
            .invoke(null, (Object) new String[0]);
    }
}
JAVA
javac -d "$RUNNER_TEMP/owned-upload" "$RUNNER_TEMP/owned-upload/NooirManagedQaLauncher.java"
jar --create --file "$RUNNER_TEMP/owned-upload/managed-launcher.jar" -C "$RUNNER_TEMP/owned-upload" NooirManagedQaLauncher.class
python3 - <<'PY'
from pathlib import Path
import os
s=Path('desktop/suwayomi/SuwayomiProcessManager.kt').read_text()
a='''                "-jar",
                jar.toAbsolutePath().normalize().toString(),'''
assert s.count(a)==1
s=s.replace(a,'''                "-cp",
                jar.toAbsolutePath().normalize().toString() + File.pathSeparator +
                    Path.of(System.getProperty("nooir.qa.launcher")).toAbsolutePath().normalize(),
                "NooirManagedQaLauncher",
                jar.toAbsolutePath().normalize().toString(),''')
a='''            p.destroy()
            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                p.waitFor(5, TimeUnit.SECONDS)
            }'''
assert s.count(a)==1
s=s.replace(a,'''            // On Windows Process.destroy can terminate without JVM shutdown hooks.
            // Close only this owned child's private stdin and require normal exit.
            p.outputStream.close()
            if (!p.waitFor(60, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                p.waitFor(5, TimeUnit.SECONDS)
                error("Owned backend did not exit gracefully; forced cleanup is a test failure")
            }
            check(p.exitValue() == 0) { "Owned backend normal exit failed: " + p.exitValue() }
            println("PASS: owned child exited normally through private stdin pipe")''')
Path(os.environ['RUNNER_TEMP'],'owned-upload','SuwayomiProcessManager.kt').write_text(s)
PY
# This test was originally compiled in the same Kotlin module as
# DesktopImageDecoder. Declare the exact baseline JVM artifact as
# a friend module for this scratch test only; no visibility changes.
kotlinc -classpath "$app" -Xfriend-paths="$app" "$RUNNER_TEMP/owned-upload/RealSuwayomiServerSmoke.kt" "$RUNNER_TEMP/owned-upload/SuwayomiProcessManager.kt" -d "$RUNNER_TEMP/owned-upload/smoke.jar"
cd "$root"
mkdir recovered-harness
cp "$RUNNER_TEMP/owned-upload/smoke.jar" "$RUNNER_TEMP/owned-upload/managed-launcher.jar" recovered-harness/
python3 - <<'PY'
import hashlib,json,pathlib,zipfile
root=pathlib.Path('recovered-harness')
expected={
 'smoke.jar': {
  'dev/nooir/desktop/suwayomi/RealSuwayomiServerSmoke.class':'44faec21b3868c302db0875ae161d28a6dc4a46e6727dd97974b5459305c83f1',
  'dev/nooir/desktop/suwayomi/SuwayomiProcessManager.class':'f9322c06a614ed58a8587878227d8ef9a6ca614fc4da8784f3534ffd4a4aa223',
  'dev/nooir/desktop/suwayomi/SuwayomiProcessManager$Companion.class':'a6fee9cf1dc8f42054a7654fc41a84fef6ef9e94d58cecccb6349fc3e8b67f84',
  'META-INF/main.kotlin_module':'06d262cf732152000d8cb1453e8dc1209b37fa4411e5c4d202265ff0d18ec16d'},
 'managed-launcher.jar':{'NooirManagedQaLauncher.class':'92f1764ea86ac21ee84ed44cbabff108db1b3d70a6d913a18dd2b23ade122611'}}
digest=lambda data:hashlib.sha256(data).hexdigest()
observed={}
for jar,entries in expected.items():
    with zipfile.ZipFile(root/jar) as z:
        assert z.testzip() is None
        names=[i.filename for i in z.infolist() if not i.is_dir()]
        assert len(names)==len(set(names))
        assert set(names)==set(entries)|{'META-INF/MANIFEST.MF'}
        actual={n:digest(z.read(n)) for n in entries}
        assert actual==entries,(jar,actual)
        manifest=z.read('META-INF/MANIFEST.MF')
        if jar=='smoke.jar':
            assert b'Main-Class: dev.nooir.desktop.suwayomi.RealSuwayomiServerSmoke\r\n' in manifest
        else:
            assert b'Main-Class:' not in manifest and b'Class-Path:' not in manifest
        observed[jar]={'jar_sha256':digest((root/jar).read_bytes()),'verified_members':actual}
(root/'SHA256SUMS').write_text(''.join(x['jar_sha256']+'  '+n+'\n' for n,x in observed.items()),encoding='utf-8',newline='\n')
(root/'recovery-provenance.json').write_text(json.dumps({'source':'ec041ec7258c1cd8ff73ae2baf3a33df0df8b2a5','original_harness_artifact':15518038470,'original_outer_sha256':'575ddbb130dc1bc935276eda19891b3a6bf18ba7feea1e9174c0caf626a6f045','original_compiled_members_verified':True,'new_archive_not_original':True,'jars':observed},indent=2),encoding='utf-8')
print('PASS: all five compiled harness members match original; new JAR archive identities recorded')
PY
(cd recovered-harness && sha256sum --strict -c SHA256SUMS)
echo 'Recovered test harness only. Do not relabel a new ZIP as the expired original. No executable distribution.'
