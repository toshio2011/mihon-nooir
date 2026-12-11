package dev.nooir.desktop.compose

import com.sun.net.httpserver.HttpServer
import dev.nooir.desktop.suwayomi.DesktopBackupTransport
import dev.nooir.desktop.suwayomi.SuwayomiClient
import dev.nooir.desktop.suwayomi.CategoryInclusion
import dev.nooir.desktop.suwayomi.SuwayomiChapter
import dev.nooir.desktop.suwayomi.SuwayomiMigrationSnapshot
import dev.nooir.desktop.suwayomi.SuwayomiMigrationNotes
import dev.nooir.desktop.suwayomi.SuwayomiMigrationTracks
import dev.nooir.desktop.suwayomi.SuwayomiTrack
import dev.nooir.desktop.suwayomi.planMangaCopy
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Test the real transport without downloading, executing or contacting any extension. */
fun main() {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val url = "https://example.org/synthetic/repo.json"
    val installed = AtomicBoolean(false)
    val calls = AtomicInteger(0)
    val rejectMutation = AtomicBoolean(false)
    val loseResponse = AtomicBoolean(false)
    val exactQueries = AtomicInteger(0)
    val fullQueries = AtomicInteger(0)
    val duplicateRows = AtomicBoolean(false)
    val updateAvailable = AtomicBoolean(false)
    val verifiedReviewCalls = AtomicInteger(0)
    val verifiedExecutionCalls = AtomicInteger(0)
    val executionMode = java.util.concurrent.atomic.AtomicReference("valid")
    val reviewMode = java.util.concurrent.atomic.AtomicReference("valid")
    val membership = AtomicBoolean(false)
    val categoryIds = java.util.concurrent.atomic.AtomicReference(setOf(1))
    val createdCategory = java.util.concurrent.atomic.AtomicReference<String?>(null)
    val categoryWrites = AtomicInteger(0)
    val categoryMoved = java.util.concurrent.atomic.AtomicBoolean(false)
    val trackLinked=AtomicBoolean(false)
    val trackerLoggedIn=AtomicBoolean(true)
    val trackerOAuth=AtomicBoolean(false)
    val trackerLoginWrites=AtomicInteger(0)
    val trackerLogoutWrites=AtomicInteger(0)
    val trackRefreshed=AtomicBoolean(false)
    val trackEdited=AtomicBoolean(false)
    val updateRunning=AtomicBoolean(false)
    val updateWrites=AtomicInteger(0)
    val note=java.util.concurrent.atomic.AtomicReference<String?>(null)
    val chunked=AtomicBoolean(false)
    val noteWrites=AtomicInteger(0)
    val uninstallWrites=AtomicInteger(0)
    val pendingDownloads=AtomicBoolean(false)
    val sourceUrl = java.util.concurrent.atomic.AtomicReference("https://example.org/manga/1")
    val key = java.util.concurrent.atomic.AtomicReference("synthetic-key")
    val version = java.util.concurrent.atomic.AtomicReference("7")
    fun node(): String =
        """{"pkgName":"synthetic.catalog","name":"Synthetic catalog extension","storeIndexUrl":"$url","isInstalled":${installed.get()},"isObsolete":false,"hasUpdate":${updateAvailable.get()},"versionCodeLong":"${version.get()}","versionName":"1.${version.get()}","source":{"nodes":[{"id":"42"}]}}"""
    fun trackNode():String = """{"id":7,"mangaId":1,"trackerId":9,"remoteId":"123456789012","title":"Synthetic tracker manga","lastChapterRead":${if(trackEdited.get())5.0 else if(trackRefreshed.get())4.0 else 2.0},"totalChapters":12,"private":true,"status":1,"displayScore":"8"}"""
    server.createContext("/api/graphql") { exchange ->
        try {
            val q = exchange.requestBody.readNBytes(200001).toString(Charsets.UTF_8)
            val body = when {
                "NooirTrackers" in q -> """{"data":{"trackers":{"totalCount":1,"nodes":[{"id":9,"name":"QA Tracker","isLoggedIn":${trackerLoggedIn.get()},"supportsPrivateTracking":true,"authUrl":${if(trackerOAuth.get())"\"https://example.org/oauth\"" else "null"}}]}}}"""
                "NooirLoginTracker" in q -> {
                    check("\"variables\"" in q&&"\"username\":\"fixture-user\"" in q&&"\"password\":\"fixture-pass\"" in q&&trackerLoggedIn.compareAndSet(false,true))
                    trackerLoginWrites.incrementAndGet()
                    """{"data":{"loginTrackerCredentials":{"isLoggedIn":true,"tracker":{"id":9,"isLoggedIn":true}}}}"""
                }
                "NooirLogoutTracker" in q -> {
                    check(trackerLoggedIn.compareAndSet(true,false))
                    trackerLogoutWrites.incrementAndGet()
                    """{"data":{"logoutTracker":{"isLoggedIn":false,"tracker":{"id":9,"isLoggedIn":false}}}}"""
                }
                "NooirTracks" in q -> """{"data":{"manga":{"id":1,"trackRecords":{"totalCount":${if(trackLinked.get())1 else 0},"nodes":[${if(trackLinked.get())trackNode() else ""}]}}}}"""
                "NooirSearchTracker" in q -> """{"data":{"searchTracker":{"trackSearches":[{"trackerId":9,"remoteId":"123456789012","title":"Synthetic tracker manga","totalChapters":12}]}}}"""
                "NooirBindTracker" in q -> {
                    check("private: true" in q&&"remoteId: 123456789012" in q&&trackLinked.compareAndSet(false,true))
                    """{"data":{"bindTrack":{"trackRecord":${trackNode()}}}}"""
                }
                "NooirRefreshTracker" in q -> {
                    check(trackLinked.get()&&trackRefreshed.compareAndSet(false,true))
                    """{"data":{"fetchTrack":{"trackRecord":${trackNode()}}}}"""
                }
                "NooirTrackerOptions" in q -> """{"data":{"tracker":{"id":9,"isLoggedIn":true,"statuses":[{"value":1,"name":"Reading"}],"scores":["0","8","9"]}}}"""
                "NooirEditTrack" in q -> {
                    check(trackLinked.get()&&"lastChapterRead: 5.0" in q&&trackEdited.compareAndSet(false,true))
                    """{"data":{"updateTrack":{"trackRecord":${trackNode()}}}}"""
                }
                "NooirUnlinkTracker" in q -> {
                    check("deleteRemoteTrack: false" in q&&trackLinked.compareAndSet(true,false))
                    """{"data":{"unbindTrack":{"trackRecord":null}}}"""
                }
                "NooirMangaNote" in q -> {
                    val rows=if(chunked.get())"""{"mangaId":1,"key":"webUI_notes_length","value":"2"}""" else
                        note.get()?.let{"""{"mangaId":1,"key":"webUI_notes","value":"$it"}"""} .orEmpty()
                    """{"data":{"manga":{"id":1,"meta":[$rows]}}}"""
                }
                "NooirSaveMangaNote" in q -> {
                    check("webUI_notes" in q && "New note" in q)
                    note.set("New note");noteWrites.incrementAndGet()
                    """{"data":{"setMangaMeta":{"meta":{"mangaId":1,"key":"webUI_notes","value":"New note"}}}}"""
                }
                "NooirMangaMembership" in q -> """{"data":{"manga":{"id":1,"inLibrary":${membership.get()}}}}"""
                "NooirLibraryMembership" in q -> {
                    membership.set("inLibrary: true" in q)
                    """{"data":{"updateManga":{"manga":{"id":1,"inLibrary":${membership.get()}}}}}"""
                }
                "NooirLibraryUpdateStatus" in q -> """{"data":{"libraryUpdateStatus":{"jobsInfo":{"isRunning":${updateRunning.get()},"totalJobs":2,"finishedJobs":0,"skippedCategoriesCount":0,"skippedMangasCount":1}}}}"""
                "NooirRequestLibraryUpdate" in q -> {
                    check("categories: [2]" in q && updateRunning.compareAndSet(false,true))
                    updateWrites.incrementAndGet()
                    """{"data":{"updateLibrary":{"updateStatus":{"jobsInfo":{"isRunning":true,"totalJobs":2,"finishedJobs":0,"skippedCategoriesCount":0,"skippedMangasCount":1}}}}}"""
                }
                "NooirCreateCategory" in q -> {
                    check(createdCategory.compareAndSet(null,"Favorites"))
                    categoryWrites.incrementAndGet()
                    """{"data":{"createCategory":{"category":{"id":3,"name":"Favorites","order":3}}}}"""
                }
                "NooirRenameCategory" in q -> {
                    check("id: 3" in q && createdCategory.compareAndSet("Favorites","Favorites renamed"))
                    categoryWrites.incrementAndGet()
                    """{"data":{"updateCategory":{"category":{"id":3,"name":"Favorites renamed","order":3}}}}"""
                }
                "NooirMoveCategory" in q -> {
                    check("id: 3" in q && "position: 1" in q && categoryMoved.compareAndSet(false,true))
                    categoryWrites.incrementAndGet()
                    """{"data":{"updateCategoryOrder":{"categories":[{"id":0,"name":"Default","order":0},{"id":3,"name":"Favorites renamed","order":1},{"id":1,"name":"Reading","order":2},{"id":2,"name":"Finished","order":3}]}}}"""
                }
                "NooirCategories" in q -> {
                    if(categoryMoved.get()) """{"data":{"categories":{"totalCount":3,"nodes":[{"id":3,"name":"Favorites renamed","order":1},{"id":1,"name":"Reading","order":2},{"id":2,"name":"Finished","order":3}]}}}"""
                    else {
                    val extra=createdCategory.get()
                    val nodes=if(extra==null)"" else """,{"id":3,"name":"$extra","order":3}"""
                    """{"data":{"categories":{"totalCount":${if(extra==null)2 else 3},"nodes":[{"id":1,"name":"Reading","order":1},{"id":2,"name":"Finished","order":2}$nodes]}}}"""
                    }
                }
                "NooirMangaCategoryIds" in q -> {
                    val ids = categoryIds.get()
                    val nodes = ids.joinToString(",") { """{"id":$it}""" }
                    """{"data":{"manga":{"id":1,"categories":{"totalCount":${ids.size},"nodes":[$nodes]}}}}"""
                }
                "NooirSetMangaCategories" in q -> {
                    check("addToCategories: [2]" in q && "removeFromCategories: [1]" in q)
                    categoryIds.set(setOf(2))
                    """{"data":{"updateMangaCategories":{"manga":{"id":1}}}}"""
                }
                "query NooirManga {" in q -> """{"data":{"manga":{"id":1,"title":"Synthetic manga","author":"QA","description":"Updated description","status":"ONGOING","genre":["Mystery"],"realUrl":"${sourceUrl.get()}","updateStrategy":"ALWAYS_UPDATE","chaptersAge":"86400","source":{"displayName":"Fixture"},"firstUnreadChapter":null,"chapters":{"nodes":[]}}}}"""
                "NooirBackupStores" in q ->
                    """{"data":{"extensionStores":{"totalCount":1,"nodes":[{"name":"Synthetic","badgeLabel":"QA","signingKey":"${key.get()}","contactWebsite":"https://example.org","contactDiscord":null,"indexUrl":"$url","isLegacy":true,"extensionListUrl":null}]}}}"""
                "NooirExactCatalog" in q -> {
                    exactQueries.incrementAndGet()
                    check("equalTo:" in q && "synthetic.catalog" in q)
                    if (duplicateRows.get()) """{"data":{"extensions":{"totalCount":2,"nodes":[${node()},${node()}]}}}"""
                    else """{"data":{"extensions":{"totalCount":1,"nodes":[${node()}]}}}"""
                }
                "NooirBackupCatalog" in q -> {
                    fullQueries.incrementAndGet()
                    """{"data":{"extensions":{"totalCount":1,"nodes":[${node()}]}}}"""
                }
                "NooirDownloadStatus" in q -> {
                    val queue=if(pendingDownloads.get())"""{"state":"QUEUED","tries":0,"position":0,"chapter":{"id":3,"mangaId":1,"name":"Fixture"},"manga":{"id":1,"title":"Fixture"}}""" else ""
                    """{"data":{"downloadStatus":{"state":"STOPPED","queue":[$queue]}}}"""
                }
                "NooirVerifyUpdateReview" in q -> {
                    verifiedReviewCalls.incrementAndGet()
                    val mode = reviewMode.get()
                    if(mode=="unsupported") """{"errors":[{"message":"Unknown field"}]}"""
                    else {
                        val signer="a".repeat(64)
                        val targetSigner=if(mode=="signer") "b".repeat(64) else signer
                        val targetHash=if(mode=="digest") "invalid" else "c".repeat(64)
                        val targetVersion=if(mode=="downgrade") "6" else "8"
                        val repo=if(mode=="repo") "https://other.example/repo.json" else url
                        val result="""{"data":{"reviewExtensionUpdate":{"pkgName":"synthetic.catalog","repository":"$repo","installedVersionCode":"7","installedVersionName":"1.7","installedSignerSha256":"$signer","installedApkSha256":"${"d".repeat(64)}","targetVersionCode":"$targetVersion","targetVersionName":"1.8","targetApkSha256":"$targetHash","targetSignerSha256":"$targetSigner"}}}"""
                        if(mode=="stale") version.set("9")
                        result
                    }
                }
                "NooirExecuteVerifiedUpdate" in q -> {
                    verifiedExecutionCalls.incrementAndGet()
                    check("executeReviewedExtensionUpdate" in q && "synthetic.catalog" in q &&
                        "targetApkSha256" in q && "installedApkSha256" in q &&
                        "c".repeat(64) in q && "d".repeat(64) in q)
                    val mode=executionMode.get()
                    if(mode=="reject") """{"errors":[{"message":"synthetic backend rejection"}]}"""
                    else {
                        version.set("8");updateAvailable.set(false)
                        val signer="a".repeat(64)
                        val targetHash=if(mode=="bad-response") "b".repeat(64) else "c".repeat(64)
                        if(mode=="lost") """{"errors":[{"message":"synthetic lost response"}]}"""
                        else """{"data":{"executeReviewedExtensionUpdate":{"pkgName":"synthetic.catalog","repository":"$url","installedVersionCode":"7","installedVersionName":"1.7","installedSignerSha256":"$signer","installedApkSha256":"${"d".repeat(64)}","targetVersionCode":"8","targetVersionName":"1.8","targetApkSha256":"$targetHash","targetSignerSha256":"$signer"}}}"""
                    }
                }
                "NooirUninstallExtension" in q -> {
                    check("uninstall: true" in q && installed.compareAndSet(true,false))
                    uninstallWrites.incrementAndGet()
                    """{"data":{"updateExtension":{"extension":{"pkgName":"synthetic.catalog","isInstalled":false}}}}"""
                }
                "NooirRecoverExtension" in q -> {
                    check("synthetic.catalog" in q && "install: true" in q)
                    calls.incrementAndGet()
                    if (rejectMutation.get()) """{"errors":[{"message":"synthetic private diagnostic"}]}"""
                    else {
                        check(installed.compareAndSet(false,true))
                        if (loseResponse.get()) """{"errors":[{"message":"synthetic uncertain response"}]}"""
                        else """{"data":{"updateExtension":{"extension":${node()}}}}"""
                    }
                }
                else -> error("Unexpected operation")
            }.toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        } finally { exchange.close() }
    }
    server.start()
    try {
        val api = DesktopBackupTransport("http://127.0.0.1:" + server.address.port)
        val store = api.extensionStores().single()
        val item = api.extensionCatalog().single()
        check(!item.installed && calls.get() == 0)
        check((runCatching { api.installCatalogExtension(item.copy(versionCode = null), store) }.exceptionOrNull() as? DesktopBackupTransport.CatalogInstallFailure)?.stage == DesktopBackupTransport.CatalogInstallStage.REVIEW)
        key.set("changed-key")
        check(runCatching { api.installCatalogExtension(item, store) }.isFailure)
        key.set("synthetic-key")
        version.set("8")
        check(runCatching { api.installCatalogExtension(item, store) }.isFailure)
        check(calls.get() == 0)
        version.set("7")
        duplicateRows.set(true)
        check(runCatching { api.installCatalogExtension(item, store) }.isFailure)
        check(calls.get() == 0)
        duplicateRows.set(false)
        rejectMutation.set(true)
        val rejected = runCatching { api.installCatalogExtension(item, store) }.exceptionOrNull() as? DesktopBackupTransport.CatalogInstallFailure
        check(rejected?.stage == DesktopBackupTransport.CatalogInstallStage.MUTATION)
        check(rejected?.message?.contains("synthetic private diagnostic") == false)
        check(!installed.get() && calls.get() == 1)
        check(rejected?.readback == DesktopBackupTransport.CatalogInstallReadback.NOT_INSTALLED)
        check(fullQueries.get() == 1)
        rejectMutation.set(false)
        check(api.installCatalogExtension(item, store) == setOf(42L))
        check(calls.get() == 2 && api.extensionCatalog().single().installed)
        check(runCatching { api.installCatalogExtension(item, store) }.isFailure)
        check(calls.get() == 2)
        check(fullQueries.get() == 2 && exactQueries.get() >= 4)
        installed.set(false)
        loseResponse.set(true)
        val uncertain = runCatching { api.installCatalogExtension(item, store) }.exceptionOrNull() as? DesktopBackupTransport.CatalogInstallFailure
        check(uncertain?.readback == DesktopBackupTransport.CatalogInstallReadback.INSTALLED)
        check(calls.get() == 3 && installed.get() && fullQueries.get() == 2)
        println("PASS: reviewed catalogue install and stale identity refusal")
        println("PASS: targeted lookup and uncertain mutation readback")
        updateAvailable.set(true)
        val advertised=requireNotNull(api.exactCatalogExtension(item.pkgName))
        check(advertised.installed&&advertised.hasUpdate==true&&advertised.versionCode==7L&&calls.get()==3)
        val verified=api.reviewCatalogUpdate(advertised,store)
        check(verified.targetVersionCode==8L&&verified.installedVersionCode==7L&&verified.targetSignerSha256=="a".repeat(64))
        check(verified.targetApkSha256=="c".repeat(64)&&verifiedReviewCalls.get()==1&&calls.get()==3)
        for(mode in listOf("unsupported","signer","digest","downgrade","repo","stale")){
            reviewMode.set(mode)
            check(runCatching{api.reviewCatalogUpdate(advertised,store)}.isFailure)
            check(calls.get()==3)
        }
        version.set("7");reviewMode.set("valid")
        check(runCatching{api.reviewCatalogUpdate(advertised.copy(versionCode=6L),store)}.isFailure)
        check(verifiedReviewCalls.get()==7)
        println("PASS: verified read-only update review, unsupported backend, signer/digest/version/repository mismatch and stale readback rejection")
        fun execute()=api.executeVerifiedCatalogUpdate(advertised,store,verified)
        fun failure()=runCatching{execute()}.exceptionOrNull() as? DesktopBackupTransport.VerifiedUpdateFailure
        pendingDownloads.set(true)
        check(failure()?.stage==DesktopBackupTransport.VerifiedUpdateStage.REVIEW)
        pendingDownloads.set(false);updateRunning.set(true)
        check(failure()?.stage==DesktopBackupTransport.VerifiedUpdateStage.REVIEW)
        updateRunning.set(false)
        check(runCatching{api.executeVerifiedCatalogUpdate(advertised,store,verified.copy(targetApkSha256="0".repeat(64)))}.isFailure)
        reviewMode.set("unsupported")
        check(failure()?.stage==DesktopBackupTransport.VerifiedUpdateStage.REVIEW)
        reviewMode.set("valid")
        check(verifiedExecutionCalls.get()==0)
        executionMode.set("reject")
        check(failure()?.readback==DesktopBackupTransport.VerifiedUpdateReadback.OLD_VERSION)
        check(verifiedExecutionCalls.get()==1)
        for(mode in listOf("lost","bad-response")){
            executionMode.set(mode)
            check(failure()?.readback==DesktopBackupTransport.VerifiedUpdateReadback.TARGET_VERSION)
            version.set("7");updateAvailable.set(true)
        }
        check(verifiedExecutionCalls.get()==3)
        executionMode.set("valid")
        check(execute().let{it.versionCode==8L&&it.sources==advertised.sources&&it.installed})
        check(failure()?.stage==DesktopBackupTransport.VerifiedUpdateStage.REVIEW)
        check(verifiedExecutionCalls.get()==4&&calls.get()==3&&uninstallWrites.get()==0)
        version.set("7");updateAvailable.set(true)
        println("PASS: reviewed execution transport guards active work, stale approval, unsupported backend, no retry on uncertain response, exact readback and replay refusal")

        updateAvailable.set(false)
        check(api.exactCatalogExtension(item.pkgName)?.hasUpdate==false&&calls.get()==3)
        println("PASS: read-only update availability, installed version unchanged and no install mutation")
        val client = SuwayomiClient("http://127.0.0.1:" + server.address.port)
        check(!client.mangaInLibrary(1))
        check(client.setMangaInLibrary(1, true) && client.mangaInLibrary(1))
        check(client.mangaCategoryIds(1) == setOf(1))
        check(runCatching { client.setMangaCategories(1, emptySet(), setOf(2)) }.isFailure)
        client.setMangaCategories(1, setOf(1), setOf(2))
        check(client.mangaCategoryIds(1) == setOf(2))
        check(!client.setMangaInLibrary(1, false) && !client.mangaInLibrary(1))
        println("PASS: verified membership, category changes and stale review refusal")
        check(runCatching{client.createCategory("reading")}.isFailure)
        val created=client.createCategory("Favorites")
        check(created.id==3&&created.name=="Favorites")
        check(runCatching{client.renameCategory(created.copy(name="Stale"),"Favorites renamed")}.isFailure)
        val renamed=client.renameCategory(created,"Favorites renamed")
        check(renamed.name=="Favorites renamed"&&categoryWrites.get()==2)
        check(client.categories().map{it.name}==listOf("Reading","Finished","Favorites renamed"))
        check(client.mangaCategoryIds(1)==setOf(2))
        println("PASS: category creation and rename with readback and existing membership preserved")
        val beforeMove=client.categories()
        check(runCatching{client.moveCategory(beforeMove,0,1)}.isFailure)
        check(runCatching{client.moveCategory(beforeMove.dropLast(1),1,2)}.isFailure)
        check(client.moveCategory(beforeMove,3,1).map{it.id}==listOf(3,1,2))
        check(runCatching{client.moveCategory(beforeMove,3,2)}.isFailure)
        check(categoryWrites.get()==3&&client.mangaCategoryIds(1)==setOf(2))
        println("PASS: verified category reorder, stale review and default-category refusal")
        check(!client.libraryUpdateStatus().running)
        check(runCatching{client.requestLibraryUpdate(999)}.isFailure)
        check(client.requestLibraryUpdate(2).running)
        check(client.libraryUpdateStatus().running)
        check(runCatching{client.requestLibraryUpdate(2)}.isFailure&&updateWrites.get()==1)
        println("PASS: explicit library update, category validation and active update refusal")
        val detail = client.manga(1)
        check(detail.description == "Updated description" && detail.sourceName == "Fixture" && detail.genres == listOf("Mystery"))
        check(detail.status == "ONGOING" && detail.chaptersAgeSeconds == 86400L && detail.realUrl == sourceUrl.get())
        for (unsafe in listOf("file:///tmp/test", "javascript:alert(1)", "https://user:password@example.org/test", "relative/path")) {
            sourceUrl.set(unsafe)
            check(client.manga(1).realUrl == null)
        }
        println("PASS: fresh detail metadata and source URL validation")
        check(client.setMangaInLibrary(1,true))
        val connected=client.trackers().single()
        val disconnected=client.logoutTracker(connected)
        check(!disconnected.loggedIn&&trackerLogoutWrites.get()==1)
        check(runCatching{client.logoutTracker(connected)}.isFailure)
        trackerOAuth.set(true)
        val oauth=client.trackers().single()
        check(oauth.oauthLogin&&!oauth.loggedIn)
        check(runCatching{client.loginTrackerCredentials(oauth,"fixture-user","fixture-pass")}.isFailure)
        check(client.trackerSettingsUrl().path=="/settings/tracking")
        trackerOAuth.set(false)
        val tracker=client.loginTrackerCredentials(disconnected,"fixture-user","fixture-pass")
        check(trackerLoginWrites.get()==1&&tracker.loggedIn&&tracker.supportsPrivate&&client.tracks(1).isEmpty())
        check(runCatching{client.loginTrackerCredentials(disconnected,"fixture-user","fixture-pass")}.isFailure)
        println("PASS: tracker credential variables, reviewed logout, OAuth handoff and stale account refusal")
        val match=client.searchTracker(tracker,"Synthetic").single()
        trackerLoggedIn.set(false)
        check(runCatching{client.bindTracker(1,tracker,match,true)}.isFailure)
        trackerLoggedIn.set(true)
        val linked=client.bindTracker(1,tracker,match,true)
        check(linked.remoteId==123456789012L&&linked.privateTrack&&linked.chapter==2.0)
        check(runCatching{client.bindTracker(1,tracker,match,true)}.isFailure)
        val refreshed=client.refreshTracker(linked)
        check(refreshed.chapter==4.0)
        check(runCatching{client.unlinkTracker(linked)}.isFailure)
        check(runCatching{client.editTrack(refreshed,status=999)}.isFailure)
        check(runCatching{client.editTrack(refreshed,chapter=13.0)}.isFailure)
        check(runCatching{client.editTrack(refreshed,score="invalid")}.isFailure)
        check(runCatching{client.editTrack(refreshed,status=1,chapter=5.0)}.isFailure)
        val edited=client.editTrack(refreshed,chapter=5.0)
        check(edited.chapter==5.0&&client.tracks(1).single()==edited)
        check(runCatching{client.editTrack(refreshed,chapter=6.0)}.isFailure)
        client.unlinkTracker(edited)
        check(client.tracks(1).isEmpty())
        println("PASS: tracker options, explicit progress edit, invalid inputs and stale refusal")
        println("PASS: tracker discovery, search, reviewed private link, refresh and local-only unlink")
        check(client.mangaNote(1)==null)
        check(client.saveMangaNote(1,null,"New note")=="New note")
        check(client.mangaNote(1)=="New note")
        check(runCatching{client.saveMangaNote(1,null,"Overwrite")}.isFailure)
        check(runCatching{client.saveMangaNote(1,"New note","a".repeat(4001))}.isFailure)
        chunked.set(true)
        check(runCatching{client.mangaNote(1)}.isFailure)
        check(runCatching{client.saveMangaNote(1,"New note","Overwrite")}.isFailure&&noteWrites.get()==1)
        chunked.set(false)
        check(client.mangaNote(1)=="New note")
        check(!client.setMangaInLibrary(1,false))
        println("PASS: manga notes, stale review refusal and chunked note preservation")
        val reviewedRemoval=requireNotNull(api.exactCatalogExtension(item.pkgName))
        check(reviewedRemoval.installed)
        check(runCatching{api.uninstallCatalogExtension(reviewedRemoval)}.isFailure&&uninstallWrites.get()==0)
        updateRunning.set(false)
        pendingDownloads.set(true)
        check(runCatching{api.uninstallCatalogExtension(reviewedRemoval)}.isFailure&&uninstallWrites.get()==0)
        pendingDownloads.set(false)
        check(runCatching{api.uninstallCatalogExtension(reviewedRemoval.copy(versionName="stale"))}.isFailure&&uninstallWrites.get()==0)
        api.uninstallCatalogExtension(reviewedRemoval)
        check(!installed.get()&&uninstallWrites.get()==1)
        println("PASS: reviewed extension removal and active operation refusal")
    } finally { server.stop(0) }
    val appearanceRoot=java.nio.file.Files.createTempDirectory("nooir-appearance-test-")
    try {
        val store=AppearancePreferenceStore(appearanceRoot)
        check(store.load()==AppearancePreferences())
        val choice=AppearancePreferences(false,NooirAccent.PINK)
        store.save(choice)
        check(AppearancePreferenceStore(appearanceRoot).load()==choice)
        check(nooirAppearance(choice).primary==NooirAccent.PINK.light)
        check(nooirAppearance(choice.copy(dark=true)).primary==NooirAccent.PINK.dark)
        check(nooirAppearance(AppearancePreferences()).primary==androidx.compose.material3.darkColorScheme().primary)
        val file=appearanceRoot.resolve("appearance-preferences-v1.txt")
        java.nio.file.Files.writeString(file,"FUTURE_FORMAT")
        check(runCatching{store.save(choice)}.isFailure)
        check(java.nio.file.Files.readString(file)=="FUTURE_FORMAT")
        println("PASS: appearance persistence, original default and invalid-file protection")
    } finally { appearanceRoot.toFile().deleteRecursively() }
    val displayRoot=java.nio.file.Files.createTempDirectory("nooir-library-display-test-")
    try {
        val store=LibraryDisplayStore(displayRoot)
        check(store.load()==LibraryDisplayPreferences())
        check(store.load().layout.width==150 && store.load().unreadBadges)
        for(layout in LibraryLayout.entries) for(badges in listOf(true,false)){
            val choice=LibraryDisplayPreferences(layout,badges)
            store.save(choice)
            check(LibraryDisplayStore(displayRoot).load()==choice)
        }
        val file=displayRoot.resolve("library-display-v1.txt")
        val invalid="NOOIR_LIBRARY_DISPLAY_V2\nFUTURE\ntrue\n"
        java.nio.file.Files.writeString(file,invalid)
        check(runCatching{store.load()}.isFailure)
        check(runCatching{store.save(LibraryDisplayPreferences())}.isFailure)
        check(java.nio.file.Files.readString(file)==invalid)
        println("PASS: library display persistence, original default and invalid-file protection")
    } finally { displayRoot.toFile().deleteRecursively() }
    // Duplicate and missing chapter matches must never write ambiguous flags.
    val from=SuwayomiMigrationSnapshot(1,"Original","A",true,setOf(2),listOf(
        SuwayomiChapter(10,"1",1.0,1,true,true,3,true),
        SuwayomiChapter(11,"2",2.0,2,false,true,0,false),
        SuwayomiChapter(12,"2 alt",2.0,3,false,false,0,true),
        SuwayomiChapter(13,"3",3.0,4,false,true,0,false),
        SuwayomiChapter(14,"4",4.0,5,false,false,0,true)))
    val to=SuwayomiMigrationSnapshot(2,"Destination","B",false,setOf(3),listOf(
        SuwayomiChapter(20,"1",1.0,1,false,false,0,false),
        SuwayomiChapter(21,"2",2.0,2,false,false,0,false),
        SuwayomiChapter(22,"4",4.0,3,false,true,0,true)))
    val preview=planMangaCopy(from,to)
    check(preview.markRead==listOf(20)&&preview.bookmark==listOf(20)&&preview.unmatched==3&&preview.categories==setOf(2,3))
    check(runCatching{planMangaCopy(from,from)}.isFailure)
    check(runCatching{planMangaCopy(from,to.copy(chapters=to.chapters.map{it.copy(read=null)}))}.isFailure)
    check(SuwayomiMigrationNotes("original",null).canCopy)
    check(SuwayomiMigrationNotes("original","").canCopy)
    check(SuwayomiMigrationNotes("original","existing").conflict&&!SuwayomiMigrationNotes("original","existing").canCopy)
    check(!SuwayomiMigrationNotes("same","same").conflict&&!SuwayomiMigrationNotes("same","same").canCopy)
    val originalTrack=SuwayomiTrack(1,1,9,123456789012L,"Manga",3.0,12,true,1,"8")
    check(SuwayomiMigrationTracks(listOf(originalTrack),emptyList()).missing==listOf(originalTrack))
    check(SuwayomiMigrationTracks(listOf(originalTrack),listOf(originalTrack.copy(id=2,mangaId=2))).missing.isEmpty())
    val conflictingTrack=originalTrack.copy(id=2,mangaId=2,remoteId=123456789013L)
    check(SuwayomiMigrationTracks(listOf(originalTrack),listOf(conflictingTrack)).conflicts==listOf(originalTrack))
    println("PASS: migration ambiguity refusal, positive-only flags, category union and note conflict preservation")
    // Explicit CI-only opt-in. Default smoke runs remain network-free.
    System.getenv("NOOIR_REAL_EXTENSION_FIXTURE_JAR")?.let { verifyRealSignedFixture(java.io.File(it)) }
}

/** Exercises the actual pinned installer, APK conversion/class loading and reader.
 * Only an independently signed, locally built synthetic APK is served by the
 * test HTTPS repository. Never use an existing user library or third-party APK. */
private fun verifyRealSignedFixture(jar:java.io.File) {
    check(System.getenv("GITHUB_ACTIONS") == "true") { "Real fixture is isolated CI only" }
    val root = java.nio.file.Files.createTempDirectory("nooir-real-extension-fixture-")
    val manager = dev.nooir.desktop.suwayomi.SuwayomiProcessManager(root = root)
    val pkg = "dev.nooir.qa.extension"
    val sourceId = 9130000000000416L
    val repo = "https://127.0.0.1/repo.json"
    try {
        val endpoint = manager.start(jar, startupTimeoutSeconds = 150)
        val transport = DesktopBackupTransport(endpoint)
        val client = SuwayomiClient(endpoint)
        check(transport.extensionStores().isEmpty()) { "Fixture backend must start with no configured stores" }
        check(client.library(0, 100).mangas.isEmpty()) { "Fixture backend must start with an empty library" }
        // Seed ONLY the loopback QA repository through the real backend mutation.
        // The production public-HTTPS repository admission policy is unchanged.
        val request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(endpoint + "/api/graphql"))
            .timeout(java.time.Duration.ofSeconds(60)).header("Content-Type","application/json")
            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                """{"query":"mutation FixtureStore { addExtensionStore(input:{indexUrl:\"https://127.0.0.1/repo.json\"}) { extensionStore { indexUrl } } }"}"""
            )).build()
        val response = java.net.http.HttpClient.newHttpClient().send(request,java.net.http.HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200 && !response.body().contains("\"errors\"")) { "Synthetic repository registration failed: " + response.body().take(1000) }
        val store = transport.extensionStores().single()
        check(store.indexUrl == repo && store.signingKey.equals(System.getenv("NOOIR_FIXTURE_SIGNER"),ignoreCase=true))
        transport.refreshExtensionCatalogue()
        val item = requireNotNull(transport.exactCatalogExtension(pkg)) { "Fixture missing after real catalogue refresh" }
        check(!item.installed && item.indexUrl == repo && item.versionName == "1.6.1" && item.versionCode == 1L)
        println("PASS: real pinned server synthetic repository and exact catalogue identity")
        val registered = transport.installCatalogExtension(item,store)
        check(registered == setOf(sourceId))
        check(client.sources(0,100).sources.any { it.id == sourceId })
        println("PASS: real signed APK installed and loaded through native catalogue transport")
        val card = client.browse(sourceId,dev.nooir.desktop.suwayomi.SuwayomiBrowseMode.SEARCH,searchTerm="Nooir")
            .mangas.single { it.title == "Nooir Signed Fixture Manga" }
        client.refreshManga(card.id)
        val manga = client.manga(card.id)
        check(manga.chapters.size == 1 && manga.sourceName != null)
        check(client.setMangaInLibrary(card.id,true) && client.mangaInLibrary(card.id))
        val firstCategory=client.createCategory("QA First")
        val secondCategory=client.createCategory("QA Second")
        val reviewedOrder=client.categories()
        client.setMangaCategories(card.id,client.mangaCategoryIds(card.id).filter{it>0}.toSet(),setOf(firstCategory.id))
        val moved=client.moveCategory(reviewedOrder,secondCategory.id,1)
        check(moved.filter{it.id>0}.map{it.id}==listOf(secondCategory.id,firstCategory.id))
        check(client.mangaCategoryIds(card.id).filter{it>0}.toSet()==setOf(firstCategory.id))
        check(runCatching{client.moveCategory(reviewedOrder,secondCategory.id,2)}.isFailure)
        println("PASS: actual backend category reorder preserves membership and rejects stale review")
        val originalPolicy=client.categoryPolicy(firstCategory.id)
        val nextPolicy=originalPolicy.copy(defaultForNew=true,update=CategoryInclusion.INCLUDE,download=CategoryInclusion.EXCLUDE)
        check(client.saveCategoryPolicy(originalPolicy,nextPolicy)==nextPolicy)
        check(client.categoryPolicy(firstCategory.id)==nextPolicy)
        check(runCatching{client.saveCategoryPolicy(originalPolicy,originalPolicy)}.isFailure)
        check(client.mangaCategoryIds(card.id).filter{it>0}.toSet()==setOf(firstCategory.id))
        check(client.saveCategoryPolicy(nextPolicy,originalPolicy)==originalPolicy)
        println("PASS: real category policies roundtrip, stale rejection and membership preserved")
        val originalSchedule=client.updatePreferences()
        val changedSchedule=originalSchedule.copy(intervalHours=0.0,skipUnread=!originalSchedule.skipUnread,skipNotStarted=!originalSchedule.skipNotStarted,skipCompleted=!originalSchedule.skipCompleted,refreshMetadata=!originalSchedule.refreshMetadata)
        check(runCatching{client.saveUpdatePreferences(originalSchedule,originalSchedule.copy(intervalHours=5.0))}.isFailure)
        check(client.saveUpdatePreferences(originalSchedule,changedSchedule)==changedSchedule)
        check(client.updatePreferences()==changedSchedule)
        check(runCatching{client.saveUpdatePreferences(originalSchedule,originalSchedule)}.isFailure)
        check(client.saveUpdatePreferences(changedSchedule,originalSchedule)==originalSchedule)
        println("PASS: real backend schedule and skip preferences roundtrip, invalid interval and stale review refusal")
        val beforeDelete=client.categories()
        val occupied=beforeDelete.single{it.id==firstCategory.id}
        val empty=beforeDelete.single{it.id==secondCategory.id}
        check(client.categoryLinkCount(occupied.id)==1&&client.categoryLinkCount(empty.id)==0)
        check(runCatching{client.deleteEmptyCategory(occupied)}.isFailure)
        check(runCatching{client.deleteEmptyCategory(empty.copy(name="Stale"))}.isFailure)
        check(runCatching{client.deleteEmptyCategory(empty.copy(id=0))}.isFailure)
        check(client.categories()==beforeDelete)
        client.deleteEmptyCategory(empty)
        check(client.categories().filter{it.id>0}.map{it.id}==listOf(firstCategory.id))
        check(client.mangaInLibrary(card.id)&&client.mangaCategoryIds(card.id).filter{it>0}.toSet()==setOf(firstCategory.id))
        println("PASS: real empty category deletion; occupied, stale and system category refused; manga preserved")
        val supportedTrackers=client.trackers()
        check(supportedTrackers.isNotEmpty()&&supportedTrackers.none{it.loggedIn})
        check(client.tracks(card.id).isEmpty())
        println("PASS: real pinned backend tracker discovery and empty local track records; no account credentials")
        val originalNote=client.mangaNote(card.id)
        check(originalNote==null)
        val fixtureNote="QA note: \"quoted\"\nSecond line"
        check(client.saveMangaNote(card.id,originalNote,fixtureNote)==fixtureNote)
        check(client.mangaNote(card.id)==fixtureNote)
        check(runCatching{client.saveMangaNote(card.id,originalNote,"Stale write")}.isFailure)
        println("PASS: real pinned backend manga note read/write and stale-review refusal")
        val chapter = manga.chapters.single()
        val opened = client.openOnlineChapter(card.id,chapter.id)
        check(opened.pageCount == 2)
        repeat(2) { index ->
            val image = javax.imageio.ImageIO.read(client.onlinePage(opened,index).inputStream())
            check(image != null && image.width == 64 && image.height == 96)
            check(image.getRGB(0,0) == if(index == 0) java.awt.Color.RED.rgb else java.awt.Color.BLUE.rgb)
            image.flush()
        }
        println("PASS: real installed source search, details, membership and two ordered page decodes")
        // Pinned DownloadManager.addMultipleToQueue automatically starts newly
        // queued chapters. An unconditional second start can race a tiny job
        // finishing and then wait for a STARTED event on an empty queue.
        val receipt=client.enqueueVerified(card.id,listOf(chapter.id))
        check(receipt.failed.isEmpty() && receipt.unconfirmed.isEmpty()) { "Actual fixture enqueue not confirmed" }
        // The same client can continue reading while the independent backend
        // downloader owns the queued work. A tiny fixture can finish quickly;
        // this proves readable content during the download lifecycle, not timing overlap.
        val duringDownload=client.onlinePage(opened,1)
        val duringImage=javax.imageio.ImageIO.read(duringDownload.inputStream())
        check(duringImage!=null && duringImage.getRGB(0,0)==java.awt.Color.BLUE.rgb)
        duringImage.flush()
        val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(90)
        while(!client.manga(card.id).chapters.single().downloaded && System.nanoTime()<deadline) {
            check(client.downloadStatus().queue.none { it.chapterId==chapter.id && it.state=="ERROR" }) { "Fixture download failed" }
            Thread.sleep(1000)
        }
        check(client.manga(card.id).chapters.single().downloaded) { "Fixture download timed out" }
        val cbz=root.resolve("fixture.cbz").toFile()
        client.downloadCbz(chapter.id,cbz)
        java.util.zip.ZipFile(cbz).use { zip ->
            val images=zip.entries().toList().filter { !it.isDirectory && it.name.lowercase().endsWith(".png") }
            check(images.size==2) { "Expected two PNG pages in fixture CBZ" }
        }
        val again=client.enqueueVerified(card.id,listOf(chapter.id))
        check(again.downloaded==setOf(chapter.id)&&again.failed.isEmpty()&&again.unconfirmed.isEmpty())
        check(client.downloadStatus().queue.none{it.chapterId==chapter.id})
        println("PASS: actual extension chapter download, CBZ export and already-downloaded idempotence")
        val reviewedRemoval=requireNotNull(transport.exactCatalogExtension(pkg))
        transport.uninstallCatalogExtension(reviewedRemoval)
        check(transport.exactCatalogExtension(pkg)?.installed!=true)
        check(client.sources(0,100).sources.none{it.id==sourceId})
        check(client.mangaInLibrary(card.id)&&client.mangaNote(card.id)==fixtureNote)
        transport.refreshExtensionCatalogue()
        val reinstall=requireNotNull(transport.exactCatalogExtension(pkg))
        check(transport.installCatalogExtension(reinstall,store)==setOf(sourceId))
        check(client.mangaInLibrary(card.id)&&client.mangaNote(card.id)==fixtureNote)
        check(client.manga(card.id).chapters.single().downloaded)
        val restored=root.resolve("fixture-reinstalled.cbz").toFile()
        client.downloadCbz(chapter.id,restored)
        java.util.zip.ZipFile(restored).use{zip->
            check(zip.entries().toList().count{!it.isDirectory&&it.name.lowercase().endsWith(".png")}==2)
        }
        println("PASS: real uninstall/reinstall preserves library, notes and downloaded chapter")
        client.updateChapterFlags(card.id,listOf(chapter.id),read=true)
        client.updateChapterFlags(card.id,listOf(chapter.id),bookmarked=true)
        val destination=client.browse(sourceId,dev.nooir.desktop.suwayomi.SuwayomiBrowseMode.SEARCH,searchTerm="Migration").mangas.single()
        check(destination.id!=card.id&&destination.title=="Nooir Migration Destination")
        client.refreshManga(destination.id)
        val copy=client.previewMangaCopy(card.id,destination.id,copyNotes=true,copyTracking=true)
        check(copy.tracking?.original?.isEmpty()==true&&copy.tracking?.destination?.isEmpty()==true)
        check(copy.notes?.canCopy==true)
        check(copy.markRead.size==1&&copy.bookmark.size==1&&copy.unmatched==0)
        check(runCatching{client.previewMangaCopy(card.id,card.id)}.isFailure)
        client.executeMangaCopy(copy)
        check(client.mangaInLibrary(destination.id)&&client.mangaInLibrary(card.id))
        check(client.manga(destination.id).chapters.single().let{it.read==true&&it.bookmarked==true&&!it.downloaded})
        check(client.manga(card.id).chapters.single().let{it.read==true&&it.bookmarked==true&&it.downloaded})
        check(client.mangaNote(card.id)==fixtureNote)
        check(client.mangaCategoryIds(destination.id).contains(firstCategory.id))
        check(client.mangaNote(destination.id)==fixtureNote)
        check(runCatching{client.executeMangaCopy(copy)}.isFailure)
        val differentNote="Keep destination note"
        check(client.saveMangaNote(destination.id,fixtureNote,differentNote)==differentNote)
        val conflict=client.previewMangaCopy(card.id,destination.id,copyNotes=true)
        check(conflict.notes?.conflict==true)
        client.executeMangaCopy(conflict)
        check(client.mangaNote(destination.id)==differentNote&&client.mangaNote(card.id)==fixtureNote)
        println("PASS: real optional plain note copy and existing destination note preservation")
        println("PASS: real copy-mode manga migration preserves original download, note and flags; stale plan refused")
        val blockedSwitch=client.previewMangaSwitch(card.id,destination.id)
        check(blockedSwitch.blockers.isNotEmpty())
        check(runCatching{client.executeMangaSwitch(blockedSwitch)}.isFailure)
        check(client.saveMangaNote(destination.id,differentNote,fixtureNote)==fixtureNote)
        val switch=client.previewMangaSwitch(card.id,destination.id)
        check(switch.blockers.isEmpty())
        client.executeMangaSwitch(switch)
        check(!client.mangaInLibrary(card.id)&&client.mangaInLibrary(destination.id))
        check(client.manga(card.id).chapters.single().let{it.read==true&&it.bookmarked==true&&it.downloaded})
        check(client.mangaNote(card.id)==fixtureNote)
        check(client.mangaCategoryIds(card.id).contains(firstCategory.id))
        check(runCatching{client.executeMangaSwitch(switch)}.isFailure)
        println("PASS: real reviewed library switch preserves original downloaded chapter, note, category and flags")
        // CI fixture metadata only: advertise a newer version without executing it.
        val index=java.nio.file.Path.of(requireNotNull(System.getenv("NOOIR_FIXTURE_INDEX")))
        val originalIndex=java.nio.file.Files.readString(index)
        val beforeUpdate=requireNotNull(transport.exactCatalogExtension(pkg))
        check(beforeUpdate.installed&&beforeUpdate.hasUpdate==false)
        val newer=originalIndex.replace("\"version\": \"1.6.1\"","\"version\": \"1.6.2\"").replace("\"code\": 1","\"code\": 2").replace("nooir-signed-v1.6.1.apk","nooir-signed-v1.6.2.apk")
        check(newer!=originalIndex&&newer.contains("\"code\": 2"))
        try {
            java.nio.file.Files.writeString(index,newer)
            transport.refreshExtensionCatalogue()
            val advertised=requireNotNull(transport.exactCatalogExtension(pkg))
            check(advertised.installed&&advertised.hasUpdate==true&&advertised.versionCode==beforeUpdate.versionCode&&advertised.versionName==beforeUpdate.versionName) { "Unexpected update advertisement: installed="+advertised.installed+", hasUpdate="+advertised.hasUpdate+", version="+advertised.versionCode+"/"+advertised.versionName+", obsolete="+advertised.obsolete }
            check(advertised.sources==beforeUpdate.sources)
            check(client.mangaInLibrary(destination.id)&&client.manga(card.id).chapters.single().downloaded)
            println("PASS: actual backend reports newer catalogue version without installing it")
        } finally { java.nio.file.Files.writeString(index,originalIndex) }
        verifyConcurrentReadingDownloadConversion(root,endpoint,client,card.id,chapter.id,destination.id)
    } catch (failure:Throwable) {
        val log=root.resolve("server-output.log").toFile()
        if(log.isFile) {
            // Synthetic test root only; no personal credentials or URLs.
            java.io.RandomAccessFile(log,"r").use {
                val count=minOf(it.length(),64L*1024).toInt()
                it.seek(it.length()-count)
                val bytes=ByteArray(count)
                it.readFully(bytes)
                System.err.println("BEGIN synthetic extension backend diagnostic")
                System.err.println(bytes.toString(Charsets.UTF_8))
                System.err.println("END synthetic extension backend diagnostic")
            }
        }
        throw failure
    } finally { manager.close() }
}

/** Gate a real HTTP image response so a real backend download stays active
 * while the app session exports another already downloaded chapter and reads it.
 * This is a disposable signed extension fixture, not production traffic. */
private fun verifyConcurrentReadingDownloadConversion(root:java.nio.file.Path,endpoint:String,client:SuwayomiClient,
    mangaId:Int,chapterId:Int,destinationId:Int)=kotlinx.coroutines.runBlocking {
    val entered=java.nio.file.Path.of(requireNotNull(System.getenv("NOOIR_FIXTURE_DOWNLOAD_ENTERED")))
    val release=java.nio.file.Path.of(requireNotNull(System.getenv("NOOIR_FIXTURE_DOWNLOAD_RELEASE")))
    val slow=client.manga(destinationId).chapters.single()
    check(!slow.downloaded && !java.nio.file.Files.exists(entered))
    val downloadSession=SessionDownloads(this,client)
    val conversionSession=SessionConversions(this)
    val convertStarted=java.util.concurrent.CountDownLatch(1)
    val convertRelease=java.util.concurrent.CountDownLatch(1)
    try {
        downloadSession.start()
        downloadSession.enqueue(destinationId,listOf(slow.id))
        kotlinx.coroutines.withTimeout(45000){
            while(!java.nio.file.Files.exists(entered)||downloadSession.row(slow.id)?.state!="DOWNLOADING")
                kotlinx.coroutines.delay(100)
        }
        check(downloadSession.pending.isEmpty())
        check(!client.manga(destinationId).chapters.single().downloaded)
        val target=root.resolve("concurrent-export.xtc").toFile()
        val options=dev.nooir.mangabridge.MangaConversionOptions.preset("Manga").copy(includeCover=false)
        conversionSession.submit(target,"Concurrent real conversion"){
            convertStarted.countDown()
            check(convertRelease.await(25,java.util.concurrent.TimeUnit.SECONDS))
            runComposeExport(arrayOf("--mode","export","--base-url",endpoint,
                "--manga-id",mangaId.toString(),"--chapters",chapterId.toString(),"--format","XTC",
                "--device","X4","--output",target.absolutePath,"--options-token",options.token(),
                "--download-missing","false"),target)
        }
        kotlinx.coroutines.withTimeout(10000){
            while(convertStarted.count>0)kotlinx.coroutines.delay(50)
        }
        check(conversionSession.active && downloadSession.row(slow.id)?.state=="DOWNLOADING")
        val image=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
            val manifest=client.openOnlineChapter(mangaId,chapterId)
            javax.imageio.ImageIO.read(client.onlinePage(manifest,1).inputStream())
        }
        check(image!=null && image.getRGB(0,0)==java.awt.Color.BLUE.rgb)
        image.flush()
        convertRelease.countDown()
        kotlinx.coroutines.withTimeout(25000){while(conversionSession.active)kotlinx.coroutines.delay(50)}
        check(conversionSession.jobs.single().state==SessionJobState.COMPLETED){conversionSession.jobs.single().detail}
        val book=dev.nooir.bridge.XtcBookPreview(target)
        check(book.pageCount>=2 && book.page(0).width==480)
        check(client.downloadStatus().queue.any{it.chapterId==slow.id && it.state=="DOWNLOADING"})
        check(!client.manga(destinationId).chapters.single().downloaded)
        java.nio.file.Files.writeString(release,"release")
        kotlinx.coroutines.withTimeout(45000){
            while(downloadSession.revisionFor(destinationId)==0)kotlinx.coroutines.delay(100)
        }
        check(client.manga(destinationId).chapters.single().downloaded)
        val cbz=root.resolve("concurrent-download.cbz").toFile()
        client.downloadCbz(slow.id,cbz)
        java.util.zip.ZipFile(cbz).use{zip->check(zip.entries().toList().count{!it.isDirectory && it.name.endsWith(".png",true)}==2)}
        println("PASS: real active backend download overlaps app-owned XTC conversion and independent reader; verified completion without queue screen")
    }finally{
        convertRelease.countDown()
        java.nio.file.Files.writeString(release,"release")
        downloadSession.stop()
    }
}
