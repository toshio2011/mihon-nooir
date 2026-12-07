package dev.nooir.desktop.compose

import com.sun.net.httpserver.HttpServer
import dev.nooir.desktop.suwayomi.DesktopBackupExtensions
import dev.nooir.desktop.suwayomi.DesktopBackupInspector
import dev.nooir.desktop.suwayomi.DesktopBackupTransport
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

/** Local synthetic fixture; never downloads or executes an extension APK. */
fun main() {
    val dir = Files.createTempDirectory("compose-backup-qa").toFile()
    val repo = "https://example.org/repo.json"
    val store = DesktopBackupExtensions.Store(repo, "Synthetic", "QA", "synthetic-key", "https://example.org", null, true, null)
    val raw = ByteArrayOutputStream().also { bytes ->
        GZIPOutputStream(bytes).use { gz ->
            for (id in 42..44) gz.write(byteArrayOf(10, 5, 8, id.toByte(), 18, 1, 120))
        }
    }.toByteArray()
    val input = dir.resolve("fixture.tachibk").apply {
        writeBytes(DesktopBackupExtensions.withStores(raw, listOf(store)))
    }
    val original = input.readBytes()
    // Verify legacy input stays read-only and malformed gzip/protobuf is rejected before transport.
    fun gzip(payload:ByteArray):ByteArray=ByteArrayOutputStream().also{out->
        GZIPOutputStream(out).use{it.write(payload)}
    }.toByteArray()
    val invalidFiles=listOf(
        byteArrayOf(1,2,3),
        gzip(byteArrayOf(10,20,8,42)), // truncated length-delimited manga
        gzip(byteArrayOf(10,3,8,42,0)), // illegal zero tag
        gzip(byteArrayOf(1,0,0,0,0,0,0,0,0,10,5,8,42,18,1,120)), // forbidden field zero before valid manga
        gzip(byteArrayOf(10,2,8,42)), // missing manga URL
        gzip(byteArrayOf(0)), // no valid records
    )
    invalidFiles.forEachIndexed{index,bytes->
        val invalid=dir.resolve("invalid-$index.tachibk").apply{writeBytes(bytes)}
        check(runCatching{DesktopBackupInspector.inspect(invalid)}.isFailure)
        check(invalid.readBytes().contentEquals(bytes))
    }
    // The same supported serialized payload remains readable under a neutral filename.
    val copy=dir.resolve("backup-copy.pb.gz").apply{writeBytes(original)}
    check(DesktopBackupInspector.inspect(copy)==DesktopBackupInspector.inspect(input))
    println("PASS: malformed backup inputs rejected without modification; filename-independent inspection")
    // Wire fields checked against BackupManga, BackupChapter, BackupHistory and
    // Backup at the pinned Mihon v0.21.3 revision. Include non-favorite records.
    fun varint(value:Long):ByteArray {
        var n=value
        val out=ByteArrayOutputStream()
        while((n and 127L.inv())!=0L){out.write(((n and 127L) or 128L).toInt());n=n ushr 7}
        out.write(n.toInt())
        return out.toByteArray()
    }
    fun scalar(field:Int,value:Long)=varint(field.toLong()*8)+varint(value)
    fun bytes(field:Int,payload:ByteArray)=varint(field.toLong()*8+2)+varint(payload.size.toLong())+payload
    fun string(field:Int,value:String)=bytes(field,value.toByteArray(Charsets.UTF_8))
    val chapter=string(1,"/chapter/1")+string(2,"Chapter 1")+scalar(4,1)+scalar(5,1)+scalar(6,7)
    val history=string(1,"/chapter/1")+scalar(2,1_700_000_000_000L)
    val manga=scalar(1,42)+string(2,"/manga/1")+string(3,"Synthetic book")+
        bytes(16,chapter)+scalar(17,1)+bytes(104,history)
    val outsideLibrary=scalar(1,43)+string(2,"/manga/2")+scalar(100,0)
    val category=string(1,"Reading")+scalar(2,1)
    val source=string(1,"Synthetic source")+scalar(2,42)
    val detailedBytes=gzip(bytes(1,manga)+bytes(1,outsideLibrary)+bytes(2,category)+bytes(101,source))
    val detailed=dir.resolve("progress-and-history.tachibk").apply{writeBytes(detailedBytes)}
    val detail=DesktopBackupInspector.inspect(detailed)
    check(detail.mangas==2 && detail.favorites==1 && detail.categories==1)
    check(detail.chapters==1 && detail.read==1 && detail.bookmarks==1 && detail.progressed==1 && detail.history==1)
    check(detail.referencedSourceIds==setOf(42L,43L))
    check(detail.sources.single()==DesktopBackupInspector.Source(42,"Synthetic source"))
    check(detailed.readBytes().contentEquals(detailedBytes))
    println("PASS: pinned-schema synthetic legacy backup preserves inspected library, category, chapter, bookmark, progress and history counts")

    val recovery = dir.resolve("before-restore.tachibk")
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val operations = java.util.Collections.synchronizedList(mutableListOf<String>())
    val installed = java.util.concurrent.atomic.AtomicBoolean(false)
    val registered = java.util.concurrent.atomic.AtomicBoolean(true)
    val addCalls = java.util.concurrent.atomic.AtomicInteger(0)
    val repositoryKey = java.util.concurrent.atomic.AtomicReference("synthetic-key")
    fun repositoryNode() = """{"name":"Synthetic","badgeLabel":"QA","signingKey":"${repositoryKey.get()}","contactWebsite":"https://example.org","contactDiscord":null,"indexUrl":"$repo","isLegacy":true,"extensionListUrl":null}"""
    fun node(id: Int, pkg: String, active: Boolean) =
        """{"pkgName":"$pkg","name":"Synthetic $id","storeIndexUrl":"$repo","isInstalled":$active,"isObsolete":false,"source":{"nodes":[{"id":"$id"}]}}"""
    server.createContext("/api/graphql") { exchange ->
        try {
            val q = exchange.requestBody.readNBytes(200_001).toString(Charsets.ISO_8859_1)
            val data = when {
                "NooirValidate" in q -> {
                    val missing = (42..44).filter { it != 43 || !installed.get() }.joinToString(",") {
                        """{"id":"$it","name":"Synthetic $it"}"""
                    }
                    """{"data":{"validateBackup":{"missingSources":[$missing],"missingTrackers":[]}}}"""
                }
                "NooirExport" in q -> {
                    check("includeServerSettings: false" in q)
                    operations.add("snapshot")
                    """{"data":{"createBackup":{"url":"/api/graphql/files/backup/synthetic.tachibk"}}}"""
                }
                "NooirRestore(" in q -> {
                    check(recovery.isFile && recovery.readBytes().contentEquals(raw))
                    check("includeServerSettings: false" in q)
                    operations.add("restore")
                    """{"data":{"restoreBackup":{"id":"123","status":{"state":"SUCCESS"}}}}"""
                }
                "NooirBackupStores" in q ->
                    if (registered.get()) """{"data":{"extensionStores":{"totalCount":1,"nodes":[${repositoryNode()}]}}}"""
                    else """{"data":{"extensionStores":{"totalCount":0,"nodes":[]}}}"""
                "NooirAddRepository" in q -> {
                    check(repo in q && registered.compareAndSet(false,true))
                    addCalls.incrementAndGet()
                    """{"data":{"addExtensionStore":{"extensionStore":${repositoryNode()}}}}"""
                }
                "NooirBackupCatalog" in q -> {
                    val nodes = listOf(node(42,"synthetic.bad",false), node(43,"synthetic.good",installed.get())).joinToString(",")
                    """{"data":{"extensions":{"totalCount":2,"nodes":[$nodes]}}}"""
                }
                "NooirRecoverExtension" in q && "synthetic.bad" in q -> {
                    operations.add("bad")
                    """{"errors":[{"message":"Unavailable synthetic package"}]}"""
                }
                "NooirRecoverExtension" in q && "synthetic.good" in q -> {
                    operations.add("good")
                    check(installed.compareAndSet(false, true))
                    val extension = node(43,"synthetic.good",true)
                    """{"data":{"updateExtension":{"extension":$extension}}}"""
                }
                else -> error("Unexpected fixture operation")
            }.toByteArray()
            exchange.sendResponseHeaders(200, data.size.toLong())
            exchange.responseBody.use { it.write(data) }
        } finally { exchange.close() }
    }
    server.createContext("/api/graphql/files/backup/synthetic.tachibk") { exchange ->
        exchange.sendResponseHeaders(200, raw.size.toLong())
        exchange.responseBody.use { it.write(raw) }
    }
    server.start()
    try {
        val api = DesktopBackupTransport("http://127.0.0.1:" + server.address.port)
        val summary = DesktopBackupInspector.inspect(input)
        check(summary.favorites == 3 && summary.referencedSourceIds == setOf(42L,43L,44L))
        val reviewed=api.review(input)
        check(reviewed.summary==summary && reviewed.validation.missingSources.size==3)
        check(reviewed.sha256.matches(Regex("[0-9a-f]{64}")))
        // Change only a manga URL byte: inspection counts and source IDs are identical.
        val changedRaw=gzip(byteArrayOf(10,5,8,42,18,1,121,10,5,8,43,18,1,120,10,5,8,44,18,1,120))
        val changed=dir.resolve("changed.tachibk").apply{writeBytes(DesktopBackupExtensions.withStores(changedRaw,listOf(store)))}
        check(DesktopBackupInspector.inspect(changed)==summary)
        check(runCatching{api.beginRestore(changed,recovery,reviewed.sha256,reviewed.validation)}.isFailure)
        check(runCatching{api.extensionPlan(changed,expectedSha256=reviewed.sha256)}.isFailure)
        check(!recovery.exists() && operations.isEmpty())
        val approvedRepo=summary.stores.single()
        registered.set(false)
        check(api.extensionPlan(input,expectedSha256=reviewed.sha256).stores.single().state == DesktopBackupExtensions.StoreState.MISSING_REVIEW)
        check(addCalls.get()==0)
        check(runCatching { api.restoreReviewedRepository(changed,approvedRepo,reviewed.sha256) }.isFailure)
        check(runCatching { api.restoreReviewedRepository(input,approvedRepo.copy(signingKey="not-reviewed"),reviewed.sha256) }.isFailure)
        check(addCalls.get()==0)
        check(api.restoreReviewedRepository(input,approvedRepo,reviewed.sha256)==store)
        check(addCalls.get()==1)
        check(api.restoreReviewedRepository(input,approvedRepo,reviewed.sha256)==store)
        check(addCalls.get()==1)
        repositoryKey.set("different-key")
        check(runCatching { api.restoreReviewedRepository(input,approvedRepo,reviewed.sha256) }.isFailure)
        check(addCalls.get()==1)
        registered.set(false)
        check(runCatching { api.restoreReviewedRepository(input,approvedRepo,reviewed.sha256) }.isFailure)
        check(addCalls.get()==2 && registered.get())
        repositoryKey.set("synthetic-key")
        println("PASS: approved missing repository recovery; changed backup and approval rejected; existing key conflict and returned key mismatch stop recovery")
        val plan = api.extensionPlan(input,expectedSha256=reviewed.sha256)
        val approved = DesktopBackupExtensions.recoverable(plan)
        check(approved.map { it.pkgName } == listOf("synthetic.bad", "synthetic.good"))
        check(plan.sources.single { it.id == 44L }.state == DesktopBackupExtensions.SourceState.UNRESOLVED)
        check(operations.isEmpty())
        check(api.await(api.beginRestore(input,recovery,reviewed.sha256,reviewed.validation)) == "SUCCESS")
        check(operations.toList() == listOf("snapshot","restore"))
        val results = DesktopBackupExtensions.recoverBatch(approved) {
            api.installReviewedExtension(input,it,expectedSha256=reviewed.sha256)
        }
        check(results.map { it.needsReview } == listOf(true,false))
        check(results.last().confirmed == setOf(43L))
        check(api.validate(input).missingSources.map { it.id }.toSet() == setOf(42L,44L))
        check(operations.toList() == listOf("snapshot","restore","bad","good"))
        check(input.readBytes().contentEquals(original))
        check(DesktopBackupInspector.inspect(input) == summary)
        check(recovery.readBytes().contentEquals(raw))
        check(runCatching { api.export(recovery) }.isFailure)
        println("PASS: partial extension recovery preserves backup and continues after failure")
    } finally {
        server.stop(0)
        dir.deleteRecursively()
    }
}
