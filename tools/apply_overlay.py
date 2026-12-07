#!/usr/bin/env python3
"""Safely apply extension overlay to the pinned upstream Mihon revision."""
from pathlib import Path
import shutil, sys, re

root = Path(__file__).resolve().parents[1]
upstream = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else root / "upstream"
assert (upstream / "app/build.gradle.kts").exists(), "Mihon checkout not found"

def replace_once(path: Path, old: str, new: str):
    source = path.read_text()
    if source.count(old) != 1:
        raise RuntimeError(f"Anchor changed in {path}: expected once, got {source.count(old)} for {old[:70]!r}")
    path.write_text(source.replace(old, new, 1))

# Only reviewed branding resource XML files are copied along with Kotlin sources.
branding = sorted((root / "overlay/app/src").glob("*/res/drawable/ic_*.xml"))
assert len(branding) == 6, "Expected six reviewed branding resources"
for source in sorted((root / "overlay").rglob("*.kt")) + branding:
    destination = upstream / source.relative_to(root / "overlay")
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, destination)

# Reviewed Mihon upstream backports, kept on the pinned stable checkout.
# Synthetic integration anchor fixture does not contain the upstream source-api tree.
if (upstream / "source-api/src/main/kotlin/eu/kanade/tachiyomi/source/online/HttpSource.kt").is_file():
    # https://github.com/mihonapp/mihon/commit/0cbc0f1713dd64ef542cc9f2f7dbd6c7cca86c2f
    replace_once(upstream / "presentation-core/src/main/java/tachiyomi/presentation/core/components/WheelPicker.kt",
        "import androidx.compose.ui.unit.dp\nimport kotlinx.coroutines.flow.collectLatest\nimport kotlinx.coroutines.flow.distinctUntilChanged\nimport kotlinx.coroutines.flow.map\nimport kotlinx.coroutines.launch\nimport tachiyomi.presentation.core.components.material.padding\nimport tachiyomi.presentation.core.util.clearFocusOnSoftKeyboardHide\n",
        "import androidx.compose.ui.unit.dp\nimport kotlinx.coroutines.flow.collectLatest\nimport kotlinx.coroutines.flow.distinctUntilChanged\nimport kotlinx.coroutines.flow.mapNotNull\nimport kotlinx.coroutines.launch\nimport tachiyomi.presentation.core.components.material.padding\nimport tachiyomi.presentation.core.util.clearFocusOnSoftKeyboardHide\n")
    replace_once(upstream / "presentation-core/src/main/java/tachiyomi/presentation/core/components/WheelPicker.kt",
        "\n    LaunchedEffect(lazyListState, onSelectionChanged) {\n        snapshotFlow { lazyListState.firstVisibleItemScrollOffset }\n            .map { calculateSnappedItemIndex(lazyListState) }\n            .distinctUntilChanged()\n            .collectLatest {\n                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)\n",
        "\n    LaunchedEffect(lazyListState, onSelectionChanged) {\n        snapshotFlow { lazyListState.firstVisibleItemScrollOffset }\n            .mapNotNull { calculateSnappedItemIndex(lazyListState) }\n            .distinctUntilChanged()\n            .collectLatest {\n                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)\n")
    replace_once(upstream / "presentation-core/src/main/java/tachiyomi/presentation/core/components/WheelPicker.kt",
        "    }\n}\n\nprivate fun calculateSnappedItemIndex(lazyListState: LazyListState): Int {\n    return lazyListState.layoutInfo.visibleItemsInfo\n        .maxBy { calculateAnimatedAlpha(lazyListState, it.index) }\n        .index\n}\n\nobject WheelPickerDefaults {\n",
        "    }\n}\n\nprivate fun calculateSnappedItemIndex(lazyListState: LazyListState): Int? {\n    return lazyListState.layoutInfo.visibleItemsInfo\n        .maxByOrNull { calculateAnimatedAlpha(lazyListState, it.index) }\n        ?.index\n}\n\nobject WheelPickerDefaults {\n")

    # Adapted from https://github.com/mihonapp/mihon/commit/e1f0f8f10e174305c5cfaa71405b29b6c7117510
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/download/Downloader.kt",
        "import kotlinx.coroutines.Job\nimport kotlinx.coroutines.NonCancellable\nimport kotlinx.coroutines.coroutineScope\nimport kotlinx.coroutines.delay\nimport kotlinx.coroutines.flow.MutableStateFlow\nimport kotlinx.coroutines.flow.asStateFlow\nimport kotlinx.coroutines.flow.collectLatest\n",
        "import kotlinx.coroutines.Job\nimport kotlinx.coroutines.NonCancellable\nimport kotlinx.coroutines.coroutineScope\nimport kotlinx.coroutines.currentCoroutineContext\nimport kotlinx.coroutines.delay\nimport kotlinx.coroutines.ensureActive\nimport kotlinx.coroutines.flow.MutableStateFlow\nimport kotlinx.coroutines.flow.asStateFlow\nimport kotlinx.coroutines.flow.collectLatest\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/download/Downloader.kt",
        "            page.status = Page.State.Ready\n        } catch (e: Throwable) {\n            if (e is CancellationException) throw e\n            // Mark this page as error and allow to download the remaining\n            page.progress = 0\n            page.status = Page.State.Error(e)\n",
        "            page.status = Page.State.Ready\n        } catch (e: Throwable) {\n            if (e is CancellationException) throw e\n            // A cancelled image call fails its read with an IOException\n            currentCoroutineContext().ensureActive()\n            // Mark this page as error and allow to download the remaining\n            page.progress = 0\n            page.status = Page.State.Error(e)\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "import kotlinx.coroutines.Job\nimport kotlinx.coroutines.SupervisorJob\nimport kotlinx.coroutines.cancel\nimport kotlinx.coroutines.joinAll\nimport kotlinx.coroutines.launch\nimport kotlinx.coroutines.withContext\n",
        "import kotlinx.coroutines.Job\nimport kotlinx.coroutines.SupervisorJob\nimport kotlinx.coroutines.cancel\nimport kotlinx.coroutines.currentCoroutineContext\nimport kotlinx.coroutines.ensureActive\nimport kotlinx.coroutines.isActive\nimport kotlinx.coroutines.joinAll\nimport kotlinx.coroutines.launch\nimport kotlinx.coroutines.withContext\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "        if (page.index !in pages.indices) return@withContext\n        pages.loadByRollingChunked(page.index, 3, 5) { chunks ->\n            val continueLoading = chunks.take(2).flatten().map { it.index }.toSet()\n            downloadJobs.keys.filter { it !in continueLoading }\n                .forEach { downloadJobs.remove(it)?.cancel() }\n        }\n    }\n\n",
        "        if (page.index !in pages.indices) return@withContext\n        pages.loadByRollingChunked(page.index, 3, 5) { chunks ->\n            val continueLoading = chunks.take(2).flatten().map { it.index }.toSet()\n            // Not removed: a cancelled download keeps its page's status until it ends, so a new one queues behind it\n            downloadJobs.filterKeys { it !in continueLoading }.values.forEach { it.cancel() }\n        }\n    }\n\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "        }\n\n        val pageIndex = page.index\n        downloadJobs.remove(pageIndex)?.cancel()\n        scope.launch { internalLoadPage(page, force = true) }.trackAsDownloadJob(pageIndex)\n    }\n\n    override fun recycle() {\n",
        "        }\n\n        val pageIndex = page.index\n        val previous = downloadJobs[pageIndex]?.also { it.cancel() }\n        scope.launch {\n            // Or its end would overwrite this load's status\n            previous?.join()\n            internalLoadPage(page, force = true)\n        }\n            .trackAsDownloadJob(pageIndex)\n    }\n\n    override fun recycle() {\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "    private fun launchLoadOnce(page: ReaderPage): Job? {\n        val pageIndex = page.index\n        // A page another chain is already loading still counts towards this chunk, otherwise the chain moves on\n        // and starts the next chunk while it's in flight\n        downloadJobs[pageIndex]?.takeIf { it.isActive }?.let { return it }\n        if (page.status !is Page.State.Queue && page.status !is Page.State.Error) return null\n\n        val job = scope.launch(start = CoroutineStart.LAZY) { internalLoadPage(page) }\n        val running = downloadJobs.putIfAbsent(pageIndex, job)\n        if (running != null) {\n            job.cancel()\n            // Hand back the in flight job so the chunk still waits for this page and the chunk size keeps bounding\n            // how many downloads run at once\n            return running\n        }\n        job.invokeOnCompletion { downloadJobs.remove(pageIndex, job) }\n        job.start()\n",
        "    private fun launchLoadOnce(page: ReaderPage): Job? {\n        val pageIndex = page.index\n        // A page another chain is already loading still counts towards this chunk, otherwise the chain moves on\n        // and starts the next chunk while it's in flight. Not isActive, which is also false before a claimed job\n        // starts.\n        val previous = downloadJobs[pageIndex]\n        if (previous != null && !previous.isCancelled && !previous.isCompleted) return previous\n        if (previous == null && page.status !is Page.State.Queue && page.status !is Page.State.Error) return null\n\n        // A cancelled download only puts its page back in the queue once it ends\n        val job = scope.launch(start = CoroutineStart.LAZY) {\n            previous?.join()\n            if (page.status is Page.State.Queue || page.status is Page.State.Error) internalLoadPage(page)\n        }\n        val claimed = if (previous == null) {\n            downloadJobs.putIfAbsent(pageIndex, job) == null\n        } else {\n            downloadJobs.replace(pageIndex, previous, job)\n        }\n        if (!claimed) {\n            job.cancel()\n            // Another chain claimed it first, so hand back its job and the chunk size keeps bounding how many\n            // downloads run at once\n            return launchLoadOnce(page)\n        }\n        job.invokeOnCompletion { downloadJobs.remove(pageIndex, job) }\n        job.start()\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "            page.status = Page.State.Ready\n        } catch (e: Throwable) {\n            if (e is CancellationException) {\n                // Chunk chains get cancelled on every page turn, so a cancelled page isn't an error. Put it back in\n                // the queue, otherwise it's stuck in a state no later pass will pick up.\n                page.status = Page.State.Queue\n                throw e\n            }\n            page.status = Page.State.Error(e)\n",
        "            page.status = Page.State.Ready\n        } catch (e: Throwable) {\n            // Also when not a CancellationException, as cancelling the call fails its read with an IOException\n            if (e is CancellationException || !currentCoroutineContext().isActive) {\n                // Chunk chains get cancelled on every page turn, so a cancelled page isn't an error. Put it back in\n                // the queue, otherwise it's stuck in a state no later pass will pick up.\n                page.status = Page.State.Queue\n                currentCoroutineContext().ensureActive()\n                throw e\n            }\n            page.status = Page.State.Error(e)\n")
    replace_once(upstream / "source-api/src/main/kotlin/eu/kanade/tachiyomi/source/online/HttpSource.kt",
        "import eu.kanade.tachiyomi.source.model.Page\nimport eu.kanade.tachiyomi.source.model.SChapter\nimport eu.kanade.tachiyomi.source.model.SManga\nimport okhttp3.Headers\nimport okhttp3.OkHttpClient\nimport okhttp3.Request\n",
        "import eu.kanade.tachiyomi.source.model.Page\nimport eu.kanade.tachiyomi.source.model.SChapter\nimport eu.kanade.tachiyomi.source.model.SManga\nimport kotlinx.coroutines.InternalCoroutinesApi\nimport kotlinx.coroutines.Job\nimport kotlinx.coroutines.currentCoroutineContext\nimport okhttp3.Headers\nimport okhttp3.OkHttpClient\nimport okhttp3.Request\n")
    replace_once(upstream / "source-api/src/main/kotlin/eu/kanade/tachiyomi/source/online/HttpSource.kt",
        "    )\n    protected open fun imageUrlParse(response: Response): String = throw UnsupportedOperationException()\n\n    suspend fun getImage(page: Page, existingSize: Long = 0L): Response {\n        return client.newCachelessCallWithProgress(imageRequest(page), page, existingSize)\n            .awaitSuccess()\n    }\n\n    /**\n",
        "    )\n    protected open fun imageUrlParse(response: Response): String = throw UnsupportedOperationException()\n\n    @OptIn(InternalCoroutinesApi::class)\n    suspend fun getImage(page: Page, existingSize: Long = 0L): Response {\n        val call = client.newCachelessCallWithProgress(imageRequest(page), page, existingSize)\n        // The body is read after this returns, where cancelling the caller no longer reaches the call. Cancelling it\n        // fails a read stalled on the connection, which otherwise only ends at the read timeout.\n        currentCoroutineContext()[Job]?.invokeOnCompletion(onCancelling = true) { if (it != null) call.cancel() }\n        return call.awaitSuccess()\n    }\n\n    /**\n")
    # Adapted from https://github.com/mihonapp/mihon/commit/a7674290f7b5fd5512cc7850b8d2d80641f01483
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderViewModel.kt",
        "\n        val selectedChapter = page.chapter\n        val pages = selectedChapter.pages ?: return\n\n        // Save last page read and mark as read if needed\n        updateChapterProgress(selectedChapter, page)\n",
        "\n        val selectedChapter = page.chapter\n        val pages = selectedChapter.pages ?: return\n        selectedChapter.pageLoader?.onPageSelected(page)\n\n        // Save last page read and mark as read if needed\n        updateChapterProgress(selectedChapter, page)\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "    private var chunkProcessJob: Job? = null\n    private val downloadJobs = ConcurrentHashMap<Int, Job>()\n\n    override var isLocal: Boolean = false\n\n    /**\n",
        "    private var chunkProcessJob: Job? = null\n    private val downloadJobs = ConcurrentHashMap<Int, Job>()\n\n    /** The page being read, which downloads are planned around. */\n    @Volatile\n    private var selectedIndex = -1\n\n    override var isLocal: Boolean = false\n\n    /**\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "            }\n        }\n            .also {\n                it.loadByRollingChunked(0, 1, 1)\n            }\n    }\n\n    /**\n     * Loads a page through the queue. Handles re-enqueueing pages if they were evicted from the cache.\n     */\n    override suspend fun loadPage(page: ReaderPage) = withContext(Dispatchers.IO) {\n        val imageUrl = page.imageUrl\n\n        // Check if the image has been deleted\n",
        "            }\n        }\n            .also {\n                selectedIndex = minOf(chapter.requestedPage, it.lastIndex)\n                it.loadByRollingChunked(selectedIndex, 1, 1)\n            }\n    }\n\n    /**\n     * Loads a page through the queue. Handles re-enqueueing pages if they were evicted from the cache.\n     */\n    override suspend fun loadPage(page: ReaderPage) {\n        withContext(Dispatchers.IO) {\n            requeueIfNeeded(page)\n            // Others wait for the selected page rather than for the chain, which reaches pages before it last, and\n            // without load ahead only those near it\n            downloadJobs[selectedIndex]?.join()\n            launchLoadOnce(page)\n        }\n    }\n\n    override fun onPageSelected(page: ReaderPage) {\n        selectedIndex = page.index\n        scope.launch {\n            requeueIfNeeded(page)\n            synchronized(chunkProcessLock) {\n                // A newer selection plans instead, else this one would cancel its downloads\n                if (page.index != selectedIndex) return@launch\n                // Planning the chunks walks the whole chapter, so don't make the page being read wait on it\n                launchLoadOnce(page)\n                // Alone in the first chunk, so it has the connection to itself and shows sooner\n                chapter.pages.orEmpty().loadByRollingChunked(page.index, 1, 5) { chunks ->\n                    val continueLoading = chunks.take(3).flatten().map { it.index }.toSet()\n                    // Not removed: a cancelled download keeps its page's status until it ends, so a new one queues\n                    // behind it\n                    downloadJobs.filterKeys { it !in continueLoading }.values.forEach { it.cancel() }\n                }\n            }\n        }\n    }\n\n    /**\n     * Puts [page] back in the queue if it failed or its image was evicted from the cache.\n     */\n    private suspend fun requeueIfNeeded(page: ReaderPage) {\n        val imageUrl = page.imageUrl\n\n        // Check if the image has been deleted\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "        if (page.status is Page.State.Error) {\n            page.status = Page.State.Queue\n        }\n\n        // Start the page being read before anything else. Planning the chunks walks the whole chapter and takes\n        // chunkProcessLock, and the chain only reaches this page once it has, so don't make it wait on either.\n        launchLoadOnce(page)\n\n        val pages = page.chapter.pages.orEmpty()\n        if (page.index !in pages.indices) return@withContext\n        pages.loadByRollingChunked(page.index, 3, 5) { chunks ->\n            val continueLoading = chunks.take(2).flatten().map { it.index }.toSet()\n            // Not removed: a cancelled download keeps its page's status until it ends, so a new one queues behind it\n            downloadJobs.filterKeys { it !in continueLoading }.values.forEach { it.cancel() }\n        }\n    }\n\n    /**\n",
        "        if (page.status is Page.State.Error) {\n            page.status = Page.State.Queue\n        }\n    }\n\n    /**\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "        val window = if (canLoadAhead()) items.indices else (index - 1)..(index + LIMITED_PAGES_AHEAD)\n        val chunks = buildList {\n            items.getOrNull(index)?.let(::add)\n            items.getOrNull(index - 1)?.let(::add)\n            items.getOrNull(index + 1)?.let(::add)\n            // `items.lastIndex`, not the list being built, whose lastIndex is at most 2 here\n            if (index < items.lastIndex - 1) {\n                items.subList(index + 2, items.size).let(::addAll)\n",
        "        val window = if (canLoadAhead()) items.indices else (index - 1)..(index + LIMITED_PAGES_AHEAD)\n        val chunks = buildList {\n            items.getOrNull(index)?.let(::add)\n            // Next before previous, as reading goes forward\n            items.getOrNull(index + 1)?.let(::add)\n            items.getOrNull(index - 1)?.let(::add)\n            // `items.lastIndex`, not the list being built, whose lastIndex is at most 2 here\n            if (index < items.lastIndex - 1) {\n                items.subList(index + 2, items.size).let(::addAll)\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "            .rollingChunked(chunkStartSize, chunkEndSize)\n            .also(onNewChunks)\n\n        // Every visible page holder calls loadPage, so this runs concurrently\n        synchronized(chunkProcessLock) {\n            chunkProcessJob?.cancel()\n            chunkProcessJob = scope.launch {\n",
        "            .rollingChunked(chunkStartSize, chunkEndSize)\n            .also(onNewChunks)\n\n        // getPages and selections plan from different threads\n        synchronized(chunkProcessLock) {\n            chunkProcessJob?.cancel()\n            chunkProcessJob = scope.launch {\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/PageLoader.kt",
        "     */\n    open fun retryPage(page: ReaderPage) {}\n\n    /**\n     * Recycles this loader. Implementations must override this method to clean up any active\n     * resources.\n",
        "     */\n    open fun retryPage(page: ReaderPage) {}\n\n    /**\n     * Called when [page] becomes the one being read, so loading can prioritise it.\n     */\n    open fun onPageSelected(page: ReaderPage) {}\n\n    /**\n     * Recycles this loader. Implementations must override this method to clean up any active\n     * resources.\n")
    # Adapted from https://github.com/mihonapp/mihon/commit/32c9e5bd5e6934811a2b0556676bf70e6433f282
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/webview/WebViewScreenContent.kt",
        "                        WebView.setWebContentsDebuggingEnabled(true)\n                    }\n\n                    webView.setUserAgent(headers[\"user-agent\"] ?: defaultUserAgentProvider())\n                },\n                onDispose = { webView ->\n                    val window = windowStack.items.find { it.webView == webView }\n",
        "                        WebView.setWebContentsDebuggingEnabled(true)\n                    }\n\n                    // Header names keep the source's case, e.g. \"User-Agent\"\n                    val userAgent = headers.entries\n                        .firstOrNull { it.key.equals(\"User-Agent\", ignoreCase = true) }\n                        ?.value\n                    webView.setUserAgent(userAgent ?: defaultUserAgentProvider())\n                },\n                onDispose = { webView ->\n                    val window = windowStack.items.find { it.webView == webView }\n")

    # Adapted from https://github.com/mihonapp/mihon/commit/d967fe5dcca9d7af1c06e92494721e7d9970c366
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderViewModel.kt",
        "     */\n    private var loader: ChapterLoader? = null\n\n    /**\n     * The time the chapter was started reading\n     */\n",
        "     */\n    private var loader: ChapterLoader? = null\n\n    /** The chapter of the page last selected, the only one that loads ahead. */\n    @Volatile\n    private var activeChapter: ReaderChapter? = null\n\n    /**\n     * The time the chapter was started reading\n     */\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderViewModel.kt",
        "                    chapterCache,\n                    appScope,\n                    ::canLoadAhead,\n                    manga,\n                    source,\n                )\n",
        "                    chapterCache,\n                    appScope,\n                    ::canLoadAhead,\n                    { it === activeChapter },\n                    manga,\n                    source,\n                )\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderViewModel.kt",
        "\n        val selectedChapter = page.chapter\n        val pages = selectedChapter.pages ?: return\n        selectedChapter.pageLoader?.onPageSelected(page)\n\n        // Save last page read and mark as read if needed\n",
        "\n        val selectedChapter = page.chapter\n        val pages = selectedChapter.pages ?: return\n        activeChapter = selectedChapter\n        selectedChapter.pageLoader?.onPageSelected(page)\n\n        // Save last page read and mark as read if needed\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/ChapterLoader.kt",
        "    private val chapterCache: ChapterCache,\n    private val appScope: CoroutineScope,\n    private val canLoadAhead: () -> Boolean,\n    private val manga: Manga,\n    private val source: Source,\n) {\n",
        "    private val chapterCache: ChapterCache,\n    private val appScope: CoroutineScope,\n    private val canLoadAhead: () -> Boolean,\n    private val isBeingRead: (ReaderChapter) -> Boolean,\n    private val manga: Manga,\n    private val source: Source,\n) {\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/ChapterLoader.kt",
        "                    is Format.Epub -> EpubPageLoader(format.file.epubReader(context))\n                }\n            }\n            source is HttpSource -> HttpPageLoader(chapter, source, chapterCache, appScope, canLoadAhead)\n            source is StubSource -> error(context.stringResource(MR.strings.source_not_installed, source.toString()))\n            else -> error(context.stringResource(MR.strings.loader_not_implemented_error))\n        }\n",
        "                    is Format.Epub -> EpubPageLoader(format.file.epubReader(context))\n                }\n            }\n            source is HttpSource -> HttpPageLoader(chapter, source, chapterCache, appScope, canLoadAhead) {\n                isBeingRead(chapter)\n            }\n            source is StubSource -> error(context.stringResource(MR.strings.source_not_installed, source.toString()))\n            else -> error(context.stringResource(MR.strings.loader_not_implemented_error))\n        }\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "    private val chapterCache: ChapterCache,\n    private val appScope: CoroutineScope,\n    private val canLoadAhead: () -> Boolean,\n) : PageLoader() {\n\n    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)\n",
        "    private val chapterCache: ChapterCache,\n    private val appScope: CoroutineScope,\n    private val canLoadAhead: () -> Boolean,\n    private val isBeingRead: () -> Boolean,\n) : PageLoader() {\n\n    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "                it.loadByRollingChunked(selectedIndex, 1, 1)\n",
        "                // Wait for explicit selection before loading ahead in this chapter.\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/loader/HttpPageLoader.kt",
        "            chunkProcessJob?.cancel()\n            chunkProcessJob = scope.launch {\n                for (chunk in chunks) {\n                    val jobs = chunk.mapNotNull { page -> launchLoadOnce(page) }\n                    jobs.joinAll()\n                }\n",
        "            chunkProcessJob?.cancel()\n            chunkProcessJob = scope.launch {\n                for (chunk in chunks) {\n                    // Left for another chapter, which gets the bandwidth\n                    if (!isBeingRead()) break\n                    val jobs = chunk.mapNotNull { page -> launchLoadOnce(page) }\n                    jobs.joinAll()\n                }\n")

    # Compatible list-identity fixes from https://github.com/mihonapp/mihon/commit/e373188ca925b31d1cfe75d2a5697fab96ea135c
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/history/HistoryScreen.kt",
        "    ) {\n        items(\n            items = history,\n            key = { \"history-${it.hashCode()}\" },\n            contentType = {\n                when (it) {\n                    is HistoryUiModel.Header -> \"header\"\n",
        "    ) {\n        items(\n            items = history,\n            key = { it.key },\n            contentType = {\n                when (it) {\n                    is HistoryUiModel.Header -> \"header\"\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/history/HistoryScreen.kt",
        "}\n\nsealed interface HistoryUiModel {\n    data class Header(val date: LocalDate) : HistoryUiModel\n    data class Item(val item: HistoryWithRelations) : HistoryUiModel\n}\n\n@PreviewLightDark\n",
        "}\n\nsealed interface HistoryUiModel {\n    val key: String\n\n    data class Header(val date: LocalDate) : HistoryUiModel {\n        override val key: String get() = \"history-header-$date\"\n    }\n\n    data class Item(val item: HistoryWithRelations) : HistoryUiModel {\n        override val key: String get() = \"history-${item.id}\"\n    }\n}\n\n@PreviewLightDark\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsSearchScreen.kt",
        "                    contentPadding = contentPadding,\n                    horizontalAlignment = Alignment.CenterHorizontally,\n                ) {\n                    items(\n                        items = it,\n                        key = { i -> i.hashCode() },\n                    ) { item ->\n                        Column(\n                            modifier = Modifier\n                                .fillMaxWidth()\n",
        "                    contentPadding = contentPadding,\n                    horizontalAlignment = Alignment.CenterHorizontally,\n                ) {\n                    items(items = it) { item ->\n                        Column(\n                            modifier = Modifier\n                                .fillMaxWidth()\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/track/TrackerSearch.kt",
        "                    ) {\n                        items(\n                            items = availableTracks,\n                            key = { it.hashCode() },\n                        ) {\n                            SearchResultItem(\n                                trackSearch = it,\n",
        "                    ) {\n                        items(\n                            items = availableTracks,\n                            key = { it.remote_id },\n                        ) {\n                            SearchResultItem(\n                                trackSearch = it,\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/browse/extension/ExtensionsViewModel.kt",
        "                .groupBy { it.lang }\n                .toSortedMap(LocaleHelper.comparator)\n                .map { (lang, exts) ->\n                    ExtensionUiModel.Header.Text(LocaleHelper.getSourceDisplayName(lang, context)) to\n                        exts.map(extensionMapper(downloads))\n                }\n            if (languagesWithExtensions.isNotEmpty()) {\n",
        "                .groupBy { it.lang }\n                .toSortedMap(LocaleHelper.comparator)\n                .map { (lang, exts) ->\n                    ExtensionUiModel.Header.Text(lang, LocaleHelper.getSourceDisplayName(lang, context)) to\n                        exts.map(extensionMapper(downloads))\n                }\n            if (languagesWithExtensions.isNotEmpty()) {\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/browse/extension/ExtensionsViewModel.kt",
        "\nobject ExtensionUiModel {\n    sealed interface Header {\n        data class Resource(val textRes: StringResource) : Header\n        data class Text(val text: String) : Header\n    }\n\n    data class Item(\n        val extension: Extension,\n        val installStep: InstallStep,\n    )\n}\n",
        "\nobject ExtensionUiModel {\n    sealed interface Header {\n        val key: String\n\n        data class Resource(val textRes: StringResource) : Header {\n            override val key: String get() = \"extensionHeader-${textRes.resourceId}\"\n        }\n\n        data class Text(val lang: String, val text: String) : Header {\n            override val key: String get() = \"extensionHeader-$lang\"\n        }\n    }\n\n    data class Item(\n        val extension: Extension,\n        val installStep: InstallStep,\n    ) {\n        val key: String\n            get() = when (extension) {\n                is Extension.NotLoaded -> \"extension-not-loaded-${extension.pkgName}\"\n                is Extension.Loaded -> \"extension-loaded-${extension.pkgName}\"\n                is Extension.Available -> \"extension-available-${extension.store.indexUrl}-${extension.pkgName}\"\n            }\n    }\n}\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/browse/source/globalsearch/SearchViewModel.kt",
        "\n    private fun updateItem(source: Source, result: SearchItemResult) {\n        state.update { currentState ->\n            val newItems = currentState.items + (source to result)\n            currentState.copy(\n                items = newItems.toSortedMap(sortComparator(newItems)),\n            )\n",
        "\n    private fun updateItem(source: Source, result: SearchItemResult) {\n        state.update { currentState ->\n            val key = currentState.items.keys.find { it.id == source.id } ?: return@update currentState\n            val newItems = currentState.items + (key to result)\n            currentState.copy(\n                items = newItems.toSortedMap(sortComparator(newItems)),\n            )\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/download/DownloadQueueViewModel.kt",
        "    val state: StateFlow<List<DownloadQueueSection>> = downloadManager.queueState\n        .map { downloads ->\n            downloads\n                .groupBy { it.source }\n                .map { (source, downloads) -> DownloadQueueSection(source.id, source.name, downloads) }\n        }\n        .flowOn(Dispatchers.Default)\n        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), emptyList())\n",
        "    val state: StateFlow<List<DownloadQueueSection>> = downloadManager.queueState\n        .map { downloads ->\n            downloads\n                .groupBy { it.source.id }\n                .map { (id, downloads) -> DownloadQueueSection(id, downloads.first().source.name, downloads) }\n        }\n        .flowOn(Dispatchers.Default)\n        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), emptyList())\n")
    replace_once(upstream / "app/src/main/java/mihon/feature/upcoming/UpcomingScreenContent.kt",
        "        }\n        items(\n            items = items,\n            key = { \"upcoming-${it.hashCode()}\" },\n            contentType = {\n                when (it) {\n                    is UpcomingUIModel.Header -> \"header\"\n",
        "        }\n        items(\n            items = items,\n            key = { it.key },\n            contentType = {\n                when (it) {\n                    is UpcomingUIModel.Header -> \"header\"\n")
    replace_once(upstream / "app/src/main/java/mihon/feature/upcoming/UpcomingScreenContent.kt",
        "            FastScrollLazyColumn(state = listState) {\n                items(\n                    items = items,\n                    key = { \"upcoming-${it.hashCode()}\" },\n                    contentType = {\n                        when (it) {\n                            is UpcomingUIModel.Header -> \"header\"\n",
        "            FastScrollLazyColumn(state = listState) {\n                items(\n                    items = items,\n                    key = { it.key },\n                    contentType = {\n                        when (it) {\n                            is UpcomingUIModel.Header -> \"header\"\n")
    replace_once(upstream / "app/src/main/java/mihon/feature/upcoming/UpcomingUIModel.kt",
        "import tachiyomi.domain.manga.model.Manga\n\nsealed interface UpcomingUIModel {\n    data class Header(val date: LocalDate, val mangaCount: Int) : UpcomingUIModel\n    data class Item(val manga: Manga) : UpcomingUIModel\n}\n",
        "import tachiyomi.domain.manga.model.Manga\n\nsealed interface UpcomingUIModel {\n    val key: String\n\n    data class Header(val date: LocalDate, val mangaCount: Int) : UpcomingUIModel {\n        override val key: String get() = \"upcoming-header-$date\"\n    }\n\n    data class Item(val manga: Manga) : UpcomingUIModel {\n        override val key: String get() = \"upcoming-${manga.id}\"\n    }\n}\n")

    # Remaining stable list keys and tracker de-duplication.
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/browse/ExtensionsScreen.kt",
        "        state.items.forEach { (header, items) ->\n            item(\n                contentType = \"header\",\n                key = \"extensionHeader-${header.hashCode()}\",\n            ) {\n                when (header) {\n                    is ExtensionUiModel.Header.Resource -> {\n",
        "        state.items.forEach { (header, items) ->\n            item(\n                contentType = \"header\",\n                key = header.key,\n            ) {\n                when (header) {\n                    is ExtensionUiModel.Header.Resource -> {\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/browse/ExtensionsScreen.kt",
        "            items(\n                items = items,\n                contentType = { \"item\" },\n                key = { item ->\n                    when (item.extension) {\n                        is Extension.NotLoaded -> \"extension-not-loaded-${item.hashCode()}\"\n                        is Extension.Loaded -> \"extension-loaded-${item.hashCode()}\"\n                        is Extension.Available -> \"extension-available-${item.hashCode()}\"\n                    }\n                },\n            ) { item ->\n                ExtensionItem(\n                    modifier = Modifier.animateItem(),\n",
        "            items(\n                items = items,\n                contentType = { \"item\" },\n                key = { it.key },\n            ) { item ->\n                ExtensionItem(\n                    modifier = Modifier.animateItem(),\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/manga/track/TrackInfoDialog.kt",
        "val results = tracker.search(query)\n",
        "val results = tracker.search(query).distinctBy { it.remote_id }\n")

    # Stable-compatible activity handlers adapted from Mihon ad4e9ed.
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/system/ContextExtensions.kt",
        "import android.content.ClipData\n",
        "import android.content.ActivityNotFoundException\nimport android.content.ClipData\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/system/ContextExtensions.kt",
        "import androidx.appcompat.view.ContextThemeWrapper\n",
        "import androidx.activity.result.ActivityResultLauncher\nimport androidx.appcompat.view.ContextThemeWrapper\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/system/ContextExtensions.kt",
        "import eu.kanade.domain.ui.model.ThemeMode\n",
        "import dev.icerock.moko.resources.StringResource\nimport eu.kanade.domain.ui.model.ThemeMode\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/system/ContextExtensions.kt",
        "private fun Context.defaultBrowserPackageName(): String? {",
        "fun Context.startActivityOrToast(intent: Intent, message: StringResource = MR.strings.no_app_found) {\n    toastIfNoActivity(message) { startActivity(intent) }\n}\n\nfun <I> ActivityResultLauncher<I>.launchOrToast(context: Context, input: I, message: StringResource = MR.strings.file_picker_error) {\n    context.toastIfNoActivity(message) { launch(input) }\n}\n\nprivate inline fun Context.toastIfNoActivity(message: StringResource, start: () -> Unit) {\n    try {\n        start()\n    } catch (e: ActivityNotFoundException) {\n        logcat(LogPriority.WARN, e)\n        toast(message)\n    } catch (e: SecurityException) {\n        logcat(LogPriority.WARN, e)\n        toast(message)\n    }\n}\n\nprivate fun Context.defaultBrowserPackageName(): String? {")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/system/ContextExtensions.kt",
        "        startActivity(intent)\n    } catch (e: Exception) {\n        toast(e.message)\n    }\n}\n",
        "        startActivityOrToast(intent)\n    } catch (e: Exception) {\n        toast(e.message)\n    }\n}\n")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/base/strings.xml",
        "    <string name=\"file_picker_error\">No file picker app found</string>\n",
        "    <string name=\"file_picker_error\">No file picker app found</string>\n    <string name=\"no_app_found\">No app found to open this</string>\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderActivity.kt",
        "import eu.kanade.tachiyomi.util.system.toShareIntent\n",
        "import eu.kanade.tachiyomi.util.system.startActivityOrToast\nimport eu.kanade.tachiyomi.util.system.toShareIntent\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderActivity.kt",
        "            val intent = it.toUri().toShareIntent(this, type = \"text/plain\")\n            startActivity(intent)",
        "            val intent = it.toUri().toShareIntent(this, type = \"text/plain\")\n            startActivityOrToast(intent)")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/reader/ReaderActivity.kt",
        "        startActivity(intent)\n    }\n\n    private fun onCopyImageResult",
        "        startActivityOrToast(intent)\n    }\n\n    private fun onCopyImageResult")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaScreen.kt",
        "import eu.kanade.tachiyomi.util.system.toShareIntent\n",
        "import eu.kanade.tachiyomi.util.system.launchOrToast\nimport eu.kanade.tachiyomi.util.system.startActivityOrToast\nimport eu.kanade.tachiyomi.util.system.toShareIntent\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaScreen.kt",
        "EditCoverAction.EDIT -> getContent.launch(\"image/*\")",
        "EditCoverAction.EDIT -> getContent.launchOrToast(context, \"image/*\")")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaScreen.kt",
        "                context.startActivity(intent)\n            }\n        } catch (e: Exception)",
        "                context.startActivityOrToast(intent)\n            }\n        } catch (e: Exception)")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/webview/WebViewViewModel.kt",
        "import eu.kanade.tachiyomi.util.system.toShareIntent\n",
        "import eu.kanade.tachiyomi.util.system.startActivityOrToast\nimport eu.kanade.tachiyomi.util.system.toShareIntent\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/webview/WebViewViewModel.kt",
        "context.startActivity(url.toUri().toShareIntent(context, type = \"text/plain\"))",
        "context.startActivityOrToast(url.toUri().toShareIntent(context, type = \"text/plain\"))")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsDataScreen.kt",
        "import eu.kanade.tachiyomi.util.system.toast\n",
        "import eu.kanade.tachiyomi.util.system.launchOrToast\nimport eu.kanade.tachiyomi.util.system.toast\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsDataScreen.kt",
        "chooseBackup.launch(arrayOf(\"*/*\"))",
        "chooseBackup.launchOrToast(context, arrayOf(\"*/*\"))")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsDataScreen.kt",
        "saveFileLauncher.launch(\"mihon_library.csv\")",
        "saveFileLauncher.launchOrToast(context, \"mihon_library.csv\")")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsDataScreen.kt",
        "pickStorageLocation.launch(null)",
        "pickStorageLocation.launchOrToast(context, null)")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/data/CreateBackupScreen.kt",
        "import eu.kanade.tachiyomi.util.system.toast\n",
        "import eu.kanade.tachiyomi.util.system.launchOrToast\nimport eu.kanade.tachiyomi.util.system.toast\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/data/CreateBackupScreen.kt",
        "chooseBackupDir.launch(BackupCreator.getFilename())",
        "chooseBackupDir.launchOrToast(context, BackupCreator.getFilename())")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/onboarding/StorageStep.kt",
        "import eu.kanade.tachiyomi.util.system.toast\n",
        "import eu.kanade.tachiyomi.util.system.launchOrToast\nimport eu.kanade.tachiyomi.util.system.toast\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/onboarding/StorageStep.kt",
        "pickStorageLocation.launch(null)",
        "pickStorageLocation.launchOrToast(context, null)")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsAdvancedScreen.kt",
        "import eu.kanade.tachiyomi.util.system.toast\n",
        "import eu.kanade.tachiyomi.util.system.launchOrToast\nimport eu.kanade.tachiyomi.util.system.startActivityOrToast\nimport eu.kanade.tachiyomi.util.system.toast\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsAdvancedScreen.kt",
        "                    context.startActivity(intent)\n                },",
        "                    context.startActivityOrToast(intent)\n                },")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsAdvancedScreen.kt",
        "chooseColorProfile.launch(arrayOf(\"*/*\"))",
        "chooseColorProfile.launchOrToast(context, arrayOf(\"*/*\"))")

    # Remaining stable activity-handler call sites; installer permission flow is kept separate.
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/browse/ExtensionDetailsScreen.kt",
        "import eu.kanade.tachiyomi.util.system.copyToClipboard\n",
        "import eu.kanade.tachiyomi.util.system.copyToClipboard\nimport eu.kanade.tachiyomi.util.system.startActivityOrToast\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/browse/ExtensionDetailsScreen.kt",
        "context.startActivity(this)",
        "context.startActivityOrToast(this)")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/onboarding/PermissionStep.kt",
        "import eu.kanade.tachiyomi.util.system.telemetryIncluded\n",
        "import eu.kanade.tachiyomi.util.system.startActivityOrToast\nimport eu.kanade.tachiyomi.util.system.telemetryIncluded\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/onboarding/PermissionStep.kt",
        "context.startActivity(intent)",
        "context.startActivityOrToast(intent, MR.strings.battery_optimization_setting_activity_not_found)")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/notification/NotificationReceiver.kt",
        "import eu.kanade.tachiyomi.util.system.toShareIntent\n",
        "import eu.kanade.tachiyomi.util.system.startActivityOrToast\nimport eu.kanade.tachiyomi.util.system.toShareIntent\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/notification/NotificationReceiver.kt",
        "context.startActivity(uri.toShareIntent(context))",
        "context.startActivityOrToast(uri.toShareIntent(context))")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/notification/NotificationReceiver.kt",
        "context.startActivity(uri.toShareIntent(context, fileMimeType))",
        "context.startActivityOrToast(uri.toShareIntent(context, fileMimeType))")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaCoverViewModel.kt",
        "import eu.kanade.tachiyomi.util.system.toShareIntent\n",
        "import eu.kanade.tachiyomi.util.system.startActivityOrToast\nimport eu.kanade.tachiyomi.util.system.toShareIntent\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaCoverViewModel.kt",
        "context.startActivity(uri.toShareIntent(context))",
        "context.startActivityOrToast(uri.toShareIntent(context))")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/CrashLogUtil.kt",
        "import eu.kanade.tachiyomi.util.system.toShareIntent\n",
        "import eu.kanade.tachiyomi.util.system.startActivityOrToast\nimport eu.kanade.tachiyomi.util.system.toShareIntent\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/CrashLogUtil.kt",
        "context.startActivity(uri.toShareIntent(context, \"text/plain\"))",
        "context.startActivityOrToast(uri.toShareIntent(context, \"text/plain\"))")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/view/ViewExtensions.kt",
        "import android.content.res.Resources\n",
        "import android.content.Context\nimport android.content.res.Resources\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/view/ViewExtensions.kt",
        "import androidx.compose.runtime.CompositionLocalProvider\n",
        "import androidx.compose.runtime.CompositionLocalProvider\nimport androidx.compose.runtime.remember\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/view/ViewExtensions.kt",
        "import androidx.compose.ui.platform.ComposeView\n",
        "import androidx.compose.ui.platform.ComposeView\nimport androidx.compose.ui.platform.LocalUriHandler\nimport androidx.compose.ui.platform.UriHandler\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/view/ViewExtensions.kt",
        "import eu.kanade.presentation.theme.TachiyomiTheme\n",
        "import eu.kanade.presentation.theme.TachiyomiTheme\nimport eu.kanade.tachiyomi.util.system.openInBrowser\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/view/ViewExtensions.kt",
        "                LocalMetroViewModelFactory provides appGraph.viewModelFactory,\n",
        "                LocalMetroViewModelFactory provides appGraph.viewModelFactory,\n                LocalUriHandler provides remember { ToastingUriHandler(this) },\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/view/ViewExtensions.kt",
        "                LocalContentColor provides MaterialTheme.colorScheme.onBackground,\n            )",
        "                LocalContentColor provides MaterialTheme.colorScheme.onBackground,\n                LocalUriHandler provides remember { ToastingUriHandler(context) },\n            )")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/util/view/ViewExtensions.kt",
        "fun View?.isVisibleOnScreen(): Boolean {",
        "class ToastingUriHandler(private val context: Context) : UriHandler {\n    override fun openUri(uri: String) = context.openInBrowser(uri)\n}\n\nfun View?.isVisibleOnScreen(): Boolean {")

    # Preserve private extensions and the hardened installer; protect the OS Settings handoff.
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/extension/util/ExtensionInstaller.kt",
        "import eu.kanade.tachiyomi.util.system.isPackageInstalled\n",
        "import eu.kanade.tachiyomi.util.system.isPackageInstalled\nimport eu.kanade.tachiyomi.util.system.startActivityOrToast\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/extension/util/ExtensionInstaller.kt",
        "            context.startActivity(intent)\n        } else {\n            ExtensionLoader.uninstallPrivateExtension",
        "            context.startActivityOrToast(intent)\n        } else {\n            ExtensionLoader.uninstallPrivateExtension")

    # Selective scanlator-filter backport: https://github.com/mihonapp/mihon/commit/e973d060d331bfab96ee69fc49fbf76d81709701
    # Keep canonical migration numbering: upstream 20 reserves icon_url, 21 normalizes scanlators.
    # Do not import extension-store icon UI/network behavior or change extension library support.
    replace_once(upstream / "app/src/main/java/eu/kanade/domain/chapter/interactor/GetAvailableScanlators.kt",
        "    private val repository: ChapterRepository,\n) {\n\n    private fun List<String>.cleanupAvailableScanlators(): Set<String> {\n        return mapNotNull { it.ifBlank { null } }.toSet()\n    }\n\n    suspend fun await(mangaId: Long): Set<String> {\n        return repository.getScanlatorsByMangaId(mangaId)\n            .cleanupAvailableScanlators()\n    }\n\n    fun subscribe(mangaId: Long): Flow<Set<String>> {\n        return repository.getScanlatorsByMangaIdAsFlow(mangaId)\n            .map { it.cleanupAvailableScanlators() }\n    }\n}",
        "    private val repository: ChapterRepository,\n) {\n\n    suspend fun await(mangaId: Long): Set<String> {\n        return repository.getScanlatorsByMangaId(mangaId).toSet()\n    }\n\n    fun subscribe(mangaId: Long): Flow<Set<String>> {\n        return repository.getScanlatorsByMangaIdAsFlow(mangaId)\n            .map { it.toSet() }\n    }\n}")
    replace_once(upstream / "app/src/main/java/eu/kanade/domain/chapter/model/Chapter.kt",
        "        url = sChapter.url,\n        dateUpload = sChapter.date_upload.toInstantOrNull(),\n        chapterNumber = sChapter.chapter_number.toDouble(),\n        scanlator = sChapter.scanlator?.ifBlank { null }?.trim(),\n        memo = sChapter.memo,\n    )\n}",
        "        url = sChapter.url,\n        dateUpload = sChapter.date_upload.toInstantOrNull(),\n        chapterNumber = sChapter.chapter_number.toDouble(),\n        scanlator = sChapter.scanlator?.trim().orEmpty(),\n        memo = sChapter.memo,\n    )\n}")
    replace_once(upstream / "app/src/main/java/eu/kanade/domain/manga/model/Manga.kt",
        "        summary = manga.description?.let { ComicInfo.Summary(it) },\n        writer = manga.author?.let { ComicInfo.Writer(it) },\n        penciller = manga.artist?.let { ComicInfo.Penciller(it) },\n        translator = chapter.scanlator?.let { ComicInfo.Translator(it) },\n        genre = manga.genre?.let { ComicInfo.Genre(it.joinToString()) },\n        publishingStatus = ComicInfo.PublishingStatusTachiyomi(\n            ComicInfoPublishingStatus.toComicInfoValue(manga.status),",
        "        summary = manga.description?.let { ComicInfo.Summary(it) },\n        writer = manga.author?.let { ComicInfo.Writer(it) },\n        penciller = manga.artist?.let { ComicInfo.Penciller(it) },\n        translator = chapter.scanlator?.takeIf { it.isNotEmpty() }?.let { ComicInfo.Translator(it) },\n        genre = manga.genre?.let { ComicInfo.Genre(it.joinToString()) },\n        publishingStatus = ComicInfo.PublishingStatusTachiyomi(\n            ComicInfoPublishingStatus.toComicInfoValue(manga.status),")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/manga/components/ScanlatorFilterDialog.kt",
        "\nimport androidx.compose.foundation.clickable\nimport androidx.compose.foundation.layout.Box\nimport androidx.compose.foundation.layout.FlowRow\nimport androidx.compose.foundation.layout.Row\nimport androidx.compose.foundation.layout.Spacer",
        "\nimport androidx.compose.foundation.clickable\nimport androidx.compose.foundation.layout.Box\nimport androidx.compose.foundation.layout.Column\nimport androidx.compose.foundation.layout.FlowRow\nimport androidx.compose.foundation.layout.Row\nimport androidx.compose.foundation.layout.Spacer")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/manga/components/ScanlatorFilterDialog.kt",
        "import androidx.compose.ui.Alignment\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.draw.clip\nimport androidx.compose.ui.unit.dp\nimport androidx.compose.ui.window.DialogProperties\nimport mihon.icons.materialsymbols.MaterialSymbols",
        "import androidx.compose.ui.Alignment\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.draw.clip\nimport androidx.compose.ui.text.font.FontStyle\nimport androidx.compose.ui.unit.dp\nimport androidx.compose.ui.window.DialogProperties\nimport mihon.icons.materialsymbols.MaterialSymbols")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/manga/components/ScanlatorFilterDialog.kt",
        "    onConfirm: (Set<String>) -> Unit,\n) {\n    val sortedAvailableScanlators = remember(availableScanlators) {\n        availableScanlators.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })\n    }\n    val mutableExcludedScanlators = remember(excludedScanlators) { excludedScanlators.toMutableStateList() }\n    AlertDialog(",
        "    onConfirm: (Set<String>) -> Unit,\n) {\n    val sortedAvailableScanlators = remember(availableScanlators) {\n        availableScanlators.sortedWith(\n            compareBy<String> { it.isEmpty() }.thenComparing(String.CASE_INSENSITIVE_ORDER),\n        )\n    }\n    val mutableExcludedScanlators = remember(excludedScanlators) { excludedScanlators.toMutableStateList() }\n    AlertDialog(")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/manga/components/ScanlatorFilterDialog.kt",
        "                                    },\n                                    contentDescription = null,\n                                )\n                                Text(\n                                    text = scanlator,\n                                    style = MaterialTheme.typography.bodyMedium,\n                                    modifier = Modifier.padding(start = 24.dp),\n                                )\n                            }\n                        }\n                    }",
        "                                    },\n                                    contentDescription = null,\n                                )\n                                if (scanlator.isEmpty()) {\n                                    Column(modifier = Modifier.padding(start = 24.dp)) {\n                                        Text(\n                                            text = stringResource(MR.strings.unknown),\n                                            style = MaterialTheme.typography.bodyMedium,\n                                            fontStyle = FontStyle.Italic,\n                                        )\n                                        Text(\n                                            text = stringResource(MR.strings.scanlator_unknown_summary),\n                                            style = MaterialTheme.typography.bodySmall,\n                                            color = MaterialTheme.colorScheme.onSurfaceVariant,\n                                        )\n                                    }\n                                } else {\n                                    Text(\n                                        text = scanlator,\n                                        style = MaterialTheme.typography.bodyMedium,\n                                        modifier = Modifier.padding(start = 24.dp),\n                                    )\n                                }\n                            }\n                        }\n                    }")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/reader/ChapterTransition.kt",
        "            ),\n        )\n\n        scanlator?.let {\n            Text(\n                text = it,\n                modifier = Modifier",
        "            ),\n        )\n\n        scanlator?.takeIf { it.isNotEmpty() }?.let {\n            Text(\n                text = it,\n                modifier = Modifier")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/download/DownloadProvider.kt",
        "/**\n * The parts of a chapter's directory name, each computed once however many name variations are built from them.\n */\nprivate class ChapterDirNameParts(chapterName: String, val chapterScanlator: String?, private val chapterUrl: String) {\n\n    /** The chapter name, or a placeholder when it's blank. */\n    val chapterName = chapterName.ifBlank { \"Chapter\" }\n\n    private val hashSuffix by lazy(LazyThreadSafetyMode.NONE) { \"_${md5(chapterUrl).take(6)}\" }\n\n    private val sanitizedScanlator by lazy(LazyThreadSafetyMode.NONE) {",
        "/**\n * The parts of a chapter's directory name, each computed once however many name variations are built from them.\n */\nprivate class ChapterDirNameParts(chapterName: String, chapterScanlator: String?, private val chapterUrl: String) {\n\n    /** The chapter name, or a placeholder when it's blank. */\n    val chapterName = chapterName.ifBlank { \"Chapter\" }\n\n    /** Chapters without a scanlator store it as empty, while downloaded folders were named from a missing one. */\n    val chapterScanlator = chapterScanlator?.ifBlank { null }\n\n    private val hashSuffix by lazy(LazyThreadSafetyMode.NONE) { \"_${md5(chapterUrl).take(6)}\" }\n\n    private val sanitizedScanlator by lazy(LazyThreadSafetyMode.NONE) {")
    replace_once(upstream / "app/src/test/java/eu/kanade/tachiyomi/data/download/DownloadProviderTest.kt",
        "            dirName0210(name, scanlator, URL, disallowNonAscii)\n    }\n\n    companion object {\n        private const val URL = \"/chapter/1\"\n\n        @JvmStatic\n        fun chapters() = listOf(\n            Arguments.of(\"Chapter 1\", \"Group\", false),",
        "            dirName0210(name, scanlator, URL, disallowNonAscii)\n    }\n\n    @ParameterizedTest\n    @MethodSource(\"blankScanlators\")\n    fun `names chapters with a blank scanlator as ones without`(scanlator: String) {\n        val provider = provider(disallowNonAscii = false)\n\n        provider.getChapterDirName(\"Chapter 1\", scanlator, URL) shouldBe\n            provider.getChapterDirName(\"Chapter 1\", null, URL)\n        provider.getValidChapterDirNames(\"Chapter 1\", scanlator, URL) shouldBe\n            provider.getValidChapterDirNames(\"Chapter 1\", null, URL)\n    }\n\n    companion object {\n        private const val URL = \"/chapter/1\"\n\n        @JvmStatic\n        fun blankScanlators() = listOf(\"\", \"  \")\n\n        @JvmStatic\n        fun chapters() = listOf(\n            Arguments.of(\"Chapter 1\", \"Group\", false),")
    replace_once(upstream / "domain/src/main/java/tachiyomi/domain/chapter/model/Chapter.kt",
        "            url = other.url,\n            dateUpload = other.dateUpload,\n            chapterNumber = other.chapterNumber,\n            scanlator = other.scanlator?.ifBlank { null },\n        )\n    }\n",
        "            url = other.url,\n            dateUpload = other.dateUpload,\n            chapterNumber = other.chapterNumber,\n            scanlator = other.scanlator?.trim().orEmpty(),\n        )\n    }\n")
    replace_once(upstream / "domain/src/main/java/tachiyomi/domain/chapter/model/Chapter.kt",
        "            name = \"\",\n            dateUpload = null,\n            chapterNumber = -1.0,\n            scanlator = null,\n            memo = JsonObject.EMPTY,\n        )\n    }",
        "            name = \"\",\n            dateUpload = null,\n            chapterNumber = -1.0,\n            scanlator = \"\",\n            memo = JsonObject.EMPTY,\n        )\n    }")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/base/strings.xml",
        "    <string name=\"are_you_sure\">Are you sure?</string>\n    <string name=\"exclude_scanlators\">Exclude scanlators</string>\n    <string name=\"no_scanlators_found\">No scanlators found</string>\n    <string name=\"confirm_tracker_update\">Update trackers to chapter %d?</string>\n    <string name=\"trackers_updated_summary\">Trackers updated to chapter %d</string>\n",
        "    <string name=\"are_you_sure\">Are you sure?</string>\n    <string name=\"exclude_scanlators\">Exclude scanlators</string>\n    <string name=\"no_scanlators_found\">No scanlators found</string>\n    <string name=\"scanlator_unknown_summary\">Chapters with no scanlator listed</string>\n    <string name=\"confirm_tracker_update\">Update trackers to chapter %d?</string>\n    <string name=\"trackers_updated_summary\">Trackers updated to chapter %d</string>\n")
    replace_once(upstream / "data/src/main/sqldelight/tachiyomi/data/extension_store.sq",
        "    extension_list_url TEXT\n);",
        "    extension_list_url TEXT,\n    icon_url TEXT\n);")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/backup/models/BackupChapter.kt",
        "            scanlator = this@BackupChapter.scanlator,",
        "            scanlator = this@BackupChapter.scanlator?.trim().orEmpty(),")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/backup/models/BackupChapter.kt",
        "    scanlator = scanlator,\n    read = read,",
        "    // Retain the legacy backup representation for readers that expect a missing scanlator.\n    scanlator = scanlator?.takeIf { it.isNotBlank() },\n    read = read,")
    replace_once(upstream / "app/src/test/java/eu/kanade/tachiyomi/data/backup/BackupStreamTest.kt",
        "import eu.kanade.tachiyomi.data.backup.models.StringSetPreferenceValue\n",
        "import eu.kanade.tachiyomi.data.backup.models.StringSetPreferenceValue\nimport eu.kanade.tachiyomi.data.backup.models.toBackupChapter\n")
    replace_once(upstream / "app/src/test/java/eu/kanade/tachiyomi/data/backup/BackupStreamTest.kt",
        "    private val parser = ProtoBuf\n",
        "    private val parser = ProtoBuf\n\n    @Test\n    fun `legacy missing scanlators normalize on restore and retain backup compatibility`() {\n        listOf(null, \"\", \"  \").forEach { scanlator ->\n            val restored = BackupChapter(url = \"/chapter/1\", name = \"Chapter 1\", scanlator = scanlator,\n                read = true, bookmark = true, lastPageRead = 7).toChapterImpl()\n            restored.scanlator shouldBe \"\"\n            restored.read shouldBe true\n            restored.bookmark shouldBe true\n            restored.lastPageRead shouldBe 7\n            restored.toBackupChapter().scanlator shouldBe null\n        }\n        val named = BackupChapter(url = \"/chapter/2\", name = \"Chapter 2\", scanlator = \"Group\").toChapterImpl()\n        named.scanlator shouldBe \"Group\"\n        named.toBackupChapter().scanlator shouldBe \"Group\"\n    }\n")
    migration = upstream / "data/src/main/sqldelight/tachiyomi/migrations/20.sqm"
    if migration.exists():
        raise RuntimeError(f"Unexpected existing migration: {migration}")
    migration.write_text("ALTER TABLE extension_store ADD COLUMN icon_url TEXT;\n", encoding="utf-8")
    migration = upstream / "data/src/main/sqldelight/tachiyomi/migrations/21.sqm"
    if migration.exists():
        raise RuntimeError(f"Unexpected existing migration: {migration}")
    migration.write_text("UPDATE chapter\nSET remote_scanlator = ''\nWHERE remote_scanlator IS NULL OR trim(remote_scanlator) = '';\n", encoding="utf-8")

    # Compatible metadata fetch behavior from Mihon 27cee4d; retain manual refresh and existing callers.
    # Compatible compiler warning fix and additive/replacement translations only; no resource deletions.
    replace_once(upstream / "app/src/main/java/mihon/domain/source/interactor/UpdateMangaFromRemote.kt",
        "            manualFetch = manualFetch,\n        )\n    }",
        "            manualFetch = manualFetch,\n            fetchWindow = fetchWindow,\n        )\n    }")
    replace_once(upstream / "app/src/main/java/mihon/domain/source/interactor/UpdateMangaFromRemote.kt",
        "                fetchDetails = fetchDetails,\n                fetchChapters = fetchChapters,\n            )\n            awaitUpdateFromSource(manga, update.manga, manualFetch)",
        "                fetchDetails = true,\n                fetchChapters = fetchChapters,\n            )\n            // Always fetch details for source memo, but respect the user's metadata preference.\n            val remoteManga = if (fetchDetails) {\n                update.manga\n            } else {\n                manga.toSManga().apply { memo = update.manga.memo }\n            }\n            awaitUpdateFromSource(manga, remoteManga, manualFetch)")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/manga/components/MangaNotesDisplay.kt",
        "import androidx.compose.runtime.setValue\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.draw.alpha\nimport com.mohamedrejeb.richeditor.model.rememberRichTextState\nimport com.mohamedrejeb.richeditor.ui.material3.RichText\n\nprivate val FADE_TIME = tween<Float>(500)\n\n@Composable\nfun MangaNotesDisplay(\n    content: String,",
        "import androidx.compose.runtime.setValue\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.draw.alpha\nimport com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi\nimport com.mohamedrejeb.richeditor.model.rememberRichTextState\nimport com.mohamedrejeb.richeditor.ui.material3.RichText\n\nprivate val FADE_TIME = tween<Float>(500)\n\n@OptIn(ExperimentalRichTextApi::class)\n@Composable\nfun MangaNotesDisplay(\n    content: String,")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/de/strings.xml",
        "    <string name=\"pref_crop_borders\">Rand abschneiden</string>",
        "    <string name=\"pref_crop_borders\">Rand zuschneiden</string>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/eo/strings.xml",
        "</resources>",
        "    <string name=\"pref_redact_sensitive_headers\">Cenzuri konfidencajn kapojn</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/eo/strings.xml",
        "</resources>",
        "    <string name=\"pref_redact_sensitive_headers_summary\">Tio cenzuras certajn konfidencajn valorojn en la protokolo. Tenu ĝin ŝaltita por via sekureco, kiam vi kunigas protokolojn kun aliuloj.</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/fil/strings.xml",
        "</resources>",
        "    <string name=\"pref_time_format\">Pormat ng oras</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/fil/strings.xml",
        "</resources>",
        "    <string name=\"follow_system\">Sundan ang system</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/fil/strings.xml",
        "</resources>",
        "    <string name=\"follow_language\">Sundan ang wika</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/fil/strings.xml",
        "</resources>",
        "    <string name=\"time_24_hours\">24-oras</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/fil/strings.xml",
        "</resources>",
        "    <string name=\"time_12_hours\">12-oras</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/fil/strings.xml",
        "</resources>",
        "    <string name=\"pref_redact_sensitive_headers\">Itago ang mga sensitibong header</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/fil/strings.xml",
        "</resources>",
        "    <string name=\"pref_redact_sensitive_headers_summary\">Itinatago ang ilang sensitibong value sa mga log. Panatilihing naka-on para sa iyong seguridad kapag nagbabahagi ng mga log sa iba.</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/ko/strings.xml",
        "    <string name=\"custom_filter\">이미지 필터</string>",
        "    <string name=\"custom_filter\">사용자 지정 필터</string>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/ko/strings.xml",
        "</resources>",
        "    <string name=\"pref_time_format\">시간 형식</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/ko/strings.xml",
        "</resources>",
        "    <string name=\"follow_system\">시스템 기본값</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/ko/strings.xml",
        "</resources>",
        "    <string name=\"follow_language\">언어 기본값</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/ko/strings.xml",
        "</resources>",
        "    <string name=\"time_24_hours\">24시간</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/ko/strings.xml",
        "</resources>",
        "    <string name=\"time_12_hours\">12시간</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/ko/strings.xml",
        "</resources>",
        "    <string name=\"pref_redact_sensitive_headers\">민감한 헤더 가리기</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/ko/strings.xml",
        "</resources>",
        "    <string name=\"pref_redact_sensitive_headers_summary\">로그에 기록되는 일부 민감한 값을 가립니다. 다른 사람과 로그를 공유할 때 보안을 위해 활성화해 두십시오.</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/tr/strings.xml",
        "</resources>",
        "    <string name=\"pref_time_format\">Saat biçimi</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/tr/strings.xml",
        "</resources>",
        "    <string name=\"follow_system\">Sistem ayarı</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/tr/strings.xml",
        "</resources>",
        "    <string name=\"follow_language\">Dil ayarına göre</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/tr/strings.xml",
        "</resources>",
        "    <string name=\"time_24_hours\">24 saat</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/tr/strings.xml",
        "</resources>",
        "    <string name=\"time_12_hours\">12 saat</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/tr/strings.xml",
        "</resources>",
        "    <string name=\"pref_redact_sensitive_headers\">Hassas başlıkları sansürle</string>\n</resources>")
    replace_once(upstream / "i18n/src/commonMain/moko-resources/tr/strings.xml",
        "</resources>",
        "    <string name=\"pref_redact_sensitive_headers_summary\">Kayıtlardaki hassas değerleri sansürler. Kayıtları başkalarıyla paylaşırken güvenliğinizi korumak için bu ayarı açık tutun.</string>\n</resources>")

    # Mihon tracker fixes: 8ca23e9 (Comick decimal ratings), c9f01cc (Kitsu rate limit).
    # Keep the stable DI and extension API; adapt only the affected lines.
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/comick/dto/ComickLibraryEntry.kt",
        "score = data.rating?.toDouble() ?: 0.0",
        "score = data.rating ?: 0.0")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/comick/dto/ComickLibraryEntry.kt",
        "val rating: Int?,",
        "val rating: Double?,")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/kitsu/KitsuApi.kt",
        "import eu.kanade.tachiyomi.network.dataOrElse\n",
        "import eu.kanade.tachiyomi.network.dataOrElse\nimport eu.kanade.tachiyomi.network.interceptor.rateLimit\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/kitsu/KitsuApi.kt",
        "import kotlin.time.Instant\n",
        "import kotlin.time.Duration.Companion.seconds\nimport kotlin.time.Instant\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/kitsu/KitsuApi.kt",
        "    private val authClient = client.newBuilder().addInterceptor(interceptor).build()",
        "    private val authClient = client.newBuilder()\n        .addInterceptor(interceptor)\n        .rateLimit(permits = 8, period = 15.seconds)\n        .build()")

    # Komga source-client authentication backport, Mihon 661483bf6; retain stable tracker DI.
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/Komga.kt",
        "import eu.kanade.tachiyomi.source.Source\nimport okhttp3.Dns\nimport okhttp3.OkHttpClient\n",
        "import eu.kanade.tachiyomi.source.Source\nimport eu.kanade.tachiyomi.source.online.HttpSource\nimport kotlinx.coroutines.CancellationException\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/Komga.kt",
        "    override val client: OkHttpClient by lazy {\n        networkService.client.newBuilder()\n            .dns(Dns.SYSTEM) // don't use DNS over HTTPS as it breaks IP addressing\n            .build()\n    }\n\n    val api by lazy { KomgaApi(id, client) }",
        "    val api by lazy { KomgaApi(id) }")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/Komga.kt",
        "return api.updateProgress(track)",
        "return api.updateProgress(getSource(track), track)")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/Komga.kt",
        "val remoteTrack = api.getTrackSearch(track.tracking_url)",
        "val remoteTrack = api.getTrackSearch(getSource(track), track.tracking_url)")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/Komga.kt",
        "            api.getTrackSearch(manga.url)\n        } catch (_: Exception) {",
        "            api.getTrackSearch(getSource(manga.source), manga.url)\n        } catch (e: CancellationException) {\n            throw e\n        } catch (_: Exception) {")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/Komga.kt",
        "        track.remoteUrl == manga.url && source?.let { accept(it) } == true",
        "        track.trackerId == id &&\n            track.remoteUrl.komgaPath()?.let { it == manga.url.komgaPath() } == true &&\n            source?.let { accept(it) } == true")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/Komga.kt",
        "        if (accept(newSource)) {",
        "        if (accept(newSource) && manga.url.komgaPath() != null) {")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/Komga.kt",
        "    override suspend fun updateUserConfig() = Unit\n}",
        "    override suspend fun updateUserConfig() = Unit\n\n    private suspend fun getSource(track: Track): HttpSource {\n        val manga = appGraph.getManga.await(track.manga_id) ?: error(\"Komga manga not found\")\n        return getSource(manga.source)\n    }\n\n    private suspend fun getSource(sourceId: Long): HttpSource {\n        val source = appGraph.sourceManager.get(sourceId) as? HttpSource\n            ?: error(\"Komga extension not installed\")\n        check(accept(source)) { \"Not an accepted Komga source\" }\n        return source\n    }\n}")
    replace_once(upstream / "app/src/main/java/mihon/app/di/AppGraph.kt",
        "import tachiyomi.domain.manga.interactor.GetFavorites\n",
        "import tachiyomi.domain.manga.interactor.GetFavorites\nimport tachiyomi.domain.manga.interactor.GetManga\n")
    replace_once(upstream / "app/src/main/java/mihon/app/di/AppGraph.kt",
        "    val getFavorites: GetFavorites\n",
        "    val getFavorites: GetFavorites\n    val getManga: GetManga\n")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/track/komga/KomgaApi.kt",
        "package eu.kanade.tachiyomi.data.track.komga\n\nimport eu.kanade.tachiyomi.BuildConfig\nimport eu.kanade.tachiyomi.data.database.models.Track\nimport eu.kanade.tachiyomi.data.track.model.TrackSearch\nimport eu.kanade.tachiyomi.network.GET\nimport eu.kanade.tachiyomi.network.awaitSuccess\nimport eu.kanade.tachiyomi.network.parseAs\nimport kotlinx.coroutines.Dispatchers\nimport kotlinx.coroutines.withContext\nimport kotlinx.serialization.json.Json\nimport logcat.LogPriority\nimport okhttp3.Headers\nimport okhttp3.MediaType.Companion.toMediaType\nimport okhttp3.OkHttpClient\nimport okhttp3.Request\nimport okhttp3.RequestBody.Companion.toRequestBody\nimport tachiyomi.core.common.util.system.logcat\nimport uy.kohesive.injekt.injectLazy\n\nprivate const val READLIST_API = \"/api/v1/readlists\"\n\nclass KomgaApi(\n    private val trackerId: Long,\n    private val client: OkHttpClient,\n) {\n\n    private val headers: Headers by lazy {\n        Headers.Builder()\n            .add(\"User-Agent\", \"Mihon v${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})\")\n            .build()\n    }\n\n    private val json: Json by injectLazy()\n\n    suspend fun getTrackSearch(url: String): TrackSearch =\n        withContext(Dispatchers.IO) {\n            try {\n                val track = with(json) {\n                    if (url.contains(READLIST_API)) {\n                        client.newCall(GET(url, headers))\n                            .awaitSuccess()\n                            .parseAs<ReadListDto>()\n                            .toTrack()\n                    } else {\n                        client.newCall(GET(url, headers))\n                            .awaitSuccess()\n                            .parseAs<SeriesDto>()\n                            .toTrack()\n                    }\n                }\n\n                val progress = client\n                    .newCall(\n                        GET(\"${url.replace(\"/api/v1/series/\", \"/api/v2/series/\")}/read-progress/tachiyomi\", headers),\n                    )\n                    .awaitSuccess().let {\n                        with(json) {\n                            if (url.contains(\"/api/v1/series/\")) {\n                                it.parseAs<ReadProgressV2Dto>()\n                            } else {\n                                it.parseAs<ReadProgressDto>().toV2()\n                            }\n                        }\n                    }\n\n                track.apply {\n                    cover_url = \"$url/thumbnail\"\n                    tracking_url = url\n                    total_chapters = progress.maxNumberSort.toLong()\n                    status = when (progress.booksCount) {\n                        progress.booksUnreadCount -> Komga.UNREAD\n                        progress.booksReadCount -> Komga.COMPLETED\n                        else -> Komga.READING\n                    }\n                    last_chapter_read = progress.lastReadContinuousNumberSort\n                }\n            } catch (e: Exception) {\n                logcat(LogPriority.WARN, e) { \"Could not get item: $url\" }\n                throw e\n            }\n        }\n\n    suspend fun updateProgress(track: Track): Track {\n        val payload = if (track.tracking_url.contains(\"/api/v1/series/\")) {\n            json.encodeToString(ReadProgressUpdateV2Dto(track.last_chapter_read))\n        } else {\n            json.encodeToString(ReadProgressUpdateDto(track.last_chapter_read.toInt()))\n        }\n        client.newCall(\n            Request.Builder()\n                .url(\"${track.tracking_url.replace(\"/api/v1/series/\", \"/api/v2/series/\")}/read-progress/tachiyomi\")\n                .headers(headers)\n                .put(payload.toRequestBody(\"application/json\".toMediaType()))\n                .build(),\n        )\n            .awaitSuccess().close()\n        return getTrackSearch(track.tracking_url)\n    }\n\n    private fun SeriesDto.toTrack(): TrackSearch = TrackSearch.create(trackerId).also {\n        it.title = metadata.title\n        it.summary = metadata.summary\n        it.publishing_status = metadata.status\n    }\n\n    private fun ReadListDto.toTrack(): TrackSearch = TrackSearch.create(trackerId).also {\n        it.title = name\n    }\n}\n",
        "package eu.kanade.tachiyomi.data.track.komga\n\nimport eu.kanade.tachiyomi.BuildConfig\nimport eu.kanade.tachiyomi.data.database.models.Track\nimport eu.kanade.tachiyomi.data.track.model.TrackSearch\nimport eu.kanade.tachiyomi.network.GET\nimport eu.kanade.tachiyomi.network.awaitSuccess\nimport eu.kanade.tachiyomi.network.parseAs\nimport eu.kanade.tachiyomi.source.online.HttpSource\nimport kotlinx.coroutines.Dispatchers\nimport kotlinx.coroutines.withContext\nimport kotlinx.serialization.json.Json\nimport logcat.LogPriority\nimport okhttp3.Headers\nimport okhttp3.MediaType.Companion.toMediaType\nimport okhttp3.Request\nimport okhttp3.RequestBody.Companion.toRequestBody\nimport tachiyomi.core.common.util.system.logcat\nimport uy.kohesive.injekt.injectLazy\n\nprivate const val READLIST_API = \"/api/v1/readlists\"\n\nclass KomgaApi(\n    private val trackerId: Long,\n) {\n\n    private val json: Json by injectLazy()\n\n    private fun HttpSource.trackerHeaders(): Headers = headers.newBuilder()\n        .set(\"User-Agent\", \"Mihon v${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})\")\n        .build()\n\n    suspend fun getTrackSearch(source: HttpSource, storedUrl: String): TrackSearch =\n        withContext(Dispatchers.IO) {\n            val client = source.client\n            val headers = source.trackerHeaders()\n            try {\n                val url = source.komgaUrl(storedUrl)\n                val track = with(json) {\n                    if (url.contains(READLIST_API)) {\n                        client.newCall(GET(url, headers))\n                            .awaitSuccess()\n                            .parseAs<ReadListDto>()\n                            .toTrack()\n                    } else {\n                        client.newCall(GET(url, headers))\n                            .awaitSuccess()\n                            .parseAs<SeriesDto>()\n                            .toTrack()\n                    }\n                }\n\n                val progress = client\n                    .newCall(\n                        GET(\"${url.replace(\"/api/v1/series/\", \"/api/v2/series/\")}/read-progress/tachiyomi\", headers),\n                    )\n                    .awaitSuccess().let {\n                        with(json) {\n                            if (url.contains(\"/api/v1/series/\")) {\n                                it.parseAs<ReadProgressV2Dto>()\n                            } else {\n                                it.parseAs<ReadProgressDto>().toV2()\n                            }\n                        }\n                    }\n\n                track.apply {\n                    cover_url = \"$url/thumbnail\"\n                    tracking_url = url\n                    total_chapters = progress.maxNumberSort.toLong()\n                    status = when (progress.booksCount) {\n                        progress.booksUnreadCount -> Komga.UNREAD\n                        progress.booksReadCount -> Komga.COMPLETED\n                        else -> Komga.READING\n                    }\n                    last_chapter_read = progress.lastReadContinuousNumberSort\n                }\n            } catch (e: Exception) {\n                logcat(LogPriority.WARN, e) { \"Could not get item: $storedUrl\" }\n                throw e\n            }\n        }\n\n    suspend fun updateProgress(source: HttpSource, track: Track): Track =\n        withContext(Dispatchers.IO) {\n            val url = source.komgaUrl(track.tracking_url)\n            val payload = if (url.contains(\"/api/v1/series/\")) {\n                json.encodeToString(ReadProgressUpdateV2Dto(track.last_chapter_read))\n            } else {\n                json.encodeToString(ReadProgressUpdateDto(track.last_chapter_read.toInt()))\n            }\n            source.client.newCall(\n                Request.Builder()\n                    .url(\"${url.replace(\"/api/v1/series/\", \"/api/v2/series/\")}/read-progress/tachiyomi\")\n                    .headers(source.trackerHeaders())\n                    .put(payload.toRequestBody(\"application/json\".toMediaType()))\n                    .build(),\n            )\n                .awaitSuccess().close()\n            getTrackSearch(source, url)\n        }\n\n    private fun SeriesDto.toTrack(): TrackSearch = TrackSearch.create(trackerId).also {\n        it.title = metadata.title\n        it.summary = metadata.summary\n        it.publishing_status = metadata.status\n    }\n\n    private fun ReadListDto.toTrack(): TrackSearch = TrackSearch.create(trackerId).also {\n        it.title = name\n    }\n}\n\n/**\n * Stored URLs are absolute, but the server address can change: keep the path from `/api/` and\n * take the host from the source's current address.\n */\ninternal fun HttpSource.komgaUrl(url: String): String {\n    val path = url.komgaPath() ?: throw IllegalArgumentException(\"Not a Komga API URL: $url\")\n    return baseUrl.trimEnd('/') + path\n}\n\ninternal fun String.komgaPath(): String? = lastIndexOf(\"/api/\").takeIf { it >= 0 }?.let { substring(it) }\n")

    # Extension store icons: Mihon 4bed7e6. Existing migration 20 is already applied above.
    # Nullable defaults preserve older wire records; load only HTTPS icons from the repository origin.
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/browse/components/ExtensionStoresContent.kt",
        "import androidx.compose.foundation.layout.Row\nimport androidx.compose.foundation.layout.fillMaxWidth\nimport androidx.compose.foundation.layout.padding\nimport androidx.compose.foundation.lazy.LazyColumn\nimport androidx.compose.foundation.lazy.LazyListState\nimport androidx.compose.material3.ElevatedCard",
        "import androidx.compose.foundation.layout.Row\nimport androidx.compose.foundation.layout.fillMaxWidth\nimport androidx.compose.foundation.layout.padding\nimport androidx.compose.foundation.layout.size\nimport androidx.compose.foundation.lazy.LazyColumn\nimport androidx.compose.foundation.lazy.LazyListState\nimport androidx.compose.material3.ElevatedCard")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/browse/components/ExtensionStoresContent.kt",
        "import androidx.compose.material3.MaterialTheme\nimport androidx.compose.material3.Text\nimport androidx.compose.runtime.Composable\nimport androidx.compose.ui.Alignment\nimport androidx.compose.ui.Modifier\nimport mihon.domain.extension.model.ExtensionStore\nimport mihon.icons.materialsymbols.MaterialSymbols\nimport mihon.icons.materialsymbols.automirroredrounded.Label",
        "import androidx.compose.material3.MaterialTheme\nimport androidx.compose.material3.Text\nimport androidx.compose.runtime.Composable\nimport androidx.compose.runtime.getValue\nimport androidx.compose.runtime.mutableStateOf\nimport androidx.compose.runtime.remember\nimport androidx.compose.runtime.setValue\nimport androidx.compose.ui.Alignment\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.draw.clip\nimport androidx.compose.ui.unit.dp\nimport coil3.compose.AsyncImage\nimport mihon.domain.extension.model.ExtensionStore\nimport mihon.icons.materialsymbols.MaterialSymbols\nimport mihon.icons.materialsymbols.automirroredrounded.Label")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/browse/components/ExtensionStoresContent.kt",
        "                ),\n            verticalAlignment = Alignment.CenterVertically,\n        ) {\n            Icon(imageVector = MaterialSymbols.AutoMirroredRounded.Label, contentDescription = null)\n            Text(\n                text = store.name,\n                modifier = Modifier.padding(start = MaterialTheme.padding.medium),",
        "                ),\n            verticalAlignment = Alignment.CenterVertically,\n        ) {\n            ExtensionStoreIcon(store = store)\n            Text(\n                text = store.name,\n                modifier = Modifier.padding(start = MaterialTheme.padding.medium),")
    replace_once(upstream / "app/src/main/java/eu/kanade/presentation/more/settings/screen/browse/components/ExtensionStoresContent.kt",
        "                )\n            }\n\n            IconButton(onClick = onDelete) {\n                Icon(\n                    imageVector = MaterialSymbols.Rounded.Delete,\n                    contentDescription = stringResource(MR.strings.action_delete),\n                )\n            }\n        }\n    }\n}",
        "                )\n            }\n\n            IconButton(onClick = onDelete) {\n                Icon(\n                    imageVector = MaterialSymbols.Rounded.Delete,\n                    contentDescription = stringResource(MR.strings.action_delete),\n                )\n            }\n        }\n    }\n}\n\n@Composable\nprivate fun ExtensionStoreIcon(\n    store: ExtensionStore,\n    modifier: Modifier = Modifier,\n) {\n    val safeIcon = remember(store.indexUrl, store.iconUrl) {\n        store.iconUrl?.takeIf { candidate ->\n            runCatching {\n                val icon = java.net.URI(candidate)\n                val index = java.net.URI(store.indexUrl)\n                icon.scheme.equals(\"https\", ignoreCase = true) &&\n                    index.scheme.equals(\"https\", ignoreCase = true) &&\n                    icon.host != null && icon.host.equals(index.host, ignoreCase = true) &&\n                    icon.userInfo == null && (if (icon.port == -1) 443 else icon.port) ==\n                    (if (index.port == -1) 443 else index.port)\n            }.getOrDefault(false)\n        }\n    }\n    var failed by remember(safeIcon) { mutableStateOf(false) }\n    if (safeIcon != null && !failed) {\n        AsyncImage(\n            model = safeIcon,\n            contentDescription = null,\n            onError = { failed = true },\n            modifier = modifier\n                .size(24.dp)\n                .clip(MaterialTheme.shapes.extraSmall),\n        )\n    } else {\n        Icon(\n            imageVector = MaterialSymbols.AutoMirroredRounded.Label,\n            contentDescription = null,\n            modifier = modifier,\n        )\n    }\n}")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/backup/models/BackupExtensionStore.kt",
        "    @ProtoNumber(6) var contactDiscord: String?,\n    @ProtoNumber(7) var isLegacy: Boolean?,\n    @ProtoNumber(8) var extensionListUrl: String?,\n)\n\nval backupExtensionStoreMapper = { store: ExtensionStore ->",
        "    @ProtoNumber(6) var contactDiscord: String?,\n    @ProtoNumber(7) var isLegacy: Boolean?,\n    @ProtoNumber(8) var extensionListUrl: String?,\n    @ProtoNumber(9) var iconUrl: String? = null,\n)\n\nval backupExtensionStoreMapper = { store: ExtensionStore ->")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/backup/models/BackupExtensionStore.kt",
        "        contactDiscord = store.contact.discord,\n        isLegacy = store.isLegacy,\n        extensionListUrl = store.extensionListUrl,\n    )\n}",
        "        contactDiscord = store.contact.discord,\n        isLegacy = store.isLegacy,\n        extensionListUrl = store.extensionListUrl,\n        iconUrl = store.iconUrl,\n    )\n}")
    replace_once(upstream / "app/src/main/java/eu/kanade/tachiyomi/data/backup/restore/restorers/ExtensionStoreRestorer.kt",
        "                ),\n                isLegacy = backupStore.isLegacy ?: true,\n                extensionListUrl = backupStore.extensionListUrl,\n            ),\n        )\n    }",
        "                ),\n                isLegacy = backupStore.isLegacy ?: true,\n                extensionListUrl = backupStore.extensionListUrl,\n                iconUrl = backupStore.iconUrl,\n            ),\n        )\n    }")
    replace_once(upstream / "app/src/test/java/eu/kanade/tachiyomi/data/backup/BackupStreamTest.kt",
        "                contactDiscord = null,\n                isLegacy = false,\n                extensionListUrl = null,\n            ),\n        ),\n    )",
        "                contactDiscord = null,\n                isLegacy = false,\n                extensionListUrl = null,\n                iconUrl = \"https://example.org/icon.png\",\n            ),\n        ),\n    )")
    replace_once(upstream / "data/src/main/java/mihon/data/extension/model/NetworkExtensionStore.kt",
        "    @ProtoNumber(2) val badgeLabel: String,\n    @ProtoNumber(3) val signingKey: String,\n    @ProtoNumber(4) val contact: Contact,\n    @ProtoNumber(101) val extensionList: ExtensionList?,\n    @ProtoNumber(102) val extensionListUrl: String?,\n) : BaseNetworkExtensionStore {",
        "    @ProtoNumber(2) val badgeLabel: String,\n    @ProtoNumber(3) val signingKey: String,\n    @ProtoNumber(4) val contact: Contact,\n    @ProtoNumber(5) val iconUrl: String? = null,\n    @ProtoNumber(101) val extensionList: ExtensionList?,\n    @ProtoNumber(102) val extensionListUrl: String?,\n) : BaseNetworkExtensionStore {")
    replace_once(upstream / "data/src/main/java/mihon/data/extension/model/NetworkExtensionStore.kt",
        "            ),\n            isLegacy = false,\n            extensionListUrl = extensionListUrl,\n        )\n    }\n}",
        "            ),\n            isLegacy = false,\n            extensionListUrl = extensionListUrl,\n            iconUrl = iconUrl,\n        )\n    }\n}")
    replace_once(upstream / "data/src/main/java/mihon/data/extension/model/NetworkLegacyExtensionRepo.kt",
        "            ),\n            isLegacy = true,\n            extensionListUrl = null,\n        )\n    }\n}",
        "            ),\n            isLegacy = true,\n            extensionListUrl = null,\n            iconUrl = null,\n        )\n    }\n}")
    replace_once(upstream / "data/src/main/java/mihon/data/extension/repository/ExtensionStoreRepositoryImpl.kt",
        "            contactDiscord = null,\n            isLegacy = false,\n            extensionListUrl = null,\n        )\n    }\n",
        "            contactDiscord = null,\n            isLegacy = false,\n            extensionListUrl = null,\n            iconUrl = null,\n        )\n    }\n")
    replace_once(upstream / "data/src/main/java/mihon/data/extension/repository/ExtensionStoreRepositoryImpl.kt",
        "            contactDiscord = store.contact.discord,\n            isLegacy = store.isLegacy,\n            extensionListUrl = store.extensionListUrl,\n        )\n    }\n",
        "            contactDiscord = store.contact.discord,\n            isLegacy = store.isLegacy,\n            extensionListUrl = store.extensionListUrl,\n            iconUrl = store.iconUrl,\n        )\n    }\n")
    replace_once(upstream / "data/src/main/java/mihon/data/extension/repository/ExtensionStoreRepositoryImpl.kt",
        "        contactDiscord: String?,\n        isLegacy: Boolean,\n        extensionListUrl: String?,\n    ): ExtensionStore = ExtensionStore(\n        indexUrl = indexUrl,\n        name = name,",
        "        contactDiscord: String?,\n        isLegacy: Boolean,\n        extensionListUrl: String?,\n        iconUrl: String?,\n    ): ExtensionStore = ExtensionStore(\n        indexUrl = indexUrl,\n        name = name,")
    replace_once(upstream / "data/src/main/java/mihon/data/extension/repository/ExtensionStoreRepositoryImpl.kt",
        "        ),\n        isLegacy = isLegacy,\n        extensionListUrl = extensionListUrl,\n    )\n}",
        "        ),\n        isLegacy = isLegacy,\n        extensionListUrl = extensionListUrl,\n        iconUrl = iconUrl,\n    )\n}")
    replace_once(upstream / "data/src/main/sqldelight/tachiyomi/data/extension_store.sq",
        "getAll:\nSELECT\n    index_url, name, badge_label, signing_key,\n    contact_website, contact_discord, is_legacy, extension_list_url\nFROM extension_store;\n\ngetCount:",
        "getAll:\nSELECT\n    index_url, name, badge_label, signing_key,\n    contact_website, contact_discord, is_legacy, extension_list_url, icon_url\nFROM extension_store;\n\ngetCount:")
    replace_once(upstream / "data/src/main/sqldelight/tachiyomi/data/extension_store.sq",
        "upsert:\nINSERT INTO extension_store(\n    index_url, name, badge_label, signing_key, contact_website, contact_discord, is_legacy,\n    extension_list_url\n)\nVALUES (\n    :indexUrl, :name, :badgeLabel, :signingKey, :contactWebsite, :contactDiscord, :isLegacy,\n    :extensionListUrl\n)\nON CONFLICT(index_url) DO UPDATE SET\n    name = excluded.name,",
        "upsert:\nINSERT INTO extension_store(\n    index_url, name, badge_label, signing_key, contact_website, contact_discord, is_legacy,\n    extension_list_url, icon_url\n)\nVALUES (\n    :indexUrl, :name, :badgeLabel, :signingKey, :contactWebsite, :contactDiscord, :isLegacy,\n    :extensionListUrl, :iconUrl\n)\nON CONFLICT(index_url) DO UPDATE SET\n    name = excluded.name,")
    replace_once(upstream / "data/src/main/sqldelight/tachiyomi/data/extension_store.sq",
        "    contact_website = excluded.contact_website,\n    contact_discord = excluded.contact_discord,\n    is_legacy = excluded.is_legacy,\n    extension_list_url = excluded.extension_list_url;\n\ndelete:\nDELETE FROM extension_store",
        "    contact_website = excluded.contact_website,\n    contact_discord = excluded.contact_discord,\n    is_legacy = excluded.is_legacy,\n    extension_list_url = excluded.extension_list_url,\n    icon_url = excluded.icon_url;\n\ndelete:\nDELETE FROM extension_store")
    replace_once(upstream / "domain/src/main/java/mihon/domain/extension/model/ExtensionStore.kt",
        "    val contact: Contact,\n    val isLegacy: Boolean,\n    val extensionListUrl: String?,\n) {\n    data class Contact(\n        val website: String,",
        "    val contact: Contact,\n    val isLegacy: Boolean,\n    val extensionListUrl: String?,\n    val iconUrl: String? = null,\n) {\n    data class Contact(\n        val website: String,")
    replace_once(upstream / "app/src/test/java/eu/kanade/tachiyomi/data/backup/BackupStreamTest.kt",
        "    private val parser = ProtoBuf\n",
        "    private val parser = ProtoBuf\n\n    @Test\n    fun `extension stores without icon remain compatible with older backup records`() {\n        val old = BackupExtensionStore(\n            indexUrl = \"https://example.org/repo.json\", name = \"Legacy\",\n            badgeLabel = null, signingKey = \"test-key\", contactWebsite = \"https://example.org\",\n            contactDiscord = null, isLegacy = true, extensionListUrl = null,\n        )\n        val bytes = parser.encodeToByteArray(BackupExtensionStore.serializer(), old)\n        val restored = parser.decodeFromByteArray(BackupExtensionStore.serializer(), bytes)\n        restored.iconUrl shouldBe null\n        restored.signingKey shouldBe \"test-key\"\n        restored.isLegacy shouldBe true\n    }\n")

# Only the experimental diagnostic branch adds an on-device instrumentation
# regression. It targets the same FOSS APK configuration as the test artifact.
gradle = upstream / "app/build.gradle.kts"
replace_once(gradle, '    namespace = "eu.kanade.tachiyomi"\n',
    '    namespace = "eu.kanade.tachiyomi"\n    testBuildType = "foss"\n')
replace_once(gradle, '    testImplementation(libs.bundles.test)\n',
    '    testImplementation(libs.bundles.test)\n' +
    '    androidTestImplementation(libs.androidx.test.junit)\n' +
    '    androidTestImplementation("androidx.test:runner:1.7.0")\n')

# The instrumentation runner executes inside the minified FOSS app. R8 can
# remove methods from androidx.tracing.Trace that ordinary app code does not
# reference; AndroidJUnitRunner 1.7.0 calls beginSection() on startup. Keep
# the tiny class so this is a genuine release-equivalent FOSS smoke test,
# rather than weakening minification or changing the shipping application ID.
r8_rules = upstream / "app/proguard-rules.pro"
if not r8_rules.is_file():
    raise RuntimeError("Upstream app proguard-rules.pro is missing")
r8_rules.write_text(r8_rules.read_text() +
    "\n# Required by AndroidJUnitRunner on minified FOSS test builds.\n" +
    "-keep class androidx.tracing.Trace { *; }\n" +
    "# The Android instrumentation APK is compiled independently from the\n" +
    "# minified app APK. Preserve the exact method signatures called by its\n" +
    "# synthetic CBZ / private diagnostic ZIP regression.\n" +
    "-keep class dev.nooir.mangabridge.MangaConversionOptions { *; }\n" +
    "-keep class dev.nooir.mangabridge.AndroidPageSource { *; }\n" +
    "-keep class dev.nooir.mangabridge.AndroidArchiveCompression { *; }\n" +
    "-keep class dev.nooir.bridge.GrayscalePng { *; }\n" +
    "-keep class dev.nooir.bridge.ArchivePage { *; }\n" +
    "-keep class dev.nooir.bridge.ArchiveImageType { *; }\n" +
    "-keep class dev.nooir.bridge.SmartArchiveCompression { *; }\n" +
    "-keep class dev.nooir.bridge.SmartArchiveCompression$* { *; }\n" +
    "-keep class dev.nooir.mangabridge.PanelDiagnosticArchive { *; }\n" +
    "-keep class dev.nooir.mangabridge.PanelDiagnosticArchive$* { *; }\n" +
    "-keep class dev.nooir.bridge.QuantizedPage { *; }\n" +
    "# Independently compiled Android saved-book preview tests reference the\n" +
    "# writer singleton, constructor/defaults and real binary decoder. R8\n" +
    "# can remove their public entrypoints from the minified FOSS APK even\n" +
    "# when normal production paths have been inlined. Keep only these APIs.\n" +
    "-keep class dev.nooir.bridge.XtcCodec { *; }\n" +
    "-keep class dev.nooir.bridge.XtcBookPreview { *; }\n" +
    "-keep class dev.nooir.bridge.BookMetadata { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirXtcBinaryPreviewDialogKt { *; }\n" +
    "# Independently compiled 1,001-page PDF instrumentation calls the\n" +
    "# Kotlin object singleton, nested Mode enum and EPUB format enum.\n" +
    "# R8 otherwise removes NooirPdfToEpub.INSTANCE from the FOSS app APK,\n" +
    "# producing NoSuchFieldError before any PDF page can be processed.\n" +
    "-keep class dev.nooir.mangabridge.NooirPdfToEpub { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirPdfToEpub$Mode { *; }\n" +
    "-keep class dev.nooir.bridge.ReflowEpubFormat { *; }\n" +
    "# The synthetic Android MediaStore test also invokes the independently\n" +
    "# compiled PdfSaveCopy singleton. Preserve its INSTANCE and copy signature.\n" +
    "-keep class dev.nooir.mangabridge.PdfSaveCopy { *; }\n" +
    "# The PDF-to-XTC/XTCH Android instrumentation invokes these separately\n" +
    "# compiled public entrypoints against the minified FOSS app APK.\n" +
    "-keep class dev.nooir.mangabridge.NooirPdfToXtc { *; }\n" +
    "-keep class dev.nooir.bridge.XtcFormat { *; }\n" +
    "# Independent EPUB-to-XTC/XTCH Android instrumentation calls the full\n" +
    "# native EPUB reader, bitmap renderer and their Kotlin nested classes.\n" +
    "-keep class dev.nooir.mangabridge.NooirEpubBook { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirEpubBook$* { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirEpubToXtc { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirEpubToXtc$* { *; }\n" +
    "# The independently compiled Android content-provider instrumentation\n" +
    "# directly invokes the full EPUB save-to-phone coroutine singleton.\n" +
    "# Retain its JVM INSTANCE and conversion method in the minified APK.\n" +
    "-keep class dev.nooir.mangabridge.NooirEpubImportConverter { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirEpubImportConverter$* { *; }\n" +
    "# The finished-book UI and separately compiled Android instrumentation\n" +
    "# use the exact XTC/XTCH preview singleton. R8 can inline/delete this\n" +
    "# helper while the instrumentation still resolves it by JVM class name.\n" +
    "-keep class dev.nooir.mangabridge.NooirFinishedBookPreview { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirFinishedBookPreview$* { *; }\n" +
    "# Public Web-to-EPUB DOM instrumentation is compiled separately from\n" +
    "# the minified FOSS app. Keep the exact Kotlin object INSTANCE fields,\n" +
    "# method/default-argument entrypoints and chapter/pager value types.\n" +
    "# Limit this to the small Web TOC test surface, not broad app packages.\n" +
    "-keep class dev.nooir.mangabridge.NooirWebNovel { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirWebNovel$* { *; }\n" +
    "# Public Wattpad story book metadata and EPUB cover Android QA.\n" +
    "-keep class dev.nooir.mangabridge.NooirWattpadPublic { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirWattpadPublic$* { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirWebCover { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirWebChapterDiscovery { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirWebChapterDiscovery$* { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirWebTocPagination { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirWebTocPagination$* { *; }\n" +
    "-keep class dev.nooir.mangabridge.NooirWebChapterIdentity { *; }\n" +
    "# Separate AndroidTest APK also executes the real article extractor\n" +
    "# and EPUB2/3 writer, then inspects the resulting ZIP contents.\n" +
    "-keep class dev.nooir.mangabridge.NooirWebArticle { *; }\n" +
    "-keep class dev.nooir.bridge.ReflowEpubWriter { *; }\n" +
    "-keep class dev.nooir.bridge.ReflowEpubWriter$* { *; }\n" +
    "-keep class dev.nooir.bridge.ReflowMetadata { *; }\n" +
    "-keep class dev.nooir.bridge.ReflowEpubStyle { *; }\n")


vm = upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaViewModel.kt"
replace_once(vm, "import android.content.Context\n", "import android.content.Context\nimport android.net.Uri\nimport dev.nooir.bridge.ExportFormat\nimport dev.nooir.bridge.SmartArchiveCompression\nimport dev.nooir.mangabridge.MihonNooirExporter\nimport dev.nooir.mangabridge.MangaConversionOptions\nimport dev.nooir.mangabridge.NooirMangaExportWorker\n")
replace_once(vm, "import eu.kanade.tachiyomi.data.download.DownloadManager\n", "import eu.kanade.tachiyomi.data.download.DownloadManager\nimport eu.kanade.tachiyomi.data.download.DownloadProvider\n")
replace_once(vm, "    private val downloadManager: DownloadManager,\n", "    private val downloadManager: DownloadManager,\n    private val nooirDownloadProvider: DownloadProvider,\n")
replace_once(vm, "    val snackbarHostState: SnackbarHostState = SnackbarHostState()\n", '''    val snackbarHostState: SnackbarHostState = SnackbarHostState()

    /** The worker owns all conversion and upload state; navigating away is safe. */
    fun exportDownloadedToNooir(
        context: Context, destination: Uri, format: ExportFormat, device: String,
        quickExport: Boolean, options: MangaConversionOptions,
        compressionMode: SmartArchiveCompression.Mode,
    ) {
        val s = successState ?: return
        val candidates = if (s.isAnySelected) s.selectedChapters else s.chapters
        val selected = if (quickExport) s.selectedChapters.map { it.chapter }
            else candidates.filter { it.isDownloaded }.map { it.chapter }
        val result = runCatching {
            require(selected.isNotEmpty()) { "Select chapters to export first" }
            NooirMangaExportWorker.enqueue(context, s.manga.id, s.manga.title, selected.map { it.id },
                destination, null, "", format, device, quickExport, options,
                chapterNames = selected.map { it.name }, compressionMode = compressionMode)
            "Manga export queued in background. Check More → Send & Convert for progress."
        }.getOrElse { "Could not queue export: " + it.message }
        viewModelScope.launch { snackbarHostState.showSnackbar(result) }
    }

    fun sendDownloadedToNooir(
        context: Context, format: ExportFormat, device: String, host: String, folder: String,
        quickExport: Boolean, options: MangaConversionOptions, outputName: String,
        compressionMode: SmartArchiveCompression.Mode,
    ) {
        val s = successState ?: return
        val candidates = if (s.isAnySelected) s.selectedChapters else s.chapters
        val selected = if (quickExport) s.selectedChapters.map { it.chapter }
            else candidates.filter { it.isDownloaded }.map { it.chapter }
        val result = runCatching {
            require(selected.isNotEmpty()) { "Select chapters to export first" }
            NooirMangaExportWorker.enqueue(context, s.manga.id, s.manga.title, selected.map { it.id },
                null, host, folder, format, device, quickExport, options, outputName,
                chapterNames = selected.map { it.name }, compressionMode = compressionMode)
            "Manga transfer queued. It continues after Back; check More → Send & Convert."
        }.getOrElse { "Could not queue manga transfer: " + it.message }
        viewModelScope.launch { snackbarHostState.showSnackbar(result) }
    }
''')

screen = upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/manga/MangaScreen.kt"
replace_once(screen, "import androidx.compose.foundation.layout.systemBarsPadding\n",
    "import androidx.compose.foundation.layout.systemBarsPadding\nimport dev.nooir.bridge.ExportFormat\nimport dev.nooir.bridge.SmartArchiveCompression\nimport dev.nooir.mangabridge.NooirExportDialog\nimport dev.nooir.mangabridge.MangaConversionOptions\nimport dev.nooir.mangabridge.NooirMangaExportWorker\n")
replace_once(screen, "        MangaScreen(\n            state = successState,", '''        var showNooirExport by remember { mutableStateOf(false) }
        var nooirSaveFormat by remember { mutableStateOf(ExportFormat.AUTO) }
        var nooirSaveDevice by remember { mutableStateOf("X4") }
        var nooirSaveQuick by remember { mutableStateOf(false) }
        var nooirSaveOptions by remember { mutableStateOf(MangaConversionOptions()) }
        var nooirSaveCompression by remember { mutableStateOf(SmartArchiveCompression.Mode.ORIGINAL) }
        val nooirSaveLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            if (uri != null) {
                // The export runs in WorkManager and must retain the SAF write grant
                // even if Android recreates the app process.
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri, android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // Some document providers grant a non-persistable URI. The
                    // worker may then fail if the app process is killed.
                }
                viewModel.exportDownloadedToNooir(context, uri, nooirSaveFormat, nooirSaveDevice, nooirSaveQuick, nooirSaveOptions, nooirSaveCompression)
            }
        }
        if (showNooirExport) {
            NooirExportDialog(
                mangaTitle = successState.manga.title,
                selectedChapterCount = successState.selectedChapters.size,
                onlineSource = successState.source is HttpSource,
                onDismiss = { showNooirExport = false },
                onSave = { format, device, quickExport, options, compressionMode ->
                    nooirSaveFormat = format
                    nooirSaveDevice = device
                    nooirSaveQuick = quickExport
                    nooirSaveOptions = options
                    nooirSaveCompression = compressionMode
                    val filename = successState.manga.title.take(70)
                        .map { c -> if (c.isLetterOrDigit() || c == ' ' || c == '-' || c == '_') c else '_' }.joinToString("")
                    nooirSaveLauncher.launch(filename + "." + format.resolved(device).extension)
                },
                onSend = { format, device, host, folder, quickExport, options, outputName, compressionMode ->
                    viewModel.sendDownloadedToNooir(context, format, device, host, folder, quickExport, options, outputName, compressionMode)
                },
            )
        }
        MangaScreen(
            state = successState,''')
replace_once(screen, "            onDownloadActionClicked = viewModel::runDownloadAction.takeIf { !successState.source.isLocalOrStub() },",
    "            onDownloadActionClicked = viewModel::runDownloadAction.takeIf { !successState.source.isLocalOrStub() },\n            onExportClicked = { showNooirExport = true },")
# Inject export into both phone and tablet toolbars, never above the main screen.
presentation = upstream / "app/src/main/java/eu/kanade/presentation/manga/MangaScreen.kt"
presentation_text = presentation.read_text()
for old, new, count in [
    ("    onDownloadActionClicked: ((DownloadAction) -> Unit)?,",
     "    onDownloadActionClicked: ((DownloadAction) -> Unit)?,\n    onExportClicked: (() -> Unit)?,", 3),
    ("            onDownloadActionClicked = onDownloadActionClicked,",
     "            onDownloadActionClicked = onDownloadActionClicked,\n            onExportClicked = onExportClicked,", 2),
    ("                onClickDownload = onDownloadActionClicked,",
     "                onClickDownload = onDownloadActionClicked,\n                onClickExport = onExportClicked,", 2),
]:
    actual = presentation_text.count(old)
    if actual != count:
        raise RuntimeError(f"Presentation anchor count changed: expected {count}, got {actual}: {old}")
    presentation_text = presentation_text.replace(old, new)
presentation.write_text(presentation_text)

toolbar = upstream / "app/src/main/java/eu/kanade/presentation/manga/components/MangaToolbar.kt"
replace_once(toolbar, "import mihon.icons.materialsymbols.rounded.SelectAll\n",
    "import mihon.icons.materialsymbols.rounded.SelectAll\nimport mihon.icons.materialsymbols.rounded.Save\n")
replace_once(toolbar, "    onClickDownload: ((DownloadAction) -> Unit)?,",
    "    onClickDownload: ((DownloadAction) -> Unit)?,\n    onClickExport: (() -> Unit)?,")
toolbar_text = toolbar.read_text()
marker = "                    add(\n                        AppBar.Action(\n                            title = stringResource(MR.strings.action_filter),"
if toolbar_text.count(marker) != 1:
    raise RuntimeError("Toolbar filter action moved")
toolbar_text = toolbar_text.replace(marker, '''                    if (onClickExport != null) {
                        add(AppBar.Action(title = "Export to XTEink",
                            icon = MaterialSymbols.Rounded.Save, onClick = onClickExport))
                    }
''' + marker)
marker = "                        return@buildList"
if toolbar_text.count(marker) != 1:
    raise RuntimeError("Toolbar selection mode moved")
toolbar_text = toolbar_text.replace(marker, '''                        if (onClickExport != null) {
                            add(AppBar.Action(title = "Export selected chapters",
                                icon = MaterialSymbols.Rounded.Save, onClick = onClickExport))
                        }
''' + marker)
toolbar.write_text(toolbar_text)

# Both the launcher label and the app's UI translation use the same Moko resource.
i18n = upstream / "i18n/src/commonMain/moko-resources/base/strings.xml"
replace_once(i18n, '<string name="app_name" translatable="false">Mihon</string>',
    '<string name="app_name" translatable="false">Nooir Hub</string>')
# The existing resource name remains stable for splash and header references.
logo_header = upstream / "app/src/main/java/eu/kanade/presentation/more/LogoHeader.kt"
if logo_header.is_file():
    replace_once(logo_header, "import androidx.compose.material3.MaterialTheme\n", "import androidx.compose.ui.graphics.Color\n")
    replace_once(logo_header, "tint = MaterialTheme.colorScheme.onSurface,", "tint = Color.Unspecified,")
# New WorkManager worker needs Metro graph injection just as Mihon's own workers do.
app_graph = upstream / "app/src/main/java/mihon/app/di/AppGraph.kt"
replace_once(app_graph, "import eu.kanade.tachiyomi.data.download.DownloadWorker\n",
    "import eu.kanade.tachiyomi.data.download.DownloadWorker\nimport dev.nooir.mangabridge.NooirMangaExportWorker\n")
replace_once(app_graph, "    fun inject(downloadWorker: DownloadWorker)\n",
    "    fun inject(downloadWorker: DownloadWorker)\n    fun inject(nooirMangaExportWorker: NooirMangaExportWorker)\n")

# Keep original Mihon's More layout clean: expose ONE Nooir Tools entry.
# The tool hub itself routes to the existing converters, file manager and queue.
more_tab = upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/more/MoreTab.kt"
replace_once(more_tab, "import eu.kanade.presentation.more.MoreScreen\n",
    "import eu.kanade.presentation.more.MoreScreen\nimport dev.nooir.mangabridge.NooirToolsHubDialog\nimport androidx.compose.runtime.remember\nimport androidx.compose.runtime.mutableStateOf\n")
replace_once(more_tab, "        MoreScreen(\n", '''        var showNooirTools by remember { mutableStateOf(false) }
        if (showNooirTools) {
            NooirToolsHubDialog(onDismiss = { showNooirTools = false })
        }
        MoreScreen(
''')
replace_once(more_tab, "            onClickDownloadQueue = { navigator.push(DownloadQueueScreen) },",
    "            onClickNooirTools = { showNooirTools = true },\n            onClickDownloadQueue = { navigator.push(DownloadQueueScreen) },")
more_screen = upstream / "app/src/main/java/eu/kanade/presentation/more/MoreScreen.kt"
replace_once(more_screen, "    onClickDownloadQueue: () -> Unit,",
    "    onClickNooirTools: () -> Unit,\n    onClickDownloadQueue: () -> Unit,")
replace_once(more_screen, '''            item {
                val downloadQueueState = downloadQueueStateProvider()''',
    '''            item {
                TextPreferenceWidget(
                    title = "Nooir Tools",
                    subtitle = "Send, convert, manage e-reader files and see activity",
                    icon = MaterialSymbols.Rounded.Storage,
                    onPreferenceClick = onClickNooirTools,
                )
            }
            item {
                val downloadQueueState = downloadQueueStateProvider()''')

# Use a separate app identity and independent release versions.
# PDFBox-Android is used only for local PDF text/image extraction.
# The separate Android platform PdfRenderer supplies bitmap-page fallback.
replace_once(upstream / "app/build.gradle.kts", "dependencies {\n",
    "dependencies {\n    implementation(\"com.tom-roush:pdfbox-android:2.0.27.0\")\n")
replace_once(upstream / "app/build.gradle.kts", 'applicationId = "app.mihon"', 'applicationId = "dev.nooir.mihontrial"')
version = (root / "config/version.txt").read_text().strip()
assert re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version), "Version must be X.Y.Z"
major, minor, patch = map(int, version.split("."))
assert major <= 20 and minor <= 99 and patch <= 9999, "Version part too large"
version_code = major * 1_000_000 + minor * 10_000 + patch
app_build = upstream / "app/build.gradle.kts"
replace_once(app_build, 'versionCode = 39', f'versionCode = {version_code}')
replace_once(app_build, 'versionName = "0.21.3"', f'versionName = "{version}"')
# Never offer the original Mihon APK as a fork update.
updater = upstream / "app/src/main/java/eu/kanade/tachiyomi/data/updater/AppUpdateChecker.kt"
replace_once(updater, '"mihonapp/mihon-preview"', '"toshio2011/mihon-nooir"')
replace_once(updater, '"mihonapp/mihon"', '"toshio2011/mihon-nooir"')
# The pinned Mihon release parser matches every "-foss.apk" to the same key,
# accidentally choosing GitHub's last architecture (x86_64 on ARM devices).
# Keep the fork's selection strict, ABI-aware and independent of asset ordering.
release_service = upstream / "data/src/main/java/tachiyomi/data/release/ReleaseServiceImpl.kt"
replace_once(release_service,
    '''        val map = release.assets.associate { asset ->
            BUILD_TYPES.find { "-$it" in asset.name } to asset.downloadLink
        }

        return if (!isFoss) {
            map[Build.SUPPORTED_ABIS[0]] ?: map[null]
        } else {
            map[FOSS]
        }
''',
    '''        return NooirReleaseApkSelector.select(
            assets = release.assets.map { it.name to it.downloadLink },
            isFoss = isFoss,
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
        )
''')
replace_once(release_service,
    '''        private const val FOSS = "foss"
        private val BUILD_TYPES = listOf(FOSS, "arm64-v8a", "armeabi-v7a", "x86_64", "x86")

''',
    "")

# The fork deliberately cannot install arbitrary Android packages. The
# official updater should hand off the correctly matched release APK to the
# user's browser / Downloads installer, not invoke the APK installer as an
# unprivileged source or silently grant package-install capability.
update_screen = upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/more/NewUpdateScreen.kt"
replace_once(update_screen,
    '''            onAcceptUpdate = {
                when (state.stage) {
                    NewUpdateScreenModel.Stage.Available, NewUpdateScreenModel.Stage.Failed -> viewModel.startDownload()
                    NewUpdateScreenModel.Stage.Downloaded -> viewModel.installUpdate()
                    else -> Unit
                }
            },
''',
    '''            onAcceptUpdate = { viewModel.installUpdate() },
''')

update_model = upstream / "app/src/main/java/eu/kanade/tachiyomi/ui/more/NewUpdateScreenModel.kt"
replace_once(update_model,
    '''    fun installUpdate() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkFile.getUriCompat(context), ExtensionInstaller.APK_MIME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        context.startActivity(intent)
    }
''',
    '''    fun installUpdate() {
        // User-initiated browser/Downloads installation: no package-installer
        // permission, no hidden install session, and no duplicate APK copy.
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(downloadLink)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }
''')
replace_once(update_model, "import eu.kanade.tachiyomi.extension.util.ExtensionInstaller\n", "")
replace_once(update_model, "import eu.kanade.tachiyomi.util.storage.getUriCompat\n", "")

# Make the browser-mediated path explicit to the user. The previous
# upstream CTA said "Download" or "Install" even though it now opens Downloads.
update_presentation = upstream / "app/src/main/java/eu/kanade/presentation/more/NewUpdateScreen.kt"
replace_once(update_presentation,
    'NewUpdateScreenModel.Stage.Available -> stringResource(MR.strings.update_check_confirm)',
    'NewUpdateScreenModel.Stage.Available -> "Download official APK in browser"')
replace_once(update_presentation,
    '''            TextButton(
                onClick = onOpenInBrowser,
''',
    '''            Text(
                text = "Your browser will download the verified release APK. " +
                    "Install it over the current app with Android's confirmation; do not uninstall MihonNooir.",
                style = MaterialTheme.typography.bodySmall,
            )

            TextButton(
                onClick = onOpenInBrowser,
''')

print("Mihon Nooir integration overlay applied to", upstream)
