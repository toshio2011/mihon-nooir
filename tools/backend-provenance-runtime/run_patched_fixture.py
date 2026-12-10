#!/usr/bin/env python3
"""Adapt the existing signed fixture in the disposable CI checkout only."""
import hashlib
import os
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
PY = ROOT / "desktop/compose-preview/qa/real_extension_fixture.py"
KT = ROOT / "desktop/compose-preview/src/test/kotlin/ComposeCatalogInstallSmoke.kt"

def replace_once(s, old, new):
    if s.count(old) != 1:
        raise ValueError("Fixture anchor mismatch: " + old)
    return s.replace(old, new)

def main():
    assert os.environ.get("GITHUB_ACTIONS") == "true" and sys.platform == "linux"
    for path, sha in [(PY, "bfb27b3adc75c44c213719f95e650fbe0b08c2bf"),
                      (KT, "4168aeb54f6bf4d7348446520ce81124e8ab31c7")]:
        actual = subprocess.check_output(["git", "hash-object", str(path)], cwd=ROOT, text=True).strip()
        if actual != sha:
            raise ValueError("Unexpected fixture source " + str(path))
    server = pathlib.Path(os.environ["NOOIR_PATCHED_SERVER_JAR"]).resolve(strict=True)
    digest = os.environ["NOOIR_PATCHED_SERVER_SHA"]
    assert re.fullmatch("[0-9a-f]{64}", digest)
    with server.open("rb") as stream:
        assert hashlib.file_digest(stream, "sha256").hexdigest() == digest
    py = PY.read_text(encoding="utf-8")
    py = replace_once(py, 'os.name == "nt", "Windows CI only"', 'os.name == "posix", "Linux patched fixture only"')
    for exe in ("java", "keytool", "aapt2", "javac", "jar"):
        py = py.replace(exe + ".exe", exe)
    start = py.index('        url = ("https://github.com/Suwayomi/')
    end = py.index("        source = root /", start)
    py = py[:start] + '''        shutil.copyfile(os.environ["NOOIR_PATCHED_SERVER_JAR"], server)
        with server.open("rb") as f:
            assert hashlib.file_digest(f, "sha256").hexdigest() == os.environ["NOOIR_PATCHED_SERVER_SHA"]
        with zipfile.ZipFile(server) as z:
            assert "dev/nooir/backend/security/VerifiedInstallIdentity.class" in z.namelist()
        print("PASS: exact same-job rebuilt server bytes verified", flush=True)

''' + py[end:]
    py = replace_once(py, '            env["NOOIR_FIXTURE_SIGNER"] = signer',
        '            env["NOOIR_FIXTURE_SIGNER"] = signer\n'
        '            env["NOOIR_FIXTURE_UNSIGNED"] = str(unsigned)\n'
        '            env["NOOIR_FIXTURE_SIGNED"] = str(signed)\n'
        '            env["NOOIR_FIXTURE_APK_SHA"] = hashlib.sha256(signed.read_bytes()).hexdigest()')
    py = replace_once(py, 'run("cmd.exe", "/d", "/c", "gradle",', 'run("gradle",')

    kt = KT.read_text(encoding="utf-8")
    kt = replace_once(kt, '    val manager = dev.nooir.desktop.suwayomi.SuwayomiProcessManager(root = root)',
        '''    val expectedDigest = requireNotNull(System.getenv("NOOIR_PATCHED_SERVER_SHA"))
    fun newManager() = dev.nooir.desktop.suwayomi.SuwayomiProcessManager(root = root, expectedJarSha256 = expectedDigest)
    var manager = newManager()''')
    kt = replace_once(kt, '        val registered = transport.installCatalogExtension(item,store)',
        '''        val served = java.nio.file.Path.of(requireNotNull(System.getenv("NOOIR_FIXTURE_SIGNED")))
        val unsigned = java.nio.file.Path.of(requireNotNull(System.getenv("NOOIR_FIXTURE_UNSIGNED")))
        val validBytes = java.nio.file.Files.readAllBytes(served)
        try {
            java.nio.file.Files.copy(unsigned, served, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            val failure = runCatching { transport.installCatalogExtension(item,store) }.exceptionOrNull()
            check(failure is DesktopBackupTransport.CatalogInstallFailure &&
                failure.stage == DesktopBackupTransport.CatalogInstallStage.MUTATION &&
                failure.readback == DesktopBackupTransport.CatalogInstallReadback.NOT_INSTALLED) {
                "Expected actual backend mutation refusal, not a client preflight failure: " + failure
            }
            val log = root.resolve("server-output.log")
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
            while (!java.nio.file.Files.readString(log).contains("Unverified or ambiguous APK signer") &&
                System.nanoTime() < deadline) Thread.sleep(100)
            check(java.nio.file.Files.readString(log).contains("Unverified or ambiguous APK signer")) {
                "Backend did not report the signature verifier rejection"
            }
            check(transport.exactCatalogExtension(pkg)?.installed != true)
            check(client.sources(0,100).sources.none { it.id == sourceId })
        } finally { java.nio.file.Files.write(served,validBytes) }
        println("PASS: patched installer rejected unsigned APK before source registration")
        val registered = transport.installCatalogExtension(item,store)''')
    kt = replace_once(kt, '        println("PASS: real signed APK installed and loaded through native catalogue transport")',
        '''        fun checkProvenance() {
            val records = java.nio.file.Files.walk(root).use { paths ->
                paths.filter { it.parent?.fileName?.toString() == ".nooir-verified-install" &&
                    it.fileName.toString().endsWith(".properties") }.toList()
            }
            check(records.size == 1) { "Expected one installation provenance record, got " + records.size }
            val props=java.util.Properties()
            java.nio.file.Files.newInputStream(records.single()).use { props.load(it) }
            check(props.getProperty("schema") == "1" && props.getProperty("package") == pkg)
            check(props.getProperty("versionCode") == "1" && props.getProperty("versionName") == "1.6.1")
            check(props.getProperty("signerSha256") == System.getenv("NOOIR_FIXTURE_SIGNER"))
            check(props.getProperty("apkSha256") == System.getenv("NOOIR_FIXTURE_APK_SHA"))
            val jarHash = props.getProperty("jarSha256")
            val extensionsRoot = records.single().parent.parent
            val matches = java.nio.file.Files.list(extensionsRoot).use { paths ->
                paths.filter { it.fileName.toString().endsWith(".jar") &&
                    dev.nooir.desktop.suwayomi.SuwayomiProcessManager.sha256(it.toFile()) == jarHash }.count()
            }
            check(matches == 1L) { "Installed JAR does not match provenance" }
        }
        checkProvenance()
        println("PASS: actual signed installation records exact APK, signer and installed JAR identity")''')
    kt = replace_once(kt, '            println("PASS: actual backend reports newer catalogue version without installing it")',
        r'''            val legacyUpdate = java.net.http.HttpRequest.newBuilder(java.net.URI.create(endpoint + "/api/graphql"))
                .timeout(java.time.Duration.ofSeconds(60)).header("Content-Type","application/json")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                    """{"query":"mutation NooirLegacyUpdate { updateExtension(input:{id:\"dev.nooir.qa.extension\",patch:{update:true}}) { extension { pkgName } } }"}"""
                )).build()
            val rejected = java.net.http.HttpClient.newHttpClient().send(legacyUpdate,java.net.http.HttpResponse.BodyHandlers.ofString())
            check(rejected.statusCode() == 200 && rejected.body().contains("\"errors\"")) {
                "Legacy update did not explicitly fail"
            }
            check(transport.exactCatalogExtension(pkg)?.versionCode == 1L)
            checkProvenance()
            println("PASS: actual unreviewed backend update refused; installed version and provenance unchanged")''')
    kt = replace_once(kt, '        } finally { java.nio.file.Files.writeString(index,originalIndex) }',
        '''        } finally { java.nio.file.Files.writeString(index,originalIndex) }
        manager.close()
        val releaseDeadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(20)
        while(dev.nooir.desktop.suwayomi.SuwayomiProcessManager.portOccupied(4567) &&
            System.nanoTime()<releaseDeadline) Thread.sleep(250)
        check(!dev.nooir.desktop.suwayomi.SuwayomiProcessManager.portOccupied(4567))
        manager = newManager()
        val restarted=manager.start(jar,startupTimeoutSeconds=150)
        checkProvenance()
        val restartedApi=SuwayomiClient(restarted)
        val restartedTransport=DesktopBackupTransport(restarted)
        check(restartedTransport.exactCatalogExtension(pkg)?.versionCode == 1L)
        check(restartedApi.sources(0,100).sources.any { it.id == sourceId })
        check(restartedApi.mangaInLibrary(destination.id) && restartedApi.mangaNote(card.id)==fixtureNote)
        check(restartedApi.manga(card.id).chapters.single().let { it.downloaded && it.read==true && it.bookmarked==true })
        println("PASS: patched backend restart retains provenance, source, library, note, download and chapter flags")''')
    compile(py, str(PY), "exec")
    PY.write_text(py, encoding="utf-8", newline="\n")
    KT.write_text(kt, encoding="utf-8", newline="\n")
    try:
        subprocess.run([sys.executable, str(PY)], cwd=ROOT, check=True)
    finally:
        subprocess.run(["git", "restore", "--", str(PY), str(KT)], cwd=ROOT, check=True)

if __name__ == "__main__":
    main()
