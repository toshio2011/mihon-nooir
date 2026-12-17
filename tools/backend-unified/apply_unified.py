#!/usr/bin/env python3
"""Compose independently validated exact upstream source candidates."""
import pathlib
import shutil
import subprocess
import sys
import tempfile

PIN = "40bc5da57820324ed0ae724cbbc020cc4673b594"
ROOT = pathlib.Path(__file__).resolve().parents[2]
STUB = "AndroidCompat/build.gradle.kts"

def git(root,*args):
    return subprocess.check_output(["git","-C",str(root),*args])

def apply(script, root):
    subprocess.run([sys.executable,str(ROOT/script),str(root)],check=True)

def combine(root, script, allowed, new_files=()):
    with tempfile.TemporaryDirectory(prefix="nooir-pinned-worktree-") as tmp:
        work=pathlib.Path(tmp)/"upstream"
        git(root,"worktree","add","--detach",str(work),PIN)
        try:
            apply(script,work)
            changed=set(git(work,"diff","--name-only").decode().splitlines())
            assert changed==set(allowed)|{STUB}, changed
            assert (work/STUB).read_bytes()==(root/STUB).read_bytes()
            for name in allowed:
                assert git(root,"hash-object",name)==git(work,"rev-parse",PIN+":"+name)
            diff=git(work,"diff","--binary","--",*allowed)
            subprocess.run(["git","-C",str(root),"apply","--check"],input=diff,check=True)
            subprocess.run(["git","-C",str(root),"apply"],input=diff,check=True)
            untracked=set(git(work,"ls-files","--others","--exclude-standard").decode().splitlines())
            assert untracked==set(new_files), untracked
            for name in new_files:
                dst=root/name
                assert not dst.exists()
                dst.parent.mkdir(parents=True,exist_ok=True)
                shutil.copyfile(work/name,dst)
        finally:
            git(root,"worktree","remove","--force",str(work))

def main():
    if len(sys.argv)!=2:
        raise SystemExit("Pass a clean disposable pinned upstream checkout")
    root=pathlib.Path(sys.argv[1]).resolve(strict=True)
    assert git(root,"rev-parse","HEAD").decode().strip()==PIN
    assert not git(root,"status","--porcelain").strip()
    apply("tools/backend-reviewed-execution/apply_review_execution.py",root)
    combine(root,"desktop/backend-repair/apply_verified_patch.py",[
        "server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/BackupMutation.kt"])
    proto="server/src/main/kotlin/suwayomi/tachidesk/manga/impl/backup/proto/"
    combine(root,"tools/backend-portable-notes/apply_portable_notes.py",
        [proto+"models/BackupManga.kt",proto+"handlers/BackupMangaHandler.kt"],
        ["server/src/test/kotlin/suwayomi/tachidesk/manga/impl/backup/proto/handlers/PortableNotesRoundTripTest.kt"])
    # New Nooir-only CAS mutation, preserving upstream updateChapter semantics.
    chapter="server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/ChapterMutation.kt"
    assert git(root,"hash-object",chapter)==git(root,"rev-parse",PIN+":"+chapter)
    path=root/chapter
    content=path.read_text(encoding="utf-8")
    anchor="    data class UpdateChapterPatch("
    assert content.count(anchor)==1
    addition="""    data class FinishNooirChapterInput(
        val chapterId: Int,
        val mangaId: Int,
        val sourceOrder: Int,
        val pageCount: Int,
        val expectedPage: Int,
    )

    // Explicit forward transition beyond the final decoded page. A concurrent
    // progress change refuses the entire write, including the read flag.
    @RequireAuth
    fun finishNooirChapter(input: FinishNooirChapterInput): AdvanceNooirPositionPayload {
        require(input.chapterId > 0 && input.mangaId > 0 && input.sourceOrder >= 0)
        require(input.pageCount in 1..5000 && input.expectedPage in 0 until input.pageCount)
        return transaction {
            val updated = ChapterTable.update({
                (ChapterTable.id eq input.chapterId) and
                    (ChapterTable.manga eq input.mangaId) and
                    (ChapterTable.sourceOrder eq input.sourceOrder) and
                    (ChapterTable.pageCount eq input.pageCount) and
                    (ChapterTable.lastPageRead eq input.expectedPage) and
                    (ChapterTable.isRead eq false) and
                    (ChapterTable.isSyncing eq false)
            }) {
                it[ChapterTable.lastPageRead] = input.pageCount - 1
                it[ChapterTable.isRead] = true
                it[ChapterTable.lastReadAt] = Instant.now().epochSecond
            }
            val current = ChapterTable.selectAll().where {
                (ChapterTable.id eq input.chapterId) and
                    (ChapterTable.manga eq input.mangaId) and
                    (ChapterTable.sourceOrder eq input.sourceOrder) and
                    (ChapterTable.pageCount eq input.pageCount)
            }.single()
            AdvanceNooirPositionPayload(updated == 1, ChapterType(current))
        }
    }

    data class AdvanceNooirPositionInput(
        val chapterId: Int,
        val mangaId: Int,
        val sourceOrder: Int,
        val pageCount: Int,
        val expectedPage: Int,
        val page: Int,
    )

    data class AdvanceNooirPositionPayload(
        val applied: Boolean,
        val chapter: ChapterType,
    )

    // Conditional database write; never replace newer progress or alter flags.
    // This is local server progress, not a remote Koreader sync operation.
    @RequireAuth
    fun advanceNooirPosition(input: AdvanceNooirPositionInput): AdvanceNooirPositionPayload {
        require(input.chapterId > 0 && input.mangaId > 0 && input.sourceOrder >= 0)
        require(input.pageCount in 1..5000 && input.expectedPage in 0 until input.page &&
            input.page in 0 until input.pageCount)
        return transaction {
            val updated = ChapterTable.update({
                (ChapterTable.id eq input.chapterId) and
                    (ChapterTable.manga eq input.mangaId) and
                    (ChapterTable.sourceOrder eq input.sourceOrder) and
                    (ChapterTable.pageCount eq input.pageCount) and
                    (ChapterTable.lastPageRead eq input.expectedPage) and
                    (ChapterTable.isSyncing eq false)
            }) {
                it[ChapterTable.lastPageRead] = input.page
                it[ChapterTable.lastReadAt] = Instant.now().epochSecond
            }
            val current = ChapterTable.selectAll().where {
                (ChapterTable.id eq input.chapterId) and
                    (ChapterTable.manga eq input.mangaId) and
                    (ChapterTable.sourceOrder eq input.sourceOrder) and
                    (ChapterTable.pageCount eq input.pageCount)
            }.single()
            AdvanceNooirPositionPayload(updated == 1, ChapterType(current))
        }
    }

"""
    content=content.replace(anchor,addition+anchor)
    # Guard the existing remote pull routes, not just Nooir's new mutations.
    def replace_exact(s,old,new):
        assert s.count(old)==1,old
        return s.replace(old,new)
    content=replace_exact(content,
        "import suwayomi.tachidesk.manga.impl.sync.KoreaderSyncService",
        "import suwayomi.tachidesk.manga.impl.sync.KoreaderSyncService\nimport suwayomi.tachidesk.manga.impl.sync.NooirRemoteProgress")
    content=replace_exact(content,
        "        val syncConflict: SyncConflictInfoType?,\n    )\n\n    @RequireAuth\n    fun fetchChapterPages",
        "        val syncConflict: SyncConflictInfoType?,\n        val nooirSyncConfigured: Boolean = false,\n    )\n\n    @RequireAuth\n    fun fetchChapterPages")
    begin=content.index("            val syncResult = KoreaderSyncService.checkAndPullProgress(chapter.id)")
    end=content.index("            val params =",begin)
    content=content[:begin]+"""            val before = requireNotNull(NooirRemoteProgress.snapshot(chapter.id))
            val syncResult = KoreaderSyncService.checkAndPullProgress(chapter.id)
            var syncConflictInfo: SyncConflictInfoType? = null
            if (syncResult != null && NooirRemoteProgress.valid(before, syncResult.pageRead, syncResult.timestamp)) {
                val refused = syncResult.shouldUpdate &&
                    !NooirRemoteProgress.apply(before, syncResult.pageRead, syncResult.timestamp)
                if (syncResult.isConflict || refused) {
                    syncConflictInfo = SyncConflictInfoType(syncResult.device, syncResult.pageRead)
                }
            }
            val latest = requireNotNull(NooirRemoteProgress.snapshot(chapter.id))
            require(latest.mangaId == chapter.mangaId && latest.order == chapter.index && latest.count == chapter.pageCount)
            chapter = chapter.copy(lastPageRead = latest.page, lastReadAt = latest.timestamp)

"""+content[end:]
    content=replace_exact(content,"                syncConflict = syncConflictInfo,\n", "                syncConflict = syncConflictInfo,\n                nooirSyncConfigured = KoreaderSyncService.nooirSyncConfigured(),\n")
    path.write_text(content,encoding="utf-8",newline="\n")
    sync="server/src/main/kotlin/suwayomi/tachidesk/manga/impl/sync/KoreaderSyncService.kt"
    assert git(root,"hash-object",sync)==git(root,"rev-parse",PIN+":"+sync)
    p=root/sync
    content=p.read_text(encoding="utf-8")
    content=replace_exact(content,"    private fun setCredentials(", """    // No credential values leave the service. Used only for resume authority.
    fun nooirSyncConfigured(): Boolean {
        val (_, username, userkey) = getCredentials()
        return username.isNotBlank() && userkey.isNotBlank()
    }

    private fun setCredentials(""")
    content=replace_exact(content,"    private fun setCredentials(", """    private val nooirPublishGate = kotlinx.coroutines.sync.Mutex()

    private fun nooirSendOnly(): Boolean =
        serverConfig.koreaderSyncStrategyForward.value == KoreaderSyncConflictStrategy.KEEP_LOCAL &&
            serverConfig.koreaderSyncStrategyBackward.value == KoreaderSyncConflictStrategy.KEEP_LOCAL

    // Explicit publish only. KOReader's remote API has no CAS/version field;
    // permit this operation only in the deliberately configured SEND mode.
    internal suspend fun publishNooirProgress(expected: NooirRemoteProgress.Snapshot): String {
        if (!nooirPublishGate.tryLock()) return "BUSY"
        try {
            if (!nooirSendOnly()) return "POLICY_BLOCKED"
            val credentials = getCredentials()
            val (serverAddress, username, userkey) = credentials
            if (username.isBlank() || userkey.isBlank()) return "NOT_CONFIGURED"
            val uri = runCatching { java.net.URI(serverAddress) }.getOrNull() ?: return "POLICY_BLOCKED"
            if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
                (uri.scheme != "https" && !(uri.scheme == "http" && uri.host in setOf("127.0.0.1", "localhost", "::1", "[::1]")))) {
                return "POLICY_BLOCKED"
            }
            if (!NooirRemoteProgress.valid(expected, expected.page, expected.timestamp) ||
                NooirRemoteProgress.snapshot(expected.id) != expected) return "LOCAL_CHANGED"
            val chapterHash = getOrGenerateChapterHash(expected.id) ?: return "HASH_UNAVAILABLE"
            val deviceId = getOrGenerateDeviceId()
            if (!nooirSendOnly() || getCredentials() != credentials ||
                NooirRemoteProgress.snapshot(expected.id) != expected) return "LOCAL_CHANGED"
            val payload = KoreaderProgressPayload(
                document = chapterHash,
                progress = (expected.page + 1).toString(),
                percentage = (expected.page + 1).toFloat() / expected.count.toFloat(),
                device = "Suwayomi-Server (${Platform.current.os.name})",
                device_id = deviceId,
            )
            val request = buildRequest("${serverAddress.removeSuffix("/")}/syncs/progress") {
                put(json.encodeToString(KoreaderProgressPayload.serializer(), payload)
                    .toRequestBody("application/json".toMediaType()))
                addHeader("x-auth-user", username)
                addHeader("x-auth-key", userkey)
            }
            // Do not follow redirects with credentials or blindly retry an
            // ambiguous PUT. A successful remote reply does not mean that
            // other devices cannot subsequently publish a different position.
            val client = network.client.newBuilder().followRedirects(false).followSslRedirects(false)
                .retryOnConnectionFailure(false).callTimeout(15, java.util.concurrent.TimeUnit.SECONDS).build()
            val ok = client.newCall(request).await().use { it.isSuccessful }
            if (!ok) return "UNCONFIRMED"
            return if (NooirRemoteProgress.snapshot(expected.id) == expected &&
                getCredentials() == credentials) "PUBLISHED" else "LOCAL_CHANGED_AFTER_SEND"
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return "UNCONFIRMED"
        } finally {
            nooirPublishGate.unlock()
        }
    }

    private fun setCredentials(""")
    p.write_text(content,encoding="utf-8",newline="\n")
    mutation="server/src/main/kotlin/suwayomi/tachidesk/graphql/mutations/KoreaderSyncMutation.kt"
    assert git(root,"hash-object",mutation)==git(root,"rev-parse",PIN+":"+mutation)
    p=root/mutation
    content=p.read_text(encoding="utf-8")
    content=replace_exact(content,
        "import suwayomi.tachidesk.manga.impl.sync.KoreaderSyncService",
        "import suwayomi.tachidesk.manga.impl.sync.KoreaderSyncService\nimport suwayomi.tachidesk.manga.impl.sync.NooirRemoteProgress")
    content=replace_exact(content,"    data class PushKoSyncProgressInput(", """    data class PublishNooirProgressInput(
        val chapterId: Int,
        val mangaId: Int,
        val sourceOrder: Int,
        val pageCount: Int,
        val expectedPage: Int,
    )

    data class PublishNooirProgressPayload(val status: String)

    @RequireAuth
    fun publishNooirProgress(input: PublishNooirProgressInput): CompletableFuture<PublishNooirProgressPayload> =
        future {
            val expected = NooirRemoteProgress.snapshot(input.chapterId)
            val status = if (expected == null || expected.mangaId != input.mangaId ||
                expected.order != input.sourceOrder || expected.count != input.pageCount ||
                expected.page != input.expectedPage) "LOCAL_CHANGED"
            else KoreaderSyncService.publishNooirProgress(expected)
            PublishNooirProgressPayload(status)
        }

    data class PushKoSyncProgressInput(""")
    begin=content.index("            val syncResult = KoreaderSyncService.checkAndPullProgress(input.chapterId)")
    end=content.index("            val chapter =",begin)
    content=content[:begin]+"""            val before = NooirRemoteProgress.snapshot(input.chapterId)
            val syncResult = if (before != null) KoreaderSyncService.checkAndPullProgress(input.chapterId) else null
            var syncConflictInfo: SyncConflictInfoType? = null
            if (before != null && syncResult != null &&
                NooirRemoteProgress.valid(before, syncResult.pageRead, syncResult.timestamp)) {
                val refused = syncResult.shouldUpdate &&
                    !NooirRemoteProgress.apply(before, syncResult.pageRead, syncResult.timestamp)
                if (syncResult.isConflict || refused) {
                    syncConflictInfo = SyncConflictInfoType(syncResult.device, syncResult.pageRead)
                }
            }

"""+content[end:]
    p.write_text(content,encoding="utf-8",newline="\n")
    for relative,name in [
        ("server/src/main/kotlin/suwayomi/tachidesk/manga/impl/sync/NooirRemoteProgress.kt","NooirRemoteProgress.kt"),
        ("server/src/test/kotlin/suwayomi/tachidesk/manga/impl/sync/NooirRemoteProgressTest.kt","NooirRemoteProgressTest.kt")]:
        target=root/relative
        assert not target.exists()
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(ROOT/"tools/backend-unified"/name,target)
    # Correct the actual extension cookie jar's request admission before any
    # future native handoff. OkHttp's Cookie.matches enforces label boundaries,
    # host-only/domain semantics, path and Secure; expiry is checked separately.
    # Do not globally import browser cookies or alter extension identity.
    cookie_store="server/src/main/kotlin/eu/kanade/tachiyomi/network/PersistentCookieStore.kt"
    assert git(root,"hash-object",cookie_store)==git(root,"rev-parse",PIN+":"+cookie_store)
    p=root/cookie_store
    content=p.read_text(encoding="utf-8")
    content=replace_exact(content,"import android.content.Context","import android.content.Context\nimport android.content.SharedPreferences")
    content=replace_exact(content,
        """class PersistentCookieStore(
    context: Context,
) : CookieStore {
    private val cookieMap = mutableMapOf<String, List<Cookie>>()
    private val prefs = context.getSharedPreferences("cookie_store", Context.MODE_PRIVATE)""",
        """class PersistentCookieStore internal constructor(
    private val prefs: SharedPreferences,
) : CookieStore {
    constructor(context: Context) : this(context.getSharedPreferences("cookie_store", Context.MODE_PRIVATE))
    private val cookieMap = mutableMapOf<String, List<Cookie>>()""")
    content=replace_exact(content,
        """            cookieMap.entries
                .filter {
                    url.host.endsWith(it.key)
                }.flatMap { it.value }""",
        """            val now = System.currentTimeMillis()
            cookieMap.values.flatten().filter { it.expiresAt > now && it.matches(url) }
                .sortedByDescending { it.path.length }""")
    assert content.count("indexOfFirst { it.name == cookie.name }")==2
    content=content.replace("indexOfFirst { it.name == cookie.name }",
        "indexOfFirst { it.name == cookie.name && it.path == cookie.path }")
    content=replace_exact(content,"distinctBy { it.name }","distinctBy { it.name to it.path }")
    p.write_text(content,encoding="utf-8",newline="\n")
    cookie_test=root/"server/src/test/kotlin/eu/kanade/tachiyomi/network/NooirCookieScopeTest.kt"
    assert not cookie_test.exists()
    cookie_test.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(ROOT/"tools/backend-unified/NooirCookieScopeTest.kt",cookie_test)
    # Route the default HttpSource client through a source-instance-local jar
    # only after a one-time internal handoff. No public browser API is enabled.
    source="server/src/main/kotlin/eu/kanade/tachiyomi/source/online/HttpSource.kt"
    assert git(root,"hash-object",source)==git(root,"rev-parse",PIN+":"+source)
    p=root/source
    content=p.read_text(encoding="utf-8")
    content=replace_exact(content,"import eu.kanade.tachiyomi.network.NetworkHelper",
        "import eu.kanade.tachiyomi.network.NetworkHelper\nimport eu.kanade.tachiyomi.network.NooirSourceCookies")
    content=replace_exact(content,"open val client: OkHttpClient get() = network.client",
        "open val client: OkHttpClient get() = NooirSourceCookies.clientFor(this, network.client)")
    p.write_text(content,encoding="utf-8",newline="\n")
    getsource="server/src/main/kotlin/suwayomi/tachidesk/manga/impl/util/source/GetSource.kt"
    assert git(root,"hash-object",getsource)==git(root,"rev-parse",PIN+":"+getsource)
    p=root/getsource
    content=p.read_text(encoding="utf-8")
    content=replace_exact(content,"import eu.kanade.tachiyomi.source.Source\n",
        "import eu.kanade.tachiyomi.source.Source\nimport eu.kanade.tachiyomi.network.NooirSourceCookies\n")
    content=replace_exact(content,"            sourceCache[it.id] = it as HttpSource",
        """            val source = it as HttpSource
            val sourceId = it.id
            (sourceCache.put(sourceId, source) as? HttpSource)?.let { previous ->
                NooirSourceCookies.unregisterSource(sourceId, previous)
            }
            NooirSourceCookies.registerSource(sourceId, source)""")
    content=replace_exact(content,"        sourceCache += sourcePair",
        """        (sourceCache.put(sourcePair.first, sourcePair.second) as? HttpSource)?.let { previous ->
            NooirSourceCookies.unregisterSource(sourcePair.first, previous)
        }
        (sourcePair.second as? HttpSource)?.let { NooirSourceCookies.registerSource(sourcePair.first, it) }""")
    content=replace_exact(content,"        sourceCache.remove(sourceId)",
        """        (sourceCache.remove(sourceId) as? HttpSource)?.let { NooirSourceCookies.unregisterSource(sourceId, it) }""")
    content=replace_exact(content,"            sourceCache.remove(id)","            unregisterSource(id)")
    p.write_text(content,encoding="utf-8",newline="\n")
    for relative,name in [
        ("server/src/main/kotlin/eu/kanade/tachiyomi/network/NooirSourceCookies.kt","NooirSourceCookies.kt"),
        ("server/src/test/kotlin/eu/kanade/tachiyomi/network/NooirSourceHandoffTest.kt","NooirSourceHandoffTest.kt")]:
        target=root/relative
        assert not target.exists()
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(ROOT/"tools/backend-unified"/name,target)
    # Separate opt-in native fixture guard; normal WebUI mode is not activated
    # or replaced by this candidate. No public-site browsing is enabled.
    webview="server/src/main/kotlin/suwayomi/tachidesk/global/impl/WebView.kt"
    assert git(root,"hash-object",webview)==git(root,"rev-parse",PIN+":"+webview)
    p=root/webview
    content=p.read_text(encoding="utf-8")
    content=replace_exact(content,"    override fun addClient(ctx: WsContext) {", """    @Synchronized
    override fun addClient(ctx: WsContext) {
        val policy=NooirNativeWebViewPolicy.current
        if (policy.enabled) {
            if (!policy.admit(ctx.headerMap()) || clients.isNotEmpty()) {
                ctx.closeSession(1008, "Native session refused")
                return
            }
            ctx.session.maxTextMessageSize = 8192L
        }""")
    # A delayed CEF callback must never broadcast into a newer guarded session.
    # Capture the original connection, not the current driver or global client set.
    content=replace_exact(content,"            driver = KcefWebView()", """            driver = if (policy.enabled) {
                KcefWebView { event ->
                    if (clients[ctx.sessionId()] === ctx) {
                        runCatching { notifyClient(ctx, event) }
                    }
                }
            } else KcefWebView()""")
    content=replace_exact(content,"    override fun removeClient(ctx: WsContext) {\n        super.removeClient(ctx)", """    @Synchronized
    override fun removeClient(ctx: WsContext) {
        if (!clients.containsKey(ctx.sessionId())) return
        super.removeClient(ctx)""")
    content=replace_exact(content,"    override fun handleRequest(ctx: WsMessageContext) {\n        val dr = driver ?: return", """    @Synchronized
    override fun handleRequest(ctx: WsMessageContext) {
        if (!clients.containsKey(ctx.sessionId())) {
            ctx.closeSession(1008, "Session not owned")
            return
        }
        val policy=NooirNativeWebViewPolicy.current
        if (!policy.messageLength(ctx.message().length)) {
            ctx.closeSession(1009, "Message too large")
            return
        }
        val dr = driver ?: return""")
    content=replace_exact(content,"                    val url = event.url\n                    dr.loadUrl(url)", """                    val url = event.url
                    require(policy.urlAllowed(url) && policy.dimensions(event.width,event.height))
                    dr.loadUrl(url)""")
    content=replace_exact(content,"                is ResizeMessage -> {\n                    dr.resize", """                is ResizeMessage -> {
                    require(policy.dimensions(event.width,event.height))
                    dr.resize""")
    content=replace_exact(content,"                is JsEventMessage -> {\n                    dr.event", """                is JsEventMessage -> {
                    require(policy.eventAllowed(event))
                    dr.event""")
    content=replace_exact(content,"                is JsPasteMessage -> {\n                    dr.paste", """                is JsPasteMessage -> {
                    require(!policy.enabled)
                    dr.paste""")
    content=replace_exact(content,"                is JsCopyMessage -> {\n                    dr.copy", """                is JsCopyMessage -> {
                    require(!policy.enabled)
                    dr.copy""")
    start=content.index("            logger.warn(e) { \"Failed to deserialize client request:")
    end=content.index("\n",start)
    content=content[:start]+"""            // Never print page input, clipboard, URLs, or token in errors.
            logger.warn { "WebView request rejected" }
            if (policy.enabled) ctx.closeSession(1008, "Invalid native request")"""+content[end:]
    p.write_text(content,encoding="utf-8",newline="\n")
    kcef="server/src/main/kotlin/suwayomi/tachidesk/global/impl/KcefWebView.kt"
    assert git(root,"hash-object",kcef)==git(root,"rev-parse",PIN+":"+kcef)
    p=root/kcef
    content=p.read_text(encoding="utf-8")
    content=replace_exact(content,"            val ua = System.getProperty(\"http.agent\")", """            if (!NooirNativeWebViewPolicy.current.urlAllowed(request.url)) return true
            val ua = System.getProperty("http.agent")""")
    content=replace_exact(content,"class KcefWebView {", """class KcefWebView(private val emit: (String) -> Unit = WebView::notifyAllClients) {""")
    assert content.count("WebView.notifyAllClients(")==6
    content=content.replace("WebView.notifyAllClients(","emit(")
    # Correct the inherited press/release mapping for guarded sessions only.
    content=replace_exact(content,"                    \"mouseup\" -> MouseEvent.MOUSE_PRESSED", """                    "mouseup" -> if (NooirNativeWebViewPolicy.current.enabled) MouseEvent.MOUSE_RELEASED else MouseEvent.MOUSE_PRESSED""")
    content=replace_exact(content,"import org.cef.browser.CefRendering", """import org.cef.browser.CefRendering
import org.cef.browser.CefRequestContext""")
    content=replace_exact(content,"    private var browser: CefBrowser? = null", """    private var browser: CefBrowser? = null
    // Explicit non-global context for the opt-in guarded session only.
    private var isolatedContext: CefRequestContext? = null""")
    content=replace_exact(content,"        logger.debug { \"Start loading cookies\" }", """        if (NooirNativeWebViewPolicy.current.enabled) {
            isolatedContext = CefRequestContext.createContext(null)
            check(isolatedContext?.isGlobal == false) { "Guarded browser context must not be global" }
        }
        logger.debug { "Start loading cookies" }""")
    content=replace_exact(content,"        kcefClient = null\n    }", """        kcefClient = null
        isolatedContext?.dispose()
        isolatedContext = null
    }""")
    content=replace_exact(content,"                    // NOTE: with a context, we don't seem to be getting any cookies", """                    // No global context fallback is permitted in guarded mode.
                    if (NooirNativeWebViewPolicy.current.enabled) requireNotNull(isolatedContext) else null,""")
    content=replace_exact(content,"        CefCookieManager.getGlobalManager().apply {", """        if (!NooirNativeWebViewPolicy.current.enabled) CefCookieManager.getGlobalManager().apply {""")
    content=replace_exact(content,"        if (browser == null) return\n        logger.trace { \"Start cookie flush\" }", """        if (browser == null || NooirNativeWebViewPolicy.current.enabled) return
        logger.trace { "Start cookie flush" }""")
    p.write_text(content,encoding="utf-8",newline="\n")
    for relative,name in [
        ("server/src/main/kotlin/suwayomi/tachidesk/global/impl/NooirNativeWebViewPolicy.kt","NooirNativeWebViewPolicy.kt"),
        ("server/src/test/kotlin/suwayomi/tachidesk/global/impl/NooirNativeWebViewPolicyTest.kt","NooirNativeWebViewPolicyTest.kt")]:
        target=root/relative
        assert not target.exists()
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(ROOT/"tools/backend-unified"/name,target)
    # The guarded browser must never auto-download a replacement engine.
    cef_manager="server/src/main/kotlin/suwayomi/tachidesk/server/util/CEFManager.kt"
    assert git(root,"hash-object",cef_manager)==git(root,"rev-parse",PIN+":"+cef_manager)
    p=root/cef_manager
    content=p.read_text(encoding="utf-8")
    content=replace_exact(content,"            if (!isInstallationValid(releaseFile)) {\n                downloadRelease(cefDir)", """            if (System.getenv("NOOIR_NATIVE_WEBVIEW_TOKEN") != null ||
                System.getenv("NOOIR_NATIVE_WEBVIEW_FIXTURE_ORIGIN") != null) {
                NooirVerifiedCefRuntime.verify(
                    cefDir,
                    Path(applicationDirs.dataRoot) / "nooir-cef-layout.json",
                    System.getenv("NOOIR_VERIFIED_CEF_LAYOUT_SHA256"),
                )
                check(isInstallationValid(releaseFile)) { "Verified CEF release incompatible" }
                logger.info { "PASS: guarded CEF runtime verified before native initialization; download forbidden" }
            } else if (!isInstallationValid(releaseFile)) {
                downloadRelease(cefDir)""")
    p.write_text(content,encoding="utf-8",newline="\n")
    target=root/"server/src/main/kotlin/suwayomi/tachidesk/server/util/NooirVerifiedCefRuntime.kt"
    assert not target.exists()
    shutil.copyfile(ROOT/"tools/backend-unified/NooirVerifiedCefRuntime.kt",target)
    git(root,"diff","--check")
    print("PASS: reconstructed unified backend and opt-in native fixture session guards")
if __name__=="__main__":
    main()
