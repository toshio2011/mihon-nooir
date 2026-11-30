package dev.nooir.desktop.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.nooir.bridge.ExportFormat
import dev.nooir.desktop.NooirDesktopCli
import dev.nooir.desktop.suwayomi.SuwayomiClient
import dev.nooir.desktop.suwayomi.SuwayomiChapter
import dev.nooir.desktop.suwayomi.SuwayomiOnlineChapter
import dev.nooir.mangabridge.MangaConversionOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

private val sampleSlots = Semaphore(1)

// Preview only the selected chapter, through the same bounded reader API.
// No download-queue or reading-progress mutation is invoked.
internal fun selectedChapterPreviewPage(client:SuwayomiClient, manifest:SuwayomiOnlineChapter,
    index:Int):NooirDesktopCli.LocalSample {
    require(index in 0 until manifest.pageCount)
    return NooirDesktopCli.LocalSample(client.onlinePage(manifest,index),
        "Page ${index+1}",index,manifest.pageCount,false,index==0)
}

@Composable
internal fun ComposeLiveSample(device:String,format:ExportFormat,options:MangaConversionOptions,enabled:Boolean,
    localInput:File?=null,client:SuwayomiClient?=null,mangaId:Int?=null,chapters:List<SuwayomiChapter> = emptyList()) {
    val remote = client!=null && mangaId!=null && chapters.isNotEmpty()
    val chapterIds=chapters.map{it.id}
    var chapterIndex by remember(mangaId,chapterIds){mutableIntStateOf(0)}
    val chapter=chapters.getOrNull(chapterIndex)
    var file by remember(localInput,mangaId,chapterIds){mutableStateOf<File?>(null)}
    var useInput by remember(localInput,mangaId,chapterIds){mutableStateOf(false)}
    var first by remember{mutableStateOf(false)}
    var revision by remember{mutableIntStateOf(0)}
    var sourceIndex by remember(localInput,mangaId,chapter?.id){mutableIntStateOf(0)}
    val source=if(useInput)localInput else file
    val online=useInput && remote
    val automatic=useInput && (localInput!=null || remote)
    val active=source!=null || online
    var manifest by remember(client,mangaId,chapter?.id,online,revision){mutableStateOf<SuwayomiOnlineChapter?>(null)}
    var manifestError by remember(client,mangaId,chapter?.id,online,revision){mutableStateOf(false)}
    LaunchedEffect(client,mangaId,chapter?.id,online,revision,enabled){
        if(!online || !enabled || client==null || mangaId==null || chapter==null)return@LaunchedEffect
        try {
            manifest=sampleSlots.withPermit { withContext(Dispatchers.IO){
                client.openOnlineChapter(mangaId,chapter.id)
            }}
        }catch(e:CancellationException){throw e}
        catch(e:Exception){manifestError=true}
    }
    val currentManifest=manifest
    val coverKey=options.includeCover && !online
    var sample by remember(source,automatic,sourceIndex,coverKey,revision,currentManifest){mutableStateOf<NooirDesktopCli.LocalSample?>(null)}
    var readError by remember(source,automatic,sourceIndex,coverKey,revision,currentManifest){mutableStateOf(false)}
    LaunchedEffect(source,automatic,sourceIndex,coverKey,revision,currentManifest,enabled){
        if(!enabled || !active || online && currentManifest==null)return@LaunchedEffect
        try {
            sample=sampleSlots.withPermit{withContext(Dispatchers.IO){
                if(online) selectedChapterPreviewPage(requireNotNull(client),requireNotNull(currentManifest),sourceIndex)
                else if(automatic) NooirDesktopCli.localSample(requireNotNull(source),sourceIndex,coverKey)
                else {
                    val selected=requireNotNull(source)
                    val bytes=selected.inputStream().use{it.readNBytes(25*1024*1024+1)}
                    require(bytes.isNotEmpty() && bytes.size<=25*1024*1024)
                    NooirDesktopCli.LocalSample(bytes,selected.name,0,1,false,false)
                }
            }}
        }catch(e:CancellationException){throw e}
        catch(e:Exception){readError=true}
    }
    val picked=sample
    var result by remember(picked,device,format,options,first,automatic){mutableStateOf<NooirDesktopCli.SamplePreview?>(null)}
    var error by remember(picked,device,format,options,first,automatic){mutableStateOf(false)}
    var index by remember(picked,device,format,options,first,automatic){mutableIntStateOf(0)}
    LaunchedEffect(picked,device,format,options,first,automatic,enabled) {
        if(picked==null || !enabled) return@LaunchedEffect
        delay(400)
        try {
            result=sampleSlots.withPermit {
                withContext(Dispatchers.IO) {
                    val ctx=kotlin.coroutines.coroutineContext
                    NooirDesktopCli.previewImage(picked.bytes,device,format,options,
                        if(automatic)picked.firstChapterPage else first,cover=automatic && picked.cover){ctx.ensureActive()}
                }
            }
        } catch(e:CancellationException){throw e}
        catch(e:Exception){error=true}
    }
    HorizontalDivider()
    Text("Live conversion preview",style=MaterialTheme.typography.titleMedium)
    if(remote || localInput!=null){
        Text("Preview pages from your selected manga. Changes to conversion settings update the rendered screens.",style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(onClick={
                useInput=!useInput;sourceIndex=0;revision++
                if(!useInput)file=null
            },enabled=enabled){Text(if(useInput)"Hide preview" else "Preview first page")}
            if(useInput)TextButton(onClick={revision++},enabled=enabled){Text("Refresh preview")}
        }
        if(online && chapters.size>1){
            val names=chapters.mapIndexed{i,c->"${i+1}. ${c.name}"}
            Text("Preview chapter",style=MaterialTheme.typography.labelSmall)
            ExportChoice(names[chapterIndex],names,enabled){name->
                chapterIndex=names.indexOf(name);sourceIndex=0;revision++
            }
        }
        if(online && chapter!=null){
            Text(chapter.name,maxLines=1)
            if(!chapter.downloaded)Text("This preview requests pages from the installed source; it does not queue a chapter download.",style=MaterialTheme.typography.bodySmall)
        }
    }else{
        Text("Choose an input comic first, or select an image for a manual preview.",style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(onClick={
                val picker=JFileChooser().apply{
                    fileFilter=FileNameExtensionFilter("Page image","png","jpg","jpeg","webp","bmp","gif")
                    isAcceptAllFileFilterUsed=false
                }
                if(picker.showOpenDialog(null)==JFileChooser.APPROVE_OPTION){
                    file=picker.selectedFile;useInput=false;revision++
                }
            },enabled=enabled){Text("Choose preview image")}
            if(file!=null)TextButton(onClick={file=null},enabled=enabled){Text("Clear preview")}
        }
    }
    if(active){
        if(source!=null)Text(source.name,maxLines=1)
        if(automatic && picked!=null){
            Text(picked.name,style=MaterialTheme.typography.bodySmall,maxLines=1)
            Text(if(picked.cover)"Cover · kept intact" else if(picked.firstChapterPage)"Chapter opening page" else "Content page",style=MaterialTheme.typography.labelSmall)
            Row(verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick={sourceIndex=picked.index-1},enabled=enabled && picked.index>0){Text("Previous page")}
                Text((picked.index+1).toString()+" / "+picked.count)
                TextButton(onClick={sourceIndex=picked.index+1},enabled=enabled && picked.index+1<picked.count){Text("Next page")}
            }
        }else if(!automatic)ConversionToggle("Treat as chapter first page",first,enabled){first=it}
        val data=result
        if(error || readError || manifestError) Text("Could not load or render this page. Check the selected input or source connection, then refresh preview.",color=MaterialTheme.colorScheme.error)
        else if(data==null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else {
            var bitmap by remember(data,index){mutableStateOf<ImageBitmap?>(null)}
            LaunchedEffect(data,index){
                bitmap=withContext(Dispatchers.IO){
                    data.frames[index].inputStream().use{ImageIO.read(it)}?.let{img->
                        try{img.toComposeImageBitmap()}finally{img.flush()}
                    }
                }
            }
            bitmap?.let{Image(it,contentDescription="Rendered sample frame",modifier=Modifier.fillMaxWidth().height(260.dp),contentScale=ContentScale.Fit)}
            Row(verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick={index--},enabled=index>0){Text("Previous screen")}
                Text((index+1).toString()+" / "+data.frames.size+(if(data.truncated)"+" else ""))
                TextButton(onClick={index++},enabled=index+1<data.frames.size){Text("Next screen")}
            }
            if(data.truncated) Text("Preview is limited to the first 12 frames or 24 MiB. Export is not subject to this preview limit.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
