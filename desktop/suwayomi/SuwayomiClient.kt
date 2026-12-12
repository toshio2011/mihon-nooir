package dev.nooir.desktop.suwayomi

import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.time.Duration

/** v2.4.2366 Suwayomi GraphQL/CBZ REST bridge; no server internals or extension code copied. */
data class SuwayomiChapter(
    val id: Int,
    val name: String,
    val chapterNumber: Double,
    val sourceOrder: Int,
    val downloaded: Boolean,
    val read: Boolean? = null,
    val lastPageRead: Int? = null,
    val bookmarked: Boolean? = null,
    val uploadDate: Long? = null,
)

data class SuwayomiManga(
    val id: Int,
    val title: String,
    val author: String,
    val chapters: List<SuwayomiChapter>,
    val firstUnreadId: Int? = null,
    val description: String? = null,
    val status: String? = null,
    val genres: List<String> = emptyList(),
    val sourceName: String? = null,
    val realUrl: String? = null,
    val updateStrategy: String? = null,
    val chaptersAgeSeconds: Long? = null,
)

/** Source IDs are signed 64-bit hashes serialized as GraphQL LongString; valid IDs may be negative. */
data class SuwayomiSource(
    val id: Long,
    val name: String,
    val language: String,
    val displayName: String,
    val supportsLatest: Boolean,
    val contentWarning: String,
)

data class SuwayomiSourcePage(
    val sources: List<SuwayomiSource>,
    val totalCount: Int,
    val offset: Int,
    val limit: Int,
)

data class SuwayomiMangaCard(
    val id: Int,
    val title: String,
    val author: String?,
    val description: String?,
    val thumbnailUrl: String?,
    val inLibrary: Boolean,
    val unreadCount: Int? = null,
)

data class SuwayomiMigrationSnapshot(val id:Int,val title:String,val source:String?,val inLibrary:Boolean,
    val categories:Set<Int>,val chapters:List<SuwayomiChapter>)
data class SuwayomiMigrationNotes(val original:String?,val destination:String?) {
    // Do not overwrite any existing nonempty note, even if the source differs.
    val canCopy:Boolean get()=!original.isNullOrEmpty()&&destination.isNullOrEmpty()
    val conflict:Boolean get()=!original.isNullOrEmpty()&&!destination.isNullOrEmpty()&&original!=destination
}
data class SuwayomiMigrationTracks(val original:List<SuwayomiTrack>,val destination:List<SuwayomiTrack>) {
    val missing:List<SuwayomiTrack> get()=original.filter{from->destination.none{it.trackerId==from.trackerId}}
    val conflicts:List<SuwayomiTrack> get()=original.filter{from->destination.any{it.trackerId==from.trackerId&&it.remoteId!=from.remoteId}}
}
data class SuwayomiMigrationPlan(val original:SuwayomiMigrationSnapshot,val destination:SuwayomiMigrationSnapshot,
    val markRead:List<Int>,val bookmark:List<Int>,val unmatched:Int,val categories:Set<Int>,val notes:SuwayomiMigrationNotes?=null,
    val tracking:SuwayomiMigrationTracks?=null)
data class SuwayomiMigrationSwitch(val review:SuwayomiMigrationPlan,val blockers:List<String>)
/** Conservative copy mode: match only unique positive chapter numbers on both sides.
 * No source cleanup, no page offsets across different editions, no false flag writes.
 */
fun planMangaCopy(original:SuwayomiMigrationSnapshot,destination:SuwayomiMigrationSnapshot):SuwayomiMigrationPlan {
    require(original.id>0&&destination.id>0&&original.id!=destination.id&&original.inLibrary)
    require(original.chapters.isNotEmpty()&&destination.chapters.isNotEmpty())
    require(listOf(original,destination).all{snapshot->
        snapshot.chapters.size<=50_000&&snapshot.chapters.all{it.id>0&&it.read!=null&&it.bookmarked!=null}&&
            snapshot.chapters.map{it.id}.distinct().size==snapshot.chapters.size&&snapshot.categories.all{it>0}
    })
    require(original.chapters.map{it.id}.toSet().intersect(destination.chapters.map{it.id}.toSet()).isEmpty())
    val from=original.chapters.filter{it.chapterNumber.isFinite()&&it.chapterNumber>0}.groupBy{it.chapterNumber}
    val to=destination.chapters.filter{it.chapterNumber.isFinite()&&it.chapterNumber>0}.groupBy{it.chapterNumber}
    val read=mutableListOf<Int>();val bookmarks=mutableListOf<Int>()
    var unmatched=0
    original.chapters.filter{it.read==true||it.bookmarked==true}.forEach{ch->
        val target=to[ch.chapterNumber]?.singleOrNull()
        if(from[ch.chapterNumber]?.size!=1||target==null){unmatched++}
        else{
            if(ch.read==true&&target.read!=true)read+=target.id
            if(ch.bookmarked==true&&target.bookmarked!=true)bookmarks+=target.id
        }
    }
    return SuwayomiMigrationPlan(original,destination,read,bookmarks,unmatched,original.categories+destination.categories)
}
data class SuwayomiTracker(val id:Int,val name:String,val loggedIn:Boolean,val supportsPrivate:Boolean,val oauthLogin:Boolean=false)
data class SuwayomiTrack(val id:Int,val mangaId:Int,val trackerId:Int,val remoteId:Long,val title:String,
    val chapter:Double,val totalChapters:Int,val privateTrack:Boolean,val status:Int,val displayScore:String)
data class SuwayomiTrackStatus(val value:Int,val name:String)
data class SuwayomiTrackOptions(val statuses:List<SuwayomiTrackStatus>,val scores:List<String>)
data class SuwayomiTrackSearch(val trackerId:Int,val remoteId:Long,val title:String,val totalChapters:Int)
data class SuwayomiCategory(val id: Int, val name: String, val order: Int)
enum class CategoryInclusion { UNSET, INCLUDE, EXCLUDE }
data class SuwayomiCategoryPolicy(val category:SuwayomiCategory,val defaultForNew:Boolean,
    val update:CategoryInclusion,val download:CategoryInclusion)
data class SuwayomiUpdatePreferences(val intervalHours:Double,val skipUnread:Boolean,
    val skipNotStarted:Boolean,val skipCompleted:Boolean,val refreshMetadata:Boolean) {
    companion object {
        fun validInterval(value:Double)=value.isFinite()&&(value==0.0||value>=6.0&&value<=8760.0)
    }
}

data class SuwayomiLibraryPage(
    val mangas: List<SuwayomiMangaCard>,
    val totalCount: Int,
    val offset: Int,
    val limit: Int,
)

data class SuwayomiBrowsePage(
    val sourceId: Long,
    val page: Int,
    val mangas: List<SuwayomiMangaCard>,
    val hasNextPage: Boolean,
)

enum class SuwayomiBrowseMode { POPULAR, LATEST, SEARCH }

data class SuwayomiFeedEntry(
    val manga: SuwayomiMangaCard,
    val chapter: SuwayomiChapter,
    val read: Boolean,
    val lastPageRead: Int,
    val pageCount: Int,
    val lastReadAt: Long,
    val fetchedAt: Long,
)

data class SuwayomiFeedPage(val entries: List<SuwayomiFeedEntry>, val totalCount: Int)

data class SuwayomiDownload(val chapterId:Int,val mangaId:Int,val mangaTitle:String,val chapterName:String,
    val state:String,val tries:Int,val position:Int,val progress:Float?=null)
data class SuwayomiDownloads(val state:String,val queue:List<SuwayomiDownload>)
data class SuwayomiDownloadReceipt(val status:SuwayomiDownloads,val downloaded:Set<Int>,val unconfirmed:Set<Int>,val failed:Set<Int>)
data class SuwayomiLibraryUpdate(val running:Boolean,val total:Int,val finished:Int,
    val skippedCategories:Int,val skippedManga:Int)

/** Numeric identities from a validated pinned-server chapter-page manifest. */
data class SuwayomiOnlineChapter internal constructor(
    val chapterId: Int,
    val mangaId: Int,
    val sourceOrder: Int,
    val pageCount: Int,
    val lastPageRead: Int,
    val syncConflict: SuwayomiReadingConflict?,
    val managedRemoteSyncConfigured: Boolean = false,
)

data class SuwayomiReadingConflict(val deviceName: String, val remotePage: Int)

class SuwayomiClient(
    endpoint: String = "http://127.0.0.1:4567",
    private val authorization: String? = null,
) {
    private val base: String
    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()

    init {
        val uri = URI(endpoint)
        require(uri.scheme == "http" || uri.scheme == "https") { "Suwayomi must use HTTP(S)" }
        require(uri.host?.lowercase() in setOf("localhost", "127.0.0.1", "::1")) {
            "This D0 client connects to localhost only; remote servers are not yet supported"
        }
        require(uri.port in 1..65535) { "Supply a localhost server port" }
        require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
            "Do not embed credentials or query parameters in the Suwayomi URL"
        }
        require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") {
            "Server subpaths are not supported by this first integration spike"
        }
        base = "${uri.scheme}://${uri.rawAuthority}"
    }

    private fun request(path: String, query: String? = null, variablesJson: String? = null): HttpRequest.Builder {
        require(path.startsWith("/api/") && !path.contains("..")) { "Invalid API path" }
        val builder = HttpRequest.newBuilder(URI.create(base + path))
            .timeout(Duration.ofSeconds(if (query == null) 120 else 30))
            .header("User-Agent", "MangaNooir-Desktop-D0")
        if (!authorization.isNullOrBlank()) builder.header("Authorization", authorization)
        return if (query == null) builder.GET()
        else builder.header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"query\":" + MiniJson.quote(query) + (variablesJson?.let{",\"variables\":"+it}.orEmpty()) + "}"))
    }

    private fun graphql(query: String, variablesJson:String?=null, sensitive:Boolean=false): Map<String, Any?> {
        val response = http.send(request("/api/graphql", query, variablesJson).build(), HttpResponse.BodyHandlers.ofInputStream())
        val body = response.body().use {
            require(response.statusCode() == 200) { "Suwayomi GraphQL returned HTTP ${response.statusCode()}" }
            it.readNBytes(4_000_001)
        }
        require(body.size <= 4_000_000) { "Suwayomi GraphQL reply too large" }
        val root = MiniJson.parse(body.toString(Charsets.UTF_8)).asObject()
        val errors = root["errors"] as? List<*>
        require(errors.isNullOrEmpty()) {
            val messages = if(sensitive) "Account request failed" else errors.orEmpty().take(3).joinToString("; ") {
                (it as? Map<*, *>)?.get("message")?.toString()?.take(250) ?: "GraphQL error"
            }
            "Suwayomi GraphQL error: $messages"
        }
        return root.obj("data")
    }

    /**
     * List sources already installed/configured in the user's own Suwayomi server.
     * GraphQL SourceQuery.sources(first, offset), verified against v2.4.2366.
     */
    fun sources(offset: Int = 0, limit: Int = 100): SuwayomiSourcePage {
        require(offset in 0..100_000 && limit in 1..200) { "Invalid source pagination" }
        val query = """
            query NooirSources {
              sources(first: $limit, offset: $offset) {
                totalCount
                nodes { id name lang displayName supportsLatest contentWarning }
              }
            }
        """.trimIndent()
        val result = graphql(query).obj("sources")
        val total = result.int("totalCount")
        require(total >= 0) { "Invalid source count" }
        val sources = result.list("nodes").map { item ->
            val node = item.asObject()
            SuwayomiSource(
                id = node.long("id"),
                name = node.str("name"),
                language = node.str("lang"),
                displayName = node.str("displayName"),
                supportsLatest = node["supportsLatest"] as? Boolean ?: error("Missing supportsLatest"),
                contentWarning = node.str("contentWarning"),
            )
        }
        require(sources.size <= limit) { "Source page exceeds requested limit" }
        return SuwayomiSourcePage(sources, total, offset, limit)
    }

    // Pinned TrackQuery/TrackMutation: credentials stay with the backend.
    // No automatic account login, remote deletion or progress submission. OAuth is handled by the backend web interface.
    private val trackFields="id mangaId trackerId remoteId title lastChapterRead totalChapters private status displayScore"
    private fun parseTrack(row:Map<String,Any?>):SuwayomiTrack =
        SuwayomiTrack(row.int("id"),row.int("mangaId"),row.int("trackerId"),row.long("remoteId"),row.str("title"),
            (row["lastChapterRead"] as? Number)?.toDouble()?:error("Missing tracker progress"),
            row.int("totalChapters"),row["private"] as? Boolean?:error("Missing tracker privacy"),row.int("status"),row.str("displayScore")).also{
            require(it.id>0&&it.mangaId>0&&it.trackerId>0&&it.remoteId>0&&it.title.length in 1..1000&&
                it.chapter.isFinite()&&it.chapter>=0&&it.totalChapters>=0)
        }
    fun trackers():List<SuwayomiTracker> {
        val root=graphql("query NooirTrackers { trackers(first: 100) { totalCount nodes { id name isLoggedIn supportsPrivateTracking authUrl } } }").obj("trackers")
        val rows=root.list("nodes")
        require(rows.size==root.int("totalCount")&&rows.size<=100)
        return rows.map{
            val row=it.asObject()
            SuwayomiTracker(row.int("id"),row.str("name"),row["isLoggedIn"] as? Boolean?:error("Missing tracker login state"),
                row["supportsPrivateTracking"] as? Boolean?:error("Missing tracker capability"), !((row["authUrl"] as? String).isNullOrBlank()))
                .also{require(it.id>0&&it.name.length in 1..200)}
        }.also{require(it.map{r->r.id}.distinct().size==it.size)}
    }
    /** Local backend only; do not construct provider redirects or accept callback secrets here. */
    fun trackerSettingsUrl():URI=URI.create(base+"/settings/tracking")

    /** Credential flow uses the pinned mutation and GraphQL variables, not literal
     * secrets in the query. Do not persist or surface provider error bodies. */
    fun loginTrackerCredentials(reviewed:SuwayomiTracker,username:String,password:String):SuwayomiTracker {
        require(reviewed.id>0&&!reviewed.loggedIn&&!reviewed.oauthLogin)
        require(username.isNotBlank()&&username.length<=320&&username.none{it.isISOControl()})
        require(password.isNotEmpty()&&password.length<=4096&&password.none{it=='\u0000'})
        require(trackers().singleOrNull{it.id==reviewed.id}==reviewed) { "Account state changed; reload" }
        val variables="{\"input\":{\"trackerId\":"+reviewed.id+",\"username\":"+MiniJson.quote(username)+",\"password\":"+MiniJson.quote(password)+"}}"
        val result=try{
            graphql("mutation NooirLoginTracker(\$input: LoginTrackerCredentialsInput!) { loginTrackerCredentials(input: \$input) { isLoggedIn tracker { id isLoggedIn } } }",variables,sensitive=true).obj("loginTrackerCredentials")
        }catch(e:InterruptedException){Thread.currentThread().interrupt();throw e}
        catch(e:Exception){throw IllegalStateException("Tracker login not confirmed")}
        val row=result.obj("tracker")
        require(row.int("id")==reviewed.id&&row["isLoggedIn"]==true&&result["isLoggedIn"]==true) { "Tracker login not confirmed" }
        return trackers().single{it.id==reviewed.id}.also{require(it.loggedIn&&it.name==reviewed.name)}
    }
    fun logoutTracker(reviewed:SuwayomiTracker):SuwayomiTracker {
        require(reviewed.id>0&&reviewed.loggedIn)
        require(trackers().singleOrNull{it.id==reviewed.id}==reviewed) { "Account state changed; reload" }
        val result=graphql("mutation NooirLogoutTracker { logoutTracker(input: { trackerId: "+reviewed.id+" }) { isLoggedIn tracker { id isLoggedIn } } }",sensitive=true).obj("logoutTracker")
        val row=result.obj("tracker")
        require(row.int("id")==reviewed.id&&row["isLoggedIn"]==false&&result["isLoggedIn"]==false) { "Tracker logout not confirmed" }
        return trackers().single{it.id==reviewed.id}.also{require(!it.loggedIn&&it.name==reviewed.name)}
    }
    fun tracks(mangaId:Int):List<SuwayomiTrack> {
        require(mangaId>0)
        val root=graphql("query NooirTracks { manga(id: $mangaId) { id trackRecords { totalCount nodes { "+trackFields+" } } } }").obj("manga")
        require(root.int("id")==mangaId)
        val list=root.obj("trackRecords")
        val rows=list.list("nodes")
        require(rows.size==list.int("totalCount")&&rows.size<=100)
        return rows.map{parseTrack(it.asObject())}.also{
            require(it.all{r->r.mangaId==mangaId}&&it.map{r->r.id}.distinct().size==it.size&&it.map{r->r.trackerId}.distinct().size==it.size)
        }
    }
    fun searchTracker(reviewed:SuwayomiTracker,query:String):List<SuwayomiTrackSearch> {
        require(query==query.trim()&&query.length in 1..200&&query.none{it.isISOControl()})
        require(reviewed.loggedIn&&trackers().singleOrNull{it.id==reviewed.id}==reviewed)
        val rows=graphql("query NooirSearchTracker { searchTracker(input: { trackerId: "+reviewed.id+", query: "+MiniJson.quote(query)+" }) { trackSearches { trackerId remoteId title totalChapters } } }").obj("searchTracker").list("trackSearches")
        require(rows.size<=500)
        return rows.map{
            val r=it.asObject()
            SuwayomiTrackSearch(r.int("trackerId"),r.long("remoteId"),r.str("title"),r.int("totalChapters")).also{
                require(it.trackerId==reviewed.id&&it.remoteId>0&&it.title.length in 1..1000&&it.totalChapters>=0)
            }
        }.also{require(it.map{r->r.remoteId}.distinct().size==it.size)}
    }
    fun bindTracker(mangaId:Int,reviewed:SuwayomiTracker,match:SuwayomiTrackSearch,privateTrack:Boolean):SuwayomiTrack {
        require(mangaId>0&&reviewed.loggedIn&&match.trackerId==reviewed.id&&match.remoteId>0)
        require(!privateTrack||reviewed.supportsPrivate)
        require(mangaInLibrary(mangaId)&&trackers().singleOrNull{it.id==reviewed.id}==reviewed)
        require(tracks(mangaId).none{it.trackerId==reviewed.id}) { "Tracker already linked; review again" }
        val result=parseTrack(graphql("mutation NooirBindTracker { bindTrack(input: { mangaId: "+mangaId+", trackerId: "+reviewed.id+", remoteId: "+match.remoteId+", private: "+privateTrack+" }) { trackRecord { "+trackFields+" } } }").obj("bindTrack").obj("trackRecord"))
        require(result.mangaId==mangaId&&result.trackerId==reviewed.id&&result.remoteId==match.remoteId&&result.privateTrack==privateTrack)
        require(tracks(mangaId).singleOrNull{it.id==result.id}==result) { "Tracker link not confirmed; reload" }
        return result
    }
    fun refreshTracker(reviewed:SuwayomiTrack):SuwayomiTrack {
        require(trackers().any{it.id==reviewed.trackerId&&it.loggedIn})
        require(tracks(reviewed.mangaId).singleOrNull{it.id==reviewed.id}==reviewed)
        val result=parseTrack(graphql("mutation NooirRefreshTracker { fetchTrack(input: { recordId: "+reviewed.id+" }) { trackRecord { "+trackFields+" } } }").obj("fetchTrack").obj("trackRecord"))
        require(result.id==reviewed.id&&result.mangaId==reviewed.mangaId&&result.trackerId==reviewed.trackerId&&result.remoteId==reviewed.remoteId)
        require(tracks(reviewed.mangaId).singleOrNull{it.id==result.id}==result)
        return result
    }
    fun trackerOptions(id:Int):SuwayomiTrackOptions {
        require(id>0)
        val row=graphql("query NooirTrackerOptions { tracker(id: $id) { id isLoggedIn statuses { value name } scores } }").obj("tracker")
        require(row.int("id")==id&&row["isLoggedIn"]==true)
        val statuses=row.list("statuses").map {
            val status=it.asObject()
            SuwayomiTrackStatus(status.int("value"),status.str("name")).also{require(it.name.length in 1..200)}
        }
        val scores=row.list("scores").map{(it as? String?:error("Invalid score option")).also{score->require(score.length<=100&&!score.any{ch->ch.isISOControl()})}}
        require(statuses.size<=100&&statuses.map{it.value}.distinct().size==statuses.size&&scores.size<=1000&&scores.distinct().size==scores.size)
        return SuwayomiTrackOptions(statuses,scores)
    }
    /** Send only one explicitly reviewed field. Upstream may also adjust chapter/status/date. */
    fun editTrack(reviewed:SuwayomiTrack,status:Int?=null,chapter:Double?=null,score:String?=null,privacy:Boolean?=null):SuwayomiTrack {
        require(listOf(status,chapter,score,privacy).count{it!=null}==1)
        val service=trackers().single{it.id==reviewed.trackerId}
        require(service.loggedIn&&mangaInLibrary(reviewed.mangaId))
        require(tracks(reviewed.mangaId).singleOrNull{it.id==reviewed.id}==reviewed) { "Track changed; review again" }
        val options=trackerOptions(service.id)
        if(status!=null)require(options.statuses.any{it.value==status})
        if(chapter!=null)require(chapter.isFinite()&&chapter>=0&&(reviewed.totalChapters==0||chapter<=reviewed.totalChapters))
        if(score!=null)require(score in options.scores)
        if(privacy!=null)require(service.supportsPrivate)
        val patch=when {
            status!=null->"status: $status"
            chapter!=null->"lastChapterRead: $chapter"
            score!=null->"scoreString: "+MiniJson.quote(score)
            else->"private: $privacy"
        }
        val result=parseTrack(graphql("mutation NooirEditTrack { updateTrack(input: { recordId: "+reviewed.id+", "+patch+" }) { trackRecord { "+trackFields+" } } }").obj("updateTrack").obj("trackRecord"))
        require(result.id==reviewed.id&&result.mangaId==reviewed.mangaId&&result.trackerId==reviewed.trackerId&&result.remoteId==reviewed.remoteId)
        require((status==null||result.status==status)&&(chapter==null||result.chapter==chapter)&&(score==null||result.displayScore==score)&&(privacy==null||result.privateTrack==privacy))
        require(tracks(reviewed.mangaId).singleOrNull{it.id==result.id}==result) { "Tracker edit not confirmed; reload" }
        return result
    }
    fun unlinkTracker(reviewed:SuwayomiTrack) {
        val before=tracks(reviewed.mangaId)
        require(before.singleOrNull{it.id==reviewed.id}==reviewed)
        val result=graphql("mutation NooirUnlinkTracker { unbindTrack(input: { recordId: "+reviewed.id+", deleteRemoteTrack: false }) { trackRecord { id } } }").obj("unbindTrack")
        require(result.containsKey("trackRecord")&&result["trackRecord"]==null)
        require(tracks(reviewed.mangaId)==before.filter{it.id!=reviewed.id}) { "Tracker unlink not confirmed; reload" }
    }

    private fun migrationSnapshot(id:Int):SuwayomiMigrationSnapshot {
        val details=manga(id)
        return SuwayomiMigrationSnapshot(id,details.title,details.sourceName,mangaInLibrary(id),
            mangaCategoryIds(id).filter{it>0}.toSet(),details.chapters.sortedBy{it.id})
    }
    fun previewMangaCopy(originalId:Int,destinationId:Int,copyNotes:Boolean=false,copyTracking:Boolean=false):SuwayomiMigrationPlan {
        require(originalId!=destinationId)
        val plan=planMangaCopy(migrationSnapshot(originalId),migrationSnapshot(destinationId))
        // Existing note reader refuses unknown/chunked formats rather than
        // treating unsupported metadata as an empty note.
        return plan.copy(
            notes=if(copyNotes)SuwayomiMigrationNotes(mangaNote(originalId),mangaNote(destinationId)) else null,
            tracking=if(copyTracking)SuwayomiMigrationTracks(tracks(originalId).sortedBy{it.id},tracks(destinationId).sortedBy{it.id}) else null)
    }
    /** Pinned Track.bindTrackRecord copies a local record, but can replace a
     * destination record for the same tracker. Refuse replacement and recheck
     * both lists before every write. External writers can still race upstream. */
    fun copyMissingTrack(original:SuwayomiTrack,destinationId:Int):SuwayomiTrack {
        require(destinationId>0&&destinationId!=original.mangaId&&mangaInLibrary(destinationId)&&mangaInLibrary(original.mangaId))
        require(tracks(original.mangaId).singleOrNull{it.id==original.id}==original)
        val before=tracks(destinationId)
        require(before.none{it.trackerId==original.trackerId}) { "Destination tracker already linked; no replacement" }
        val result=parseTrack(graphql("mutation NooirCopyTrack { bindTrackRecord(input: { mangaId: "+destinationId+", trackRecordId: "+original.id+" }) { trackRecord { "+trackFields+" } } }").obj("bindTrackRecord").obj("trackRecord"))
        require(result.id!=original.id&&result==original.copy(id=result.id,mangaId=destinationId))
        require(tracks(destinationId).sortedBy{it.id}==(before+result).sortedBy{it.id})
        require(tracks(original.mangaId).singleOrNull{it.id==original.id}==original)
        return result
    }
    fun executeMangaCopy(reviewed:SuwayomiMigrationPlan) {
        require(!libraryUpdateStatus().running) { "Library update running; reload" }
        require(previewMangaCopy(reviewed.original.id,reviewed.destination.id,reviewed.notes!=null,reviewed.tracking!=null)==reviewed) { "Manga changed; review again" }
        val id=reviewed.destination.id
        // Copy first and only; no cleanup phase. A partial failure is recoverable
        // by reviewing fresh state and copying only remaining positive flags.
        require(reviewed.categories.all{it in categories().map{c->c.id}.toSet()})
        if(!reviewed.destination.inLibrary)check(setMangaInLibrary(id,true))
        val currentCategories=mangaCategoryIds(id).filter{it>0}.toSet()
        setMangaCategories(id,currentCategories,currentCategories+reviewed.categories)
        reviewed.markRead.chunked(500).forEach{updateChapterFlags(id,it,read=true)}
        reviewed.bookmark.chunked(500).forEach{updateChapterFlags(id,it,bookmarked=true)}
        reviewed.notes?.let{notes->
            require(mangaNote(reviewed.original.id)==notes.original&&mangaNote(id)==notes.destination) { "Notes changed; review again" }
            if(notes.canCopy)saveMangaNote(id,notes.destination,requireNotNull(notes.original))
            require(mangaNote(id)==(if(notes.canCopy)notes.original else notes.destination))
            require(mangaNote(reviewed.original.id)==notes.original)
        }
        reviewed.tracking?.let{tracking->
            require(tracks(reviewed.original.id).sortedBy{it.id}==tracking.original&&tracks(id).sortedBy{it.id}==tracking.destination)
            tracking.missing.forEach{copyMissingTrack(it,id)}
            val afterTracks=tracks(id)
            require(tracking.destination.all{it in afterTracks})
            require(tracking.missing.all{from->afterTracks.any{it==from.copy(id=it.id,mangaId=id)}})
            require(tracks(reviewed.original.id).sortedBy{it.id}==tracking.original)
        }
        val after=migrationSnapshot(id)
        require(after.inLibrary&&after.categories.containsAll(reviewed.categories))
        val chapters=after.chapters.associateBy{it.id}
        require(reviewed.markRead.all{chapters[it]?.read==true}&&reviewed.bookmark.all{chapters[it]?.bookmarked==true})
        require(reviewed.destination.chapters.filter{it.read==true}.all{chapters[it.id]?.read==true})
        require(reviewed.destination.chapters.filter{it.bookmarked==true}.all{chapters[it.id]?.bookmarked==true})
        require(migrationSnapshot(reviewed.original.id)==reviewed.original) { "Original changed concurrently; review both titles" }
    }

    /** Separate post-copy review. Never delete downloads, chapter data,
     * categories, notes or tracker records. Do not switch if any known
     * transferable information remains missing or ambiguous. */
    fun previewMangaSwitch(originalId:Int,destinationId:Int):SuwayomiMigrationSwitch {
        val plan=previewMangaCopy(originalId,destinationId,copyNotes=true,copyTracking=true)
        val blockers=mutableListOf<String>()
        if(!plan.destination.inLibrary)blockers+="Destination is not in the library."
        if(plan.unmatched>0||plan.markRead.isNotEmpty()||plan.bookmark.isNotEmpty())blockers+="Read or bookmark information is not fully copied."
        if(!plan.destination.categories.containsAll(plan.original.categories))blockers+="Categories are missing on the destination."
        if(plan.notes?.let{it.canCopy||it.conflict}==true)blockers+="Original note has not been copied or differs from destination."
        if(plan.tracking?.let{it.missing.isNotEmpty()||it.conflicts.isNotEmpty()}==true)blockers+="Tracker links are missing or conflict."
        if(plan.original.chapters.any{it.read!=true&&(it.lastPageRead?:0)>0})blockers+="Original has partial-page progress that cannot safely be transferred."
        return SuwayomiMigrationSwitch(plan,blockers)
    }
    fun executeMangaSwitch(reviewed:SuwayomiMigrationSwitch) {
        val from=reviewed.review.original.id
        val to=reviewed.review.destination.id
        require(reviewed.blockers.isEmpty())
        require(!libraryUpdateStatus().running)
        val queue=downloadStatus()
        require(queue.queue.none{it.mangaId==from||it.mangaId==to}) { "Finish active chapter downloads first" }
        require(previewMangaSwitch(from,to)==reviewed) { "Migration state changed; review again" }
        require(!setMangaInLibrary(from,false))
        require(migrationSnapshot(from)==reviewed.review.original.copy(inLibrary=false))
        require(migrationSnapshot(to)==reviewed.review.destination)
        require(mangaNote(from)==reviewed.review.notes?.original&&mangaNote(to)==reviewed.review.notes?.destination)
        require(tracks(from).sortedBy{it.id}==reviewed.review.tracking?.original&&tracks(to).sortedBy{it.id}==reviewed.review.tracking?.destination)
    }

    /** User's Suwayomi library (not an Android Mihon library sync). */
    fun categories(): List<SuwayomiCategory> {
        val found = mutableListOf<SuwayomiCategory>()
        var offset = 0
        do {
            val page = graphql("query NooirCategories { categories(first: 100, offset: $offset) { totalCount nodes { id name order } } }").obj("categories")
            val total = page.int("totalCount")
            require(total in 0..1000)
            val nodes = page.list("nodes")
            require(nodes.size <= 100 && offset + nodes.size <= total)
            found += nodes.map {
                val node = it.asObject()
                SuwayomiCategory(node.int("id"),node.str("name"),node.int("order")).also { category ->
                    require(category.id >= 0 && category.name.length <= 500)
                }
            }
            offset += nodes.size
            if (offset == total) break
            require(nodes.isNotEmpty()) { "Incomplete category listing" }
        } while (true)
        require(found.map { it.id }.distinct().size == found.size)
        return found.sortedWith(compareBy<SuwayomiCategory> { it.order }.thenBy { it.id })
    }

    /** Pinned CategoryMutation. Create/rename only; never delete existing categories. */
    private fun reviewedCategoryName(name:String):String {
        require(name == name.trim() && name.length in 1..100 && name.none { it.isISOControl() }) {
            "Enter a category name of 1–100 characters"
        }
        return name
    }
    fun createCategory(name:String):SuwayomiCategory {
        val value=reviewedCategoryName(name)
        val before=categories()
        require(before.none{it.name.equals(value,ignoreCase=true)}) { "Category already exists" }
        val row=graphql("mutation NooirCreateCategory { createCategory(input: { name: "+MiniJson.quote(value)+" }) { category { id name order } } }")
            .obj("createCategory").obj("category")
        val created=SuwayomiCategory(row.int("id"),row.str("name"),row.int("order"))
        require(created.id>0 && created.name==value && before.none{it.id==created.id})
        val after=categories()
        require(after.singleOrNull{it.id==created.id}==created && before.all{old->after.any{it.id==old.id&&it.name==old.name}}) {
            "Category creation not confirmed; reload"
        }
        return created
    }
    fun renameCategory(reviewed:SuwayomiCategory,name:String):SuwayomiCategory {
        val value=reviewedCategoryName(name)
        require(reviewed.id>0) { "The system default category cannot be renamed" }
        val before=categories()
        require(before.singleOrNull{it.id==reviewed.id}==reviewed) { "Category changed; review again" }
        require(before.none{it.id!=reviewed.id&&it.name.equals(value,ignoreCase=true)}) { "Category already exists" }
        if(value==reviewed.name)return reviewed
        val row=graphql("mutation NooirRenameCategory { updateCategory(input: { id: "+reviewed.id+", patch: { name: "+MiniJson.quote(value)+" } }) { category { id name order } } }")
            .obj("updateCategory").obj("category")
        val changed=SuwayomiCategory(row.int("id"),row.str("name"),row.int("order"))
        require(changed==reviewed.copy(name=value))
        require(categories().singleOrNull{it.id==reviewed.id}==changed) { "Category rename not confirmed; reload" }
        return changed
    }

    // Pinned CategoryType / UpdateCategoryPatch. No local policy cache or
    // replacement scheduler; the backend remains authoritative.
    private val categoryPolicyFields="id name order default includeInUpdate includeInDownload"
    private fun parseCategoryPolicy(row:Map<String,Any?>):SuwayomiCategoryPolicy =
        SuwayomiCategoryPolicy(SuwayomiCategory(row.int("id"),row.str("name"),row.int("order")),
            row["default"] as? Boolean ?: error("Missing default category policy"),
            CategoryInclusion.valueOf(row.str("includeInUpdate")),CategoryInclusion.valueOf(row.str("includeInDownload")))
    fun categoryPolicy(id:Int):SuwayomiCategoryPolicy {
        require(id>0)
        return parseCategoryPolicy(graphql("query NooirCategoryPolicy { category(id: $id) { "+categoryPolicyFields+" } }").obj("category"))
            .also{require(it.category.id==id)}
    }
    fun saveCategoryPolicy(reviewed:SuwayomiCategoryPolicy,next:SuwayomiCategoryPolicy):SuwayomiCategoryPolicy {
        require(reviewed.category.id>0&&next.category==reviewed.category)
        require(!libraryUpdateStatus().running) { "Library update running; reload" }
        require(categoryPolicy(reviewed.category.id)==reviewed) { "Category policy changed; review again" }
        val patch=mutableListOf<String>()
        if(next.defaultForNew!=reviewed.defaultForNew)patch+="default: "+next.defaultForNew
        if(next.update!=reviewed.update)patch+="includeInUpdate: "+next.update.name
        if(next.download!=reviewed.download)patch+="includeInDownload: "+next.download.name
        if(patch.isEmpty())return reviewed
        val result=parseCategoryPolicy(graphql("mutation NooirSaveCategoryPolicy { updateCategory(input: { id: "+reviewed.category.id+", patch: { "+patch.joinToString(", ")+" } }) { category { "+categoryPolicyFields+" } } }").obj("updateCategory").obj("category"))
        require(result==next&&categoryPolicy(reviewed.category.id)==next) { "Policy change not confirmed; reload" }
        return result
    }

    /**
     * Read all category links (not only in-library titles). Pinned MangaQuery
     * joins CategoryMangaTable when categoryIds is supplied.
     */
    fun categoryLinkCount(id:Int):Int {
        require(id>0)
        val row=graphql("query NooirCategoryLinkCount { mangas(condition: { categoryIds: [$id] }, first: 1) { totalCount nodes { id } } }").obj("mangas")
        val count=row.int("totalCount")
        val nodes=row.list("nodes")
        require(count>=0&&nodes.size==minOf(count,1))
        return count
    }

    /**
     * Empty custom categories only. Upstream deleteCategory is not conditional
     * on emptiness: a concurrent external writer could still race the final check.
     * Detect a nonempty mutation response and never retry an uncertain deletion.
     */
    fun deleteEmptyCategory(reviewed:SuwayomiCategory) {
        require(reviewed.id>0) { "System category cannot be deleted" }
        require(!libraryUpdateStatus().running) { "Library update running; reload" }
        val before=categories()
        require(before.singleOrNull{it.id==reviewed.id}==reviewed) { "Category changed; review again" }
        require(categoryLinkCount(reviewed.id)==0) { "Move all linked titles first" }
        val result=graphql("mutation NooirDeleteEmptyCategory { deleteCategory(input: { categoryId: "+reviewed.id+" }) { category { id name order } mangas { id } } }").obj("deleteCategory")
        val row=result.obj("category")
        require(row.int("id")==reviewed.id&&row.str("name")==reviewed.name&&row.int("order")==reviewed.order)
        require(result.list("mangas").isEmpty()) { "Concurrent membership change; reload and review" }
        val after=categories()
        require(after.none{it.id==reviewed.id})
        require(after.filter{it.id>0}.map{it.id to it.name}==before.filter{it.id>0&&it.id!=reviewed.id}.map{it.id to it.name}) {
            "Category deletion not confirmed; reload"
        }
    }

    /** Pinned position-based reorder. Review the entire non-system list and verify the result. */
    fun moveCategory(reviewed:List<SuwayomiCategory>,id:Int,position:Int):List<SuwayomiCategory> {
        val custom=reviewed.filter{it.id>0}
        require(custom.size in 1..1000 && custom.map{it.id}.distinct().size==custom.size)
        require(id>0 && position in 1..custom.size && custom.any{it.id==id})
        require(categories().filter{it.id>0}==custom) { "Category order changed; review again" }
        val expected=custom.toMutableList()
        val from=expected.indexOfFirst{it.id==id}
        if(from==position-1)return categories()
        expected.add(position-1,expected.removeAt(from))
        val rows=graphql("mutation NooirMoveCategory { updateCategoryOrder(input: { id: "+id+", position: "+position+" }) { categories { id name order } } }")
            .obj("updateCategoryOrder").list("categories").map {
                val row=it.asObject()
                SuwayomiCategory(row.int("id"),row.str("name"),row.int("order"))
            }.filter{it.id>0}.sortedWith(compareBy<SuwayomiCategory>{it.order}.thenBy{it.id})
        val expectedRows=expected.mapIndexed{index,row->row.copy(order=index+1)}
        require(rows==expectedRows) { "Category reorder not confirmed; reload" }
        val actual=categories()
        require(actual.filter{it.id>0}==expectedRows) { "Category reorder not confirmed; reload" }
        return actual
    }

    fun library(offset: Int = 0, limit: Int = 100, categoryId: Int? = null): SuwayomiLibraryPage {
        require(offset in 0..100_000 && limit in 1..200) { "Invalid library pagination" }
        require(categoryId == null || categoryId >= 0)
        val category = categoryId?.let { ", categoryIds: [$it]" }.orEmpty()
        val query = """
            query NooirLibrary {
              mangas(condition: { inLibrary: true$category }, first: $limit, offset: $offset) {
                totalCount
                nodes { id title author description thumbnailUrl inLibrary unreadCount }
              }
            }
        """.trimIndent()
        val result = graphql(query).obj("mangas")
        val total = result.int("totalCount")
        require(total >= 0) { "Invalid library total" }
        val mangas = result.list("nodes").map { item ->
            val node = item.asObject()
            SuwayomiMangaCard(
                id = node.int("id"),
                title = node.str("title"),
                author = node["author"] as? String,
                description = node["description"] as? String,
                thumbnailUrl = node["thumbnailUrl"] as? String,
                inLibrary = node["inLibrary"] as? Boolean ?: error("Missing inLibrary"),
                unreadCount = (node["unreadCount"] as? Long)?.takeIf { it in 0..Int.MAX_VALUE.toLong() }?.toInt(),
            )
        }
        require(mangas.size <= limit && mangas.all { it.inLibrary }) {
            "Suwayomi returned invalid library entries"
        }
        return SuwayomiLibraryPage(mangas, total, offset, limit)
    }

    /** Pinned CategoryMutation.updateMangaCategories; only explicit non-default category links. */
    fun mangaCategoryIds(id: Int): Set<Int> {
        require(id > 0)
        val result = graphql("query NooirMangaCategoryIds { manga(id: $id) { id categories { totalCount nodes { id } } } }").obj("manga")
        require(result.int("id") == id)
        val page = result.obj("categories")
        val ids = page.list("nodes").map { it.asObject().int("id") }
        require(ids.size == page.int("totalCount") && ids.size <= 1000 && ids.distinct().size == ids.size && ids.all { it >= 0 })
        return ids.toSet()
    }

    fun setMangaCategories(id: Int, reviewed: Set<Int>, selected: Set<Int>) {
        require(id > 0 && reviewed.size <= 1000 && selected.size <= 1000 && selected.all { it > 0 })
        require(mangaInLibrary(id)) { "Add the title to your library first" }
        val available = categories().map { it.id }.filter { it > 0 }.toSet()
        require(selected.all { it in available } && reviewed.all { it > 0 && it in available })
        require(mangaCategoryIds(id).filter { it > 0 }.toSet() == reviewed) { "Categories changed; review again" }
        val add = selected - reviewed
        val remove = reviewed - selected
        if (add.isEmpty() && remove.isEmpty()) return
        val patch = "addToCategories: [${add.sorted().joinToString(",")}], removeFromCategories: [${remove.sorted().joinToString(",")}]"
        val result = graphql("mutation NooirSetMangaCategories { updateMangaCategories(input: { id: $id, patch: { $patch } }) { manga { id } } }").obj("updateMangaCategories").obj("manga")
        require(result.int("id") == id)
        require(mangaCategoryIds(id).filter { it > 0 }.toSet() == selected) { "Category change not confirmed" }
    }

    /** Plain WebUI-compatible notes. Never replace chunked or unfamiliar note metadata.
     * Missing is distinct from an existing empty value for stale-review checks.
     */
    fun mangaNote(id:Int):String? {
        require(id>0)
        val manga=graphql("query NooirMangaNote { manga(id: $id) { id meta { mangaId key value } } }").obj("manga")
        require(manga.int("id")==id)
        val rows=manga.list("meta").map{it.asObject()}
        require(rows.size<=10000 && rows.all{it.int("mangaId")==id})
        val noteRows=rows.filter {
            val key=it.str("key").lowercase()
            key=="notes" || key.endsWith("_notes") || key.contains("_notes_") || key.startsWith("notes_")
        }
        require(noteRows.all{it.str("key")=="webUI_notes"} && noteRows.size<=1) {
            "Existing notes use an unsupported format; preserve them in the original client"
        }
        return noteRows.singleOrNull()?.str("value")?.also{require(it.length<=4096)}
    }
    fun saveMangaNote(id:Int,reviewed:String?,next:String):String {
        require(id>0 && next.length<=4000) { "Notes are limited to 4000 characters" }
        require(next.none{it=='\u0000'}) { "Invalid note text" }
        require(mangaInLibrary(id)) { "Add this manga to your library first" }
        require(mangaNote(id)==reviewed) { "Note changed; reopen to review" }
        if(next==reviewed || (reviewed==null && next.isEmpty()))return next
        val row=graphql("mutation NooirSaveMangaNote { setMangaMeta(input: { meta: { mangaId: $id, key: "+MiniJson.quote("webUI_notes")+", value: "+MiniJson.quote(next)+" } }) { meta { mangaId key value } } }").obj("setMangaMeta").obj("meta")
        require(row.int("mangaId")==id && row.str("key")=="webUI_notes" && row.str("value")==next)
        require(mangaNote(id)==next) { "Note save not confirmed; reload before retrying" }
        return next
    }

    /** Read current membership independently of the cached browse card. */
    fun mangaInLibrary(id: Int): Boolean {
        require(id > 0)
        val result = graphql("query NooirMangaMembership { manga(id: $id) { id inLibrary } }").obj("manga")
        require(result.int("id") == id)
        return result["inLibrary"] as? Boolean ?: error("Missing library status")
    }

    /** Official pinned v2.4.2366 updateManga patch; explicit UI action only. */
    fun setMangaInLibrary(id: Int, inLibrary: Boolean): Boolean {
        require(id > 0) { "Invalid manga ID" }
        val query = """
            mutation NooirLibraryMembership {
              updateManga(input: { id: $id, patch: { inLibrary: $inLibrary } }) {
                manga { id inLibrary }
              }
            }
        """.trimIndent()
        val changed = graphql(query).obj("updateManga").obj("manga")
        require(changed.int("id") == id) { "Suwayomi returned a different manga ID" }
        val state = changed["inLibrary"] as? Boolean ?: error("Missing updated library status")
        require(state == inLibrary) { "Suwayomi did not apply the library change" }
        return state
    }

    /**
     * Fetch a source page using Suwayomi's v2.4.2366 FetchSourceManga mutation.
     * Search terms are GraphQL-string-escaped and signed source IDs use LongString literals.
     * Suwayomi may cache fetched manga metadata in its own database.
     */
    fun browse(
        sourceId: Long,
        mode: SuwayomiBrowseMode,
        page: Int = 1,
        searchTerm: String? = null,
    ): SuwayomiBrowsePage {
        // Source IDs are signed LongString values; 0 is the built-in Local source.
        require(page in 1..10_000) { "Invalid source page" }
        val queryPart = if (mode == SuwayomiBrowseMode.SEARCH) {
            val term = searchTerm?.trim() ?: ""
            require(term.isNotEmpty() && term.length <= 200 && term.none { it.code < 32 }) {
                "Search requires a 1–200 character term without control characters"
            }
            ", query: ${MiniJson.quote(term)}"
        } else {
            require(searchTerm.isNullOrBlank()) { "Search term is only valid in SEARCH mode" }
            ""
        }
        val query = """
            mutation NooirBrowse {
              fetchSourceManga(input: { source: "${sourceId}", type: ${mode.name}, page: $page$queryPart }) {
                hasNextPage
                mangas { id title author description thumbnailUrl inLibrary }
              }
            }
        """.trimIndent()
        val result = graphql(query).obj("fetchSourceManga")
        val mangas = result.list("mangas").map { item ->
            val node = item.asObject()
            SuwayomiMangaCard(
                id = node.int("id"),
                title = node.str("title"),
                author = node["author"] as? String,
                description = node["description"] as? String,
                thumbnailUrl = node["thumbnailUrl"] as? String,
                inLibrary = node["inLibrary"] as? Boolean ?: error("Missing inLibrary"),
            )
        }
        require(mangas.size <= 500) { "Unexpectedly large source browse page" }
        val next = result["hasNextPage"] as? Boolean ?: error("Missing hasNextPage")
        return SuwayomiBrowsePage(sourceId, page, mangas, next)
    }

    /**
     * Explicit source-network refresh, needed for chapter lists of newly discovered manga.
     * Never invoked implicitly by browse/search. The server updates its metadata cache.
     */
    fun refreshManga(mangaId: Int, fetchManga: Boolean = true, fetchChapters: Boolean = true) {
        require(mangaId > 0) { "Invalid manga ID" }
        require(fetchManga || fetchChapters) { "Select at least one refresh operation" }
        val query = """
            mutation NooirRefresh {
              fetchMangaAndChapters(input: {
                id: $mangaId,
                fetchManga: $fetchManga,
                fetchChapters: $fetchChapters
              }) {
                manga { id }
              }
            }
        """.trimIndent()
        val response = graphql(query).obj("fetchMangaAndChapters")
        require(response.obj("manga").int("id") == mangaId) {
            "Suwayomi returned an unexpected manga ID"
        }
    }

    /** Read-only library chapter feed, using pinned v2.4.2366 ChapterQuery.
     * History lists chapters with a saved read timestamp, not an invented event log.
     * Updates lists cached chapter metadata, never implies a remote source refresh.
     */
    fun chapterFeed(history: Boolean, offset: Int = 0, limit: Int = 50): SuwayomiFeedPage {
        require(offset in 0..100_000 && limit in 1..100)
        val order = if (history) "LAST_READ_AT" else "FETCHED_AT"
        val timestamp = if (history) "lastReadAt" else "fetchedAt"
        val query = """
            query NooirChapterFeed {
              chapters(filter: { inLibrary: { equalTo: true }, $timestamp: { greaterThan: "0" } },
                order: [{ by: $order, byType: DESC }], first: $limit, offset: $offset) {
                totalCount
                nodes { id mangaId name chapterNumber sourceOrder isDownloaded isRead lastPageRead pageCount lastReadAt fetchedAt
                  manga { id title author description thumbnailUrl inLibrary }
                }
              }
            }
        """.trimIndent()
        val root = graphql(query).obj("chapters")
        val total = root.int("totalCount")
        val rows = root.list("nodes")
        require(total >= 0 && rows.size <= limit && (rows.isEmpty() || offset + rows.size <= total))
        val entries = rows.map { raw ->
            val c = raw.asObject()
            val m = c.obj("manga")
            val card = SuwayomiMangaCard(m.int("id"), m.str("title"), m["author"] as? String,
                m["description"] as? String, m["thumbnailUrl"] as? String, m["inLibrary"] == true)
            val chapter = SuwayomiChapter(c.int("id"), c.str("name"),
                (c["chapterNumber"] as? Number)?.toDouble() ?: error("Missing chapter number"),
                c.int("sourceOrder"), c["isDownloaded"] as? Boolean ?: error("Missing download status"))
            val readAt = c.long("lastReadAt")
            val fetched = c.long("fetchedAt")
            val lastPage = c.int("lastPageRead")
            val pageCount = c.int("pageCount")
            require(card.id > 0 && card.id == c.int("mangaId") && card.inLibrary &&
                chapter.id > 0 && chapter.chapterNumber.isFinite() && chapter.sourceOrder >= 0 &&
                lastPage >= 0 && pageCount >= -1 && readAt >= 0 && fetched >= 0 &&
                (if (history) readAt > 0 else fetched > 0)) { "Invalid chapter feed record" }
            SuwayomiFeedEntry(card,chapter,c["isRead"] as? Boolean ?: error("Missing reading state"),
                lastPage,pageCount,readAt,fetched)
        }
        require(entries.map { it.chapter.id }.distinct().size == entries.size)
        return SuwayomiFeedPage(entries,total)
    }

    fun manga(id: Int): SuwayomiManga {
        require(id > 0) { "Invalid manga ID" }
        val query = """
            query NooirManga {
              manga(id: $id) {
                id title author description status genre realUrl updateStrategy chaptersAge
                source { displayName }
                firstUnreadChapter { id }
                chapters { nodes { id name chapterNumber sourceOrder isDownloaded isRead lastPageRead isBookmarked uploadDate } }
              }
            }
        """.trimIndent()
        val data = graphql(query)
        val result = data.obj("manga")
        val chapters = result.obj("chapters").list("nodes").map { raw ->
            val c = raw.asObject()
            SuwayomiChapter(
                id = c.int("id"),
                name = c.str("name"),
                chapterNumber = (c["chapterNumber"] as? Number)?.toDouble()
                    ?: error("Missing chapter number"),
                sourceOrder = c.int("sourceOrder"),
                downloaded = c["isDownloaded"] as? Boolean ?: error("Missing download status"),
                read = c["isRead"] as? Boolean,
                lastPageRead = c["lastPageRead"]?.let { c.int("lastPageRead").also { page -> require(page >= 0) } },
                bookmarked = c["isBookmarked"] as? Boolean,
                uploadDate = c["uploadDate"]?.let { c.long("uploadDate") },
            )
        }
        require(chapters.size <= 50_000) { "Too many chapters" }
        require(result.int("id") == id && chapters.map { it.id }.distinct().size == chapters.size)
        val firstUnread = result["firstUnreadChapter"]?.asObject()?.int("id")
        // A concurrent backend cache/update can expose an outdated first-unread ID.
        // Keep the valid chapter list rather than failing the entire detail page.
        val safeFirstUnread=firstUnread?.takeIf{id->chapters.any{it.id==id&&it.read!=true}}
            ?: chapters.filter{it.read==false}.minByOrNull{it.sourceOrder}?.id
        return SuwayomiManga(result.int("id"), result.str("title"),
            result["author"] as? String ?: "", chapters, safeFirstUnread,
            description = (result["description"] as? String)?.take(100_000),
            status = result["status"] as? String,
            genres = (result["genre"] as? List<*>)?.filterIsInstance<String>()?.take(200).orEmpty(),
            sourceName = (result["source"] as? Map<*, *>)?.get("displayName") as? String,
            realUrl = (result["realUrl"] as? String)?.let(::reviewableSourceUrl),
            updateStrategy = result["updateStrategy"] as? String,
            chaptersAgeSeconds = result["chaptersAge"]?.let { result.long("chaptersAge") }?.takeIf { it >= 0 })
    }

    /** A source-provided absolute URL only. Never navigate to local file or executable schemes. */
    private fun reviewableSourceUrl(value: String): String? {
        if (value.length !in 1..4096 || value.any { it.isISOControl() || it.isWhitespace() }) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        return value.takeIf { uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.rawUserInfo == null }
    }

    /** Explicit flag-only update. Validate membership against a fresh manga snapshot.
     * Mark unread preserves lastPageRead; this never deletes or resets a chapter. */
    fun updateChapterFlags(mangaId:Int,ids:List<Int>,read:Boolean?=null,bookmarked:Boolean?=null) {
        require(mangaId>0 && ids.size in 1..500 && ids.all{it>0} && ids.distinct().size==ids.size)
        require((read!=null) != (bookmarked!=null)) { "Choose one chapter action" }
        val current=manga(mangaId).chapters.associateBy{it.id}
        require(ids.all{it in current}) { "Chapter selection changed; reload before updating" }
        val patch=if(read!=null) "isRead: $read" else "isBookmarked: $bookmarked"
        val result=graphql("mutation NooirUpdateFlags { updateChapters(input: { ids: ["+
            ids.joinToString(",")+"], patch: { "+patch+" } }) { chapters { id mangaId isRead isBookmarked } } }")
            .obj("updateChapters").list("chapters").map{it.asObject()}
        require(result.size==ids.size && result.map{it.int("id")}.toSet()==ids.toSet() &&
            result.all{it.int("mangaId")==mangaId && (if(read!=null)it["isRead"]==read else it["isBookmarked"]==bookmarked)}) {
            "Server did not confirm every chapter flag; reload before retrying"
        }
    }

    /** Pinned library updater, distinct from chapter downloads and cached feed reload. */
    private val updateFields="jobsInfo { isRunning totalJobs finishedJobs skippedCategoriesCount skippedMangasCount }"
    private fun parseLibraryUpdate(root:Map<String,Any?>):SuwayomiLibraryUpdate {
        val info=root.obj("jobsInfo")
        return SuwayomiLibraryUpdate(info["isRunning"] as? Boolean ?: error("Missing updater state"),
            info.int("totalJobs"),info.int("finishedJobs"),info.int("skippedCategoriesCount"),info.int("skippedMangasCount")).also {
            require(it.total>=0 && it.finished in 0..it.total && it.skippedCategories>=0 && it.skippedManga>=0)
        }
    }
    fun libraryUpdateStatus():SuwayomiLibraryUpdate =
        parseLibraryUpdate(graphql("query NooirLibraryUpdateStatus { libraryUpdateStatus { "+updateFields+" } }").obj("libraryUpdateStatus"))
    /** Explicit action only. Never clear or restart a running update deliberately. */
    fun requestLibraryUpdate(categoryId:Int?=null):SuwayomiLibraryUpdate {
        require(!libraryUpdateStatus().running) { "An update is already running; reload" }
        if(categoryId!=null)require(categories().any{it.id==categoryId}) { "Category no longer exists" }
        val cats=categoryId?.let{"[$it]"}?:"null"
        val result=graphql("mutation NooirRequestLibraryUpdate { updateLibrary(input: { categories: "+cats+" }) { updateStatus { "+updateFields+" } } }")
            .obj("updateLibrary").obj("updateStatus")
        return parseLibraryUpdate(result)
    }

    private val updatePreferenceFields="globalUpdateInterval excludeUnreadChapters excludeNotStarted excludeCompleted updateMangas"
    private fun parseUpdatePreferences(row:Map<String,Any?>):SuwayomiUpdatePreferences {
        fun flag(key:String)=row[key] as? Boolean ?: error("Missing update preference")
        val hours=(row["globalUpdateInterval"] as? Number)?.toDouble()?:error("Missing update interval")
        require(hours.isFinite()&&(hours==0.0||hours>=6.0))
        return SuwayomiUpdatePreferences(hours,flag("excludeUnreadChapters"),flag("excludeNotStarted"),flag("excludeCompleted"),flag("updateMangas"))
    }
    fun updatePreferences():SuwayomiUpdatePreferences =
        parseUpdatePreferences(graphql("query NooirUpdatePreferences { settings { "+updatePreferenceFields+" } }").obj("settings"))
    fun saveUpdatePreferences(reviewed:SuwayomiUpdatePreferences,next:SuwayomiUpdatePreferences):SuwayomiUpdatePreferences {
        require(next.intervalHours==reviewed.intervalHours||SuwayomiUpdatePreferences.validInterval(next.intervalHours))
        require(!libraryUpdateStatus().running) { "Library update running; reload" }
        require(updatePreferences()==reviewed) { "Update preferences changed; review again" }
        val patch=mutableListOf<String>()
        if(next.intervalHours!=reviewed.intervalHours)patch+="globalUpdateInterval: "+next.intervalHours
        if(next.skipUnread!=reviewed.skipUnread)patch+="excludeUnreadChapters: "+next.skipUnread
        if(next.skipNotStarted!=reviewed.skipNotStarted)patch+="excludeNotStarted: "+next.skipNotStarted
        if(next.skipCompleted!=reviewed.skipCompleted)patch+="excludeCompleted: "+next.skipCompleted
        if(next.refreshMetadata!=reviewed.refreshMetadata)patch+="updateMangas: "+next.refreshMetadata
        if(patch.isEmpty())return reviewed
        val result=parseUpdatePreferences(graphql("mutation NooirSaveUpdatePreferences { setSettings(input: { settings: { "+patch.joinToString(", ")+" } }) { settings { "+updatePreferenceFields+" } } }").obj("setSettings").obj("settings"))
        require(result==next&&updatePreferences()==next) { "Update preferences not confirmed; reload" }
        return result
    }

    /** Actual pinned downloader state; progress is not fabricated from local records. */
    fun downloadStatus():SuwayomiDownloads {
        val root=graphql("query NooirDownloadStatus { downloadStatus { state queue { state tries position progress chapter { id mangaId name } manga { id title } } } }").obj("downloadStatus")
        val state=root.str("state")
        require(state in setOf("STARTED","STOPPED"))
        val rows=root.list("queue")
        require(rows.size<=10000)
        val entries=rows.map{
            val item=it.asObject();val c=item.obj("chapter");val m=item.obj("manga")
            val row=SuwayomiDownload(c.int("id"),m.int("id"),m.str("title"),c.str("name"),item.str("state"),item.int("tries"),item.int("position"),
                (item["progress"] as? Number)?.toFloat()?.takeIf{it.isFinite()&&it in 0f..1f})
            require(row.chapterId>0 && row.mangaId>0 && c.int("mangaId")==row.mangaId && row.tries>=0 && row.position>=0 &&
                row.state in setOf("QUEUED","DOWNLOADING","FINISHED","ERROR"))
            row
        }
        require(entries.map{it.chapterId}.distinct().size==entries.size)
        return SuwayomiDownloads(state,entries.sortedBy{it.position})
    }

    fun setDownloaderRunning(running:Boolean) {
        val target=if(running)"STARTED" else "STOPPED"
        if(downloadStatus().state==target) return
        val operation=if(running)"startDownloader" else "stopDownloader"
        val result=graphql("mutation NooirDownloader { "+operation+"(input: {}) { downloadStatus { state } } }")
            .obj(operation).obj("downloadStatus")
        require(result.str("state")==target) { "Downloader state not confirmed; reload" }
    }

    fun removeQueuedChapter(mangaId:Int,chapterId:Int) {
        require(mangaId>0 && chapterId>0)
        val current=downloadStatus().queue.singleOrNull{it.chapterId==chapterId}
            ?: error("Chapter is no longer in the queue")
        require(current.mangaId==mangaId && current.state in setOf("QUEUED","ERROR")) { "Queue changed; reload" }
        val result=graphql("mutation NooirRemoveQueued { dequeueChapterDownloads(input: { ids: ["+
            chapterId+"] }) { downloadStatus { queue { chapter { id } } } } }")
            .obj("dequeueChapterDownloads").obj("downloadStatus").list("queue")
        require(result.none{it.asObject().obj("chapter").int("id")==chapterId}) { "Queue removal not confirmed" }
    }

    /** Enqueue only missing/retryable chapters belonging to this manga. A lost
     * mutation response is reconciled by readback, never by automatic resubmission.
     * Pinned backend starts newly queued work itself. */
    fun enqueueVerified(mangaId:Int,ids:List<Int>):SuwayomiDownloadReceipt {
        require(mangaId>0 && ids.isNotEmpty() && ids.size<=500 && ids.all{it>0} && ids.distinct().size==ids.size)
        val before=manga(mangaId).chapters.associateBy{it.id}
        require(ids.all{it in before}){"Chapter does not belong to this manga"}
        val queue=downloadStatus().queue.associateBy{it.chapterId}
        require(ids.all{queue[it]?.mangaId?.let{owner->owner==mangaId}!=false})
        val fresh=ids.filter{before.getValue(it).downloaded==false && queue[it]?.state !in setOf("QUEUED","DOWNLOADING","FINISHED")}
        if(fresh.isNotEmpty()){
            // Backend can time out after enqueue or complete before the response.
            // Read back exactly once; never blindly enqueue twice.
            try{enqueue(fresh)}catch(e:InterruptedException){throw e}catch(_:Exception){}
        }
        // The pinned server may publish queue and chapter updates asynchronously.
        // A brief read-only reconciliation is safe even after a lost mutation reply.
        var receipt=verifyDownloads(mangaId,ids)
        repeat(3){
            if(receipt.unconfirmed.isEmpty())return receipt
            Thread.sleep(500)
            receipt=verifyDownloads(mangaId,ids)
        }
        return receipt
    }

    fun verifyDownloads(mangaId:Int,ids:List<Int>):SuwayomiDownloadReceipt {
        require(mangaId>0 && ids.isNotEmpty() && ids.size<=500 && ids.all{it>0} && ids.distinct().size==ids.size)
        val status=downloadStatus()
        val chapters=manga(mangaId).chapters.associateBy{it.id}
        require(ids.all{it in chapters}){"Chapter list changed"}
        val rows=status.queue.filter{it.chapterId in ids}
        require(rows.all{it.mangaId==mangaId})
        val completed=ids.filter{chapters.getValue(it).downloaded}.toSet()
        val failed=rows.filter{it.state=="ERROR" && it.chapterId !in completed}.map{it.chapterId}.toSet()
        val active=rows.filter{it.state in setOf("QUEUED","DOWNLOADING","FINISHED")}.map{it.chapterId}.toSet()
        return SuwayomiDownloadReceipt(status,completed,ids.toSet()-completed-failed-active,failed)
    }

    fun enqueue(ids: List<Int>) {
        require(ids.isNotEmpty() && ids.size <= 500 && ids.all { it > 0 } && ids.distinct().size == ids.size) {
            "Select 1 to 500 distinct chapter IDs"
        }
        val literal = ids.joinToString(",")
        val query = """
            mutation NooirEnqueue {
              enqueueChapterDownloads(input: { ids: [$literal] }) {
                clientMutationId
              }
            }
        """.trimIndent()
        require(graphql(query)["enqueueChapterDownloads"] != null) {
            "Suwayomi did not accept the download queue request"
        }
    }

    /**
     * Stream an ALREADY downloaded CBZ from localhost Suwayomi into an exclusive
     * new file. The callback measures only this local CBZ copy, never Suwayomi
     * source-download progress. Fail closed on oversized/truncated responses
     * and low disk space. A failed copy never leaves a partial destination.
     */
    fun downloadCbz(
        chapterId: Int,
        target: File,
        maxBytes: Long = 400L * 1024 * 1024,
        onProgress: (Long, Long?) -> Unit = { _, _ -> },
        minFreeDiskBytes: Long = 32L * 1024 * 1024,
        availableDiskBytes: () -> Long = {
            Files.getFileStore(target.canonicalFile.parentFile.toPath()).usableSpace
        },
    ) {
        require(chapterId > 0 && !target.exists()) { "Invalid chapter or existing destination" }
        require(maxBytes >= 22L && minFreeDiskBytes >= 0L) { "Invalid CBZ copy limits" }
        val path = target.toPath()
        val response = http.send(
            request("/api/v1/chapter/$chapterId/download?markAsRead=false").build(),
            HttpResponse.BodyHandlers.ofInputStream(),
        )
        var created = false
        try {
            response.body().use { input ->
                require(response.statusCode() == 200) {
                    "Suwayomi chapter $chapterId CBZ returned HTTP ${response.statusCode()}"
                }
                // Null means chunked/no trustworthy size: never invent a percent.
                val expected = response.headers().firstValue("Content-Length")
                    .orElse(null)?.toLongOrNull()?.takeIf { it >= 0L }
                require(expected == null || expected in 22L..maxBytes) {
                    "CBZ Content-Length exceeds the copy limit or is invalid"
                }
                val free = availableDiskBytes()
                require(free >= minFreeDiskBytes &&
                    (expected == null || expected <= free - minFreeDiskBytes)) {
                    "Not enough disk space for the local CBZ copy (keep ${minFreeDiskBytes / 1048576} MiB free)"
                }
                Files.newOutputStream(path, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE).use { output ->
                    created = true
                    var total = 0L
                    var lastProgress = 0L
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        require(total <= maxBytes - count) {
                            "Local CBZ copy exceeds the 400 MiB default limit"
                        }
                        require(availableDiskBytes() >= minFreeDiskBytes + count) {
                            "Disk space became too low during CBZ copy"
                        }
                        require(expected == null || total + count <= expected) {
                            "CBZ received more bytes than the server Content-Length"
                        }
                        output.write(buffer, 0, count)
                        total += count
                        // Bound Swing UI updates on large manga archives.
                        if (total - lastProgress >= 1024L * 1024L) {
                            onProgress(total, expected)
                            lastProgress = total
                        }
                    }
                    require(total >= 22L) { "Empty or invalid chapter archive" }
                    require(expected == null || total == expected) {
                        "Incomplete local CBZ copy: received $total of $expected bytes"
                    }
                    if (total != lastProgress) onProgress(total, expected)
                }
            }
        } catch (error: Exception) {
            if (created) runCatching { Files.deleteIfExists(path) }
            throw error
        }
    }

    /**
     * Explicit chapter-open action only. Pinned v2.4.2366 fetchChapterPages:
     * gets page locations, may consult enabled server-side reading sync.
     * No enqueue/download-CBZ mutation or client-side read/progress mutation.
     */
    fun openOnlineChapter(mangaId: Int, chapterId: Int, managedProgress:Boolean=false): SuwayomiOnlineChapter {
        require(mangaId > 0 && chapterId > 0) { "Invalid chapter identity" }
        val query = """
            mutation NooirChapterPages {
              fetchChapterPages(input: { chapterId: $chapterId }) {
                pages
                chapter { id mangaId sourceOrder pageCount lastPageRead }
                syncConflict { deviceName remotePage }
                ${if(managedProgress)"nooirSyncConfigured" else ""}
              }
            }
        """.trimIndent()
        val result = graphql(query).obj("fetchChapterPages")
        val c = result.obj("chapter")
        require(c.int("id") == chapterId && c.int("mangaId") == mangaId) { "Unexpected chapter identity" }
        val order = c.int("sourceOrder")
        val count = c.int("pageCount")
        val lastPage = c.int("lastPageRead")
        require(order >= 0 && count in 1..5000 && lastPage in 0..count) { "Invalid or unsupported chapter page count/progress" }
        val locations = result.list("pages")
        require(locations.size == count) { "Chapter page count does not match manifest" }
        locations.forEachIndexed { index, location ->
            // Validate all locations against the selected numeric chapter and
            // exact pinned REST path. Do not resolve arbitrary URLs or queries.
            require(location == onlinePagePath(mangaId, order, index)) {
                "Unexpected chapter page location at index $index"
            }
        }
        val conflict = result["syncConflict"]?.asObject()?.let {
            SuwayomiReadingConflict(it.str("deviceName").take(200), it.int("remotePage").also { page ->
                require(page in 0..count) { "Unexpected conflicting reading position" }
            })
        }
        val remoteConfigured=if(managedProgress) result["nooirSyncConfigured"] as? Boolean
            ?: error("Verified backend did not report sync capability") else false
        return SuwayomiOnlineChapter(chapterId, mangaId, order, count, lastPage, conflict,remoteConfigured)
    }

    /** Available only on the reviewed managed Nooir backend. A stale
     * expected page is never retried automatically or sent to upstream updateChapter. */
    fun advanceManagedPosition(chapter:SuwayomiOnlineChapter,expected:Int,page:Int):Pair<Boolean,Int>{
        require(chapter.syncConflict==null && chapter.chapterId>0 && chapter.mangaId>0 &&
            chapter.sourceOrder>=0 && chapter.pageCount in 1..5000 && expected in 0 until page && page in 0 until chapter.pageCount)
        val result=graphql("mutation NooirAdvancePosition { advanceNooirPosition(input: { chapterId: "+chapter.chapterId+
            ", mangaId: "+chapter.mangaId+", sourceOrder: "+chapter.sourceOrder+", pageCount: "+chapter.pageCount+
            ", expectedPage: "+expected+", page: "+page+" }) { applied chapter { id mangaId pageCount lastPageRead } } }")
            .obj("advanceNooirPosition")
        val current=result.obj("chapter")
        require(current.int("id")==chapter.chapterId && current.int("mangaId")==chapter.mangaId &&
            current.int("pageCount")==chapter.pageCount)
        val confirmed=current.int("lastPageRead")
        val applied=result["applied"] as? Boolean ?: error("Missing advance result")
        require(confirmed in 0..chapter.pageCount && (!applied || confirmed==page))
        return applied to confirmed
    }

    /** Mark read only after a deliberate final-page turn on the verified backend.
     * A stale or uncertain mutation is never automatically retried. */
    fun finishManagedChapter(chapter:SuwayomiOnlineChapter,expected:Int):Boolean {
        require(chapter.syncConflict==null && chapter.chapterId>0 && chapter.mangaId>0 &&
            chapter.sourceOrder>=0 && chapter.pageCount in 1..5000 && expected in 0 until chapter.pageCount)
        val result=graphql("mutation NooirFinishChapter { finishNooirChapter(input: { chapterId: "+chapter.chapterId+
            ", mangaId: "+chapter.mangaId+", sourceOrder: "+chapter.sourceOrder+", pageCount: "+chapter.pageCount+
            ", expectedPage: "+expected+" }) { applied chapter { id mangaId pageCount lastPageRead isRead } } }")
            .obj("finishNooirChapter")
        val current=result.obj("chapter")
        require(current.int("id")==chapter.chapterId && current.int("mangaId")==chapter.mangaId &&
            current.int("pageCount")==chapter.pageCount)
        val applied=result["applied"] as? Boolean ?: error("Missing completion result")
        val read=current["isRead"] as? Boolean ?: error("Missing chapter read status")
        val confirmed=current.int("lastPageRead")
        require(confirmed in 0..chapter.pageCount && (!applied || (read && confirmed==chapter.pageCount-1)))
        return applied
    }

    /** Deliberate publish of the confirmed server position. No silent retries. */
    fun publishManagedProgress(chapter:SuwayomiOnlineChapter,expected:Int):String {
        require(chapter.managedRemoteSyncConfigured && chapter.syncConflict==null &&
            chapter.chapterId>0 && chapter.mangaId>0 && chapter.sourceOrder>=0 &&
            chapter.pageCount in 1..5000 && expected in 0 until chapter.pageCount)
        val result=graphql("mutation NooirPublishProgress { publishNooirProgress(input: { chapterId: "+chapter.chapterId+
            ", mangaId: "+chapter.mangaId+", sourceOrder: "+chapter.sourceOrder+", pageCount: "+chapter.pageCount+
            ", expectedPage: "+expected+" }) { status } }").obj("publishNooirProgress").str("status")
        require(result in setOf("PUBLISHED","LOCAL_CHANGED","LOCAL_CHANGED_AFTER_SEND","BUSY","POLICY_BLOCKED","NOT_CONFIGURED","HASH_UNAVAILABLE","UNCONFIRMED"))
        return result
    }

    /** Explicit action; refuse known rewind. Concurrent remote writers are not atomic. */
    fun saveOnlinePosition(chapter: SuwayomiOnlineChapter, page: Int): Int {
        require(chapter.syncConflict == null) { "Resolve server reading conflict first" }
        require(chapter.chapterId > 0 && chapter.mangaId > 0 && page in 0 until chapter.pageCount)
        val current = graphql("query NooirCurrentPosition { chapter(id: "+chapter.chapterId+") { id mangaId pageCount lastPageRead } }").obj("chapter")
        require(current.int("id")==chapter.chapterId && current.int("mangaId")==chapter.mangaId &&
            current.int("pageCount")==chapter.pageCount) { "Chapter changed; reopen before saving" }
        val existing=current.int("lastPageRead")
        require(existing in 0..chapter.pageCount && existing <= page) { "Server has a later or invalid position; no changes made" }
        if(existing==page)return existing
        val changed=graphql("mutation NooirSavePosition { updateChapter(input: { id: "+chapter.chapterId+
            ", patch: { lastPageRead: "+page+" } }) { chapter { id mangaId lastPageRead } } }").obj("updateChapter").obj("chapter")
        require(changed.int("id")==chapter.chapterId && changed.int("mangaId")==chapter.mangaId &&
            changed.int("lastPageRead")==page) { "Server did not confirm reading position" }
        return page
    }

    /** Fetch just one image's bounded encoded bytes; no disk cache, no decode. */
    fun onlinePage(chapter: SuwayomiOnlineChapter, index: Int): ByteArray {
        require(chapter.chapterId > 0 && chapter.mangaId > 0 && chapter.sourceOrder >= 0 &&
            chapter.pageCount in 1..5000 && index in 0 until chapter.pageCount) { "Invalid page index or chapter" }
        val limit = 25 * 1024 * 1024
        val response = http.send(
            request(onlinePagePath(chapter.mangaId, chapter.sourceOrder, index)).build(),
            HttpResponse.BodyHandlers.ofInputStream(),
        )
        return response.body().use { input ->
            require(response.statusCode() == 200) { "Suwayomi page returned HTTP ${response.statusCode()}" }
            val type = response.headers().firstValue("Content-Type").orElse("").substringBefore(';').trim().lowercase()
            require(type in setOf("image/png", "image/jpeg", "image/jpg", "image/webp", "image/gif", "image/bmp", "image/avif")) {
                "Unsupported chapter page media type"
            }
            val declared = response.headers().firstValueAsLong("Content-Length")
            require(!declared.isPresent || declared.asLong in 1L..limit.toLong()) { "Chapter page exceeds encoded size limit" }
            val bytes = input.readNBytes(limit + 1)
            require(bytes.isNotEmpty() && bytes.size <= limit &&
                (!declared.isPresent || declared.asLong == bytes.size.toLong())) { "Empty, oversized or truncated chapter page" }
            bytes
        }
    }

    private fun onlinePagePath(mangaId: Int, order: Int, index: Int) =
        "/api/v1/manga/$mangaId/chapter/$order/page/$index"

    /** Cover fetch is best effort; absent/invalid cover never invents an image. */
    fun thumbnail(mangaId: Int): ByteArray? {
        require(mangaId > 0)
        val response = http.send(
            request("/api/v1/manga/$mangaId/thumbnail").build(),
            HttpResponse.BodyHandlers.ofInputStream(),
        )
        return response.body().use { input ->
            if (response.statusCode() != 200) return@use null
            val bytes = input.readNBytes(8_000_001)
            if (bytes.size > 8_000_000) null else bytes
        }
    }
}
