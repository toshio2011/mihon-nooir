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
    assert sys.argv[1:] in ([], ["--check-only"])
    check_only = sys.argv[1:] == ["--check-only"]
    for path, sha in [(PY, "eb6c3496f1a7e2ddbe3c63b18cb4170f0ce96e0e"),
                      (KT, "b8b75476b4a2cdcf36eba6f32ad0274b9b44433f")]:
        actual = subprocess.check_output(["git", "hash-object", str(path)], cwd=ROOT, text=True).strip()
        if actual != sha:
            raise ValueError("Unexpected fixture source " + str(path))
    if not check_only:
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
    py = replace_once(py, '        expected_sha = hashlib.sha256(signed2.read_bytes()).hexdigest()',
        '''        expected_sha = hashlib.sha256(signed2.read_bytes()).hexdigest()
        # Same signer, package, version and manifest, but different source ID.
        # Must pass review and fail only at the post-conversion identity gate.
        changed_source = JAVA.replace("9130000000000416L", "9130000000000417L")
        assert changed_source != JAVA
        source.write_text(changed_source, encoding="utf-8")
        changed_classes = root / "changed-classes"
        changed_classes.mkdir()
        run(java_home / "bin/javac", "--release", "8", "-cp", str(server) + os.pathsep + str(android),
            "-d", changed_classes, source)
        changed_jar = root / "changed-classes.jar"
        run(java_home / "bin/jar", "cf", changed_jar, "-C", changed_classes, ".")
        changed_dex = root / "changed-dex"
        changed_dex.mkdir()
        run(java, "-cp", tools / "lib/d8.jar", "com.android.tools.r8.D8", "--min-api", "23", "--lib", android,
            "--classpath", server, "--output", changed_dex, changed_jar)
        changed_unsigned = root / "changed-source-unsigned.apk"
        run(tools / "aapt2", "link", "-o", changed_unsigned, "--manifest", manifest2, "-I", android, compiled)
        with zipfile.ZipFile(changed_unsigned, "a", compression=zipfile.ZIP_DEFLATED) as z:
            z.write(changed_dex / "classes.dex", "classes.dex")
        changed_signed = root / "changed-source-signed.apk"
        run(java, "-jar", tools / "lib/apksigner.jar", "sign", "--ks", keystore, "--ks-key-alias", "fixture",
            "--ks-pass", "pass:" + PASSWORD, "--key-pass", "pass:" + PASSWORD,
            "--v1-signing-enabled", "true", "--v2-signing-enabled", "true", "--out", changed_signed, changed_unsigned)
        assert verified_signer(changed_signed) == signer
        changed_sha = hashlib.sha256(changed_signed.read_bytes()).hexdigest()
        assert changed_sha != expected_sha
        print("PASS: independently signed same-version source-ID-changing update fixture", flush=True)''')
    py = replace_once(py, '            env["NOOIR_FIXTURE_SIGNER"] = signer',
        '            env["NOOIR_FIXTURE_SIGNER"] = signer\n'
        '            env["NOOIR_FIXTURE_UNSIGNED"] = str(unsigned)\n'
        '            env["NOOIR_FIXTURE_SIGNED"] = str(signed)\n'
        '            env["NOOIR_FIXTURE_APK_SHA"] = hashlib.sha256(signed.read_bytes()).hexdigest()\n'
        '            env["NOOIR_FIXTURE_SIGNED2"] = str(signed2)\n'
        '            env["NOOIR_FIXTURE_UNSIGNED2"] = str(unsigned2)\n'
        '            env["NOOIR_FIXTURE_WRONG"] = str(wrong_apk)\n'
        '            env["NOOIR_FIXTURE_TAMPERED"] = str(tampered)\n'
        '            env["NOOIR_FIXTURE_APK2_SHA"] = expected_sha\n'
        '            env["NOOIR_FIXTURE_CHANGED_SOURCE"] = str(changed_signed)\n'
        '            env["NOOIR_FIXTURE_CHANGED_SHA"] = changed_sha')
    py = replace_once(py, 'run("cmd.exe", "/d", "/c", "gradle",', 'run("gradle",')

    kt = KT.read_text(encoding="utf-8")
    kt = replace_once(kt, '    val manager = dev.nooir.desktop.suwayomi.SuwayomiProcessManager(root = root)',
        '''    val expectedDigest = requireNotNull(System.getenv("NOOIR_PATCHED_SERVER_SHA"))
    // Exercise the same owned shutdown mechanism as the packaged launcher,
    // rather than Process.destroy() (abrupt termination on Windows).
    fun newManager() = dev.nooir.desktop.suwayomi.SuwayomiProcessManager(root = root,
        expectedJarSha256 = expectedDigest, gracefulOwnedShutdown = true)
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
        '''        fun checkProvenance(version: Long = 1, expectedSha: String = requireNotNull(System.getenv("NOOIR_FIXTURE_APK_SHA"))) {
            val records = java.nio.file.Files.walk(root).use { paths ->
                paths.filter { it.parent?.fileName?.toString() == ".nooir-verified-install" &&
                    it.fileName.toString().endsWith(".properties") }.toList()
            }
            check(records.size == 1) { "Expected one installation provenance record, got " + records.size }
            val props=java.util.Properties()
            java.nio.file.Files.newInputStream(records.single()).use { props.load(it) }
            check(props.getProperty("schema") == "1" && props.getProperty("package") == pkg)
            check(props.getProperty("versionCode") == version.toString() && props.getProperty("versionName") == "1.6." + version)
            check(props.getProperty("signerSha256") == System.getenv("NOOIR_FIXTURE_SIGNER"))
            check(props.getProperty("apkSha256") == expectedSha)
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
            println("PASS: actual unreviewed backend update refused; installed version and provenance unchanged")
            val fields = "pkgName repository installedVersionCode installedVersionName installedSignerSha256 installedApkSha256 targetVersionCode targetVersionName targetApkSha256 targetSignerSha256"
            fun gql(query:String):Map<*,*> {
                val body = "{\"query\":" + dev.nooir.desktop.suwayomi.MiniJson.quote(query) + "}"
                val req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(endpoint + "/api/graphql"))
                    .timeout(java.time.Duration.ofSeconds(120)).header("Content-Type","application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build()
                val res = java.net.http.HttpClient.newHttpClient().send(req,java.net.http.HttpResponse.BodyHandlers.ofString())
                check(res.statusCode()==200) { "GraphQL HTTP " + res.statusCode() }
                return dev.nooir.desktop.suwayomi.MiniJson.parse(res.body()) as Map<*,*>
            }
            val reviewQuery = "mutation { reviewExtensionUpdate(input:{pkgName:" + dev.nooir.desktop.suwayomi.MiniJson.quote(pkg) + "}) { " + fields + " } }"
            fun review():Map<String,String> {
                val result=gql(reviewQuery)
                check((result["errors"] as? List<*>).isNullOrEmpty()) { "Review failed: " + result }
                val values = (result["data"] as Map<*,*>)["reviewExtensionUpdate"] as Map<*,*>
                return fields.split(" ").associateWith { values[it] as String }
            }
            fun execute(values:Map<*,*>):Map<*,*> {
                val input=fields.split(" ").joinToString(",") { key ->
                    key + ":" + dev.nooir.desktop.suwayomi.MiniJson.quote(values[key] as String)
                }
                return gql("mutation { executeReviewedExtensionUpdate(input:{" + input + "}) { " + fields + " } }")
            }
            fun rejected(result:Map<*,*>) = !(result["errors"] as? List<*>).isNullOrEmpty()
            fun unchanged() {
                check(transport.exactCatalogExtension(pkg)?.versionCode==1L)
                checkProvenance()
                check(client.mangaInLibrary(destination.id) && client.mangaNote(card.id)==fixtureNote)
                check(client.manga(card.id).chapters.single().let { it.downloaded && it.read==true && it.bookmarked==true })
            }
            val target=java.nio.file.Path.of(requireNotNull(System.getenv("NOOIR_FIXTURE_SIGNED2")))
            val bytes=java.nio.file.Files.readAllBytes(target)
            val oldJar = java.nio.file.Files.walk(root).use { paths ->
                paths.filter { it.fileName.toString() == "nooir-signed-v1.6.1.jar" }.findFirst().orElseThrow()
            }
            val oldJarHash=dev.nooir.desktop.suwayomi.SuwayomiProcessManager.sha256(oldJar.toFile())
            val approved=review()
            check(approved["installedVersionCode"]=="1" && approved["targetVersionCode"]=="2")
            check(approved["installedSignerSha256"]==System.getenv("NOOIR_FIXTURE_SIGNER") &&
                approved["targetSignerSha256"]==approved["installedSignerSha256"])
            check(approved["targetApkSha256"]==System.getenv("NOOIR_FIXTURE_APK2_SHA"))
            check(rejected(execute(approved + ("targetApkSha256" to "0".repeat(64)))))
            unchanged()
            for (env in listOf("NOOIR_FIXTURE_UNSIGNED2","NOOIR_FIXTURE_WRONG","NOOIR_FIXTURE_TAMPERED")) {
                try {
                    java.nio.file.Files.copy(java.nio.file.Path.of(requireNotNull(System.getenv(env))),target,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    check(rejected(gql(reviewQuery))) { "Invalid target review accepted: " + env }
                    check(rejected(execute(approved))) { "Invalid target executed: " + env }
                    unchanged()
                } finally { java.nio.file.Files.write(target,bytes) }
            }
            println("PASS: actual reviewed update rejected stale digest and substituted unsigned/wrong-signer/tampered APKs without library mutation")
            fun jarNames():Set<String> = java.nio.file.Files.list(oldJar.parent).use { paths ->
                paths.filter { it.fileName.toString().endsWith(".jar") }.map { it.fileName.toString() }.toList().toSet()
            }
            val beforeJars=jarNames()
            try {
                java.nio.file.Files.copy(java.nio.file.Path.of(requireNotNull(System.getenv("NOOIR_FIXTURE_CHANGED_SOURCE"))),target,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                val changed=review()
                check(changed["targetApkSha256"]==System.getenv("NOOIR_FIXTURE_CHANGED_SHA"))
                check(changed["targetSignerSha256"]==approved["targetSignerSha256"])
                val failure=execute(changed)
                check(rejected(failure)) { "Source-ID-changing update accepted" }
                val log=root.resolve("server-output.log")
                val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
                while(!java.nio.file.Files.readString(log).contains("Update changes installed source identities") &&
                    System.nanoTime()<deadline) Thread.sleep(100)
                check(java.nio.file.Files.readString(log).contains("Update changes installed source identities")) {
                    "Failure did not reach the post-conversion source identity guard: " + failure
                }
                unchanged()
                check(jarNames()==beforeJars) { "Rejected candidate left a new JAR" }
                check(dev.nooir.desktop.suwayomi.SuwayomiProcessManager.sha256(oldJar.toFile())==oldJarHash)
                check(client.sources(0,100).sources.any{it.id==sourceId})
                check(client.sources(0,100).sources.none{it.id==9130000000000417L})
                println("PASS: actual post-conversion update rejection preserves old JAR, provenance, source and library")
            } finally { java.nio.file.Files.write(target,bytes) }
            check(review()==approved)
            val nativeReview=transport.reviewCatalogUpdate(advertised,store)
            check(nativeReview.targetApkSha256==approved["targetApkSha256"] &&
                nativeReview.targetSignerSha256==approved["targetSignerSha256"] &&
                nativeReview.installedApkSha256==approved["installedApkSha256"] &&
                nativeReview.targetVersionCode==2L)
            val nativeUpdated=transport.executeVerifiedCatalogUpdate(advertised,store,nativeReview)
            check(nativeUpdated.versionCode==2L)
            println("PASS: actual native desktop reviewed update transport against rebuilt backend")
            val updated=requireNotNull(transport.exactCatalogExtension(pkg))
            check(updated.installed && updated.versionCode==2L && updated.versionName=="1.6.2" && updated.sources==beforeUpdate.sources)
            check(java.nio.file.Files.isRegularFile(oldJar) && dev.nooir.desktop.suwayomi.SuwayomiProcessManager.sha256(oldJar.toFile())==oldJarHash)
            checkProvenance(2,requireNotNull(System.getenv("NOOIR_FIXTURE_APK2_SHA")))
            check(client.sources(0,100).sources.any { it.id==sourceId })
            check(client.mangaInLibrary(destination.id) && client.mangaNote(card.id)==fixtureNote)
            check(client.manga(card.id).chapters.single().let { it.downloaded && it.read==true && it.bookmarked==true })
            check(rejected(execute(approved))) { "Stale update replay accepted" }
            println("PASS: actual reviewed signed v1-to-v2 update and stale replay refusal; source, library, notes and downloads preserved")''')
    kt = replace_once(kt, '        } finally { java.nio.file.Files.writeString(index,originalIndex) }',
        '''        } finally { java.nio.file.Files.writeString(index,originalIndex) }
        manager.close()
        check(java.nio.file.Files.readString(root.resolve("server-output.log"))
            .contains("PASS: owned backend exited normally through private stdin pipe"))
        val releaseDeadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(20)
        while(dev.nooir.desktop.suwayomi.SuwayomiProcessManager.portOccupied(4567) &&
            System.nanoTime()<releaseDeadline) Thread.sleep(250)
        check(!dev.nooir.desktop.suwayomi.SuwayomiProcessManager.portOccupied(4567))
        manager = newManager()
        val restarted=manager.start(jar,startupTimeoutSeconds=150)
        checkProvenance(2,requireNotNull(System.getenv("NOOIR_FIXTURE_APK2_SHA")))
        val restartedApi=SuwayomiClient(restarted)
        val restartedTransport=DesktopBackupTransport(restarted)
        val restartedExtension=restartedTransport.exactCatalogExtension(pkg)
        check(restartedExtension?.versionCode == 2L && restartedExtension.installed) {
            "Persisted extension identity mismatch after graceful restart: version=" +
                restartedExtension?.versionCode + ", installed=" + restartedExtension?.installed
        }
        check(restartedApi.sources(0,100).sources.any { it.id == sourceId })
        check(restartedApi.mangaInLibrary(destination.id) && restartedApi.mangaNote(card.id)==fixtureNote)
        check(restartedApi.manga(card.id).chapters.single().let { it.downloaded && it.read==true && it.bookmarked==true })
        println("PASS: patched backend restart retains provenance, source, library, note, download and chapter flags")
        val atomicChapter = restartedApi.openOnlineChapter(card.id,chapter.id)
        check(atomicChapter.pageCount==2 && atomicChapter.syncConflict==null)
        // Reset explicitly inside the disposable fixture, then emulate a stale
        // desktop writer by attempting the same expected value twice.
        val resetQuery="mutation { updateChapter(input:{id:"+chapter.id+",patch:{lastPageRead:0}}){chapter{id lastPageRead}} }"
        val reset = java.net.http.HttpRequest.newBuilder(java.net.URI.create(restarted+"/api/graphql"))
            .header("Content-Type","application/json")
            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                """{"query":"""+dev.nooir.desktop.suwayomi.MiniJson.quote(resetQuery)+"}"))
            .build()
        val resetReply=java.net.http.HttpClient.newHttpClient().send(reset,java.net.http.HttpResponse.BodyHandlers.ofString())
        check(resetReply.statusCode()==200 && !(dev.nooir.desktop.suwayomi.MiniJson.parse(resetReply.body()) as Map<*,*>).containsKey("errors"))
        check(restartedApi.advanceManagedPosition(atomicChapter,0,1)==(true to 1))
        check(restartedApi.advanceManagedPosition(atomicChapter,0,1)==(false to 1))
        check(restartedApi.openOnlineChapter(card.id,chapter.id).lastPageRead==1)
        check(restartedApi.manga(card.id).chapters.single().let{it.read==true && it.bookmarked==true && it.downloaded})
        println("PASS: atomic managed progress compare-and-set rejects stale writer and preserves flags")
        restartedApi.updateChapterFlags(card.id,listOf(chapter.id),read=false)
        check(!restartedApi.finishManagedChapter(atomicChapter,0))
        check(restartedApi.manga(card.id).chapters.single().let{it.read==false && it.bookmarked==true && it.downloaded})
        check(restartedApi.finishManagedChapter(atomicChapter,1))
        check(!restartedApi.finishManagedChapter(atomicChapter,1))
        check(restartedApi.manga(card.id).chapters.single().let{it.read==true && it.bookmarked==true && it.downloaded && it.lastPageRead==1})
        println("PASS: atomic chapter completion rejects stale and duplicate writes, preserves bookmark and download")''')
    compile(py, str(PY), "exec")
    if check_only:
        print("PASS: exact fixture pins, adaptation anchors and generated Python syntax; no backend build or source mutation")
        return
    PY.write_text(py, encoding="utf-8", newline="\n")
    KT.write_text(kt, encoding="utf-8", newline="\n")
    try:
        subprocess.run([sys.executable, str(PY)], cwd=ROOT, check=True)
    finally:
        subprocess.run(["git", "restore", "--", str(PY), str(KT)], cwd=ROOT, check=True)

if __name__ == "__main__":
    main()
