package dev.nooir.desktop.suwayomi

import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Duration
import java.util.UUID

/** Pinned v2.4.2366 GraphQL backup API, local only. Explicit library-only operations. */
class DesktopBackupTransport(endpoint: String) {
    private val base: String
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NEVER).build()
    init {
        val u=URI(endpoint)
        require(u.scheme in setOf("http","https") && u.host in setOf("localhost","127.0.0.1","[::1]","::1") &&
            u.port in 1..65535 && u.rawUserInfo==null && u.rawQuery==null && u.rawFragment==null &&
            (u.rawPath.isNullOrEmpty() || u.rawPath=="/")) { "Use a localhost Suwayomi endpoint" }
        base=u.scheme+"://"+u.rawAuthority
    }
    data class Validation(val missingSources: List<DesktopBackupInspector.Source>, val missingTrackers: List<String>)
    data class RestoreTicket(val id:String, val state:String)
    private val maxBackup=32*1024*1024
    private val flags="includeManga: true, includeCategories: true, includeChapters: true, includeHistory: true, includeTracking: true, includeClientData: false, includeServerSettings: false"
    private fun builder(path:String)=HttpRequest.newBuilder(URI.create(base+path))
        .timeout(Duration.ofSeconds(120)).header("User-Agent","MihonNooir-Desktop-Backup")
    private fun response(req:HttpRequest, max:Int):ByteArray {
        val res=http.send(req,HttpResponse.BodyHandlers.ofInputStream())
        return res.body().use { body ->
            require(res.statusCode()==200) { "Suwayomi backup API HTTP "+res.statusCode() }
            body.readNBytes(max+1).also { require(it.size<=max) { "Backup API response exceeds size limit" } }
        }
    }
    private fun data(req:HttpRequest):Map<String,Any?> {
        val root=MiniJson.parse(response(req,2_000_000).toString(Charsets.UTF_8)).asObject()
        require((root["errors"] as? List<*>).isNullOrEmpty()) { "Suwayomi rejected the backup API request" }
        return root.obj("data")
    }
    private fun json(query:String)=data(builder("/api/graphql").header("Content-Type","application/json")
        .POST(HttpRequest.BodyPublishers.ofString("{\"query\":"+MiniJson.quote(query)+"}")).build())
    private fun digest(bytes:ByteArray):String=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    data class Review(val summary:DesktopBackupInspector.Summary,val validation:Validation,val sha256:String)
    private fun input(file:File,expectedSha256:String?=null):ByteArray {
        require(file.isFile && file.length() in 1L..maxBackup.toLong()) { "Invalid backup file size" }
        return file.inputStream().use{it.readNBytes(maxBackup+1)}.also{
            require(it.size<=maxBackup)
            require(expectedSha256==null||digest(it)==expectedSha256){"Backup changed since review; choose it again"}
            DesktopBackupInspector.inspect(it.inputStream())
        }
    }
    private fun upload(query:String,bytes:ByteArray):Map<String,Any?> {
        val boundary="nooir-"+UUID.randomUUID()
        val operations="{\"query\":"+MiniJson.quote(query)+",\"variables\":{\"file\":null}}"
        val prefix="--$boundary\r\nContent-Disposition: form-data; name=\"operations\"\r\n\r\n"+operations+
            "\r\n--$boundary\r\nContent-Disposition: form-data; name=\"map\"\r\n\r\n{\"0\":[\"variables.file\"]}"+
            "\r\n--$boundary\r\nContent-Disposition: form-data; name=\"0\"; filename=\"backup.tachibk\"\r\nContent-Type: application/octet-stream\r\n\r\n"
        val suffix="\r\n--$boundary--\r\n"
        return data(builder("/api/graphql").header("Content-Type","multipart/form-data; boundary=$boundary")
            .POST(HttpRequest.BodyPublishers.ofByteArrays(listOf(prefix.toByteArray(Charsets.UTF_8),bytes,suffix.toByteArray(Charsets.UTF_8)))).build())
    }
    private fun validateBytes(bytes:ByteArray):Validation {
        val query="query NooirValidate(\$file: Upload!) { validateBackup(input: { backup: \$file }) { missingSources { id name } missingTrackers { name } } }"
        val v=upload(query,bytes).obj("validateBackup")
        return Validation(v.list("missingSources").map { val s=it.asObject(); DesktopBackupInspector.Source(s.long("id"),s.str("name")) },
            v.list("missingTrackers").map { it.asObject().str("name") })
    }
    fun validate(file:File,expectedSha256:String?=null):Validation=validateBytes(input(file,expectedSha256))
    fun review(file:File):Review {
        val bytes=input(file)
        return Review(DesktopBackupInspector.inspect(bytes.inputStream()),validateBytes(bytes),digest(bytes))
    }
    /** Read only the configured stores and cached extension catalog. Never refresh repositories here. */
    fun extensionStores():List<DesktopBackupExtensions.Store> {
        val stores=mutableListOf<DesktopBackupExtensions.Store>()
        var offset=0
        while(true){
            val page=json("query NooirBackupStores { extensionStores(first: 100, offset: $offset) { totalCount nodes { name badgeLabel signingKey contactWebsite contactDiscord indexUrl isLegacy extensionListUrl } } }").obj("extensionStores")
            val total=page.int("totalCount");require(total in 0..1000)
            val rows=page.list("nodes");require(rows.size<=100 && offset+rows.size<=total)
            rows.forEach { raw ->
                val s=raw.asObject()
                stores.add(DesktopBackupExtensions.Store(s.str("indexUrl"),s.str("name"),s.str("badgeLabel"),
                    s.str("signingKey"),s.str("contactWebsite"),s["contactDiscord"] as? String,
                    s["isLegacy"] as? Boolean ?: error("Missing isLegacy"),s["extensionListUrl"] as? String))
            }
            offset+=rows.size
            if(offset==total)break
            require(rows.isNotEmpty()) { "Incomplete extension store listing" }
        }
        require(stores.map{it.indexUrl}.toSet().size==stores.size) { "Duplicate extension store listing" }
        return stores
    }
    private fun catalogExtension(e:Map<String,Any?>):DesktopBackupExtensions.Extension {
        val ids=e.obj("source").list("nodes").map{it.asObject().long("id")}.toSet()
        return DesktopBackupExtensions.Extension(e.str("pkgName"),e.str("name"),e["storeIndexUrl"] as? String,
            e["isInstalled"] as? Boolean ?: error("Missing install status"),
            e["isObsolete"] as? Boolean ?: error("Missing obsolete status"),ids,
            (e["versionCodeLong"] as? String)?.toLongOrNull(),e["versionName"] as? String,e["hasUpdate"] as? Boolean)
    }

    /** Pinned ExtensionQuery.ExtensionFilter.pkgName.equalTo. Refuse duplicate or
     * unexpected rows; a single install never needs to scan every catalogue page. */
    fun exactCatalogExtension(pkgName:String):DesktopBackupExtensions.Extension? {
        require(pkgName.length<=250 && pkgName.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")))
        val page=json("query NooirExactCatalog { extensions(filter: { pkgName: { equalTo: "+MiniJson.quote(pkgName)+" } }, first: 2, offset: 0) { totalCount nodes { pkgName name storeIndexUrl isInstalled isObsolete versionCodeLong versionName hasUpdate source { nodes { id } } } } }").obj("extensions")
        val rows=page.list("nodes")
        require(page.int("totalCount") in 0..1 && rows.size==page.int("totalCount")) { "Package absent, ambiguous or incomplete" }
        return rows.singleOrNull()?.asObject()?.let(::catalogExtension)?.also {
            require(it.pkgName==pkgName) { "Unexpected package returned by server" }
        }
    }

    fun extensionCatalog():List<DesktopBackupExtensions.Extension> {
        val all=mutableListOf<DesktopBackupExtensions.Extension>()
        var offset=0
        while(true){
            val page=json("query NooirBackupCatalog { extensions(first: 50, offset: $offset) { totalCount nodes { pkgName name storeIndexUrl isInstalled isObsolete versionCodeLong versionName hasUpdate source { nodes { id } } } } }").obj("extensions")
            val total=page.int("totalCount");require(total in 0..20_000)
            val rows=page.list("nodes");require(rows.size<=50 && offset+rows.size<=total)
            rows.forEach{raw->all.add(catalogExtension(raw.asObject()))}
            offset+=rows.size
            if(offset==total)break
            require(rows.isNotEmpty()) { "Incomplete extension catalog" }
        }
        require(all.map{it.pkgName}.toSet().size==all.size) { "Duplicate extension package" }
        return all
    }
    fun extensionPlan(file:File,evidence:DesktopLegacyRepoIndex.Evidence?=null,expectedSha256:String?=null):DesktopBackupExtensions.Plan {
        val bytes=input(file,expectedSha256)
        val summary=DesktopBackupInspector.inspect(bytes.inputStream())
        val missing=validateBytes(bytes).missingSources.map{it.id}.toSet()
        val stores=extensionStores()
        val raw=extensionCatalog()
        val catalog=if(evidence==null)raw else DesktopLegacyRepoIndex.enrich(summary,stores,raw,evidence)
        return DesktopBackupExtensions.plan(summary,stores,catalog,missing)
    }
    /** Install only a separately approved cached exact match, never add or refresh a repository.
     * Suwayomi performs the install; its package execution is a trust decision, not a sandbox.
     * A lost response may mean a partial install. No retries or automatic rollback.
     */
    fun installReviewedExtension(file:File, approved:DesktopBackupExtensions.Recovery,evidence:DesktopLegacyRepoIndex.Evidence?=null,expectedSha256:String?=null):Set<Long> {
        val fresh=DesktopBackupExtensions.recoverable(extensionPlan(file,evidence,expectedSha256))
        require(fresh.any{it==approved}) { "Extension plan changed; review again before installing" }
        val result=json("mutation NooirRecoverExtension { updateExtension(input: { id: "+
            MiniJson.quote(approved.pkgName)+", patch: { install: true } }) { extension { pkgName storeIndexUrl isInstalled source { nodes { id } } } } }")
            .obj("updateExtension").obj("extension")
        require(result.str("pkgName")==approved.pkgName && result["storeIndexUrl"]==approved.indexUrl &&
            result["isInstalled"]==true) { "Server did not confirm expected extension; inspect WebUI" }
        val exposed=result.obj("source").list("nodes").map{it.asObject().long("id")}.toSet()
        val installed=extensionCatalog().singleOrNull{it.pkgName==approved.pkgName}
        require(installed!=null && installed.installed && installed.indexUrl==approved.indexUrl &&
            installed.versionCode==approved.versionCode && installed.versionName==approved.versionName) { "Installed package not confirmed" }
        val store=extensionStores().singleOrNull{it.indexUrl==approved.indexUrl}
        require(store?.signingKey==approved.signingKey) { "Repository identity changed; inspect WebUI" }
        val missing=validate(file,expectedSha256).missingSources.map{it.id}.toSet()
        val restored=approved.sourceIds.intersect(exposed).intersect(installed.sources)-missing
        require(restored==approved.sourceIds) { "Package installed, but some requested sources remain unavailable; inspect WebUI" }
        return restored
    }
    enum class CatalogInstallStage(val userMessage: String) {
        REVIEW("Installation stopped before contacting the installer. Review the package and repository again."),
        MUTATION("The backend did not confirm the install request. Check Installed and backend logs before retrying."),
        VERIFY("The install response was received, but package or source verification failed. Check Installed and backend logs before retrying.")
    }
    enum class CatalogInstallReadback(val detail:String) {
        NOT_CHECKED(""), UNAVAILABLE("Installed state could not be read."),
        NOT_INSTALLED("Backend currently reports not installed."),
        INSTALLED("Backend reports installed; identity and source acceptance still require review."),
        MISSING("Package no longer exists in the current catalogue.")
    }
    class CatalogInstallFailure(val stage: CatalogInstallStage, cause: Exception,
        val readback:CatalogInstallReadback=CatalogInstallReadback.NOT_CHECKED):
        IllegalStateException(listOf(stage.userMessage,readback.detail).filter{it.isNotBlank()}.joinToString(" "), cause)
    private fun readbackAfterInstallFailure(pkgName:String):CatalogInstallReadback {
        return try {
            when(exactCatalogExtension(pkgName)?.installed) {
                true -> CatalogInstallReadback.INSTALLED
                false -> CatalogInstallReadback.NOT_INSTALLED
                null -> CatalogInstallReadback.MISSING
            }
        } catch (e:InterruptedException) {
            Thread.currentThread().interrupt()
            CatalogInstallReadback.UNAVAILABLE
        } catch (e:java.util.concurrent.CancellationException) { throw e }
        catch (e:Exception) { CatalogInstallReadback.UNAVAILABLE }
    }

    /**
     * Native catalogue installation, with the same exact-identity checks as backup
     * recovery. Caller must display and obtain explicit approval of the package and
     * store before invoking. No automatic install, refresh, retry or downgrade.
     */
    fun installCatalogExtension(approved:DesktopBackupExtensions.Extension,
                                approvedStore:DesktopBackupExtensions.Store):Set<Long> {
        var stage = CatalogInstallStage.REVIEW
        try {
        require(!approved.installed && !approved.obsolete &&
            approved.pkgName.length<=250 && approved.pkgName.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) &&
            approved.indexUrl==approvedStore.indexUrl &&
            approved.versionCode!=null && approved.versionCode>=0 && !approved.versionName.isNullOrBlank()) {
            "Package requires complete identity and version information"
        }
        val identity=DesktopBackupInspector.Store(approvedStore.name,approvedStore.indexUrl,
            approvedStore.signingKey,approvedStore.legacy,approvedStore.extensionListUrl.orEmpty())
        require(identity.reviewableHttps && identity.signingKey.isNotBlank()) { "Repository requires review" }
        require(extensionStores().singleOrNull{it.indexUrl==approvedStore.indexUrl}==approvedStore &&
            exactCatalogExtension(approved.pkgName)==approved) {
            "Catalogue changed; review again"
        }
        stage = CatalogInstallStage.MUTATION
        val result=json("mutation NooirRecoverExtension { updateExtension(input: { id: "+
            MiniJson.quote(approved.pkgName)+", patch: { install: true } }) { extension { pkgName storeIndexUrl isInstalled source { nodes { id } } } } }")
            .obj("updateExtension").obj("extension")
        require(result.str("pkgName")==approved.pkgName && result["storeIndexUrl"]==approvedStore.indexUrl &&
            result["isInstalled"]==true) { "Installation not confirmed" }
        stage = CatalogInstallStage.VERIFY
        val exposed=result.obj("source").list("nodes").map{it.asObject().long("id")}.toSet()
        val installed=exactCatalogExtension(approved.pkgName)
        require(installed!=null && installed.installed && installed.indexUrl==approvedStore.indexUrl &&
            installed.versionCode==approved.versionCode && installed.versionName==approved.versionName &&
            extensionStores().singleOrNull{it.indexUrl==approvedStore.indexUrl}==approvedStore &&
            installed.sources.isNotEmpty() && exposed==installed.sources && installed.sources.containsAll(approved.sources)) {
            "Installation status uncertain; review the catalogue before retrying"
        }
        return installed.sources
        } catch (e: java.util.concurrent.CancellationException) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CatalogInstallFailure(stage, e)
        } catch (e: Exception) {
            val readback=if(stage==CatalogInstallStage.REVIEW)CatalogInstallReadback.NOT_CHECKED else readbackAfterInstallFailure(approved.pkgName)
            throw CatalogInstallFailure(stage, e, readback)
        }
    }
    /** Evidence returned by a managed backend; this is not an execution token. */
    data class VerifiedUpdateReview(
        val pkgName: String,
        val repository: String,
        val installedVersionCode: Long,
        val installedVersionName: String,
        val installedSignerSha256: String,
        val installedApkSha256: String,
        val targetVersionCode: Long,
        val targetVersionName: String,
        val targetApkSha256: String,
        val targetSignerSha256: String,
    )

    /** Explicit read-only artifact verification. Never calls the legacy updater.
     * The original pinned server lacks this API: report unavailable, not verified.
     */
    fun reviewCatalogUpdate(approved: DesktopBackupExtensions.Extension,
                            approvedStore: DesktopBackupExtensions.Store): VerifiedUpdateReview {
        require(approved.installed && approved.hasUpdate == true && !approved.obsolete &&
            approved.pkgName.length <= 128 &&
            approved.pkgName.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) &&
            approved.versionCode != null && approved.versionCode >= 0 &&
            !approved.versionName.isNullOrBlank() && approved.sources.isNotEmpty() &&
            0L !in approved.sources && approved.indexUrl == approvedStore.indexUrl) {
            "Select an installed extension with a current update"
        }
        val identity = DesktopBackupInspector.Store(approvedStore.name, approvedStore.indexUrl,
            approvedStore.signingKey, approvedStore.legacy, approvedStore.extensionListUrl.orEmpty())
        require(identity.reviewableHttps && approvedStore.signingKey.isNotBlank()) { "Repository requires review" }
        fun checkCurrent() {
            require(exactCatalogExtension(approved.pkgName) == approved &&
                extensionStores().singleOrNull { it.indexUrl == approvedStore.indexUrl } == approvedStore) {
                "Catalogue or repository changed; reload and review again"
            }
        }
        checkCurrent()
        val fields = "pkgName repository installedVersionCode installedVersionName installedSignerSha256 installedApkSha256 targetVersionCode targetVersionName targetApkSha256 targetSignerSha256"
        val row = json("mutation NooirVerifyUpdateReview { reviewExtensionUpdate(input: { pkgName: " +
            MiniJson.quote(approved.pkgName) + " }) { " + fields + " } }").obj("reviewExtensionUpdate")
        fun sha(key: String): String = row.str(key).also {
            require(it.matches(Regex("[0-9a-f]{64}"))) { "Invalid verified digest" }
        }
        fun code(key: String): Long = row.str(key).toLongOrNull()
            ?.takeIf { it >= 0 && it <= Int.MAX_VALUE.toLong() } ?: error("Invalid verified version")
        val result = VerifiedUpdateReview(row.str("pkgName"), row.str("repository"),
            code("installedVersionCode"), row.str("installedVersionName"),
            sha("installedSignerSha256"), sha("installedApkSha256"),
            code("targetVersionCode"), row.str("targetVersionName"),
            sha("targetApkSha256"), sha("targetSignerSha256"))
        require(result.pkgName == approved.pkgName && result.repository == approvedStore.indexUrl &&
            result.installedVersionCode == approved.versionCode && result.installedVersionName == approved.versionName &&
            result.targetVersionCode > result.installedVersionCode &&
            result.targetVersionName.isNotBlank() && result.targetVersionName.length <= 16 &&
            result.targetSignerSha256 == result.installedSignerSha256) { "Backend review identity mismatch" }
        checkCurrent()
        return result
    }

    enum class VerifiedUpdateStage { REVIEW, MUTATION, READBACK }
    enum class VerifiedUpdateReadback { NOT_CHECKED, OLD_VERSION, TARGET_VERSION, OTHER_STATE, UNAVAILABLE }
    class VerifiedUpdateFailure(val stage: VerifiedUpdateStage,
                                val readback: VerifiedUpdateReadback, cause: Exception):
        IllegalStateException(if(stage == VerifiedUpdateStage.REVIEW)
            "Update stopped before execution; reload and review again."
        else "Update outcome requires inspection. Reload installed extensions; do not automatically retry.", cause)

    /**
     * Candidate transport, intentionally not connected to any UI install button.
     * Caller must obtain explicit approval and own a validated managed backend.
     * Never fallback to legacy update, uninstall/reinstall, or automatic retry.
     */
    internal fun executeVerifiedCatalogUpdate(
        approved: DesktopBackupExtensions.Extension,
        approvedStore: DesktopBackupExtensions.Store,
        review: VerifiedUpdateReview,
    ): DesktopBackupExtensions.Extension {
        var stage = VerifiedUpdateStage.REVIEW
        fun requireIdle() {
            val jobs=json("query NooirLibraryUpdateStatus { libraryUpdateStatus { jobsInfo { isRunning } } }")
                .obj("libraryUpdateStatus").obj("jobsInfo")
            require(jobs["isRunning"]==false) { "Finish library updates first" }
            val downloads=json("query NooirDownloadStatus { downloadStatus { state queue { state } } }").obj("downloadStatus")
            require(downloads.str("state") in setOf("STARTED","STOPPED")) { "Unknown downloader state" }
            val queue=downloads.list("queue")
            require(queue.size<=10000 && queue.all{it.asObject().str("state") in setOf("FINISHED","ERROR")}) {
                "Finish active downloads first"
            }
        }
        fun isTarget(row:DesktopBackupExtensions.Extension?):Boolean =
            row!=null && row.installed && !row.obsolete &&
                row.pkgName==review.pkgName && row.indexUrl==review.repository &&
                row.versionCode==review.targetVersionCode && row.versionName==review.targetVersionName &&
                row.sources==approved.sources
        try {
            requireIdle()
            require(reviewCatalogUpdate(approved,approvedStore)==review) { "Update review changed" }
            requireIdle()
            require(exactCatalogExtension(approved.pkgName)==approved &&
                extensionStores().singleOrNull{it.indexUrl==approvedStore.indexUrl}==approvedStore) {
                "Installed extension or repository changed"
            }
            val values=linkedMapOf(
                "pkgName" to review.pkgName, "repository" to review.repository,
                "installedVersionCode" to review.installedVersionCode.toString(),
                "installedVersionName" to review.installedVersionName,
                "installedSignerSha256" to review.installedSignerSha256, "installedApkSha256" to review.installedApkSha256,
                "targetVersionCode" to review.targetVersionCode.toString(), "targetVersionName" to review.targetVersionName,
                "targetApkSha256" to review.targetApkSha256, "targetSignerSha256" to review.targetSignerSha256)
            val args=values.entries.joinToString(","){(key,value)->key+":"+MiniJson.quote(value)}
            stage=VerifiedUpdateStage.MUTATION
            val returned=json("mutation NooirExecuteVerifiedUpdate { executeReviewedExtensionUpdate(input: { "+args+
                " }) { "+values.keys.joinToString(" ")+" } }").obj("executeReviewedExtensionUpdate")
            require(values.all{(key,value)->returned[key]==value}) { "Update response identity mismatch" }
            stage=VerifiedUpdateStage.READBACK
            val current=exactCatalogExtension(approved.pkgName)
            require(isTarget(current) && extensionStores().singleOrNull{it.indexUrl==approvedStore.indexUrl}==approvedStore) {
                "Updated extension state not confirmed"
            }
            return requireNotNull(current)
        } catch(e:java.util.concurrent.CancellationException){throw e}
        catch(e:InterruptedException){
            Thread.currentThread().interrupt()
            throw VerifiedUpdateFailure(stage,if(stage==VerifiedUpdateStage.REVIEW)VerifiedUpdateReadback.NOT_CHECKED else VerifiedUpdateReadback.UNAVAILABLE,e)
        } catch(e:Exception){
            val readback=if(stage==VerifiedUpdateStage.REVIEW) VerifiedUpdateReadback.NOT_CHECKED else try {
                val current=exactCatalogExtension(approved.pkgName)
                when {
                    current==approved -> VerifiedUpdateReadback.OLD_VERSION
                    isTarget(current) -> VerifiedUpdateReadback.TARGET_VERSION
                    else -> VerifiedUpdateReadback.OTHER_STATE
                }
            } catch(interrupted:InterruptedException) {
                Thread.currentThread().interrupt()
                VerifiedUpdateReadback.UNAVAILABLE
            } catch(cancelled:java.util.concurrent.CancellationException){throw cancelled}
            catch(failed:Exception){VerifiedUpdateReadback.UNAVAILABLE}
            throw VerifiedUpdateFailure(stage,readback,e)
        }
    }

    /** Explicit reviewed removal of an installed third-party package only.
     * No manga, chapter, download or note deletion is requested.
     */
    fun uninstallCatalogExtension(approved:DesktopBackupExtensions.Extension) {
        require(approved.installed && approved.sources.isNotEmpty() && 0L !in approved.sources &&
            approved.pkgName.length<=250 &&
            approved.pkgName.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) &&
            approved.versionCode!=null && !approved.versionName.isNullOrBlank()) { "Review an installed third-party extension first" }
        // Keep the backup transport self-contained: legacy desktop tests compile
        // it independently of SuwayomiClient. Fail closed on missing/unknown states.
        val jobs=json("query NooirLibraryUpdateStatus { libraryUpdateStatus { jobsInfo { isRunning } } }")
            .obj("libraryUpdateStatus").obj("jobsInfo")
        require(jobs["isRunning"]==false) { "Finish library updates before uninstalling" }
        val downloads=json("query NooirDownloadStatus { downloadStatus { state queue { state } } }").obj("downloadStatus")
        require(downloads.str("state") in setOf("STARTED","STOPPED")) { "Unknown downloader state" }
        val queue=downloads.list("queue")
        require(queue.size<=10000 && queue.all{it.asObject().str("state") in setOf("FINISHED","ERROR")}) {
            "Finish active downloads before uninstalling"
        }
        require(exactCatalogExtension(approved.pkgName)==approved) { "Extension changed; reload and review" }
        // Obsolete packages may disappear entirely and return a null extension.
        val payload=json("mutation NooirUninstallExtension { updateExtension(input: { id: "+
            MiniJson.quote(approved.pkgName)+", patch: { uninstall: true } }) { extension { pkgName isInstalled } } }")
            .obj("updateExtension")["extension"]
        if(payload!=null) {
            val row=payload.asObject()
            require(row.str("pkgName")==approved.pkgName && row["isInstalled"]==false) { "Uninstall response not confirmed" }
        }
        val fresh=exactCatalogExtension(approved.pkgName)
        require(fresh==null || !fresh.installed) { "Uninstall not confirmed; reload before retrying" }
    }

    /** Pinned v2.4.2366 AddExtensionStoreInput. Explicit user consent only.
     * Upstream may canonicalize a legacy URL or follow indexV2, and upserts
     * its canonical row. A changed response is reported, never rolled back
     * automatically. No package installation is requested here.
     */
    fun addReviewedRepository(indexUrl:String):DesktopBackupExtensions.Store {
        require(indexUrl.length in 12..2048 && indexUrl == indexUrl.trim() &&
            indexUrl.none { it.isISOControl() }) { "Invalid repository URL" }
        val uri=URI(indexUrl)
        val host=uri.host.orEmpty().lowercase()
        require(uri.scheme=="https" && host.contains('.') && !host.endsWith(".local") &&
            !host.endsWith(".localhost") && !host.endsWith(".internal") &&
            host.any{it.isLetter()} && !host.matches(Regex("[0-9.]+")) &&
            uri.rawUserInfo==null && uri.rawQuery==null && uri.rawFragment==null &&
            (uri.port==-1 || uri.port==443) &&
            uri.rawPath.orEmpty().endsWithAnyRepositorySuffix()) { "Use a trusted public HTTPS repository index URL" }
        val before=extensionStores()
        require(before.none{it.indexUrl==indexUrl}) { "Repository already configured" }
        val result=json("mutation NooirAddRepository { addExtensionStore(input: { indexUrl: "+
            MiniJson.quote(indexUrl)+" }) { extensionStore { name badgeLabel signingKey contactWebsite contactDiscord indexUrl isLegacy extensionListUrl } } }")
            .obj("addExtensionStore").obj("extensionStore")
        val actual=result.str("indexUrl")
        val after=extensionStores()
        val store=after.singleOrNull{it.indexUrl==actual}
        require(store!=null && store.signingKey.isNotBlank() && store.signingKey==result.str("signingKey") &&
            DesktopBackupInspector.Store(store.name,store.indexUrl,store.signingKey,store.legacy,store.extensionListUrl.orEmpty()).reviewableHttps &&
            before.all { existing -> after.contains(existing) }) {
            "Repository response or existing identity changed; inspect the catalogue before any installation"
        }
        return store
    }

    private fun String.endsWithAnyRepositorySuffix():Boolean =
        listOf("/repo.json","/index.min.json","/index.pb","/index.json").any{endsWith(it)}

    /** Explicit remote refresh, not a side effect of opening the UI. Upstream
     * may update repository metadata and catalogue records; no APK install. */
    fun refreshExtensionCatalogue() {
        json("mutation NooirRefreshCatalogue { fetchExtensions(input: {}) { clientMutationId } }")
            .obj("fetchExtensions")
    }

    fun export(target:File, includeExtensionStores:Boolean=false) = exportSnapshot(target,includeExtensionStores,true)
    private fun exportSnapshot(target:File,includeExtensionStores:Boolean,portable:Boolean) {
        require(!target.exists()) { "Choose a new backup filename" }
        val parent=target.absoluteFile.parentFile
        require(parent.isDirectory) { "Backup destination folder is missing" }
        val path=json("mutation NooirExport { createBackup(input: { flags: { $flags } }) { url } }").obj("createBackup").str("url")
        require(path.matches(Regex("/api/graphql/files/backup/[A-Za-z0-9_.-]+\\.tachibk")) && !path.contains("..")) {
            "Unexpected backup download path"
        }
        val raw=response(builder(path).GET().build(),maxBackup)
        DesktopBackupInspector.inspect(raw.inputStream(),allowEmpty=true)
        val payload=if(portable) DesktopBackupInspector.portableServerExport(raw) else raw
        val bytes=if(includeExtensionStores) DesktopBackupExtensions.withStores(payload,extensionStores()) else payload
        DesktopBackupInspector.inspect(bytes.inputStream(),allowEmpty=true)
        val temp=Files.createTempFile(parent.toPath(),".nooir-backup-",".tmp")
        try {
            Files.newOutputStream(temp).use{it.write(bytes)}
            // No replacement, including if a file appeared while downloading.
            Files.move(temp,target.toPath())
        } finally { Files.deleteIfExists(temp) }
    }
    /** Save a separate recovery snapshot first; never automatically retry an ambiguous restore. */
    fun beginRestore(file:File,recovery:File,expectedSha256:String?=null,expectedValidation:Validation?=null):RestoreTicket {
        require(file.canonicalFile!=recovery.canonicalFile) { "Recovery backup must be separate" }
        val bytes=input(file,expectedSha256)
        val validation=validateBytes(bytes)
        require(expectedValidation==null||validation==expectedValidation){"Backup validation changed; review again"}
        // Preserve the server's exact recovery snapshot, not a normalized portable export.
        exportSnapshot(recovery,false,false)
        val query="mutation NooirRestore(\$file: Upload!) { restoreBackup(input: { backup: \$file, flags: { $flags } }) { id status { state } } }"
        val result=upload(query,bytes).obj("restoreBackup")
        val id=result.str("id")
        require(id.matches(Regex("[0-9]{1,30}"))) { "Restore started but returned an invalid ID; check WebUI" }
        val state=(result["status"] as? Map<*,*>)?.get("state") as? String ?: "UNKNOWN"
        return RestoreTicket(id,state)
    }
    fun await(ticket:RestoreTicket,timeoutSeconds:Long=300):String {
        require(ticket.id.matches(Regex("[0-9]{1,30}")) && timeoutSeconds in 1..600)
        var state=ticket.state
        val deadline=System.nanoTime()+Duration.ofSeconds(timeoutSeconds).toNanos()
        while(state!="SUCCESS" && state!="FAILURE"){
            if(System.nanoTime()>=deadline)return "UNKNOWN"
            Thread.sleep(1000)
            val result=json("query NooirRestoreStatus { restoreStatus(id: "+MiniJson.quote(ticket.id)+") { state } }")
            state=(result["restoreStatus"] as? Map<*,*>)?.get("state") as? String ?: return "UNKNOWN"
        }
        return state
    }
}
