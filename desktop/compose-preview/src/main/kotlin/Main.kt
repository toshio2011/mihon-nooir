package dev.nooir.desktop.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import dev.nooir.desktop.suwayomi.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.awt.image.BufferedImage
import dev.nooir.desktop.storage.DesktopDataHome
import dev.nooir.desktop.ui.OnlineReadingPositionStore
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import javax.imageio.ImageIO

// One reader owns the immersive state. Restore the original window placement
// on exit or if navigation disposes the reader.
private val LocalOwnedReadingBackend=staticCompositionLocalOf { false }

private class ReaderFullscreen(private val window:WindowState){
    var active by mutableStateOf(false)
        private set
    private var previous=WindowPlacement.Floating
    private var previousSize=window.size
    private var previousPosition=window.position
    fun enter(){
        if(active)return
        previous=window.placement
        previousSize=window.size
        previousPosition=window.position
        active=true
        window.placement=WindowPlacement.Fullscreen
        if(System.getenv("NOOIR_COMPOSE_QA_CAPTURE")=="1")println("QA_READER_FULLSCREEN_ENTER")
    }
    fun exit(){
        if(!active)return
        window.placement=previous
        if(previous==WindowPlacement.Floating){window.size=previousSize;window.position=previousPosition}
        active=false
        if(System.getenv("NOOIR_COMPOSE_QA_CAPTURE")=="1")println("QA_READER_FULLSCREEN_EXIT")
    }
    fun toggle(){if(active)exit() else enter()}
}
private val LocalReaderFullscreen=staticCompositionLocalOf<ReaderFullscreen>{error("Reader window unavailable")}
private val coverSlots = Semaphore(3)

private fun desktopPreviewLabel():String {
    val baseline=object {}.javaClass.getResourceAsStream("/nooir-android-baseline.txt")
        ?.bufferedReader()?.use{it.readText().trim()}
    return if(baseline!=null && baseline.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+"))) baseline+"-preview" else "development preview"
}

private suspend fun <T> request(block: () -> T): Result<T> = withContext(Dispatchers.IO) {
    try { Result.success(block()) }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) { Result.failure(e) }
}

private fun decodeCover(bytes: ByteArray): ImageBitmap? {
    val input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)) ?: return null
    return input.use { stream ->
        val readers = ImageIO.getImageReaders(stream)
        if (!readers.hasNext()) return@use null
        val reader = readers.next()
        try {
            reader.input = stream
            val w = reader.getWidth(0)
            val h = reader.getHeight(0)
            require(w > 0 && h > 0 && w.toLong() * h <= 25_000_000L) { "Cover dimensions exceed limit" }
            val factor = maxOf(1, (maxOf(w, h) + 511) / 512)
            val param = reader.defaultReadParam
            param.setSourceSubsampling(factor, factor, 0, 0)
            reader.read(0, param).toComposeImageBitmap()
        } finally { reader.dispose() }
    }
}

@Composable
private fun Cover(client: SuwayomiClient, card: SuwayomiMangaCard, modifier: Modifier, revision:Int=0) {
    var bitmap by remember(client, card.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(client, card.id,revision) {
        bitmap = coverSlots.withPermit {
            request { client.thumbnail(card.id)?.let(::decodeCover) }.getOrNull()
        }
    }
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
        val img = bitmap
        if (img != null) Image(img, contentDescription = card.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            Text(card.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

// Only one page decode/fetch runs at a time. Cancelled effects cannot
// publish into the next chapter or page. Do not silently mutate progress.
private val pageSlots = Semaphore(1)

private fun decodeReaderBufferedPage(bytes: ByteArray): BufferedImage {
    val input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
        ?: error("Unable to read page image")
    return input.use { stream ->
        val readers = ImageIO.getImageReaders(stream)
        require(readers.hasNext()) { "Unsupported page image format" }
        val reader = readers.next()
        try {
            reader.input = stream
            val w = reader.getWidth(0)
            val h = reader.getHeight(0)
            require(w > 0 && h > 0 && w.toLong() * h <= 25_000_000L) { "Page dimensions exceed limit" }
            val factor = maxOf(1, (maxOf(w, h) + 4095) / 4096)
            val param = reader.defaultReadParam
            param.setSourceSubsampling(factor, factor, 0, 0)
            reader.read(0, param)
        } finally { reader.dispose() }
    }
}

internal fun decodeReaderPage(bytes: ByteArray): ImageBitmap = decodeReaderBufferedPage(bytes).toComposeImageBitmap()

// Cover stays alone; subsequent pages form stable pairs. Odd tails stay alone.
internal fun readerSpreadStart(page:Int, doublePage:Boolean):Int =
    if(!doublePage || page<=0) page else 1 + ((page-1)/2)*2

internal fun readerSpreadEnd(page:Int, count:Int, doublePage:Boolean):Int =
    if(doublePage && page>0) minOf(page+1,count-1) else page

internal fun readerStep(page:Int,count:Int,doublePage:Boolean,delta:Int):Int =
    if(delta>0) readerSpreadStart(minOf(readerSpreadEnd(page,count,doublePage)+1,count-1),doublePage)
    else readerSpreadStart((page-1).coerceAtLeast(0),doublePage)

private data class ReaderImageKey(val manifest:SuwayomiOnlineChapter,val start:Int,val end:Int,val rtl:Boolean)
private data class ReaderPreparedImage(val key:ReaderImageKey,val image:ImageBitmap)

private fun decodeReaderSpread(client:SuwayomiClient,manifest:SuwayomiOnlineChapter,start:Int,end:Int,rtl:Boolean):ImageBitmap {
    if(start==end)return decodeReaderPage(client.onlinePage(manifest,start))
    val first=decodeReaderBufferedPage(client.onlinePage(manifest,start))
    val second=decodeReaderBufferedPage(client.onlinePage(manifest,end))
    val left=if(rtl)second else first
    val right=if(rtl)first else second
    // Both images are bounded by the existing decoder. Compose the spread into
    // one viewport so wheel/pinch/pan apply consistently to both pages.
    val height=minOf(left.height,right.height)
    val lw=maxOf(1,(left.width.toLong()*height/left.height).toInt())
    val rw=maxOf(1,(right.width.toLong()*height/right.height).toInt())
    val spread=BufferedImage(lw+rw,height,BufferedImage.TYPE_INT_RGB)
    val g=spread.createGraphics()
    try {
        g.color=java.awt.Color.WHITE;g.fillRect(0,0,spread.width,spread.height)
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(left,0,0,lw,height,null);g.drawImage(right,lw,0,rw,height,null)
    } finally {g.dispose();first.flush();second.flush()}
    return spread.toComposeImageBitmap()
}

internal data class ReaderPreferences(val fit:MangaFit=MangaFit.PAGE,val rtl:Boolean=false,val mode:String="Single page",val continuousZoom:Int=100) {
    init {require(mode in setOf("Single page","Double page","Continuous")&&continuousZoom in 50..200)}
}

internal class ReaderPreferenceStore(private val root:Path=DesktopDataHome.root()){
    private val file=root.resolve("reader-preferences-v1.txt")
    fun load():ReaderPreferences{
        if(Files.notExists(file,NOFOLLOW_LINKS))return ReaderPreferences()
        require(Files.isRegularFile(file,NOFOLLOW_LINKS))
        val bytes=Files.newInputStream(file).use{it.readNBytes(1025)}
        require(bytes.size in 1..1024)
        val lines=bytes.toString(Charsets.UTF_8).trimEnd('\r','\n').lines()
        require(lines.size==5&&lines[0]=="MIHONNOOIR_READER_V1")
        return ReaderPreferences(MangaFit.valueOf(lines[1]),lines[2].toBooleanStrict(),lines[3],lines[4].toInt())
    }
    fun save(p:ReaderPreferences){
        load() // Do not replace corrupt or unknown metadata.
        Files.createDirectories(root)
        val temp=Files.createTempFile(root,".reader-preferences-",".tmp")
        try{
            Files.writeString(temp,listOf("MIHONNOOIR_READER_V1",p.fit.name,p.rtl.toString(),p.mode,p.continuousZoom.toString()).joinToString("\n",postfix="\n"))
            try{Files.move(temp,file,ATOMIC_MOVE,REPLACE_EXISTING)}
            catch(_:java.nio.file.AtomicMoveNotSupportedException){Files.move(temp,file,REPLACE_EXISTING)}
        }finally{Files.deleteIfExists(temp)}
    }
}

/** Separate optional appearance preferences; no reader or library migration. */
internal enum class NooirAccent(val label:String,val light:Color,val dark:Color) {
    DEFAULT("Default",Color.Unspecified,Color.Unspecified),
    PINK("Rose",Color(0xFF96436B),Color(0xFFFFAFD2)),
    BLUE("Ocean",Color(0xFF295F99),Color(0xFFA6C8FF)),
    GREEN("Forest",Color(0xFF286B48),Color(0xFF91D9AA)),
    TEAL("Teal",Color(0xFF176B6D),Color(0xFF85D6D8))
}
internal data class AppearancePreferences(val dark:Boolean=true,val accent:NooirAccent=NooirAccent.DEFAULT)
internal class AppearancePreferenceStore(private val root:Path=DesktopDataHome.root()) {
    private val file=root.resolve("appearance-preferences-v1.txt")
    fun load():AppearancePreferences {
        if(Files.notExists(file,NOFOLLOW_LINKS))return AppearancePreferences()
        require(Files.isRegularFile(file,NOFOLLOW_LINKS))
        val bytes=Files.newInputStream(file).use{it.readNBytes(257)}
        require(bytes.size in 1..256)
        val lines=bytes.toString(Charsets.UTF_8).trimEnd('\r','\n').lines()
        require(lines.size==3&&lines[0]=="MIHONNOOIR_APPEARANCE_V1")
        return AppearancePreferences(lines[1].toBooleanStrict(),NooirAccent.valueOf(lines[2]))
    }
    fun save(p:AppearancePreferences) {
        load() // Preserve corrupt or future-version preferences for recovery.
        Files.createDirectories(root)
        val temp=Files.createTempFile(root,".appearance-",".tmp")
        try {
            Files.writeString(temp,listOf("MIHONNOOIR_APPEARANCE_V1",p.dark.toString(),p.accent.name).joinToString("\n",postfix="\n"))
            try { Files.move(temp,file,ATOMIC_MOVE,REPLACE_EXISTING) }
            catch(_:java.nio.file.AtomicMoveNotSupportedException){Files.move(temp,file,REPLACE_EXISTING)}
        } finally { Files.deleteIfExists(temp) }
    }
}
internal enum class LibraryLayout(val label:String,val width:Int) {
    STANDARD("Standard grid",150), COMPACT("Compact grid",110), LARGE("Large covers",220), LIST("List",150)
}
internal data class LibraryDisplayPreferences(val layout:LibraryLayout=LibraryLayout.STANDARD,val unreadBadges:Boolean=true)
internal class LibraryDisplayStore(private val root:Path=DesktopDataHome.root()) {
    private val file=root.resolve("library-display-v1.txt")
    fun load():LibraryDisplayPreferences {
        if(Files.notExists(file,NOFOLLOW_LINKS))return LibraryDisplayPreferences()
        require(Files.isRegularFile(file,NOFOLLOW_LINKS))
        val bytes=Files.newInputStream(file).use{it.readNBytes(257)}
        require(bytes.size in 1..256)
        val lines=bytes.toString(Charsets.UTF_8).trimEnd('\r','\n').lines()
        require(lines.size==3&&lines[0]=="NOOIR_LIBRARY_DISPLAY_V1")
        return LibraryDisplayPreferences(LibraryLayout.valueOf(lines[1]),lines[2].toBooleanStrict())
    }
    fun save(p:LibraryDisplayPreferences) {
        load()
        Files.createDirectories(root)
        val temp=Files.createTempFile(root,".library-display-",".tmp")
        try {
            Files.writeString(temp,listOf("NOOIR_LIBRARY_DISPLAY_V1",p.layout.name,p.unreadBadges.toString()).joinToString("\n",postfix="\n"))
            try { Files.move(temp,file,ATOMIC_MOVE,REPLACE_EXISTING) }
            catch(_:java.nio.file.AtomicMoveNotSupportedException){Files.move(temp,file,REPLACE_EXISTING)}
        } finally { Files.deleteIfExists(temp) }
    }
}
internal fun nooirAppearance(p:AppearancePreferences):ColorScheme {
    val base=if(p.dark) darkColorScheme() else lightColorScheme()
    if(p.accent==NooirAccent.DEFAULT)return base
    val accent=if(p.dark)p.accent.dark else p.accent.light
    return base.copy(primary=accent,onPrimary=if(p.dark)Color(0xFF161616) else Color.White,
        primaryContainer=if(p.dark)p.accent.light else p.accent.dark,
        onPrimaryContainer=if(p.dark)Color.White else Color(0xFF161616))
}

@Composable
private fun ContinuousMangaPage(client:SuwayomiClient,manifest:SuwayomiOnlineChapter,index:Int,displayWidth:androidx.compose.ui.unit.Dp,onReady:(Int,Boolean)->Unit) {
    var revision by remember(manifest,index){mutableStateOf(0)}
    var result by remember(manifest,index,revision){mutableStateOf<Result<ImageBitmap>?>(null)}
    val readyCallback by rememberUpdatedState(onReady)
    LaunchedEffect(client,manifest,index,revision) {
        readyCallback(index,false)
        result=pageSlots.withPermit { request { decodeReaderPage(client.onlinePage(manifest,index)) } }
        readyCallback(index,result?.isSuccess==true)
    }
    DisposableEffect(manifest,index){onDispose{readyCallback(index,false)}}
    val bitmap=result?.getOrNull()
    Box(Modifier.fillMaxWidth().padding(vertical=2.dp),contentAlignment=Alignment.Center) {
        if(bitmap!=null) {
            Image(bitmap,contentDescription="Page ${index+1}",
                modifier=Modifier.width(displayWidth).aspectRatio(bitmap.width.toFloat()/bitmap.height),
                contentScale=ContentScale.Fit)
        } else {
            Column(Modifier.fillMaxWidth().height(560.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
                Text("Page ${index+1}")
                if(result==null) CircularProgressIndicator()
                else {Text("Unable to display this page.");TextButton(onClick={revision++}){Text("Retry page")}}
            }
        }
    }
}

@Composable
private fun Reader(client: SuwayomiClient, card: SuwayomiMangaCard, initialChapter: SuwayomiChapter, back: () -> Unit) {
    var chapter by remember(card.id,initialChapter.id){mutableStateOf(initialChapter)}
    var chapterList by remember(card.id){mutableStateOf<List<SuwayomiChapter>?>(null)}
    var chapterSwitching by remember{mutableStateOf(false)}
    var chapterMessage by remember{mutableStateOf("")}
    var chapterEntry by remember{mutableStateOf(0)}
    var preparedChapter by remember(client,card.id){mutableStateOf<SuwayomiOnlineChapter?>(null)}
    var preparedImage by remember(client,card.id){mutableStateOf<ReaderPreparedImage?>(null)}
    var wheelTransitionAt by remember(card.id){mutableStateOf<Long?>(null)}
    val ownedBackend=LocalOwnedReadingBackend.current
    val atomicProgress=LocalManagedBackendQa.current
    val progressPublisher=LocalSessionProgressPublisher.current
    var progressBlocked by remember(card.id,chapter.id){mutableStateOf(false)}
    var publishConfirm by remember(card.id,chapter.id){mutableStateOf(false)}
    var publishing by remember{mutableStateOf(false)}
    val progressGate=remember(card.id,chapter.id){Mutex()}
    val localPositions=remember{OnlineReadingPositionStore()}
    var localStatus by remember(card.id,chapter.id){mutableStateOf("")}
    var manifestResult by remember(card.id, chapter.id) { mutableStateOf<Result<SuwayomiOnlineChapter>?>(null) }
    var page by remember(card.id, chapter.id) { mutableStateOf(0) }
    var openRevision by remember(card.id, chapter.id) { mutableStateOf(0) }
    var pageRevision by remember(card.id, chapter.id) { mutableStateOf(0) }
    var saveOpen by remember(card.id, chapter.id) { mutableStateOf(false) }
    var saving by remember(card.id, chapter.id) { mutableStateOf(false) }
    var savedPage by remember(card.id, chapter.id) { mutableStateOf<Int?>(null) }
    var saveStatus by remember(card.id, chapter.id) { mutableStateOf("") }
    val fullscreen=LocalReaderFullscreen.current
    var initialPreferences by remember{mutableStateOf<Result<ReaderPreferences>?>(null)}
    val prefsStore=remember{ReaderPreferenceStore()}
    LaunchedEffect(Unit){initialPreferences=request{prefsStore.load()}}
    val loadedPreferences=initialPreferences
    if(loadedPreferences==null){
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
        return
    }
    val defaults=loadedPreferences.getOrDefault(ReaderPreferences())
    var fitMode by remember(card.id){mutableStateOf(defaults.fit)}
    var rightToLeft by remember(card.id){mutableStateOf(defaults.rtl)}
    var doublePage by remember(card.id){mutableStateOf(defaults.mode=="Double page")}
    var continuous by remember(card.id){mutableStateOf(defaults.mode=="Continuous")}
    var continuousZoom by remember(card.id){mutableStateOf(defaults.continuousZoom)}
    var preferencesStatus by remember{mutableStateOf(if(loadedPreferences.isFailure)"Saved reader preferences invalid; using defaults. Original retained." else "")}
    var savingPreferences by remember{mutableStateOf(false)}
    var saveTarget by remember(card.id,chapter.id){mutableStateOf(0)}
    var controls by remember(fullscreen.active){mutableStateOf(!fullscreen.active)}
    val showControls=!fullscreen.active||controls
    DisposableEffect(fullscreen){onDispose{fullscreen.exit()}}
    val operations = LocalOperations.current
    val scope = rememberCoroutineScope()
    // Warm only the cached chapter listing, not fetchChapterPages (a backend mutation).
    LaunchedEffect(client,card.id) {
        val entries=request{client.manga(card.id).chapters}.getOrNull()
        if(chapterList==null && entries!=null)chapterList=entries
    }
    LaunchedEffect(client, card.id, chapter.id, openRevision) {
        manifestResult = null
        val prepared=preparedChapter?.takeIf{it.chapterId==chapter.id && it.mangaId==card.id}
        preparedChapter=null
        val result = if(prepared!=null) Result.success(prepared) else request { client.openOnlineChapter(card.id, chapter.id,atomicProgress) }
        result.getOrNull()?.let {
            val local=if(ownedBackend && it.syncConflict==null && chapterEntry==0 && !it.managedRemoteSyncConfigured)
                request{localPositions.load("managed-loopback",it,card.title,chapter.name)}.getOrElse{
                    localStatus="Local resume unavailable; server position retained.";null
                } else null
            // Configured remote sync makes server position authoritative on
            // normal reopen, including intentional remote rewind. Never let
            // an old monotonic desktop checkpoint undo it.
            val start=when(chapterEntry){-1->it.pageCount-1;1->0;else->resumeManagedOnlinePage(it.lastPageRead,local,it.pageCount,it.managedRemoteSyncConfigured)}
            if(ownedBackend && it.managedRemoteSyncConfigured && it.syncConflict==null && chapterEntry==0){
                request{localPositions.save("managed-loopback",it,card.title,chapter.name,start)}
            }
            page=readerSpreadStart(start,doublePage&&!continuous)
            savedPage=it.lastPageRead
            chapterEntry=0
        }
        manifestResult = result
    }
    val result = manifestResult
    val manifest = result?.getOrNull()
    val readerFocus=remember{FocusRequester()}
    val scrollState=rememberLazyListState()
    val decodedPages=remember(manifest){mutableStateMapOf<Int,Boolean>()}
    LaunchedEffect(continuous,manifest) {
        if(continuous && manifest!=null) {
            scrollState.scrollToItem(page.coerceIn(0,manifest.pageCount-1))
            snapshotFlow { scrollState.firstVisibleItemIndex }.collect { page=it }
        }
    }
    fun goTo(target:Int){
        if(continuous)scope.launch{scrollState.scrollToItem(target)}
        else page=target
    }
    fun moveChapter(direction:Int,finish:Boolean=false){
        if(chapterSwitching || saving || saveOpen || operations.active)return
        chapterSwitching=true;chapterMessage=""
        val current=chapter
        scope.launch {
            try {
                // Preserve navigation even when the read-status update cannot be confirmed.
                if(finish && direction==1 && atomicProgress && ownedBackend && manifest?.syncConflict==null){
                    val oldManifest=manifest
                    if(oldManifest!=null)progressGate.withLock{
                        val expected=savedPage
                        if(!progressBlocked && expected!=null && expected in 0 until oldManifest.pageCount && current.read!=true){
                            val done=request{client.finishManagedChapter(oldManifest,expected)}.getOrNull()==true
                            if(done){
                                savedPage=oldManifest.pageCount-1
                                chapterList=chapterList?.map{if(it.id==current.id)it.copy(read=true) else it}
                                chapterMessage="Chapter marked read."
                                progressPublisher.submit(oldManifest,oldManifest.pageCount-1,client::publishManagedProgress)
                            }else{
                                progressBlocked=true
                                chapterMessage="Read completion not confirmed. Continue reading or check chapter status."
                            }
                        }
                    }
                }
                val selection=resolveAdjacentOnlineChapter(chapterList,current.id,direction){
                    request{client.manga(card.id).chapters}.getOrThrow()
                }
                chapterList=selection.first
                val next=selection.second
                if(next==null)chapterMessage=listOf(chapterMessage,if(direction>0)"No next chapter in the current list." else "No previous chapter.").filter{it.isNotBlank()}.joinToString(" ")
                else {
                    // Keep the old page on screen if the adjacent source fails.
                    val ready=request{client.openOnlineChapter(card.id,next.id,atomicProgress)}.getOrThrow()
                    require(ready.chapterId==next.id && ready.mangaId==card.id)
                    // Prepare the first/last spread while the current page is still visible.
                    // Do not speculatively call fetchChapterPages on an unopened chapter.
                    if(!continuous){
                        val first=readerSpreadStart(if(direction>0)0 else ready.pageCount-1,doublePage)
                        val end=readerSpreadEnd(first,ready.pageCount,doublePage)
                        val key=ReaderImageKey(ready,first,end,rightToLeft)
                        val image=pageSlots.withPermit { request{decodeReaderSpread(client,ready,first,end,rightToLeft)} }.getOrThrow()
                        preparedImage=ReaderPreparedImage(key,image)
                    }else preparedImage=null
                    preparedChapter=ready
                    chapterEntry=direction
                    chapter=next
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){chapterMessage="Could not load adjacent chapter. Retry or return to chapters."}
            finally{chapterSwitching=false}
        }
    }
    fun selectReadingMode(mode:String){
        continuous=mode=="Continuous"
        doublePage=mode=="Double page"
        page=readerSpreadStart(page,doublePage)
    }
    LaunchedEffect(continuous,doublePage,continuousZoom){
        if(System.getenv("NOOIR_COMPOSE_QA_CAPTURE")=="1"){
            println("QA_READER_MODE "+(if(continuous)"Continuous" else if(doublePage)"Double page" else "Single page"))
            if(continuous)println("QA_READER_CONTINUOUS_ZOOM "+continuousZoom)
        }
    }
    val lastPage=manifest?.let{readerSpreadEnd(page,it.pageCount,doublePage&&!continuous)}?:page
    val positionLabel=if(page==lastPage) "${page+1}" else "${page+1}–${lastPage+1}"
    var pageReady by remember(manifest,page,pageRevision,doublePage,rightToLeft,continuous){mutableStateOf(false)}
    var pageDecoded by remember(manifest,page,pageRevision,doublePage,rightToLeft,continuous){mutableStateOf(false)}
    val canNavigate=(continuous||pageReady)&&!chapterSwitching
    fun turn(direction:Int){
        val m=manifest?:return
        if(!canNavigate)return
        if(continuous){
            val layout=scrollState.layoutInfo
            if(layout.totalItemsCount!=m.pageCount || layout.visibleItemsInfo.isEmpty())return
            val edge=if(direction>0)!scrollState.canScrollForward else !scrollState.canScrollBackward
            if(edge){
                val finish=chapterCompletionEligible(direction,true,true,decodedPages[m.pageCount-1]==true)
                moveChapter(direction,finish)
            }else scope.launch{
                val viewport=(layout.viewportEndOffset-layout.viewportStartOffset).coerceAtLeast(1)
                scrollState.scrollBy(direction*viewport*0.9f)
            }
            return
        }
        val atEnd=lastPage+1>=m.pageCount
        if(direction>0 && atEnd)moveChapter(1,chapterCompletionEligible(direction,atEnd,true,pageDecoded))
        else if(direction<0 && page==0)moveChapter(-1)
        else goTo(readerStep(page,m.pageCount,doublePage,direction))
    }
    val canSave=(if(continuous)decodedPages[page]==true else pageDecoded)
    val localPage=if(continuous)page else lastPage
    LaunchedEffect(ownedBackend,manifest,localPage,canSave){
        val current=manifest ?: return@LaunchedEffect
        if(ownedBackend && canSave && current.syncConflict==null){
            val name=chapter.name
            val result=request{localPositions.saveFurthest("managed-loopback",current,card.title,name,localPage)}
            localStatus=if(result.isSuccess)"Position saved on this desktop." else "Local resume could not be saved."
            // Only the isolated, verified backend advertises the atomic mutation.
            // A stale result or uncertain reply stops automatic server writes
            // for this chapter; local resume remains available.
            if(atomicProgress)progressGate.withLock{
                val expected=savedPage
                if(!progressBlocked && expected!=null && localPage>expected){
                    val reply=request{client.advanceManagedPosition(current,expected,localPage)}
                    val confirmed=reply.getOrNull()
                    if(confirmed?.first==true){
                        savedPage=confirmed.second
                        localStatus="Position saved to managed reading service."
                    }else{
                        progressBlocked=true
                        localStatus="Server progress changed or was not confirmed; local resume retained."
                    }
                }
            }
        }
    }
    val wheelTurn by rememberUpdatedState<(Float)->Boolean>({delta->
        val current=manifest
        val direction=continuousWheelDirection(delta,scrollState.canScrollBackward,scrollState.canScrollForward,
            current!=null && scrollState.layoutInfo.visibleItemsInfo.isNotEmpty() && scrollState.layoutInfo.totalItemsCount==current.pageCount,
            saving || saveOpen || chapterSwitching || operations.active)
        val now=System.nanoTime()
        if(direction!=0 && (wheelTransitionAt==null || now-wheelTransitionAt!!>=750_000_000L)){
            wheelTransitionAt=now
            val finish=current!=null && chapterCompletionEligible(direction,!scrollState.canScrollForward,true,decodedPages[current.pageCount-1]==true)
            moveChapter(direction,finish)
            true
        }else false
    })
    LaunchedEffect(card.id,chapter.id,saveOpen,saving,fullscreen.active) {
        if(!saveOpen && !saving) readerFocus.requestFocus()
    }
    Column(Modifier.fillMaxSize().focusRequester(readerFocus).onPreviewKeyEvent { event ->
        if(event.type!=KeyEventType.KeyUp || saving || saveOpen || operations.active) false
        else if(event.key==Key.Escape && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed){
            if(fullscreen.active)fullscreen.exit() else back()
            true
        } else if(event.key==Key.F11 && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed){
            fullscreen.toggle();true
        } else if(event.key==Key.H && fullscreen.active && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed){
            controls=!controls;true
        }
        else if(event.key==Key.F6 && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed && manifest!=null){
            selectReadingMode(if(continuous)"Single page" else if(doublePage)"Continuous" else "Double page")
            true
        }
        else if(event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed && event.key==Key.S &&
            manifest!=null && canSave && manifest.syncConflict==null && page>(savedPage?:Int.MAX_VALUE)){
            saveTarget=page;saveOpen=true;true
        } else if(manifest!=null && canNavigate && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed){
            val target=when(event.key){
                Key.DirectionRight->if(rightToLeft)-1 else 1
                Key.DirectionLeft->if(rightToLeft)1 else -1
                Key.PageDown->1
                Key.PageUp->-1
                Key.DirectionDown->if(continuous)1 else null
                Key.DirectionUp->if(continuous)-1 else null
                Key.Spacebar->if(event.isShiftPressed)-1 else 1
                else->null
            }
            if(target!=null){turn(target);true}
            else if(event.key==Key.MoveHome){goTo(0);true}
            else if(event.key==Key.MoveEnd){goTo(readerSpreadStart(manifest.pageCount-1,doublePage&&!continuous));true}
            else false
        } else false
    }.focusable().padding(if(fullscreen.active)0.dp else 16.dp)) {
        if(chapterSwitching)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(chapterMessage.isNotBlank())Text(chapterMessage,style=MaterialTheme.typography.bodySmall)
        if(showControls) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {fullscreen.exit();back()}, enabled = !saving) { Text("‹ Chapters") }
            Text(card.title + " · " + chapter.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ExportChoice(fitMode.label,MangaFit.entries.map{it.label},!saving&&!continuous){label->
                fitMode=MangaFit.entries.first{it.label==label}
            }
            TextButton(onClick={rightToLeft=!rightToLeft},enabled=!saving){Text(if(rightToLeft)"RTL" else "LTR")}
            ExportChoice(if(continuous)"Continuous" else if(doublePage)"Double page" else "Single page",listOf("Single page","Double page","Continuous"),!saving&&!saveOpen){mode->
                selectReadingMode(mode)
            }
            TextButton(onClick={fullscreen.toggle()},enabled=!saving&&!saveOpen&&!operations.active){
                Text(if(fullscreen.active)"Exit fullscreen" else "Fullscreen (F11)")
            }
            if (saving) Text("Saving…", style = MaterialTheme.typography.labelSmall)
        }
        if(showControls) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
            if(continuous){
                TextButton(onClick={continuousZoom=(continuousZoom-10).coerceAtLeast(50)},enabled=continuousZoom>50&&!saving){Text("−")}
                TextButton(onClick={continuousZoom=100},enabled=!saving){Text("$continuousZoom%")}
                TextButton(onClick={continuousZoom=(continuousZoom+10).coerceAtMost(200)},enabled=continuousZoom<200&&!saving){Text("+")}
            }
            TextButton(enabled=!saving&&!savingPreferences,onClick={
                val p=ReaderPreferences(fitMode,rightToLeft,if(continuous)"Continuous" else if(doublePage)"Double page" else "Single page",continuousZoom)
                savingPreferences=true
                scope.launchProtected(operations){
                    try{
                        withContext(Dispatchers.IO){prefsStore.save(p)}
                        preferencesStatus="Reader defaults saved."
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){preferencesStatus="Unable to save reader defaults; existing file retained."}
                    finally{savingPreferences=false}
                }
            }){Text("Save reader defaults")}
            if(preferencesStatus.isNotBlank())Text(preferencesStatus,style=MaterialTheme.typography.labelSmall)

        }
        if (result == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (manifest == null) {
            Text("Unable to open chapter. Check the installed source and server connection.", color = MaterialTheme.colorScheme.error)
            Button(onClick = { openRevision++ }) { Text("Retry chapter") }
        } else {
            val imageKey=ReaderImageKey(manifest,page,lastPage,rightToLeft)
            var prefetched by remember(client,manifest,doublePage,rightToLeft){mutableStateOf<ReaderPreparedImage?>(null)}
            var imageResult by remember(manifest, page, pageRevision,doublePage,rightToLeft,continuous) { mutableStateOf<Result<ImageBitmap>?>(null) }
            LaunchedEffect(client, manifest, page, pageRevision,doublePage,rightToLeft,continuous) {
                if(continuous)return@LaunchedEffect
                val index = page
                val ready=if(pageRevision==0) (preparedImage?.takeIf{it.key==imageKey} ?: prefetched?.takeIf{it.key==imageKey}) else null
                preparedImage=null
                prefetched=null
                imageResult = if(ready!=null)Result.success(ready.image) else pageSlots.withPermit { request { decodeReaderSpread(client,manifest,index,lastPage,rightToLeft) } }
                pageReady=true
                pageDecoded=imageResult?.isSuccess==true
                if(pageDecoded && System.getenv("NOOIR_COMPOSE_QA_CAPTURE")=="1")
                    println("QA_READER_VISIBLE ${manifest.chapterId} $index $lastPage")
            }
            LaunchedEffect(client,imageKey,pageDecoded,continuous,chapterSwitching){
                if(!continuous && pageDecoded && !chapterSwitching && lastPage+1<manifest.pageCount){
                    val next=readerStep(page,manifest.pageCount,doublePage,1)
                    val end=readerSpreadEnd(next,manifest.pageCount,doublePage)
                    // At most one extra spread, behind the foreground decoder semaphore.
                    val image=pageSlots.withPermit { request{decodeReaderSpread(client,manifest,next,end,rightToLeft)} }.getOrNull()
                    if(image!=null)prefetched=ReaderPreparedImage(ReaderImageKey(manifest,next,end,rightToLeft),image)
                }
            }
            if (manifest.syncConflict != null) Text("Reading-position conflict reported by server. No position is being written.")
            val rendered = imageResult
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if(continuous) {
                    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(manifest){
                        awaitPointerEventScope{
                            while(true){
                                val event=awaitPointerEvent(PointerEventPass.Initial)
                                if(event.type==PointerEventType.Scroll && !event.keyboardModifiers.isCtrlPressed){
                                    val delta=event.changes.firstOrNull()?.scrollDelta?.y?:0f
                                    if(wheelTurn(delta))event.changes.forEach{it.consume()}
                                }
                                if(event.type==PointerEventType.Scroll&&event.keyboardModifiers.isCtrlPressed){
                                    val delta=event.changes.firstOrNull()?.scrollDelta?.y?:0f
                                    if(delta!=0f){
                                        continuousZoom=(continuousZoom+if(delta<0)10 else -10).coerceIn(50,200)
                                        event.changes.forEach{it.consume()}
                                    }
                                }
                            }
                        }
                    }){
                        val viewWidth=maxWidth
                        val imageWidth=minOf(viewWidth,1100.dp)*(continuousZoom/100f)
                        val contentWidth=maxOf(viewWidth,imageWidth)
                        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())){
                            LazyColumn(Modifier.width(contentWidth).fillMaxHeight(),state=scrollState,userScrollEnabled=!saving&&!saveOpen,horizontalAlignment=Alignment.CenterHorizontally) {
                                items(manifest.pageCount,key={it}){index->
                                    ContinuousMangaPage(client,manifest,index,imageWidth){i,ready->if(ready)decodedPages[i]=true else decodedPages.remove(i)}
                                }
                            }
                        }
                    }
                } else when {
                    rendered == null -> CircularProgressIndicator()
                    rendered.isFailure -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Unable to display this page.")
                        Button(onClick = { pageRevision++ }) { Text("Retry page") }
                    }
                    else -> ZoomableMangaImage(rendered.getOrThrow(),"Page " + positionLabel,Modifier.fillMaxSize(),showControls,fitMode)
                }
                if(fullscreen.active&&!showControls){
                    Surface(Modifier.align(Alignment.TopEnd).padding(6.dp),shape=MaterialTheme.shapes.small,
                        color=MaterialTheme.colorScheme.surface.copy(alpha=.82f)){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={controls=true},enabled=!saving){Text("Controls")}
                            TextButton(onClick={fullscreen.exit()},enabled=!saving){Text("Exit · Esc")}
                        }
                    }
                    Surface(Modifier.align(Alignment.BottomCenter).padding(4.dp),
                        shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surface.copy(alpha=.82f)){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={turn(if(rightToLeft)1 else -1)},enabled=!saving&&canNavigate){Text("‹")}
                            Text("$positionLabel / ${manifest.pageCount}",style=MaterialTheme.typography.labelSmall)
                            TextButton(onClick={turn(if(rightToLeft)-1 else 1)},enabled=!saving&&canNavigate){Text("›")}
                        }
                    }
                }
            }
            if(showControls) Box(Modifier.fillMaxWidth()) {
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { turn(-1) }, enabled = !saving && canNavigate) { Text("Previous") }
                    Text("$positionLabel / ${manifest.pageCount}")
                    TextButton(onClick = { turn(1) }, enabled = !saving && canNavigate) { Text("Next") }
                }
                TextButton(onClick = { saveTarget=page;saveOpen = true }, modifier = Modifier.align(Alignment.CenterEnd),
                    enabled = !saving && canSave &&
                    manifest.syncConflict == null && page > (savedPage ?: Int.MAX_VALUE)) { Text("Save position") }
            }
            if(showControls && atomicProgress && manifest.managedRemoteSyncConfigured){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=progressPublisher.enabled,onCheckedChange=progressPublisher::changeOptIn)
                    Text("Sync completed chapters automatically (send-only; this session)",style=MaterialTheme.typography.labelSmall)
                }
                if(progressPublisher.status.isNotBlank())Text(progressPublisher.status,style=MaterialTheme.typography.labelSmall)
                TextButton(onClick={publishConfirm=true},enabled=!publishing && !progressPublisher.active && !saving && !progressBlocked &&
                    manifest.syncConflict==null && savedPage?.let{it in 0 until manifest.pageCount}==true){
                    Text(if(publishing)"Syncing confirmed position…" else "Sync saved progress")
                }
            }
            if(publishConfirm)AlertDialog(onDismissRequest={publishConfirm=false},
                title={Text("Publish saved reading progress?")},
                text={Text("Send the confirmed reading position to the configured KOReader sync service. This is available only in send-only mode. Other devices may overwrite the remote position later.")},
                confirmButton={Button(onClick={
                    publishConfirm=false
                    val expected=savedPage
                    if(expected!=null && !publishing){
                        publishing=true
                        val targetChapter=manifest
                        scope.launch{
                            try{
                                val result=request{client.publishManagedProgress(targetChapter,expected)}.getOrNull()
                                if(chapter.id==targetChapter.chapterId)localStatus=when(result){
                                    "PUBLISHED"->"Saved progress published."
                                    "POLICY_BLOCKED"->"Sync requires send-only (keep local in both directions)."
                                    "NOT_CONFIGURED"->"No sync account configured."
                                    "HASH_UNAVAILABLE"->"Chapter sync hash unavailable. Download may be required."
                                    "LOCAL_CHANGED"->"Saved position changed before sending. Review before syncing."
                                    "LOCAL_CHANGED_AFTER_SEND"->"Remote accepted the earlier position; local position changed. Review before syncing again."
                                    "BUSY"->"Another sync is in progress."
                                    else->"Remote sync not confirmed. Check before retrying."
                                }
                            }finally{publishing=false}
                        }
                    }
                }){Text("Publish")}},
                dismissButton={TextButton(onClick={publishConfirm=false}){Text("Cancel")}})
            if(showControls && localStatus.isNotBlank())Text(localStatus,style=MaterialTheme.typography.labelSmall)
            if(showControls || saveStatus.isNotBlank()) Text(saveStatus.ifBlank { "←/→ · PgUp/PgDn · Space · Home/End · Ctrl+S save · F11 fullscreen · H controls · Esc back" }, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (saveOpen) AlertDialog(onDismissRequest = { saveOpen = false },
                title = { Text("Save reading position?") },
                text = { Text("Save page " + (saveTarget + 1) + " to your local reading service? " + if(atomicProgress)"The verified service refuses stale writes." else "A known later position will not be overwritten. Concurrent writers may still race.") },
                confirmButton = { Button(onClick = {
                    val target = saveTarget
                    saveOpen = false; saving = true; saveStatus = "Checking position…"
                    scope.launchProtected(operations) {
                        try {
                            val saved = if(atomicProgress)progressGate.withLock{
                                val expected=requireNotNull(savedPage)
                                require(!progressBlocked && target>expected)
                                val reply=withContext(Dispatchers.IO){client.advanceManagedPosition(manifest,expected,target)}
                                require(reply.first){"Server progress changed"}
                                reply.second
                            } else withContext(Dispatchers.IO) { client.saveOnlinePosition(manifest, target) }
                            savedPage = saved
                            saveStatus = "Saved page " + (saved + 1)
                            if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") println("QA_POSITION_SAVED")
                        } catch(e: CancellationException) { throw e }
                        catch(e: Exception) { saveStatus = "Save not confirmed. Reopen chapter to check the current position." }
                        finally { saving = false }
                    }
                }) { Text("Save") } },
                dismissButton = { TextButton(onClick = { saveOpen = false }) { Text("Cancel") } })
        }
    }
}

@Composable
private fun MangaNotesDialog(client:SuwayomiClient,id:Int,close:()->Unit) {
    var reviewed by remember(id){mutableStateOf<String?>(null)}
    var draft by remember(id){mutableStateOf("")}
    var ready by remember(id){mutableStateOf(false)}
    var busy by remember(id){mutableStateOf(false)}
    var message by remember(id){mutableStateOf("")}
    var discard by remember(id){mutableStateOf(false)}
    var saveBlocked by remember(id){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val operations=LocalOperations.current
    LaunchedEffect(client,id){
        request{client.mangaNote(id)}.fold({
            reviewed=it;draft=it.orEmpty();ready=true
        },{
            message="Notes could not be loaded safely. Existing chunked or unfamiliar notes are not overwritten."
        })
    }
    fun closeReviewed(){
        if(!busy){if(ready&&draft!=reviewed.orEmpty())discard=true else close()}
    }
    AlertDialog(onDismissRequest={closeReviewed()},title={Text("Manga notes")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Private note stored in the local reading service. Plain text or Markdown source; no rich-text rendering.",style=MaterialTheme.typography.bodySmall)
            if(ready) {
                OutlinedTextField(draft,{if(it.length<=4000)draft=it},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=150.dp,max=300.dp),label={Text("Notes")})
                Text("${draft.length} / 4000",style=MaterialTheme.typography.labelSmall)
            }
            if(!ready&&message.isBlank())CircularProgressIndicator()
            if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
        }},
        confirmButton={Button(enabled=ready&&!busy&&!saveBlocked&&draft!=reviewed.orEmpty()&&draft.length<=4000,onClick={
            val value=draft
            val original=reviewed
            busy=true;message=""
            scope.launchProtected(operations){
                try{
                    val saved=withContext(Dispatchers.IO){client.saveMangaNote(id,original,value)}
                    reviewed=saved;draft=saved;message="Note saved."
                }catch(e:CancellationException){throw e}
                catch(e:Exception){message="Save not confirmed. Your draft is retained here; reopen and review server notes before retrying.";saveBlocked=true}
                finally{busy=false}
            }
        }){Text("Save")}},
        dismissButton={TextButton(enabled=!busy,onClick={closeReviewed()}){Text("Close")}})
    if(discard)AlertDialog(onDismissRequest={discard=false},title={Text("Discard draft?")},
        text={Text("Unsaved changes will be discarded.")},
        confirmButton={TextButton(onClick=close){Text("Discard")}},
        dismissButton={TextButton(onClick={discard=false}){Text("Keep editing")}})
}

@Composable
private fun Details(client: SuwayomiClient, card: SuwayomiMangaCard, backLabel: String = "‹ Library", refreshAllowed: Boolean = false, back: () -> Unit) {
    var state by remember(card.id) { mutableStateOf<Result<SuwayomiManga>?>(null) }
    var opened by remember(card.id) { mutableStateOf<SuwayomiChapter?>(null) }
    var refreshRevision by remember(card.id) { mutableStateOf(0) }
    var reloadRevision by remember(card.id) { mutableStateOf(0) }
    var consumedRefresh by remember(card.id) { mutableStateOf(0) }
    var selectionMode by remember(card.id) { mutableStateOf(false) }
    var selectedIds by remember(card.id) { mutableStateOf(setOf<Int>()) }
    var exportOpen by remember(card.id) { mutableStateOf(false) }
    var readFilter by remember(card.id) { mutableStateOf("All") }
    var downloadFilter by remember(card.id) { mutableStateOf("All") }
    var bookmarkFilter by remember(card.id) { mutableStateOf("All") }
    var chapterSort by remember(card.id) { mutableStateOf("Source order") }
    var descending by remember(card.id) { mutableStateOf(false) }
    var filterOpen by remember(card.id) { mutableStateOf(false) }
    var flagAction by remember(card.id) { mutableStateOf<String?>(null) }
    var actionsOpen by remember(card.id) { mutableStateOf(false) }
    val downloads=LocalSessionDownloads.current
    var refreshError by remember(card.id){mutableStateOf("")}
    var refreshing by remember(card.id){mutableStateOf(false)}
    var downloadStatus by remember(card.id) { mutableStateOf("") }
    var downloading by remember(card.id) { mutableStateOf(false) }
    var membership by remember(card.id) { mutableStateOf<Boolean?>(null) }
    var membershipBusy by remember(card.id) { mutableStateOf(false) }
    var membershipRevision by remember(card.id) { mutableStateOf(0) }
    var membershipStatus by remember(card.id) { mutableStateOf("") }
    var removeConfirm by remember(card.id) { mutableStateOf(false) }
    var categoriesOpen by remember(card.id) { mutableStateOf(false) }
    var categoryOptions by remember(card.id) { mutableStateOf<List<SuwayomiCategory>?>(null) }
    var originalCategories by remember(card.id) { mutableStateOf(emptySet<Int>()) }
    var pickedCategories by remember(card.id) { mutableStateOf(emptySet<Int>()) }
    var categoryError by remember(card.id) { mutableStateOf(false) }
    var detailMenuOpen by remember(card.id) { mutableStateOf(false) }
    var metadataOpen by remember(card.id) { mutableStateOf(false) }
    var notesOpen by remember(card.id) { mutableStateOf(false) }
    var trackingOpen by remember(card.id) { mutableStateOf(false) }
    var migrationOpen by remember(card.id) { mutableStateOf(false) }
    var sourceLinkAction by remember(card.id) { mutableStateOf<String?>(null) }
    val operations = LocalOperations.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(client, card.id, refreshRevision, reloadRevision) {
        refreshing=true;refreshError=""
        try{
            if(refreshRevision>consumedRefresh){
                val fetched=request{client.refreshManga(card.id)}
                consumedRefresh=refreshRevision
                if(fetched.isFailure)refreshError="Source refresh failed. Showing cached chapters if available."
            }
            var loaded=request{client.manga(card.id)}
            if(refreshAllowed && refreshRevision==0 && reloadRevision==0 && loaded.getOrNull()?.chapters?.isEmpty()==true){
                val fetched=request{client.refreshManga(card.id)}
                if(fetched.isSuccess)loaded=request{client.manga(card.id)}
                else refreshError="Source did not return chapters. Try Refresh."
            }
            if(loaded.isSuccess || state?.isSuccess!=true)state=loaded
            else refreshError="Could not reload chapters. Previous list retained."
        }finally{refreshing=false}
    }
    // The backend may remove completed entries immediately. Reload the
    // manga when its queue membership/state changes, never infer completion.
    val queueIdentity=downloads.status?.queue?.filter{it.mangaId==card.id}?.map{it.chapterId to it.state}
    val downloadRevision=downloads.revisionFor(card.id)
    LaunchedEffect(card.id,downloadRevision){if(downloadRevision>0)reloadRevision++}
    var previousQueueIdentity by remember(card.id){mutableStateOf<List<Pair<Int,String>>?>(null)}
    LaunchedEffect(card.id,queueIdentity){
        val previous=previousQueueIdentity
        previousQueueIdentity=queueIdentity
        if(previous!=null && queueIdentity!=null && previous!=queueIdentity)reloadRevision++
    }
    LaunchedEffect(client, card.id, membershipRevision, reloadRevision) {
        membership = null
        val result = request { client.mangaInLibrary(card.id) }
        membership = result.getOrNull()
        if (result.isFailure && membershipStatus.isBlank()) membershipStatus = "Library status unavailable. Reload to retry."
    }
    fun changeMembership(target: Boolean) {
        membershipBusy = true
        membershipStatus = ""
        scope.launchProtected(operations) {
            try {
                withContext(Dispatchers.IO) {
                    client.setMangaInLibrary(card.id, target)
                    check(client.mangaInLibrary(card.id) == target)
                }
                membershipStatus = if (target) "Added to library." else "Removed from library."
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { membershipStatus = "Library change not confirmed. Reload before retrying." }
            finally { membership = null; membershipRevision++; membershipBusy = false }
        }
    }
    val chapter = opened
    if (chapter != null) {
        Reader(client, card, chapter) { opened = null; reloadRevision++ }
        return
    }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = back, enabled = !downloading && !membershipBusy) { Text(backLabel) }
            Spacer(Modifier.weight(1f))
            val current = membership
            TextButton(onClick = { if (current == true) removeConfirm = true else if (current == false) changeMembership(true) },
                enabled = current != null && !membershipBusy && !downloading) {
                Text(when (current) { true -> "♥ In library"; false -> "♡ Add to library"; null -> "Library status unavailable" })
            }
            Box {
                TextButton(onClick = { detailMenuOpen = true }, enabled = !membershipBusy && !downloading) { Text("More ⋮") }
                DropdownMenu(expanded = detailMenuOpen, onDismissRequest = { detailMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("Refresh") }, enabled = state != null, onClick = { detailMenuOpen = false; refreshRevision++ })
                    DropdownMenuItem(text = { Text("Reload details") }, onClick = { detailMenuOpen = false; membershipStatus = ""; membershipRevision++; reloadRevision++ })
                    DropdownMenuItem(text = { Text("Edit categories") }, enabled = current == true, onClick = { detailMenuOpen = false; categoriesOpen = true })
                    DropdownMenuItem(text = { Text("Copy to another source") }, enabled = current == true, onClick = { detailMenuOpen = false; migrationOpen = true })
                    DropdownMenuItem(text = { Text("Tracking") }, enabled = current == true, onClick = { detailMenuOpen = false; trackingOpen = true })
                    DropdownMenuItem(text = { Text("Manga notes") }, enabled = current == true, onClick = { detailMenuOpen = false; notesOpen = true })
                    DropdownMenuItem(text = { Text("Full manga details") }, enabled = state?.isSuccess == true, onClick = { detailMenuOpen = false; metadataOpen = true })
                    DropdownMenuItem(text = { Text("Open source in browser") }, enabled = state?.getOrNull()?.realUrl != null, onClick = { detailMenuOpen = false; sourceLinkAction = "Open" })
                    DropdownMenuItem(text = { Text("Share / copy source link") }, enabled = state?.getOrNull()?.realUrl != null, onClick = { detailMenuOpen = false; sourceLinkAction = "Copy" })
                }
            }
        }
        if (notesOpen) MangaNotesDialog(client,card.id){notesOpen=false}
        if (trackingOpen) MangaTrackingDialog(client,card.id,state?.getOrNull()?.title?:card.title){trackingOpen=false}
        if (migrationOpen) MangaCopyDialog(client,card.id,state?.getOrNull()?.title?:card.title){migrationOpen=false;reloadRevision++}
        if (metadataOpen) {
            val detail = state?.getOrNull()
            AlertDialog(onDismissRequest = { metadataOpen = false }, title = { Text(detail?.title ?: card.title) },
                text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (detail != null) {
                        Text(listOfNotNull(detail.status, detail.sourceName).joinToString(" · "))
                        if (detail.genres.isNotEmpty()) Text(detail.genres.joinToString(" · "))
                        Text(detail.description.orEmpty().ifBlank { "No description available." })
                        detail.chaptersAgeSeconds?.let { Text("Chapters last checked ${it / 86400} days ago", style = MaterialTheme.typography.bodySmall) }
                        detail.updateStrategy?.let { Text("Source update strategy: " + it.replace('_', ' '), style = MaterialTheme.typography.bodySmall) }
                    }
                } }, confirmButton = { TextButton(onClick = { metadataOpen = false }) { Text("Close") } })
        }
        val linkAction = sourceLinkAction
        if (linkAction != null) {
            val link = state?.getOrNull()?.realUrl
            AlertDialog(onDismissRequest = { sourceLinkAction = null }, title = { Text(if (linkAction == "Open") "Open source in system browser?" else "Copy source link?") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(link.orEmpty(), maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Text(if (linkAction == "Open") "This opens your external browser. Backend login cookies are not shared." else "Review the URL before sharing. Source links may include private information.")
                } },
                confirmButton = { Button(enabled = link != null, onClick = {
                    sourceLinkAction = null
                    if (link != null) {
                        try {
                            if (linkAction == "Open") {
                                val desktop = java.awt.Desktop.getDesktop()
                                check(desktop.isSupported(java.awt.Desktop.Action.BROWSE))
                                desktop.browse(java.net.URI(link))
                            } else {
                                java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(link), null)
                                membershipStatus = "Source link copied."
                            }
                        } catch (e: Exception) { membershipStatus = "Source link action unavailable on this desktop." }
                    }
                }) { Text(if (linkAction == "Open") "Open browser" else "Copy link") } },
                dismissButton = { TextButton(onClick = { sourceLinkAction = null }) { Text("Cancel") } })
        }
        if (categoriesOpen) {
            LaunchedEffect(card.id) {
                categoryOptions = null; categoryError = false
                val result = request { client.categories().filter { it.id > 0 } to client.mangaCategoryIds(card.id).filter { it > 0 }.toSet() }
                result.fold({ (options, ids) ->
                    if (ids.all { id -> options.any { it.id == id } }) {
                        categoryOptions = options; originalCategories = ids; pickedCategories = ids
                    } else categoryError = true
                }, { categoryError = true })
            }
            AlertDialog(onDismissRequest = { categoriesOpen = false }, title = { Text("Edit categories") },
                text = {
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        val options = categoryOptions
                        if (categoryError) Text("Categories unavailable or changed. Close and reopen to review.")
                        else if (options == null) CircularProgressIndicator()
                        else {
                            if (options.isEmpty()) Text("No custom categories available.")
                            Text("No custom selection uses the default category.")
                            options.forEach { category ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = category.id in pickedCategories, onCheckedChange = { checked ->
                                        pickedCategories = if (checked) pickedCategories + category.id else pickedCategories - category.id
                                    })
                                    Text(category.name)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(enabled = categoryOptions != null && !categoryError && !membershipBusy, onClick = {
                        val reviewed = originalCategories; val selected = pickedCategories
                        categoriesOpen = false; membershipBusy = true; membershipStatus = ""
                        scope.launchProtected(operations) {
                            try {
                                withContext(Dispatchers.IO) { client.setMangaCategories(card.id, reviewed, selected) }
                                membershipStatus = "Categories saved."
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { membershipStatus = "Category change not confirmed. Reopen to review." }
                            finally { membershipBusy = false; reloadRevision++ }
                        }
                    }) { Text("Save") }
                }, dismissButton = { TextButton(onClick = { categoriesOpen = false }) { Text("Cancel") } })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Cover(client, card, Modifier.width(128.dp).height(184.dp),refreshRevision+reloadRevision)
            Column(Modifier.weight(1f)) {
                Text(state?.getOrNull()?.title ?: card.title, style = MaterialTheme.typography.headlineMedium)
                Text(state?.getOrNull()?.author ?: card.author.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                val detail = state?.getOrNull()
                val sourceStatus = listOfNotNull(detail?.status?.replace('_', ' '), detail?.sourceName).joinToString(" · ")
                if (sourceStatus.isNotBlank()) Text(sourceStatus, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!detail?.genres.isNullOrEmpty()) Text(detail!!.genres.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text((detail?.description ?: card.description).orEmpty(), maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (membershipStatus.isNotBlank()) Text(membershipStatus, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (removeConfirm) AlertDialog(onDismissRequest = { removeConfirm = false }, title = { Text("Remove from library?") },
            text = { Text("Remove this title from the library? No explicit download or progress deletion will be requested.") },
            confirmButton = { Button(onClick = { removeConfirm = false; changeMembership(false) }, enabled = !membershipBusy) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removeConfirm = false }) { Text("Cancel") } })
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Chapters", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if(selectionMode) Box {
                TextButton(onClick={actionsOpen=true},enabled=selectedIds.isNotEmpty() && !downloading){Text("Chapter actions")}
                DropdownMenu(actionsOpen,onDismissRequest={actionsOpen=false}){
                    listOf("Mark read","Mark unread","Bookmark","Remove bookmark").forEach{action->
                        DropdownMenuItem(text={Text(action)},onClick={actionsOpen=false;flagAction=action})
                    }
                }
            }
            TextButton(onClick = { filterOpen = true }, enabled = state?.isSuccess == true && !downloading) { Text("Filter / sort") }
            TextButton(onClick = { refreshRevision++ }, enabled = !refreshing && !downloading) { Text("Refresh") }
        }
        if(refreshing)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(refreshError.isNotBlank())Text(refreshError,color=MaterialTheme.colorScheme.error)
        val result = state
        if (result == null) CircularProgressIndicator()
        else if (result.isFailure) {Text("Unable to load chapters. Check source and reading service logs.", color = MaterialTheme.colorScheme.error);TextButton(onClick={reloadRevision++}){Text("Retry cached chapters")}}
        else {
            val chapters = result.getOrThrow().chapters
            val visible = remember(chapters,readFilter,downloadFilter,bookmarkFilter,chapterSort,descending) {
                val filtered = chapters.filter {
                    (readFilter=="All" || (readFilter=="Read" && it.read==true) || (readFilter=="Unread" && it.read==false)) &&
                    (downloadFilter=="All" || (downloadFilter=="Downloaded" && it.downloaded) || (downloadFilter=="Not downloaded" && !it.downloaded)) &&
                    (bookmarkFilter=="All" || (bookmarkFilter=="Bookmarked" && it.bookmarked==true) || (bookmarkFilter=="Not bookmarked" && it.bookmarked==false))
                }
                val sorted = when(chapterSort) {
                    "Chapter number" -> filtered.sortedWith(compareBy<SuwayomiChapter>{it.chapterNumber}.thenBy{it.sourceOrder})
                    "Upload date" -> filtered.sortedWith(compareBy<SuwayomiChapter>{it.uploadDate ?: 0L}.thenBy{it.sourceOrder})
                    else -> filtered
                }
                if(descending) sorted.reversed() else sorted
            }
            if(filterOpen) AlertDialog(onDismissRequest={filterOpen=false},title={Text("Chapter filters and sorting")},
                text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text("Reading status")
                    ExportChoice(readFilter,listOf("All","Unread","Read"),true){readFilter=it;selectedIds=emptySet()}
                    Text("Download status")
                    ExportChoice(downloadFilter,listOf("All","Downloaded","Not downloaded"),true){downloadFilter=it;selectedIds=emptySet()}
                    Text("Bookmarks")
                    ExportChoice(bookmarkFilter,listOf("All","Bookmarked","Not bookmarked"),true){bookmarkFilter=it;selectedIds=emptySet()}
                    TextButton(onClick={readFilter="All";downloadFilter="All";bookmarkFilter="All";selectedIds=emptySet()}){Text("Clear filters")}
                    Text("Sort by")
                    ExportChoice(chapterSort,listOf("Source order","Chapter number","Upload date"),true){chapterSort=it;selectedIds=emptySet()}
                    ConversionToggle("Reverse order",descending,true){descending=it;selectedIds=emptySet()}
                    Text("Changing filters or sorting clears chapter selection.",style=MaterialTheme.typography.bodySmall)
                }},confirmButton={TextButton(onClick={filterOpen=false}){Text("Done")}})
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if(readFilter=="All" && downloadFilter=="All" && bookmarkFilter=="All") "${chapters.size} chapters" else "${visible.size} / ${chapters.size} chapters", Modifier.weight(1f))
                val next = chapters.firstOrNull { it.id == result.getOrThrow().firstUnreadId }
                if (!selectionMode && next != null) TextButton(onClick = { opened = next }) { Text("Continue reading") }
                TextButton(onClick = { selectionMode = !selectionMode; selectedIds = emptySet() }, enabled = !downloading) {
                    Text(if (selectionMode) "Cancel selection" else "Select chapters")
                }
                if (selectionMode) {
                    Text("${selectedIds.size} selected")
                    TextButton(onClick={selectedIds=visible.take(500).map{it.id}.toSet()},enabled=!downloading){Text(if(visible.size>500) "Select first 500" else "Select all")}
                    TextButton(onClick={downloads.enqueue(card.id,visible.filter{it.id in selectedIds && !it.downloaded}.map{it.id});selectedIds=emptySet();selectionMode=false},enabled=!downloading && visible.any{it.id in selectedIds && !it.downloaded}){Text("Download in background")}
                    TextButton(onClick = { exportOpen = true }, enabled = selectedIds.isNotEmpty() && !downloading) { Text("Export") }
                }
            }
            if (exportOpen) ComposeExport(client, card, visible.filter { it.id in selectedIds }) { exportOpen = false }
            val action=flagAction
            if(action!=null) AlertDialog(onDismissRequest={flagAction=null},title={Text(action+"?")},
                text={Text("Apply to "+selectedIds.size+" selected chapters? Existing page positions and downloaded files are retained. Marking read may sync to connected readers.")},
                confirmButton={Button(onClick={
                    val ids=visible.filter{it.id in selectedIds}.map{it.id}
                    flagAction=null;downloading=true
                    scope.launchProtected(operations){
                        try {
                            withContext(Dispatchers.IO){
                                when(action){
                                    "Mark read"->client.updateChapterFlags(card.id,ids,read=true)
                                    "Mark unread"->client.updateChapterFlags(card.id,ids,read=false)
                                    "Bookmark"->client.updateChapterFlags(card.id,ids,bookmarked=true)
                                    else->client.updateChapterFlags(card.id,ids,bookmarked=false)
                                }
                            }
                            downloadStatus="Updated "+ids.size+" chapters."
                        }catch(e:CancellationException){throw e}
                        catch(e:Exception){downloadStatus="Chapter changes not fully confirmed. Reload before retrying."}
                        finally{selectedIds=emptySet();selectionMode=false;reloadRevision++;downloading=false}
                    }
                }){Text("Apply")}},dismissButton={TextButton(onClick={flagAction=null}){Text("Cancel")}})
            if(downloadStatus.isNotBlank()) Text(downloadStatus,style=MaterialTheme.typography.bodySmall)
            if(downloads.message.isNotBlank())Text(downloads.message,style=MaterialTheme.typography.bodySmall)
            if(downloads.status?.state=="STOPPED" && downloads.status?.queue?.any{it.mangaId==card.id&&it.state=="QUEUED"}==true)
                OutlinedButton(onClick={downloads.resume()}){Text("Resume downloads")}
            if(downloads.error.isNotBlank())Text(downloads.error,color=MaterialTheme.colorScheme.error)
            if (visible.isEmpty()) Text("No chapters match this filter.")
            LazyColumn(Modifier.weight(1f)) {
                items(visible, key = { it.id }) { chapter ->
                    val queued=downloads.row(chapter.id)
                    ListItem(headlineContent = { Text(chapter.name) },
                        supportingContent = { Text(listOfNotNull(if (chapter.downloaded) "Downloaded" else if(chapter.id in downloads.pending)"Requesting download…" else queued?.let(downloads::label)?:"Online",
                            chapter.read?.let { if (it) "Read" else "Unread" }, if(chapter.bookmarked==true) "Bookmarked" else null, chapter.lastPageRead?.takeIf { it > 0 }?.let { "Saved page " + (it + 1) }).joinToString(" · ")) },
                        leadingContent = if (selectionMode) {
                            { Checkbox(checked = chapter.id in selectedIds, onCheckedChange = { checked ->
                                if (checked && selectedIds.size < 500) selectedIds = selectedIds + chapter.id
                                if (!checked) selectedIds = selectedIds - chapter.id
                            }, enabled = !downloading && (chapter.id in selectedIds || selectedIds.size < 500)) }
                        } else null,
                        trailingContent = { Row {
                            if(!selectionMode && !chapter.downloaded) TextButton(onClick={downloads.enqueue(card.id,listOf(chapter.id))},enabled=!downloading&&chapter.id !in downloads.pending&&(queued==null||queued.state=="ERROR")){Text(if(queued?.state=="ERROR")"Retry" else "Download")}
                            TextButton(onClick = { opened = chapter }, enabled = !selectionMode && !downloading) { Text("Read") }
                        } })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun Library(client: SuwayomiClient) {
    var page by remember { mutableStateOf<SuwayomiLibraryPage?>(null) }
    var selected by remember { mutableStateOf<SuwayomiMangaCard?>(null) }
    var error by remember { mutableStateOf(false) }
    var offset by remember { mutableStateOf(0) }
    var revision by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    var submittedSearch by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("Library order") }
    var unreadOnly by remember { mutableStateOf(false) }
    var allResults by remember { mutableStateOf<Result<List<SuwayomiMangaCard>>?>(null) }
    var categories by remember { mutableStateOf<List<SuwayomiCategory>>(emptyList()) }
    var categoryId by remember { mutableStateOf<Int?>(null) }
    var categoryError by remember { mutableStateOf(false) }
    var manageCategories by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<SuwayomiCategory?>(null) }
    var policyCategory by remember { mutableStateOf<SuwayomiCategory?>(null) }
    var deleteCategoryTarget by remember { mutableStateOf<SuwayomiCategory?>(null) }
    var categoryName by remember { mutableStateOf("") }
    var categoryBusy by remember { mutableStateOf(false) }
    var categoryMessage by remember { mutableStateOf("") }
    val categoryOperations=LocalOperations.current
    val categoryScope=rememberCoroutineScope()
    val displayStore=remember { LibraryDisplayStore() }
    var display by remember { mutableStateOf(LibraryDisplayPreferences()) }
    var displayReady by remember { mutableStateOf(false) }
    var displayBusy by remember { mutableStateOf(false) }
    var displayOpen by remember { mutableStateOf(false) }
    var displayError by remember { mutableStateOf("") }
    LaunchedEffect(displayStore) {
        val result=request { displayStore.load() }
        display=result.getOrDefault(LibraryDisplayPreferences())
        if(result.isFailure)displayError="Saved display preferences are invalid; original retained."
        displayReady=true
    }
    fun changeDisplay(next:LibraryDisplayPreferences) {
        displayBusy=true;displayError=""
        categoryScope.launchProtected(categoryOperations) {
            try { withContext(Dispatchers.IO){displayStore.save(next)};display=next }
            catch(e:CancellationException){throw e}
            catch(e:Exception){displayError="Display preferences not saved. Original retained."}
            finally{displayBusy=false}
        }
    }
    LaunchedEffect(client, revision) {
        request { client.categories() }.fold({ values ->
            categories = values; categoryError = false
            if (categoryId != null && values.none { it.id == categoryId }) { categoryId = null; offset = 0 }
        }, { categoryError = true })
    }
    LaunchedEffect(client, offset, revision, categoryId) {
        page = null
        error = false
        request { client.library(offset, 100, categoryId) }.fold({ page = it }, { error = true })
    }
    LaunchedEffect(client,categoryId,revision,submittedSearch) {
        allResults=null
        if(submittedSearch.isNotBlank()){
            val matches=linkedMapOf<Int,SuwayomiMangaCard>()
            var next=0
            var failure:Throwable?=null
            while(true){
                val fetched=request{client.library(next,100,categoryId)}
                val batch=fetched.getOrNull()
                if(batch==null){failure=fetched.exceptionOrNull()?:IllegalStateException("Library search failed");break}
                batch.mangas.filter{it.title.contains(submittedSearch,true)||it.author?.contains(submittedSearch,true)==true}
                    .forEach{matches[it.id]=it}
                next+=batch.mangas.size
                if(next>=batch.totalCount)break
                if(batch.mangas.isEmpty()||next>=5000){failure=IllegalStateException("Library search limit reached");break}
            }
            allResults=if(failure==null)Result.success(matches.values.toList()) else Result.failure(failure)
        }
    }
    val card = selected
    if (card != null) Details(client, card) { selected = null; revision++ }
    else Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("Library", style = MaterialTheme.typography.headlineMedium,modifier=Modifier.weight(1f))
            TextButton(enabled=displayReady&&!displayBusy,onClick={displayOpen=true}){Text("Display")}
            TextButton(onClick={editingCategory=null;categoryName="";categoryMessage="";manageCategories=true},
                enabled=!categoryError&&!categoryBusy){Text("Manage categories")}
        }
        if(displayOpen) AlertDialog(
            onDismissRequest={if(!displayBusy)displayOpen=false},title={Text("Library display")},
            text={Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                LibraryLayout.entries.forEach { layout ->
                    Row(verticalAlignment=Alignment.CenterVertically){
                        RadioButton(selected=display.layout==layout,onClick={changeDisplay(display.copy(layout=layout))},enabled=!displayBusy)
                        Text(layout.label)
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=display.unreadBadges,onCheckedChange={changeDisplay(display.copy(unreadBadges=it))},enabled=!displayBusy)
                    Text("Show unread badges")
                }
                if(displayError.isNotBlank())Text(displayError,color=MaterialTheme.colorScheme.error)
            }},
            confirmButton={TextButton(enabled=!displayBusy,onClick={displayOpen=false}){Text("Close")}})
        policyCategory?.let{target->
            CategoryPolicyDialog(client,target){policyCategory=null;manageCategories=true;revision++}
        }
        deleteCategoryTarget?.let{target->
            DeleteEmptyCategoryDialog(client,target){deleted->
                deleteCategoryTarget=null;manageCategories=true;revision++
                if(deleted){editingCategory=null;categoryName="";categoryMessage="Empty category deleted."}
            }
        }
        if(manageCategories) AlertDialog(
            onDismissRequest={if(!categoryBusy)manageCategories=false},
            title={Text("Manage categories")},
            text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Create, rename or reorder categories without changing manga membership.")
                val custom=categories.filter{it.id>0}
                fun move(category:SuwayomiCategory,position:Int) {
                    val reviewed=categories.toList()
                    categoryBusy=true;categoryMessage=""
                    categoryScope.launchProtected(categoryOperations) {
                        try {
                            categories=withContext(Dispatchers.IO){client.moveCategory(reviewed,category.id,position)}
                            editingCategory=null;categoryName="";categoryMessage="Category order saved."
                        } catch(e:CancellationException){throw e}
                        catch(e:Exception){categoryMessage="Category order not confirmed. Reload and review before retrying."}
                        finally{categoryBusy=false;revision++}
                    }
                }
                custom.forEachIndexed { index,category ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(category.name,modifier=Modifier.weight(1f))
                        TextButton(enabled=!categoryBusy&&index>0,onClick={move(category,index)}){Text("Up")}
                        TextButton(enabled=!categoryBusy&&index<custom.lastIndex,onClick={move(category,index+2)}){Text("Down")}
                        TextButton(enabled=!categoryBusy,onClick={editingCategory=category;categoryName=category.name;categoryMessage=""}){Text("Rename")}
                        TextButton(enabled=!categoryBusy,onClick={manageCategories=false;policyCategory=category}){Text("Policy")}
                        TextButton(enabled=!categoryBusy,onClick={manageCategories=false;deleteCategoryTarget=category}){Text("Delete")}
                    }
                }
                if(editingCategory!=null) TextButton(enabled=!categoryBusy,onClick={editingCategory=null;categoryName="";categoryMessage=""}){Text("Create new instead")}
                OutlinedTextField(categoryName,{categoryName=it.take(100)},enabled=!categoryBusy,singleLine=true,
                    label={Text(if(editingCategory==null)"New category name" else "Rename category")})
                if(categoryMessage.isNotBlank()) Text(categoryMessage,style=MaterialTheme.typography.bodySmall)
            }},
            confirmButton={Button(enabled=!categoryBusy&&categoryName.isNotBlank(),onClick={
                val target=editingCategory
                val name=categoryName.trim()
                categoryBusy=true;categoryMessage=""
                categoryScope.launchProtected(categoryOperations) {
                    try {
                        withContext(Dispatchers.IO) {
                            if(target==null)client.createCategory(name) else client.renameCategory(target,name)
                        }
                        editingCategory=null;categoryName="";categoryMessage="Category saved."
                    } catch(e:CancellationException){throw e}
                    catch(e:Exception){categoryMessage="Category change not confirmed. Reload and review before retrying."}
                    finally{categoryBusy=false;revision++}
                }
            }){Text(if(editingCategory==null)"Create" else "Save name")}},
            dismissButton={TextButton(enabled=!categoryBusy,onClick={manageCategories=false}){Text("Close")}})
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(search, { search = it.take(200);if(it.isBlank())submittedSearch="" }, label = { Text("Search library title or author") }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick={submittedSearch=search.trim();offset=0;revision++},enabled=search.isNotBlank()){Text("Search all")}
            if(submittedSearch.isNotBlank())TextButton(onClick={search="";submittedSearch=""}){Text("Clear")}
            OutlinedButton(onClick = { revision++ }) { Text("Refresh") }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = categoryId == null, onClick = { categoryId = null; offset = 0 }, label = { Text("All") })
            categories.forEach { category ->
                FilterChip(selected = categoryId == category.id, onClick = { categoryId = category.id; offset = 0 }, label = { Text(category.name) })
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            ExportChoice(sort,listOf("Library order","Title A–Z","Title Z–A","Most unread"),true){sort=it}
            FilterChip(selected=unreadOnly,onClick={unreadOnly=!unreadOnly},label={Text("Unread only")})
            if(submittedSearch.isBlank())Text("Sort/filter current page",style=MaterialTheme.typography.labelSmall)
        }
        if (categoryError) Text("Categories unavailable; refresh to retry.", style = MaterialTheme.typography.labelSmall)
        val current = page
        when {
            error -> {
                Text("Can't connect to your local Suwayomi. Start it in the existing desktop preview, then refresh.", color = MaterialTheme.colorScheme.error)
                Button(onClick = { revision++ }) { Text("Retry") }
            }
            current == null || (submittedSearch.isNotBlank()&&allResults==null) -> CircularProgressIndicator()
            submittedSearch.isNotBlank()&&allResults?.isFailure==true -> {
                Text("Could not finish library search (maximum 5,000 titles). Try a category or refresh.",color=MaterialTheme.colorScheme.error)
                Button(onClick={revision++}){Text("Retry")}
            }
            else -> {
                Text("${current.totalCount} library titles")
                val sourceCards=if(submittedSearch.isNotBlank())allResults?.getOrNull().orEmpty() else current.mangas
                val filtered=sourceCards.filter{!unreadOnly||(it.unreadCount?:0)>0}
                val cards=when(sort){
                    "Title A–Z"->filtered.sortedWith(compareBy<SuwayomiMangaCard>{it.title.lowercase()}.thenBy{it.id})
                    "Title Z–A"->filtered.sortedWith(compareByDescending<SuwayomiMangaCard>{it.title.lowercase()}.thenBy{it.id})
                    "Most unread"->filtered.sortedWith(compareByDescending<SuwayomiMangaCard>{it.unreadCount?:0}.thenBy{it.title.lowercase()})
                    else->filtered
                }
                if(submittedSearch.isNotBlank())Text("${cards.size} matching titles")
                if (cards.isEmpty()) Text("No matching titles")
                if(display.layout==LibraryLayout.LIST) {
                    LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        items(cards,key={it.id}){item ->
                            Card(onClick={selected=item}){
                                Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                    Cover(client,item,Modifier.width(56.dp).height(80.dp))
                                    Column(Modifier.weight(1f)){
                                        Text(item.title,maxLines=2,overflow=TextOverflow.Ellipsis)
                                        item.author?.takeIf{it.isNotBlank()}?.let{Text(it,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)}
                                    }
                                    item.unreadCount?.takeIf{display.unreadBadges&&it>0}?.let{Text(it.toString(),style=MaterialTheme.typography.labelMedium)}
                                }
                            }
                        }
                    }
                } else
                LazyVerticalGrid(GridCells.Adaptive(display.layout.width.dp), modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(cards, key = { it.id }) { item ->
                        Card(onClick = { selected = item }) {
                            Box(Modifier.fillMaxWidth().aspectRatio(0.70f)) {
                                Cover(client, item, Modifier.fillMaxSize())
                                item.unreadCount?.takeIf { display.unreadBadges && it > 0 }?.let { count ->
                                    Surface(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                                        Text(count.toString(), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            Text(item.title, Modifier.padding(10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if(submittedSearch.isBlank())Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { offset = maxOf(0, offset - 100) }, enabled = offset > 0) { Text("Previous") }
                    Text("Page ${offset / 100 + 1}")
                    TextButton(onClick = { offset += 100 }, enabled = offset + 100 < current.totalCount) { Text("Next") }
                }
            }
        }
    }
}

private data class BrowseRequest(val mode: SuwayomiBrowseMode, val page: Int = 1, val term: String? = null)

@Composable
private fun SourceBrowser(client: SuwayomiClient, source: SuwayomiSource, back: () -> Unit) {
    var search by remember(source.id) { mutableStateOf("") }
    var query by remember(source.id) { mutableStateOf(BrowseRequest(SuwayomiBrowseMode.POPULAR)) }
    var revision by remember(source.id) { mutableStateOf(0) }
    var result by remember(source.id, query, revision) { mutableStateOf<Result<SuwayomiBrowsePage>?>(null) }
    var selected by remember(source.id) { mutableStateOf<SuwayomiMangaCard?>(null) }
    LaunchedEffect(client, source.id, query, revision) {
        val q = query
        result = request { client.browse(source.id, q.mode, q.page, q.term) }
    }
    val manga = selected
    if (manga != null) {
        Details(client, manga, backLabel = "‹ Browse", refreshAllowed = true) { selected = null; revision++ }
        return
    }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        TextButton(onClick = back) { Text("‹ Sources") }
        Text(source.displayName, style = MaterialTheme.typography.headlineMedium)
        if (source.contentWarning.isNotBlank()) Text(source.contentWarning, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = query.mode == SuwayomiBrowseMode.POPULAR,
                onClick = { query = BrowseRequest(SuwayomiBrowseMode.POPULAR) }, label = { Text("Popular") })
            if (source.supportsLatest) FilterChip(selected = query.mode == SuwayomiBrowseMode.LATEST,
                onClick = { query = BrowseRequest(SuwayomiBrowseMode.LATEST) }, label = { Text("Latest") })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(search, { search = it.take(200) }, label = { Text("Search this source") }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = { query = BrowseRequest(SuwayomiBrowseMode.SEARCH, term = search.trim()); revision++ },
                enabled = search.isNotBlank() && search.none { it.code < 32 }) { Text("Search") }
        }
        Spacer(Modifier.height(12.dp))
        val current = result
        when {
            current == null -> CircularProgressIndicator()
            current.isFailure -> {
                Text("Could not load this source. Check extension compatibility and network access.", color = MaterialTheme.colorScheme.error)
                Button(onClick = { revision++ }) { Text("Retry") }
            }
            else -> {
                val page = current.getOrThrow()
                if (page.mangas.isEmpty()) Text("No titles found")
                LazyVerticalGrid(GridCells.Adaptive(150.dp), modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(page.mangas.distinctBy { it.id }, key = { it.id }) { item ->
                        Card(onClick = { selected = item }) {
                            Cover(client, item, Modifier.fillMaxWidth().aspectRatio(0.70f))
                            Text(item.title, Modifier.padding(10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (item.inLibrary) Text("In library", Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { query = query.copy(page = query.page - 1) }, enabled = query.page > 1) { Text("Previous") }
                    Text("Page ${page.page}")
                    TextButton(onClick = { query = query.copy(page = query.page + 1) }, enabled = page.hasNextPage && query.page < 10_000) { Text("Next") }
                }
            }
        }
    }
}


@Composable
private fun GlobalMangaSearch(client:SuwayomiClient,back:()->Unit){
    var query by remember{mutableStateOf("")}
    var submitted by remember{mutableStateOf("")}
    var revision by remember{mutableIntStateOf(0)}
    var loading by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var total by remember{mutableIntStateOf(0)}
    var completed by remember{mutableIntStateOf(0)}
    var selected by remember{mutableStateOf<SuwayomiMangaCard?>(null)}
    var results by remember{mutableStateOf<List<Pair<SuwayomiSource,Result<SuwayomiBrowsePage>>>>(emptyList())}
    var sourceBrowser by remember{mutableStateOf<SuwayomiSource?>(null)}
    LaunchedEffect(client,submitted,revision){
        if(submitted.isBlank())return@LaunchedEffect
        loading=true;error="";total=0;completed=0;results=emptyList()
        try{
            val sources=request{
                val all=mutableListOf<SuwayomiSource>()
                var offset=0
                do{
                    val page=client.sources(offset,100)
                    all.addAll(page.sources)
                    offset+=page.sources.size
                    if(page.sources.isEmpty() || offset>=page.totalCount)break
                    require(offset<2000){"Too many sources for one search"}
                }while(true)
                all.distinctBy{it.id}
            }.getOrThrow()
            total=sources.size
            val slots=Semaphore(3)
            kotlinx.coroutines.coroutineScope{
                sources.forEach{source->launch{
                    val outcome=slots.withPermit{request{client.browse(source.id,SuwayomiBrowseMode.SEARCH,1,submitted)}}
                    results=results+(source to outcome)
                    completed++
                }}
            }
        }catch(e:CancellationException){throw e}
        catch(e:Exception){error="Could not load installed sources. Reload and retry."}
        finally{loading=false}
    }
    selected?.let{Details(client,it,backLabel="‹ Global search",refreshAllowed=true){selected=null};return}
    sourceBrowser?.let{SourceBrowser(client,it){sourceBrowser=null};return}
    Column(Modifier.fillMaxSize().padding(24.dp)){
        TextButton(onClick=back){Text("‹ Sources")}
        Text("Global manga search",style=MaterialTheme.typography.headlineMedium)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            OutlinedTextField(query,{query=it.take(200)},label={Text("Search all installed sources")},singleLine=true,modifier=Modifier.weight(1f))
            Button(enabled=query.isNotBlank()&&query.none{it.code<32},onClick={submitted=query.trim();revision++}){Text("Search")}
            if(loading)TextButton(onClick={submitted="";revision++;loading=false}){Text("Cancel")}
        }
        if(loading){LinearProgressIndicator(Modifier.fillMaxWidth());Text("Searched "+completed+" / "+total+" sources")}
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.weight(1f)){
            results.forEach{(source,result)->
                item(key="source:"+source.id){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(source.displayName,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                        TextButton(onClick={sourceBrowser=source}){Text("Browse source")}
                    }
                    if(result.isFailure)Text("Search failed for this source.",color=MaterialTheme.colorScheme.error)
                    else if(result.getOrNull()?.mangas.isNullOrEmpty())Text("No results")
                }
                items(result.getOrNull()?.mangas.orEmpty().distinctBy{it.id},key={"manga:"+source.id+":"+it.id}){card->
                    ListItem(headlineContent={Text(card.title)},leadingContent={Cover(client,card,Modifier.width(48.dp).height(68.dp))},
                        supportingContent={Text(if(card.inLibrary)"In library" else source.displayName)},
                        trailingContent={TextButton(onClick={selected=card}){Text("Open")}})
                }
            }
        }
    }
}

@Composable
private fun Sources(client: SuwayomiClient) {
    var result by remember { mutableStateOf<Result<SuwayomiSourcePage>?>(null) }
    var revision by remember { mutableStateOf(0) }
    var offset by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<SuwayomiSource?>(null) }
    var extensionsOpen by remember { mutableStateOf(false) }
    var globalOpen by remember{mutableStateOf(false)}
    if(globalOpen){GlobalMangaSearch(client){globalOpen=false};return}
    if (extensionsOpen) {
        ComposeExtensions { extensionsOpen = false; revision++ }
        return
    }
    LaunchedEffect(client, revision, offset) { result = null; result = request { client.sources(offset, 100) } }
    val source = selected
    if (source != null) {
        SourceBrowser(client, source) { selected = null }
        return
    }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("Browse", style = MaterialTheme.typography.headlineMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Installed sources", Modifier.weight(1f))
            TextButton(onClick={globalOpen=true}){Text("Global search")}
            TextButton(onClick = { extensionsOpen = true }) { Text("Extensions") }
            TextButton(onClick = { revision++ }) { Text("Reload") }
        }
        val current = result
        when {
            current == null -> CircularProgressIndicator()
            current.isFailure -> Text("Local server unavailable.", color = MaterialTheme.colorScheme.error)
            else -> {
                val page = current.getOrThrow()
                Text("${page.totalCount} sources")
                LazyColumn(Modifier.weight(1f)) {
                    items(page.sources, key = { it.id }) {
                        ListItem(headlineContent = { Text(it.displayName) }, supportingContent = { Text(it.language) },
                            trailingContent = { TextButton(onClick = { selected = it }) { Text("Browse") } })
                        HorizontalDivider()
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { offset = maxOf(0, offset - 100) }, enabled = offset > 0) { Text("Previous") }
                    Text("Page ${offset / 100 + 1}")
                    TextButton(onClick = { offset += 100 }, enabled = offset + 100 < page.totalCount) { Text("Next") }
                }
            }
        }
    }
}

@Composable
private fun ChapterFeed(client: SuwayomiClient, history: Boolean) {
    var result by remember(history) { mutableStateOf<Result<SuwayomiFeedPage>?>(null) }
    var offset by remember(history) { mutableStateOf(0) }
    var revision by remember(history) { mutableStateOf(0) }
    var selected by remember(history) { mutableStateOf<SuwayomiFeedEntry?>(null) }
    var updateOpen by remember(history) { mutableStateOf(false) }
    LaunchedEffect(client,history,offset,revision) {
        result = null
        result = request { client.chapterFeed(history,offset,50) }
        if (result?.isSuccess == true && System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") {
            println(if (history) "QA_HISTORY_READY" else "QA_UPDATES_READY")
        }
    }
    val entry = selected
    if (entry != null) {
        Reader(client,entry.manga,entry.chapter) { selected = null; revision++ }
        return
    }
    Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(if(history) "History" else "Updates",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.weight(1f))
            if(!history) TextButton(onClick={updateOpen=true}) {Text("Library update")}
            OutlinedButton(onClick={revision++}) {Text("Reload")}
        }
        if(!history&&updateOpen) LibraryUpdateDialog(client){updateOpen=false;revision++}
        Text(if(history) "Previously read library chapters, most recent first."
            else "Recently fetched library chapters. Reload reads the local catalogue; it does not refresh remote sources.",
            style=MaterialTheme.typography.bodySmall)
        val state=result
        val data=state?.getOrNull()
        when {
            state==null -> CircularProgressIndicator()
            data==null -> Column { Text("Unable to load chapter records.",color=MaterialTheme.colorScheme.error); Text(state.exceptionOrNull()?.message?.take(240) ?: "Unknown response error",style=MaterialTheme.typography.bodySmall) }
            else -> {
                if(data.entries.isEmpty()) Text(if(history) "No saved reading history yet." else "No cached chapter updates yet.")
                LazyColumn(Modifier.weight(1f)) {
                    items(data.entries,key={it.chapter.id}) { row ->
                        ListItem(leadingContent={Cover(client,row.manga,Modifier.width(54.dp).height(76.dp))},
                            headlineContent={Text(row.manga.title,maxLines=1,overflow=TextOverflow.Ellipsis)},
                            supportingContent={Column {
                                Text(row.chapter.name,maxLines=2,overflow=TextOverflow.Ellipsis)
                                Text(if(row.read) "Read" else if(history && row.pageCount>0)
                                    "Saved page " + (row.lastPageRead.coerceIn(0,row.pageCount-1)+1) + " / " + row.pageCount
                                    else if(row.chapter.downloaded) "Downloaded" else "Unread")
                            }},
                            trailingContent={TextButton(onClick={selected=row}) {Text(if(history) "Continue" else "Read")}})
                        HorizontalDivider()
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    TextButton(onClick={offset=maxOf(0,offset-50)},enabled=offset>0){Text("Previous")}
                    Text("Page " + (offset/50+1) + " · " + data.totalCount + " records")
                    TextButton(onClick={offset+=50},enabled=offset+50<data.totalCount){Text("Next")}
                }
            }
        }
    }
}

@Composable
private fun MangaCopyDialog(client:SuwayomiClient,originalId:Int,title:String,close:()->Unit) {
    var sourcePage by remember{mutableStateOf<SuwayomiSourcePage?>(null)}
    var offset by remember{mutableStateOf(0)}
    var source by remember{mutableStateOf<SuwayomiSource?>(null)}
    var query by remember{mutableStateOf(title.take(200))}
    var results by remember{mutableStateOf<SuwayomiBrowsePage?>(null)}
    var plan by remember{mutableStateOf<SuwayomiMigrationPlan?>(null)}
    var copyNotes by remember{mutableStateOf(false)}
    var copyTracking by remember{mutableStateOf(false)}
    var copiedDestination by remember{mutableStateOf<Int?>(null)}
    var switchReview by remember{mutableStateOf<SuwayomiMigrationSwitch?>(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var done by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val operations=LocalOperations.current
    LaunchedEffect(client,offset){
        sourcePage=null
        val result=request{client.sources(offset,100)}
        sourcePage=result.getOrNull()
        if(result.isFailure)message="Unable to load sources."
    }
    fun work(action:suspend ()->Unit){
        busy=true;message=""
        scope.launchProtected(operations){
            try{action()}
            catch(e:CancellationException){throw e}
            catch(e:Exception){plan=null;message="Action not confirmed. Review the current source and destination before retrying."}
            finally{busy=false}
        }
    }
    fun search(page:Int){
        val selected=source?:return
        val term=query.trim()
        plan=null
        work{results=withContext(Dispatchers.IO){client.browse(selected.id,SuwayomiBrowseMode.SEARCH,page,term)}}
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Copy manga to another source")},
        text={Column(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Original: "+title)
            Text("Copy mode keeps the original manga, downloads and notes. Library membership, categories and uniquely matched read/bookmarked chapters are copied. Optionally copy plain notes and missing local tracker links. Page offsets and other metadata are not copied.")
            if(!done){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(copyNotes,{copyNotes=it;plan=null},enabled=!busy)
                    Text("Copy note only if destination has no note")
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(copyTracking,{copyTracking=it;plan=null},enabled=!busy)
                    Text("Copy missing local tracker links (do not replace)")
                }
                if(source==null){
                    sourcePage?.let{page->
                        page.sources.forEach{item->
                            TextButton(enabled=!busy,onClick={source=item;results=null;plan=null}){Text(item.displayName)}
                        }
                        Row{
                            TextButton(enabled=!busy&&offset>0,onClick={offset=maxOf(0,offset-100)}){Text("Previous sources")}
                            TextButton(enabled=!busy&&offset+100<page.totalCount,onClick={offset+=100}){Text("Next sources")}
                        }
                    }
                }else{
                    Text("Destination source: "+source?.displayName.orEmpty())
                    TextButton(enabled=!busy,onClick={source=null;results=null;plan=null}){Text("Choose another source")}
                    OutlinedTextField(query,{query=it.take(200);results=null;plan=null},enabled=!busy,singleLine=true,label={Text("Search manga")})
                    TextButton(enabled=!busy&&query.isNotBlank(),onClick={search(1)}){Text("Search")}
                    results?.let{page->
                        page.mangas.filter{it.id!=originalId}.forEach{candidate->
                            TextButton(enabled=!busy,onClick={
                                plan=null
                                work{
                                    plan=withContext(Dispatchers.IO){
                                        client.refreshManga(candidate.id)
                                        client.previewMangaCopy(originalId,candidate.id,copyNotes,copyTracking)
                                    }
                                }
                            }){Text(candidate.title+" · "+candidate.author.orEmpty())}
                        }
                        Row{
                            TextButton(enabled=!busy&&page.page>1,onClick={search(page.page-1)}){Text("Previous")}
                            TextButton(enabled=!busy&&page.hasNextPage,onClick={search(page.page+1)}){Text("Next")}
                        }
                    }
                }
                plan?.let{reviewed->
                    Text("Destination: "+reviewed.destination.title+" · "+reviewed.destination.source.orEmpty(),style=MaterialTheme.typography.titleSmall)
                    Text("Mark read: "+reviewed.markRead.size+" · Bookmarks: "+reviewed.bookmark.size+" · Unmatched flagged chapters: "+reviewed.unmatched)
                    Text("Categories after copy: at least "+reviewed.categories.size)
                    reviewed.notes?.let{notes->
                        Text(when{
                            notes.canCopy->"Original note will be copied into the empty destination."
                            notes.conflict->"Destination already has a different note. Both notes will be preserved."
                            else->"No note change needed."
                        })
                    }
                    reviewed.tracking?.let{tracking->
                        Text("New local tracker links: "+tracking.missing.size+" · Conflicting links preserved: "+tracking.conflicts.size)
                        Text("Both titles may subsequently update the same remote tracker. Close other editors before copying; the backend cannot atomically prevent competing link writes.",style=MaterialTheme.typography.bodySmall)
                    }
                    Text("Review both titles. A failed copy may leave some destination changes already applied; the original is not removed.")
                    Button(enabled=!busy,onClick={
                        work{withContext(Dispatchers.IO){client.executeMangaCopy(reviewed)}
                            copiedDestination=reviewed.destination.id;plan=null;done=true;message="Copy verified. Original retained."}
                    }){Text("Confirm copy")}
                }
            }
            if(done&&copiedDestination!=null){
                val target=requireNotNull(copiedDestination)
                TextButton(enabled=!busy,onClick={
                    switchReview=null
                    work{switchReview=withContext(Dispatchers.IO){client.previewMangaSwitch(originalId,target)}}
                }){Text("Review switching library to destination")}
                switchReview?.let{reviewed->
                    if(reviewed.blockers.isNotEmpty())reviewed.blockers.forEach{Text(it)}
                    else{
                        Text("Remove only the original library membership? Original chapters, downloads, notes and local tracker records are not explicitly deleted.")
                        Button(enabled=!busy,onClick={
                            switchReview=null
                            copiedDestination=null
                            work{withContext(Dispatchers.IO){client.executeMangaSwitch(reviewed)}
                                message="Library switched. Original information retained."}
                        }){Text("Confirm library switch")}
                    }
                }
            }
            if(busy)CircularProgressIndicator()
            if(message.isNotBlank())Text(message)
        }},
        confirmButton={TextButton(enabled=!busy,onClick=close){Text("Close")}})
}

@Composable
private fun MangaTrackingDialog(client:SuwayomiClient,mangaId:Int,title:String,close:()->Unit) {
    var services by remember{mutableStateOf<List<SuwayomiTracker>?>(null)}
    var records by remember{mutableStateOf<List<SuwayomiTrack>?>(null)}
    var selected by remember{mutableStateOf<SuwayomiTracker?>(null)}
    var query by remember{mutableStateOf(title.take(200))}
    var results by remember{mutableStateOf<List<SuwayomiTrackSearch>?>(null)}
    var match by remember{mutableStateOf<SuwayomiTrackSearch?>(null)}
    var unlink by remember{mutableStateOf<SuwayomiTrack?>(null)}
    var editingTrack by remember{mutableStateOf<SuwayomiTrack?>(null)}
    var accountTarget by remember{mutableStateOf<SuwayomiTracker?>(null)}
    var privateTrack by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var revision by remember{mutableStateOf(0)}
    var message by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    val operations=LocalOperations.current
    LaunchedEffect(client,mangaId,revision){
        val result=request{client.trackers() to client.tracks(mangaId)}
        result.fold({(a,b)->services=a;records=b;selected=null;results=null;match=null;unlink=null},
            {services=null;records=null;message="Tracking unavailable. Reload to review."})
    }
    fun mutate(action:()->Unit) {
        busy=true;message=""
        scope.launchProtected(operations){
            try{withContext(Dispatchers.IO){action()};message="Tracker change confirmed."}
            catch(e:CancellationException){throw e}
            catch(e:Exception){message="Tracker action not confirmed. Review before retrying."}
            finally{services=null;records=null;busy=false;revision++}
        }
    }
    val account=accountTarget
    if(account!=null){
        TrackerAccountDialog(client,account){accountTarget=null;services=null;records=null;revision++}
        return
    }
    val editTarget=editingTrack
    if(editTarget!=null) {
        TrackEditDialog(client,editTarget){editingTrack=null;services=null;records=null;revision++}
        return
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Tracking")},
        text={Column(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            val list=services
            val linked=records
            if(list==null||linked==null)Text("Loading or unavailable.")
            else {
                list.forEach{service->
                    val record=linked.singleOrNull{it.trackerId==service.id}
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(service.name+" · "+if(service.loggedIn)"Connected" else "Not connected",style=MaterialTheme.typography.titleSmall,modifier=Modifier.weight(1f))
                        TextButton(enabled=!busy,onClick={accountTarget=service}){Text(if(service.loggedIn)"Disconnect" else "Connect")}
                    }
                    if(record!=null){
                        Text(record.title+" · Chapter "+record.chapter+(if(record.totalChapters>0)" / "+record.totalChapters else ""))
                        Text("Score: "+record.displayScore)
                        Row {
                            TextButton(enabled=!busy&&service.loggedIn,onClick={editingTrack=record}){Text("Edit")}
                            TextButton(enabled=!busy&&service.loggedIn,onClick={mutate{client.refreshTracker(record);Unit}}){Text("Refresh tracker")}
                            TextButton(enabled=!busy,onClick={unlink=record;match=null}){Text("Unlink")}
                        }
                    }else if(service.loggedIn){
                        TextButton(enabled=!busy,onClick={selected=service;results=null;match=null;unlink=null;privateTrack=false}){Text("Search and link")}
                    }
                }
                if(list.isEmpty())Text("No trackers reported by this backend.")
                Text("Credential-based services can connect here. OAuth services use the existing backend web interface; reload after connecting. Accounts are shared with this backend.",style=MaterialTheme.typography.bodySmall)
                selected?.let{service->
                    Text("Search "+service.name)
                    OutlinedTextField(query,{query=it.take(200);results=null;match=null},enabled=!busy,singleLine=true,label={Text("Title")})
                    TextButton(enabled=!busy&&query.isNotBlank(),onClick={
                        val term=query.trim();busy=true;results=null;match=null;message=""
                        scope.launchProtected(operations){
                            try{results=withContext(Dispatchers.IO){client.searchTracker(service,term)}}
                            catch(e:CancellationException){throw e}
                            catch(e:Exception){message="Tracker search failed."}
                            finally{busy=false}
                        }
                    }){Text("Search")}
                    results?.let{rows->
                        if(rows.isEmpty())Text("No matches")
                        rows.forEach{row->
                            Row(verticalAlignment=Alignment.CenterVertically){
                                RadioButton(selected=match==row,onClick={match=row;unlink=null},enabled=!busy)
                                Text(row.title+(if(row.totalChapters>0)" · "+row.totalChapters+" chapters" else ""))
                            }
                        }
                    }
                    if(service.supportsPrivate)Row(verticalAlignment=Alignment.CenterVertically){
                        Checkbox(privateTrack,{privateTrack=it},enabled=!busy);Text("Private tracking")
                    }
                    match?.let{row->
                        Text("Link "+row.title+"? This may create a remote tracker entry and send existing reading progress.",style=MaterialTheme.typography.bodySmall)
                        Button(enabled=!busy,onClick={val privacy=privateTrack;mutate{client.bindTracker(mangaId,service,row,privacy);Unit}}){Text("Confirm link")}
                    }
                }
                unlink?.let{record->
                    Text("Unlink "+record.title+" locally? The remote entry will not be deleted.")
                    Button(enabled=!busy,onClick={mutate{client.unlinkTracker(record)}}){Text("Confirm unlink")}
                    TextButton(enabled=!busy,onClick={unlink=null}){Text("Cancel unlink")}
                }
            }
            if(message.isNotBlank())Text(message)
            TextButton(enabled=!busy,onClick={revision++}){Text("Reload tracking")}
        }},
        confirmButton={TextButton(enabled=!busy,onClick=close){Text("Close")}})
}

@Composable
private fun TrackerAccountDialog(client:SuwayomiClient,service:SuwayomiTracker,close:()->Unit) {
    var username by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var uncertain by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    val operations=LocalOperations.current
    val scope=rememberCoroutineScope()
    fun dismiss(){username="";password="";close()}
    AlertDialog(onDismissRequest={if(!busy)dismiss()},title={Text((if(service.loggedIn)"Disconnect " else "Connect ")+service.name)},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            when{
                service.loggedIn->Text("Disconnect this account from the shared backend? This may affect every title using this tracker, including the web interface.")
                service.oauthLogin->Text("Open this backend's tracking settings in your system browser, complete its existing OAuth login, then return and reload tracking. Nooir does not intercept OAuth callbacks or tokens.")
                else->{
                    OutlinedTextField(username,{username=it.take(320)},enabled=!busy&&!uncertain,singleLine=true,label={Text("Username or email")})
                    OutlinedTextField(password,{password=it.take(4096)},enabled=!busy&&!uncertain,singleLine=true,label={Text("Password")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation())
                    Text("Credentials are sent only to the configured localhost backend for its tracker login. Nooir does not save them in its preferences. The backend manages account storage.")
                }
            }
            if(message.isNotBlank())Text(message)
        }},
        confirmButton={Button(enabled=!busy&&!uncertain&&(service.loggedIn||service.oauthLogin||username.isNotBlank()&&password.isNotEmpty()),onClick={
            if(service.oauthLogin&&!service.loggedIn){
                try{
                    val desktop=java.awt.Desktop.getDesktop()
                    check(desktop.isSupported(java.awt.Desktop.Action.BROWSE))
                    desktop.browse(client.trackerSettingsUrl())
                    message="Complete the browser login, then close and reload tracking."
                }catch(e:Exception){message="Browser could not be opened. Use your backend tracking settings."}
            }else{
                val user=username;val secret=password
                username="";password="";busy=true
                scope.launchProtected(operations){
                    try{
                        withContext(Dispatchers.IO){
                            if(service.loggedIn)client.logoutTracker(service) else client.loginTrackerCredentials(service,user,secret)
                        }
                        dismiss()
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){uncertain=true;message="Account change not confirmed. Close and reload before retrying."}
                    finally{busy=false}
                }
            }
        }){Text(if(service.loggedIn)"Confirm disconnect" else if(service.oauthLogin)"Open tracking settings" else "Connect account")}},
        dismissButton={TextButton(enabled=!busy,onClick={dismiss()}){Text("Close")}})
}

@Composable
private fun TrackEditDialog(client:SuwayomiClient,record:SuwayomiTrack,close:()->Unit) {
    var options by remember{mutableStateOf<SuwayomiTrackOptions?>(null)}
    var service by remember{mutableStateOf<SuwayomiTracker?>(null)}
    var field by remember{mutableStateOf("Chapter")}
    var chapter by remember{mutableStateOf(record.chapter.toString())}
    var status by remember{mutableStateOf(record.status)}
    var score by remember{mutableStateOf(record.displayScore)}
    var privacy by remember{mutableStateOf(record.privateTrack)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var uncertain by remember{mutableStateOf(false)}
    val operations=LocalOperations.current
    val scope=rememberCoroutineScope()
    LaunchedEffect(record){
        val result=request{client.trackers().single{it.id==record.trackerId} to client.trackerOptions(record.trackerId)}
        result.fold({(a,b)->service=a;options=b},{message="Tracker settings unavailable."})
    }
    val o=options
    val number=chapter.toDoubleOrNull()
    val valid=o!=null&&service?.loggedIn==true&&when(field){
        "Chapter"->number!=null&&number.isFinite()&&number>=0&&(record.totalChapters==0||number<=record.totalChapters)&&number!=record.chapter
        "Status"->status!=record.status&&o.statuses.any{it.value==status}
        "Score"->score!=record.displayScore&&score in o.scores
        "Privacy"->service?.supportsPrivate==true&&privacy!=record.privateTrack
        else->false
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Edit tracker · "+record.title)},
        text={Column(Modifier.heightIn(max=430.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text("Change one field at a time. The provider may adjust related status, dates or chapter progress.")
            Row(Modifier.horizontalScroll(rememberScrollState())){
                listOf("Chapter","Status","Score","Privacy").filter{it!="Privacy"||service?.supportsPrivate==true}.forEach{choice->
                    FilterChip(selected=field==choice,onClick={field=choice},enabled=!busy,label={Text(choice)})
                }
            }
            when(field){
                "Chapter"->OutlinedTextField(chapter,{chapter=it.take(20)},enabled=!busy,singleLine=true,label={Text("Last chapter read")})
                "Status"->o?.statuses.orEmpty().forEach{value->
                    Row(verticalAlignment=Alignment.CenterVertically){
                        RadioButton(selected=status==value.value,onClick={status=value.value},enabled=!busy)
                        Text(value.name)
                    }
                }
                "Score"->o?.scores.orEmpty().forEach{value->
                    Row(verticalAlignment=Alignment.CenterVertically){
                        RadioButton(selected=score==value,onClick={score=value},enabled=!busy)
                        Text(value.ifBlank{"No score"})
                    }
                }
                "Privacy"->Row(verticalAlignment=Alignment.CenterVertically){Checkbox(privacy,{privacy=it},enabled=!busy);Text("Private tracking")}
            }
            if(message.isNotBlank())Text(message)
            Text("Saving sends this change to the connected tracking service.",style=MaterialTheme.typography.bodySmall)
        }},
        confirmButton={Button(enabled=valid&&!busy&&!uncertain,onClick={
            val choice=field
            val n=number;val st=status;val sc=score;val pr=privacy
            busy=true
            scope.launchProtected(operations){
                try{
                    withContext(Dispatchers.IO){
                        when(choice){
                            "Chapter"->client.editTrack(record,chapter=requireNotNull(n))
                            "Status"->client.editTrack(record,status=st)
                            "Score"->client.editTrack(record,score=sc)
                            else->client.editTrack(record,privacy=pr)
                        }
                    };close()
                }catch(e:CancellationException){throw e}
                catch(e:Exception){uncertain=true;message="Change not confirmed. Close and reload before trying again."}
                finally{busy=false}
            }
        }){Text("Save to tracker")}},
        dismissButton={TextButton(enabled=!busy,onClick=close){Text("Close")}})
}

@Composable
private fun DeleteEmptyCategoryDialog(client:SuwayomiClient,category:SuwayomiCategory,close:(Boolean)->Unit) {
    var count by remember(category.id){mutableStateOf<Int?>(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var revision by remember{mutableStateOf(0)}
    val scope=rememberCoroutineScope()
    val operations=LocalOperations.current
    LaunchedEffect(client,category.id,revision){
        val result=request{client.categoryLinkCount(category.id)}
        count=result.getOrNull()
        message=if(result.isFailure)"Could not verify membership. Reload to retry." else ""
    }
    AlertDialog(onDismissRequest={if(!busy)close(false)},title={Text("Delete category · "+category.name)},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(when(val n=count){null->"Checking linked titles…";0->"No linked titles. Delete this empty category?";else->"$n linked titles. Move or unassign every title first."})
            Text("Only the category and its metadata are removed. Close other category editors before continuing; the server cannot atomically check emptiness and delete.",style=MaterialTheme.typography.bodySmall)
            if(message.isNotBlank())Text(message)
            TextButton(enabled=!busy,onClick={count=null;revision++}){Text("Reload membership")}
        }},
        confirmButton={Button(enabled=!busy&&count==0,onClick={
            busy=true
            scope.launchProtected(operations){
                try{withContext(Dispatchers.IO){client.deleteEmptyCategory(category)};close(true)}
                catch(e:CancellationException){throw e}
                catch(e:Exception){count=null;message="Deletion not confirmed. Close and reload categories before retrying."}
                finally{busy=false}
            }
        }){Text("Delete empty category")}},
        dismissButton={TextButton(enabled=!busy,onClick={close(false)}){Text("Cancel")}})
}

@Composable
private fun CategoryPolicyDialog(client:SuwayomiClient,category:SuwayomiCategory,close:()->Unit) {
    var original by remember(category.id){mutableStateOf<SuwayomiCategoryPolicy?>(null)}
    var draft by remember(category.id){mutableStateOf<SuwayomiCategoryPolicy?>(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var revision by remember{mutableStateOf(0)}
    val scope=rememberCoroutineScope()
    val operations=LocalOperations.current
    LaunchedEffect(client,category.id,revision){
        val result=request{client.categoryPolicy(category.id)}
        original=result.getOrNull();draft=original
        message=if(result.isFailure)"Policy unavailable. Reload to retry." else ""
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Category policy · "+category.name)},
        text={Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState())){
            val p=draft
            if(p!=null){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(p.defaultForNew,{draft=p.copy(defaultForNew=it)},enabled=!busy)
                    Text("Default for new library titles")
                }
                Text("Library updates")
                CategoryInclusion.entries.forEach{value->
                    Row(verticalAlignment=Alignment.CenterVertically){
                        RadioButton(selected=p.update==value,onClick={draft=p.copy(update=value)},enabled=!busy)
                        Text(value.name.lowercase().replaceFirstChar{it.uppercase()})
                    }
                }
                Text("Automatic downloads")
                CategoryInclusion.entries.forEach{value->
                    Row(verticalAlignment=Alignment.CenterVertically){
                        RadioButton(selected=p.download==value,onClick={draft=p.copy(download=value)},enabled=!busy)
                        Text(value.name.lowercase().replaceFirstChar{it.uppercase()})
                    }
                }
                Text("Unset follows server policy; included update categories take precedence over unset categories. Excluded categories are skipped by normal updates.",style=MaterialTheme.typography.bodySmall)
            }
            if(message.isNotBlank())Text(message)
            TextButton(enabled=!busy,onClick={revision++}){Text("Reload policy")}
        }},
        confirmButton={Button(enabled=!busy&&original!=null&&draft!=null&&original!=draft,onClick={
            val before=original?:return@Button
            val next=draft?:return@Button
            busy=true
            scope.launchProtected(operations){
                try{val saved=withContext(Dispatchers.IO){client.saveCategoryPolicy(before,next)}
                    original=saved;draft=saved;message="Policy saved."
                }catch(e:CancellationException){throw e}
                catch(e:Exception){original=null;message="Policy not confirmed. Reload before retrying."}
                finally{busy=false}
            }
        }){Text("Save policy")}},
        dismissButton={TextButton(enabled=!busy,onClick=close){Text("Close")}})
}

@Composable
private fun UpdatePreferencesDialog(client:SuwayomiClient,close:()->Unit) {
    var original by remember{mutableStateOf<SuwayomiUpdatePreferences?>(null)}
    var draft by remember{mutableStateOf<SuwayomiUpdatePreferences?>(null)}
    var hours by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var revision by remember{mutableStateOf(0)}
    val scope=rememberCoroutineScope()
    val operations=LocalOperations.current
    LaunchedEffect(client,revision){
        val result=request{client.updatePreferences()}
        original=result.getOrNull();draft=original
        hours=original?.intervalHours?.toString().orEmpty()
        message=if(result.isFailure)"Schedule unavailable. Reload to retry." else ""
    }
    val interval=hours.toDoubleOrNull()
    val valid=interval!=null&&(interval==original?.intervalHours||SuwayomiUpdatePreferences.validInterval(interval))
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Automatic library updates")},
        text={Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState())){
            draft?.let{p->
                OutlinedTextField(hours,{hours=it.take(20)},enabled=!busy,singleLine=true,label={Text("Interval in hours (0 disables)")},isError=!valid)
                Text("6–8760 hours, or 0 to disable. Uses Suwayomi's existing scheduler while the backend is running.",style=MaterialTheme.typography.bodySmall)
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(p.skipUnread,{draft=p.copy(skipUnread=it)},enabled=!busy);Text("Skip titles with unread chapters")}
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(p.skipNotStarted,{draft=p.copy(skipNotStarted=it)},enabled=!busy);Text("Skip titles not started")}
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(p.skipCompleted,{draft=p.copy(skipCompleted=it)},enabled=!busy);Text("Skip completed titles")}
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(p.refreshMetadata,{draft=p.copy(refreshMetadata=it)},enabled=!busy);Text("Refresh metadata and covers")}
            }
            Text("Changes apply to the existing backend, including its web interface. Category and manga update rules still apply.",style=MaterialTheme.typography.bodySmall)
            if(message.isNotBlank())Text(message)
            TextButton(enabled=!busy,onClick={revision++}){Text("Reload settings")}
        }},
        confirmButton={Button(enabled=!busy&&valid&&original!=null&&draft!=null&&draft?.copy(intervalHours=interval?:0.0)!=original,onClick={
            val before=original?:return@Button
            val next=draft?.copy(intervalHours=interval?:return@Button)?:return@Button
            busy=true
            scope.launchProtected(operations){
                try{val saved=withContext(Dispatchers.IO){client.saveUpdatePreferences(before,next)}
                    original=saved;draft=saved;hours=saved.intervalHours.toString();message="Schedule saved."
                }catch(e:CancellationException){throw e}
                catch(e:Exception){original=null;message="Schedule not confirmed. Reload before retrying."}
                finally{busy=false}
            }
        }){Text("Save schedule")}},
        dismissButton={TextButton(enabled=!busy,onClick=close){Text("Close")}})
}

/** Explicit remote update action; local reload remains unchanged. */
@Composable
private fun LibraryUpdateDialog(client:SuwayomiClient,close:()->Unit) {
    var scheduleOpen by remember{mutableStateOf(false)}
    var status by remember { mutableStateOf<SuwayomiLibraryUpdate?>(null) }
    var categories by remember { mutableStateOf<List<SuwayomiCategory>?>(null) }
    var categoryId by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf("") }
    var revision by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val operations=LocalOperations.current
    LaunchedEffect(client,revision) {
        val result=request { client.libraryUpdateStatus() to client.categories() }
        result.fold({(s,c)->status=s;categories=c;if(categoryId!=null&&c.none{it.id==categoryId})categoryId=null},
            {status=null;categories=null;message="Update status unavailable. Reload to check."})
    }
    if(scheduleOpen)UpdatePreferencesDialog(client){scheduleOpen=false;revision++}
    else AlertDialog(onDismissRequest={if(!busy)close()},title={Text("Library update")},
        text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            val s=status
            if(s!=null) {
                Text(if(s.running)"Update running" else "Updater idle")
                Text("Finished: ${s.finished} / ${s.total} · Skipped manga: ${s.skippedManga} · Skipped categories: ${s.skippedCategories}")
            } else Text("Updater status not available.")
            Text("Update scope")
            Row(verticalAlignment=Alignment.CenterVertically) {
                RadioButton(selected=categoryId==null,onClick={categoryId=null},enabled=!busy);Text("All eligible categories")
            }
            categories.orEmpty().forEach { category ->
                Row(verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selected=categoryId==category.id,onClick={categoryId=category.id},enabled=!busy);Text(category.name)
                }
            }
            Text("Contacts configured manga sources. A selected category requests a forced category update; all categories use server update rules.",style=MaterialTheme.typography.bodySmall)
            if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
            TextButton(enabled=!busy,onClick={revision++}){Text("Reload status")}
            TextButton(enabled=!busy,onClick={scheduleOpen=true}){Text("Automatic update settings")}
        }},
        confirmButton={Button(enabled=status?.running==false&&categories!=null&&!busy,onClick={confirm=true}){Text("Request update")}},
        dismissButton={TextButton(enabled=!busy,onClick=close){Text("Close")}})
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("Start library update?")},
        text={Text("Request an update for "+(categories.orEmpty().singleOrNull{it.id==categoryId}?.name?:"all eligible categories")+"? This may contact remote sources.")},
        confirmButton={Button(onClick={
            confirm=false;busy=true
            val target=categoryId
            scope.launchProtected(operations) {
                try {
                    status=withContext(Dispatchers.IO){client.requestLibraryUpdate(target)}
                    message="Update request accepted. Reload status for current progress."
                }catch(e:CancellationException){throw e}
                catch(e:Exception){status=null;message="Request not confirmed. Reload status before retrying."}
                finally{busy=false}
            }
        }){Text("Start update")}},
        dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
}

/** Lightweight vector navigation icons without adding a large icon dependency. */
@Composable
private fun NooirNavigationIcon(name: String) {
    val ink=MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(24.dp)) {
        val u=size.width/24f
        val width=1.9f*u
        fun line(x:Float,y:Float,x2:Float,y2:Float)=drawLine(ink,Offset(x*u,y*u),Offset(x2*u,y2*u),width,StrokeCap.Round)
        fun rect(x:Float,y:Float,w:Float,h:Float)=drawRect(ink,Offset(x*u,y*u),Size(w*u,h*u),style=Stroke(width))
        when(name) {
            "Library" -> {rect(3f,4f,4f,16f);rect(9f,4f,4f,16f);line(16f,5f,20f,19f)}
            "Updates" -> {drawCircle(ink,8f*u,Offset(12f*u,12f*u),style=Stroke(width));line(12f,7f,12f,12f);line(12f,12f,16f,14f)}
            "History" -> {drawArc(ink,45f,285f,false,Offset(4f*u,4f*u),Size(16f*u,16f*u),style=Stroke(width));line(4f,4f,4f,10f);line(4f,10f,10f,10f);line(12f,8f,12f,12f);line(12f,12f,15f,15f)}
            "Browse" -> {drawCircle(ink,8f*u,Offset(12f*u,12f*u),style=Stroke(width));line(8f,16f,11f,9f);line(11f,9f,16f,8f);line(16f,8f,13f,15f);line(13f,15f,8f,16f)}
            else -> {for(x in listOf(5f,12f,19f)) drawCircle(ink,1.6f*u,Offset(x*u,12f*u))}
        }
    }
}

fun main() = application {
    val backend = remember { ComposeBackendSession() }
    val operations = remember { OperationGuard() }
    var closeBlocked by remember { mutableStateOf(false) }
    val lifecycle = rememberCoroutineScope()
    val sessionConversions = remember { SessionConversions(lifecycle) }
    val progressPublisher=remember { SessionProgressPublisher(lifecycle) }
    var closing by remember { mutableStateOf(false) }
    val windowState=rememberWindowState(width=1040.dp,height=720.dp)
    val readerFullscreen=remember(windowState){ReaderFullscreen(windowState)}
    Window(onCloseRequest = {
        if (operations.active || sessionConversions.active || progressPublisher.active) {
            closeBlocked = true
        } else if (!closing) {
            closing = true
            lifecycle.launch {
                try { withContext(Dispatchers.IO) { backend.close() } }
                finally { exitApplication() }
            }
        }
    }, title = if (backend.isReleaseBundle) "Nooir Hub · " + desktopPreviewLabel().removeSuffix("-preview")
        else "Nooir Hub · " + desktopPreviewLabel() + " · Compose experiment",
        icon = painterResource("nooir-hub.svg"),
        state = windowState,
        onPreviewKeyEvent = { event ->
            if(readerFullscreen.active && event.type==KeyEventType.KeyUp &&
                !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed &&
                (event.key==Key.Escape || event.key==Key.F11) && !operations.active){
                readerFullscreen.exit();true
            }else false
        }) {
        var section by remember { mutableStateOf("Library") }
        var activityOpen by remember { mutableStateOf(false) }
        var batchOpen by remember { mutableStateOf(false) }
        val appearanceStore=remember { AppearancePreferenceStore() }
        var appearance by remember { mutableStateOf(AppearancePreferences()) }
        var appearanceReady by remember { mutableStateOf(false) }
        var appearanceBusy by remember { mutableStateOf(false) }
        var appearanceStatus by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            val loaded=request { appearanceStore.load() }
            appearance=loaded.getOrDefault(AppearancePreferences())
            if(loaded.isFailure)appearanceStatus="Saved appearance is invalid; original retained."
            appearanceReady=true
        }
        fun changeAppearance(next:AppearancePreferences) {
            appearanceBusy=true
            appearanceStatus=""
            lifecycle.launch {
                try {
                    operations.protect { withContext(Dispatchers.IO){appearanceStore.save(next)} }
                    appearance=next
                } catch(e:CancellationException){throw e}
                catch(e:Exception){appearanceStatus="Appearance not saved. Existing preferences retained."}
                finally{appearanceBusy=false}
            }
        }
        val client = remember { SuwayomiClient() }
        val sessionDownloads=remember(client){SessionDownloads(lifecycle,client)}
        var backendState by remember { mutableStateOf<BackendState>(BackendState.Checking) }
        var setupRevision by remember { mutableStateOf(0) }
        LaunchedEffect(setupRevision) {
            backendState = BackendState.Checking
            backendState = try { operations.protect { withContext(Dispatchers.IO) { backend.connectOrStartCached() } } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { BackendState.Unavailable("Local reading service could not start. Check the existing server and retry.") }
        }
        LaunchedEffect(backendState){
            if(backendState is BackendState.Ready)sessionDownloads.start() else sessionDownloads.stop()
            progressPublisher.setAvailable(backend.isPatchedQa && (backendState as? BackendState.Ready)?.owned==true)
        }
        CompositionLocalProvider(LocalSessionProgressPublisher provides progressPublisher,LocalOperations provides operations, LocalSessionConversions provides sessionConversions, LocalSessionDownloads provides sessionDownloads, LocalReaderFullscreen provides readerFullscreen,
            LocalOwnedReadingBackend provides ((backendState as? BackendState.Ready)?.owned == true),
            LocalManagedBackendQa provides (backend.isPatchedQa && (backendState as? BackendState.Ready)?.owned == true)) {
        MaterialTheme(colorScheme = nooirAppearance(appearance)) {
            if (closeBlocked) AlertDialog(onDismissRequest = { closeBlocked = false },
                title = { Text("Operation in progress") },
                text = { Text("Finish the active operation before closing Nooir Hub. For a batch, use Pause after current.") },
                confirmButton = { TextButton(onClick = { closeBlocked = false }) { Text("OK") } })
            Surface(Modifier.fillMaxSize()) {
                if (closing) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Closing Nooir Hub…") }
                } else if (backendState !is BackendState.Ready) {
                    ComposeBackendSetup(backend, backendState, { backendState = it }) { setupRevision++ }
                } else Row(Modifier.fillMaxSize()) {
                    if(!readerFullscreen.active) {
                    NavigationRail {
                        Spacer(Modifier.height(16.dp))
                        Text("Nooir", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(20.dp))
                        listOf("Library", "Updates", "History", "Browse", "More").forEach { name ->
                            NavigationRailItem(selected = section == name, onClick = { if (!operations.active) section = name }, enabled = !operations.active,
                                icon = { NooirNavigationIcon(name) }, label = { Text(name) })
                        }
                    }
                    VerticalDivider()
                    }
                    if(activityOpen) SessionActivity({activityOpen=false},{activityOpen=false;batchOpen=true})
                    if(batchOpen) ComposeQueue { batchOpen=false }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        when (section) {
                            "Library" -> Library(client)
                            "Updates" -> ChapterFeed(client,false)
                            "History" -> ChapterFeed(client,true)
                            "Browse" -> Sources(client)
                            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                                Text("More", style = MaterialTheme.typography.headlineMedium)
                                var appearanceOpen by remember { mutableStateOf(false) }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Dark theme"); Switch(appearance.dark, { changeAppearance(appearance.copy(dark=it)) }, enabled=appearanceReady&&!appearanceBusy&&!operations.active)
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick={appearanceOpen=true}) { Text("Appearance") }
                                }
                                if(appearanceOpen) AlertDialog(
                                    onDismissRequest={if(!appearanceBusy)appearanceOpen=false},
                                    title={Text("Appearance")},
                                    text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Text("Accent color")
                                        NooirAccent.entries.forEach { accent ->
                                            Row(verticalAlignment=Alignment.CenterVertically) {
                                                RadioButton(selected=appearance.accent==accent,
                                                    onClick={changeAppearance(appearance.copy(accent=accent))},
                                                    enabled=appearanceReady&&!appearanceBusy&&!operations.active)
                                                Text(accent.label)
                                            }
                                        }
                                        if(appearanceStatus.isNotBlank())Text(appearanceStatus,style=MaterialTheme.typography.bodySmall)
                                    }},
                                    confirmButton={TextButton(enabled=!appearanceBusy,onClick={appearanceOpen=false}){Text("Close")}})
                                var converterOpen by remember { mutableStateOf(false) }
                                ListItem(headlineContent = { Text("Universal Converter") },
                                    supportingContent = { Text("Local files, PDF, web novels and finished-book inspection") },
                                    trailingContent = { TextButton(onClick = { converterOpen = true }) { Text("Open") } })
                                if (converterOpen) ComposeUniversalHub({converterOpen=false},{batchOpen=true})
                                var webOpen by remember { mutableStateOf(false) }
                                ListItem(headlineContent = { Text("Web to EPUB") },
                                    supportingContent = { Text("Analyze public chapters and create an EPUB") },
                                    trailingContent = { TextButton(onClick = { webOpen = true }) { Text("Open") } })
                                if (webOpen) ComposeWeb { webOpen = false }
                                ListItem(headlineContent = { Text("Activity Queue") },
                                    supportingContent = { Text(if(sessionConversions.active) "Conversion running · continue browsing" else "Conversions and completed books") },
                                    trailingContent = { TextButton(onClick = { activityOpen = true }) { Text("Open") } })
                                var backupOpen by remember { mutableStateOf(false) }
                                ListItem(headlineContent = { Text("Backup & restore") },
                                    supportingContent = { Text("Library backups and compatible extension recovery") },
                                    trailingContent = { TextButton(onClick = { backupOpen = true }) { Text("Open") } })
                                if (backupOpen) ComposeBackup { backupOpen = false }
                                var transferOpen by remember { mutableStateOf(false) }
                                ListItem(headlineContent = { Text("Send to Device") },
                                    supportingContent = { Text("Direct Wi-Fi with compatible firmware, or device-specific transfer instructions") },
                                    trailingContent = { TextButton(onClick = { transferOpen = true }) { Text("Open") } })
                                if (transferOpen) ComposeReaderTransferHub { transferOpen = false }
                                var downloadsOpen by remember { mutableStateOf(false) }
                                ListItem(headlineContent={Text("Download queue")},
                                    supportingContent={Text(sessionDownloads.status?.queue?.let{q->"${q.count{it.state in setOf("QUEUED","DOWNLOADING")}} active · ${q.count{it.state=="ERROR"}} failed"}?:"Chapter downloads continue while you read")},
                                    trailingContent={TextButton(onClick={downloadsOpen=true}){Text("Open")}})
                                if(downloadsOpen) ComposeDownloads(client){downloadsOpen=false}
                                ListItem(headlineContent={Text("Reading service logs")},supportingContent={Text("Local diagnostic folder")},trailingContent={TextButton(onClick={runCatching{java.awt.Desktop.getDesktop().open(DesktopDataHome.root().resolve("managed-suwayomi").toFile())}}){Text("Open folder")}})
                                val connection = backendState as? BackendState.Ready
                                ListItem(headlineContent = { Text("Reading service") },
                                    supportingContent = { Text(if (connection?.owned == true && backend.isPatchedQa) "Nooir-managed test backend · do not update Suwayomi separately" else if(connection?.owned==true) "Managed official backend · verified extension update unavailable" else "Connected to existing local service · verified extension update unavailable") },
                                    trailingContent = { TextButton(onClick = { if (!operations.active) setupRevision++ }, enabled = !operations.active && !sessionConversions.active) { Text("Reconnect") } })
                                if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true) &&
                                    System.getProperty("os.arch") in listOf("amd64", "x86_64")) {
                                    var updateOpen by remember { mutableStateOf(false) }
                                    ListItem(headlineContent = { Text("Check for updates") },
                                        supportingContent = { Text("Official Windows Compose releases · " + desktopPreviewLabel()) },
                                        trailingContent = { TextButton(onClick = { updateOpen = true }) { Text("Open") } })
                                    if (updateOpen) ComposeUpdateDialog(desktopPreviewLabel().removeSuffix("-preview")) { updateOpen = false }
                                }
                                Text("Downloads and background conversions continue while you browse or read.")
                            }
                        }
                    }
                }
            }
        }
    }
}
}


internal enum class MangaFit(val label:String,val contentScale:ContentScale){
    PAGE("Fit page",ContentScale.Fit),WIDTH("Fit width",ContentScale.FillWidth),HEIGHT("Fit height",ContentScale.FillHeight)
}
/** View-only zoom: never alters conversion output, source bytes or reading position. */
@Composable
internal fun ZoomableMangaImage(image:ImageBitmap,description:String,modifier:Modifier=Modifier,showControls:Boolean=true,fitMode:MangaFit=MangaFit.PAGE) {
    var scale by remember(image,fitMode){mutableStateOf(1f)}
    var offset by remember(image,fitMode){mutableStateOf(Offset.Zero)}
    var viewport by remember{mutableStateOf(IntSize.Zero)}
    fun clamp(p:Offset,z:Float):Offset {
        if(viewport.width<=0||viewport.height<=0)return Offset.Zero
        val w=viewport.width.toFloat()/image.width
        val h=viewport.height.toFloat()/image.height
        val fit=when(fitMode){MangaFit.PAGE->minOf(w,h);MangaFit.WIDTH->w;MangaFit.HEIGHT->h}
        val x=((image.width*fit*z-viewport.width)/2).coerceAtLeast(0f)
        val y=((image.height*fit*z-viewport.height)/2).coerceAtLeast(0f)
        return Offset(p.x.coerceIn(-x,x),p.y.coerceIn(-y,y))
    }
    fun zoom(z:Float,anchor:Offset=Offset(viewport.width/2f,viewport.height/2f),pan:Offset=Offset.Zero){
        val next=z.coerceIn(1f,4f)
        val center=Offset(viewport.width/2f,viewport.height/2f)
        val relative=anchor-center
        // Keep the image point beneath the cursor/gesture centroid stable.
        val moved=relative-(relative-offset)*(next/scale)+pan
        scale=next
        offset=clamp(moved,next)
    }
    Box(modifier.clipToBounds().onSizeChanged{viewport=it;offset=clamp(offset,scale)}
        .pointerInput(image,fitMode){
            awaitPointerEventScope {
                while(true){
                    val event=awaitPointerEvent()
                    // Windows precision touchpads commonly deliver pinch as Ctrl+wheel.
                    // Unmodified wheel events are intentionally left alone.
                    if(event.type==PointerEventType.Scroll && event.keyboardModifiers.isCtrlPressed){
                        val change=event.changes.firstOrNull()
                        if(change!=null && change.scrollDelta.y!=0f){
                            val factor=kotlin.math.exp((-change.scrollDelta.y*.12f).coerceIn(-.7f,.7f).toDouble()).toFloat()
                            zoom(scale*factor,change.position)
                            event.changes.forEach{it.consume()}
                        }
                    }
                }
            }
        },contentAlignment=Alignment.Center){
        // Gesture coordinates stay in the unscaled viewport. Native pinch is
        // accepted when the platform delivers multiple pointers to Compose.
        Box(Modifier.fillMaxSize()
            .pointerInput(image,fitMode){detectTapGestures(onDoubleTap={point->zoom(if(scale>1f)1f else 2f,point)})}
            .pointerInput(image,fitMode){detectTransformGestures { centroid,pan,gestureZoom,_ ->
                if(gestureZoom!=1f||scale>1f||fitMode!=MangaFit.PAGE)zoom(scale*gestureZoom,centroid,pan)
            }}){
            Image(image,contentDescription=description,contentScale=fitMode.contentScale,
                modifier=Modifier.fillMaxSize().graphicsLayer{scaleX=scale;scaleY=scale;translationX=offset.x;translationY=offset.y})
        }
        if(showControls) Row(Modifier.align(Alignment.TopEnd).padding(4.dp),verticalAlignment=Alignment.CenterVertically){
            Surface(tonalElevation=4.dp,shape=MaterialTheme.shapes.small){
                Row(verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick={zoom(scale-.25f)},enabled=scale>1f){Text("−")}
                    TextButton(onClick={scale=1f;offset=Offset.Zero}){Text(if(scale==1f)"Fit" else "${(scale*100).toInt()}%")}
                    TextButton(onClick={zoom(scale+.25f)},enabled=scale<4f){Text("+")}
                }
            }
        }
    }
}
