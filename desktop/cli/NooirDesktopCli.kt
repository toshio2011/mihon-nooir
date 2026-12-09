package dev.nooir.desktop

import dev.nooir.bridge.*
import dev.nooir.mangabridge.MangaConversionOptions
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import javax.imageio.IIOImage
import javax.imageio.ImageWriteParam

/**
 * Decode only after inspecting image dimensions with ImageIO's metadata reader.
 *
 * Calling ImageIO.read() and checking dimensions afterwards can allocate huge
 * pixel buffers for a tiny, malicious PNG/JPEG/WebP/CBZ entry. Both Windows
 * conversion and reading share this bounded decoding path; Android's source
 * and converter algorithms are not changed.
 */
internal object DesktopImageDecoder {
    // Only explicit raster rendering paths may reduce source resolution.
    // Keep the original strict behavior for lossless/size-only callers.
    private const val MAX_SOURCE_PIXELS = 64_000_000L
    private const val MAX_SOURCE_EDGE = 32_768
    fun decode(bytes: ByteArray, maxPixels: Long = 25_000_000L,
               allowSubsampling: Boolean = false): BufferedImage {
        require(bytes.isNotEmpty() && maxPixels in 1L..25_000_000L) {
            "Invalid image data or desktop pixel budget"
        }
        val imageInput = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
            ?: error("Cannot inspect the page image")
        imageInput.use { stream ->
            val readers = ImageIO.getImageReaders(stream)
            require(readers.hasNext()) { "Unsupported image codec" }
            val decoder = readers.next()
            try {
                decoder.setInput(stream, false, true)
                val width = decoder.getWidth(0)
                val height = decoder.getHeight(0)
                require(width > 0 && height > 0) { "Invalid image dimensions" }
                val pixels = width.toLong() * height.toLong()
                require(pixels <= maxPixels || (allowSubsampling &&
                    width <= MAX_SOURCE_EDGE && height <= MAX_SOURCE_EDGE &&
                    pixels <= MAX_SOURCE_PIXELS)) {
                    "Image dimensions exceed safe desktop pixel limit"
                }
                // Apply ImageIO source subsampling BEFORE allocating the decoded
                // raster. Preserve aspect ratio and the entire double-page spread.
                var sample = 1
                fun sampledSize(edge: Int) = (edge.toLong() + sample - 1) / sample
                while (sampledSize(width) * sampledSize(height) > maxPixels) {
                    sample++
                }
                val params = decoder.defaultReadParam
                if (sample > 1) params.setSourceSubsampling(sample, sample, 0, 0)
                val image = decoder.read(0, params)
                    ?: error("Cannot decode the requested image")
                require(image.width.toLong() == sampledSize(width) &&
                    image.height.toLong() == sampledSize(height) &&
                    image.width.toLong() * image.height.toLong() <= maxPixels) {
                    image.flush()
                    "Decoded image exceeds safe desktop pixel limit or codec ignored subsampling"
                }
                return image
            } finally {
                decoder.dispose()
            }
        }
    }
}

/** Desktop codec adapter reuses the existing dimension-bounded decoder. */
internal object DesktopArchiveCompression {
    fun encode(page: ArchivePage, mode: SmartArchiveCompression.Mode): ArchivePage =
        SmartArchiveEncoder.encode(page, mode) { bytes ->
            val image = DesktopImageDecoder.decode(bytes)
            object : SmartArchiveEncoder.Decoded {
                override val width get() = image.width
                override val height get() = image.height
                override fun row(y: Int, pixels: IntArray) {
                    image.getRGB(0, y, width, 1, pixels, 0, width)
                }
                override fun jpeg(quality: Int): ByteArray? {
                    // Never flatten transparent pages into JPEG.
                    if (image.colorModel.hasAlpha()) return null
                    val rgb = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
                    try {
                        val graphics = rgb.createGraphics()
                        try { graphics.drawImage(image, 0, 0, null) } finally { graphics.dispose() }
                        val writers = ImageIO.getImageWritersByFormatName("jpeg")
                        if (!writers.hasNext()) return null
                        val writer = writers.next()
                        val out = ByteArrayOutputStream()
                        try {
                            ImageIO.createImageOutputStream(out).use { stream ->
                                writer.output = stream
                                val settings = writer.defaultWriteParam
                                settings.compressionMode = ImageWriteParam.MODE_EXPLICIT
                                settings.compressionQuality = quality / 100f
                                writer.write(null, IIOImage(rgb, null, null), settings)
                            }
                            return out.toByteArray()
                        } finally { writer.dispose() }
                    } finally { rgb.flush() }
                }
                override fun close() { image.flush() }
            }
        }
}

/**
 * JVM/Windows feasibility CLI. Compiles against the EXACT Kotlin codec, page planner,
 * grayscale PNG writer, presets and options model used by MangaNooir Android.
 * Not yet a desktop GUI or a Suwayomi downloader.
 */
object NooirDesktopCli {
    private val imageExt = setOf("png", "jpg", "jpeg", "bmp", "gif", "webp")
    private const val MAX_IMAGE_BYTES = 25 * 1024 * 1024
    private const val MAX_IMAGE_PIXELS = 25_000_000L
    private const val MAX_PAGES = 5_000

    private data class SourcePage(
        val name: String, val chapter: String, val cover: Boolean,
        val open: () -> InputStream,
    )
    private data class Rendered(val chapter: String, val cover: Boolean, val page: QuantizedPage)

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            require(args.size % 2 == 0) { "Use --input PATH --output PATH --format EPUB2 --device X4 [--options-token TOKEN] [--title TITLE] [--compression ORIGINAL|HIGH|BALANCED|SMALL]" }
            val flags = args.toList().chunked(2).associate { it[0] to it[1] }
            require(flags.keys.all { it in setOf("--input", "--output", "--format", "--device", "--options-token", "--title", "--compression") }) { "Unknown option" }
            val input = File(flags["--input"] ?: error("Missing --input")).canonicalFile
            val output = File(flags["--output"] ?: error("Missing --output")).canonicalFile
            require(input.isDirectory || (input.isFile && input.extension.lowercase() in (setOf("cbz", "zip") + imageExt))) {
                "Input must be an image, image folder or CBZ/ZIP archive"
            }
            require(!output.exists()) { "Output already exists: $output" }
            require(output.parentFile.isDirectory) { "Output directory does not exist" }
            val device = flags["--device"] ?: "X4"
            val format = ExportFormat.valueOf((flags["--format"] ?: "AUTO").uppercase()).resolved(device)
            require(output.extension.lowercase() == format.extension) {
                "Output extension must be .${format.extension} for $format"
            }
            val options = MangaConversionOptions.fromToken(flags["--options-token"])
            val compression = flags["--compression"]?.let { SmartArchiveCompression.Mode.valueOf(it) }
                ?: SmartArchiveCompression.Mode.ORIGINAL
            val title = (flags["--title"] ?: input.nameWithoutExtension).take(120).ifBlank { "Manga" }
            val profile = NooirDeviceProfiles.forId(device)
            val meta = ExtendedMetadata(title = title,
                direction = if (options.rightToLeft) ReadingDirection.RIGHT_TO_LEFT else ReadingDirection.LEFT_TO_RIGHT)
            val tmp = File.createTempFile(".nooir-export-", ".tmp", output.parentFile)
            try {
                val pageCount = withInput(input) { source ->
                    val sources = source.filter { !it.cover || options.includeCover }
                    require(sources.isNotEmpty()) { "No readable image pages" }
                    require(sources.size <= MAX_PAGES) { "Too many input pages" }
                    val archive = format in setOf(ExportFormat.EPUB, ExportFormat.EPUB2, ExportFormat.CBZ)
                    val w = if (archive && options.orientation == "LANDSCAPE") profile.height else profile.width
                    val h = if (archive && options.orientation == "LANDSCAPE") profile.width else profile.height
                    val depth = if (format == ExportFormat.XTC) 1 else 2
                    val pages = sequence {
                        var lastNonCoverChapter: String? = null
                        for (entry in sources) {
                            val firstInChapter = !entry.cover && entry.chapter != lastNonCoverChapter
                            if (!entry.cover) lastNonCoverChapter = entry.chapter
                            val img = decode(entry.open)
                            val opts = effectivePageOptions(options,entry.cover || namedCover(entry.name),firstInChapter)
                            for (frame in render(img, w, h, depth, opts, fixedFramebuffer = !archive)) {
                                yield(Rendered(entry.chapter, entry.cover, frame))
                            }
                        }
                    }
                    tmp.outputStream().buffered().use { out ->
                        if (archive) {
                            BookArchiveWriter.write(format,
                                pages.map { item ->
                                    val original = ArchivePage(item.chapter, item.page.colorPng ?: GrayscalePng.encode(item.page),
                                        item.page.width, item.page.height, isCover = item.cover)
                                    if (options.epubColor) original else DesktopArchiveCompression.encode(original, compression)
                                }, out, meta, options.epubPagesPerXhtml)
                        } else {
                            val chapters = mutableListOf<BookChapter>()
                            var active: String? = null
                            var chapterStart = 0
                            var count = 0
                            var hasCover = false
                            val quantized = pages.map { item ->
                                if (count == 0 && item.cover) hasCover = true
                                if (!item.cover && item.chapter != active) {
                                    if (active != null) chapters += BookChapter(active!!, chapterStart, count - 1)
                                    active = item.chapter
                                    chapterStart = count
                                }
                                count++
                                item.page
                            }
                            XtcCodec.write(
                                if (format == ExportFormat.XTC) XtcFormat.XTC else XtcFormat.XTCH,
                                quantized, out, output.parentFile,
                                metadata = meta.xtc().copy(coverPage = if (sources.first().cover) 0 else null),
                                direction = meta.direction,
                                extendedMetadataJson = if (options.xtcExtendedMetadata) BookArchiveWriter.jsonMetadata(meta) else null,
                                chapterResolver = { written ->
                                    if (active != null) chapters += BookChapter(active!!, chapterStart, count - 1)
                                    check(written == count && (count == 0 || chapters.isNotEmpty() || hasCover))
                                    chapters
                                },
                            ).pageCount
                        }
                    }
                }
                require(pageCount > 0) { "Empty output" }
                Files.move(tmp.toPath(), output.toPath())
                println("Converted $pageCount pages to $output ($format, $device)")
            } finally {
                tmp.delete()
            }
        } catch (error: Exception) {
            System.err.println("MangaNooir desktop conversion failed: ${error.message}")
            throw error
        }
    }

    private fun <T> withInput(input: File, use: (List<SourcePage>) -> T): T {
        if(input.isFile && input.extension.lowercase() in imageExt) {
            return use(listOf(SourcePage(input.name,input.nameWithoutExtension,false){input.inputStream()}))
        }
        if (input.isDirectory) {
            val files = input.walkTopDown().filter { it.isFile && it.extension.lowercase() in imageExt }.toList()
            require(files.size <= MAX_PAGES) { "Too many source files" }
            val sorted = files.sortedWith { a, b ->
                val aRel = a.relativeTo(input).invariantSeparatorsPath
                val bRel = b.relativeTo(input).invariantSeparatorsPath
                NaturalPageOrder.compare(aRel, bRel)
            }
            val sources = sorted.map { file ->
                val rel = file.relativeTo(input).invariantSeparatorsPath
                val cover = !rel.contains('/') && file.nameWithoutExtension.equals("cover", ignoreCase = true)
                SourcePage(rel, if (cover) "Cover" else file.parentFile.takeIf { it != input }?.name?.replace(Regex("^[0-9]{4}__"), "") ?: input.name,
                    cover) { file.inputStream() }
            }.sortedWith(compareBy<SourcePage> { !it.cover })
            return use(sources)
        }
        ZipFile(input).use { zip ->
            val entries = zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in imageExt }
                .sortedWith { a, b -> NaturalPageOrder.compare(a.name, b.name) }
                .take(MAX_PAGES + 1).toList()
            require(entries.size <= MAX_PAGES) { "Too many archive images" }
            val sources = entries.map { entry ->
                require(entry.size <= MAX_IMAGE_BYTES || entry.size == -1L) { "Image entry too large" }
                val normalized = entry.name.replace('\\', '/')
                val cover = !normalized.contains('/') && normalized.substringBeforeLast('.').equals("cover", true)
                SourcePage(normalized, if (cover) "Cover" else normalized.substringBeforeLast('/', input.nameWithoutExtension),
                    cover) { zip.getInputStream(entry) }
            }.sortedWith(compareBy<SourcePage> { !it.cover })
            return use(sources)
        }
    }

    private fun namedCover(filename:String):Boolean {
        val stem=filename.replace('\\','/').substringAfterLast('/').substringBeforeLast('.').lowercase()
            .replace(Regex("^[0-9]{5}__"),"")
        return stem in setOf("cover","frontcover","folder")
    }

    private fun decode(open: () -> InputStream): BufferedImage {
        val bytes = open().use { input -> input.readNBytes(MAX_IMAGE_BYTES + 1) }
        require(bytes.isNotEmpty() && bytes.size <= MAX_IMAGE_BYTES) { "Invalid or oversized image" }
        return DesktopImageDecoder.decode(bytes, MAX_IMAGE_PIXELS, allowSubsampling = true)
    }

    private fun trimWhite(src: BufferedImage, region: PageRegion): PageRegion {
        val step = maxOf(2, minOf(region.width, region.height) / 300)
        var l = region.right; var t = region.bottom; var r = region.left; var b = region.top
        var samples = 0
        for (y in region.top until region.bottom step step) for (x in region.left until region.right step step) {
            val c = src.getRGB(x, y)
            val brightness = (((c ushr 16) and 255) * 299 + ((c ushr 8) and 255) * 587 + (c and 255) * 114) / 1000
            if (brightness < 240) {
                l = minOf(l, x); t = minOf(t, y); r = maxOf(r, x); b = maxOf(b, y); samples++
            }
        }
        if (samples < 12) return region
        val maxX = region.width * 30 / 100
        val maxY = region.height * 30 / 100
        return PageRegion(
            maxOf(region.left, minOf(l, region.left + maxX)),
            maxOf(region.top, minOf(t, region.top + maxY)),
            minOf(region.right, maxOf(r + step, region.right - maxX)),
            minOf(region.bottom, maxOf(b + step, region.bottom - maxY)),
        ).takeIf { it.width > 0 && it.height > 0 } ?: region
    }

    /** Same guarded trim and orientation logic as Android for detected panels. */
    private fun trimDetectedPanel(src: BufferedImage, region: PageRegion): PageRegion {
        val row = IntArray(region.width)
        var loadedY = -1
        return PanelWhitespaceCrop.trim(region) { x, y ->
            if (loadedY != y) {
                src.getRGB(region.left, y, region.width, 1, row, 0, region.width)
                loadedY = y
            }
            val pixel = row[x - region.left]
            val alpha = (pixel ushr 24) and 255
            val lum = (((pixel ushr 16) and 255) * 299 +
                ((pixel ushr 8) and 255) * 587 + (pixel and 255) * 114) / 1000
            (lum * alpha + 255 * (255 - alpha)) / 255 < 249
        }
    }

    /** Identical source-pixel seam policy to the Android bitmap adapter. */
    private fun safePanelSlices(
        src: BufferedImage, panel: PageRegion, viewWidth: Int, viewHeight: Int,
        rightToLeft: Boolean, overlapPercent: Int,
    ): List<PageRegion> = PanelSafeSlicePlanner.plan(
        panel, viewWidth, viewHeight, rightToLeft, overlapPercent,
    ) { x, y ->
        val pixel = src.getRGB(x, y)
        val alpha = (pixel ushr 24) and 255
        val lum = (((pixel ushr 16) and 255) * 299 +
            ((pixel ushr 8) and 255) * 587 + (pixel and 255) * 114) / 1000
        (lum * alpha + 255 * (255 - alpha)) / 255 < 247
    }

    private data class DetectedPanel(val region: PageRegion, val preserveWhole: Boolean,
        val allowSingleEdgeZoom: Boolean = false)

    private fun inkAt(src: BufferedImage,x: Int,y: Int): Boolean {
        val pixel=src.getRGB(x,y)
        val alpha=(pixel ushr 24) and 255
        val lum=(((pixel ushr 16) and 255)*299+((pixel ushr 8) and 255)*587+(pixel and 255)*114)/1000
        return (lum*alpha+255*(255-alpha))/255 < 247
    }

    private fun recoverInnerPanelsWithinRow(src: BufferedImage,region: PageRegion,
        rightToLeft: Boolean): List<PageRegion>? {
        if (region.width<160 || region.height<240 || region.right>src.width || region.bottom>src.height) return null
        val scale=minOf(1.0,600.0/region.width,900.0/region.height)
        val w=(region.width*scale).toInt().coerceAtLeast(1)
        val h=(region.height*scale).toInt().coerceAtLeast(1)
        if (w<160 || h<240) return null
        val thumb=BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
        try {
            val g=thumb.createGraphics()
            try {
                g.color=Color.WHITE;g.fillRect(0,0,w,h)
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.drawImage(src,0,0,w,h,region.left,region.top,region.right,region.bottom,null)
            } finally { g.dispose() }
            val rgb=thumb.getRGB(0,0,w,h,null,0,w)
            val gray=ByteArray(rgb.size) { i ->
                val c=rgb[i]
                ((((c ushr 16) and 255)*299+((c ushr 8) and 255)*587+(c and 255)*114)/1000).toByte()
            }
            val plan=PanelDetectionCore.detect(w,h,gray,rightToLeft,false)
            if (plan.usedFullPageFallback || plan.preserveSingleFrame || plan.regions.size !in 2..6 ||
                !(plan.reason.startsWith("row-first partition") || plan.reason.contains("slanted") ||
                    plan.reason.contains("framed components"))) return null
            return PanelDetectionCore.sourceRegions(plan,w,h,region.width,region.height,paddingPercent=1)
                .map { PageRegion(it.left+region.left,it.top+region.top,it.right+region.left,it.bottom+region.top) }
        } finally { thumb.flush() }
    }

    /** Same bounded OCR-free panel detector as Android, with a Java2D thumbnail adapter. */
    private fun detectPanels(src: BufferedImage, options: MangaConversionOptions): List<DetectedPanel>? {
        if (options.panelMode != "PANEL_BY_PANEL" && options.panelMode != "ROW_BY_ROW") return null
        if (src.height.toLong() > src.width.toLong() * 3L) return null
        val scale = minOf(1.0, 600.0 / src.width, 900.0 / src.height)
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        val thumbnail = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val graphics = thumbnail.createGraphics()
        try {
            graphics.color = Color.WHITE
            graphics.fillRect(0, 0, w, h)
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.drawImage(src, 0, 0, w, h, null)
        } finally {
            graphics.dispose()
        }
        val rgb = thumbnail.getRGB(0, 0, w, h, null, 0, w)
        val gray = ByteArray(rgb.size) { i ->
            val c = rgb[i]
            ((((c ushr 16) and 255) * 299 + ((c ushr 8) and 255) * 587 +
                (c and 255) * 114) / 1000).toByte()
        }
        val plan = if (options.panelMode == "ROW_BY_ROW")
            PanelDetectionCore.detectRows(w, h, gray)
        else PanelDetectionCore.detect(w,h,gray,options.rightToLeft,options.enlargeOversizedSplits)
        thumbnail.flush()
        if (plan.usedFullPageFallback) return null
        val regions=PanelDetectionCore.sourceRegions(plan,w,h,src.width,src.height,
            PanelDetectionCore.overlapPaddingPercent(options.overlapPercent))
        return regions.mapIndexed { i,r ->
            val sparse=options.layout!="WEBTOON" &&
                PanelSafeSlicePlanner.isSparse(plan.regions[i]) { x,y -> (gray[y*w+x].toInt() and 255)<220 }
            DetectedPanel(r,sparse || (options.panelMode=="PANEL_BY_PANEL" &&
                plan.preserveSingleFrame && plan.regions.size==1),
                options.panelMode=="PANEL_BY_PANEL" && plan.allowSingleEdgeZoom && plan.regions.size==1)
        }
    }

    /** Bounded sample-page preview: identical renderer and dimensions as export.
     * No source modification, archive output or network access. */
    private fun effectivePageOptions(options:MangaConversionOptions,cover:Boolean,firstChapterPage:Boolean):MangaConversionOptions =
        when {
            cover -> options.copy(layout="PAGED",cropWhiteMargins=false,splitSpreads=false,orientation="PORTRAIT",
                overlapPercent=0,panelMode="OFF",showFullPageBeforeSplits=false,contextPeekPercent=0)
            firstChapterPage && options.keepChapterFirstPageWhole -> options.copy(
                layout="PAGED",cropWhiteMargins=false,splitSpreads=false,panelMode="OFF")
            else -> options
        }

    internal data class LocalSample(val bytes:ByteArray,val name:String,val index:Int,val count:Int,
        val cover:Boolean,val firstChapterPage:Boolean)

    /** Inspect one source page using exactly the CLI source ordering, without extracting the archive.
     * Only an explicitly selected local input is read. No source data is modified. */
    internal fun localSample(input:File,index:Int,includeCover:Boolean):LocalSample {
        val source=input.canonicalFile
        require(source.isDirectory || source.isFile && source.extension.lowercase() in (setOf("cbz","zip")+imageExt))
        return withInput(source){items->
            val pages=items.filter{!it.cover || includeCover}
            require(pages.isNotEmpty()){"No readable image pages"}
            val actual=index.coerceIn(0,pages.lastIndex)
            val page=pages[actual]
            val previous=pages.subList(0,actual).lastOrNull{!it.cover}
            val first=!page.cover && previous?.chapter!=page.chapter
            val bytes=page.open().use{it.readNBytes(MAX_IMAGE_BYTES+1)}
            require(bytes.isNotEmpty() && bytes.size<=MAX_IMAGE_BYTES)
            LocalSample(bytes,page.name,actual,pages.size,page.cover || namedCover(page.name),first)
        }
    }

    internal data class SamplePreview(val frames: List<ByteArray>, val truncated: Boolean)
    internal fun previewImage(bytes: ByteArray, device: String, format: ExportFormat,
                              options: MangaConversionOptions, firstChapterPage: Boolean = false,
                              cover:Boolean = false, checkCancelled: () -> Unit = {}): SamplePreview {
        require(bytes.isNotEmpty() && bytes.size <= MAX_IMAGE_BYTES)
        val profile = NooirDeviceProfiles.forId(device)
        require(format != ExportFormat.AUTO && profile.accepts(format))
        val archive = format in setOf(ExportFormat.EPUB, ExportFormat.EPUB2, ExportFormat.CBZ)
        val width = if (archive && options.orientation == "LANDSCAPE") profile.height else profile.width
        val height = if (archive && options.orientation == "LANDSCAPE") profile.width else profile.height
        val effective = effectivePageOptions(options,cover,firstChapterPage)
        val source = DesktopImageDecoder.decode(bytes, MAX_IMAGE_PIXELS, allowSubsampling = true)
        try {
            val frames = mutableListOf<ByteArray>()
            var total = 0L
            var truncated = false
            for (frame in render(source, width, height, if (format == ExportFormat.XTC) 1 else 2,
                effective, fixedFramebuffer = !archive)) {
                checkCancelled()
                if (frames.size >= 12) { truncated = true; break }
                val png = frame.colorPng ?: GrayscalePng.encode(frame)
                if (total + png.size > 24L * 1024 * 1024) { truncated = true; break }
                frames.add(png)
                total += png.size
            }
            require(frames.isNotEmpty()) { "Sample exceeds preview budget" }
            return SamplePreview(frames, truncated)
        } finally { source.flush() }
    }

    private fun render(src: BufferedImage, width: Int, height: Int, depth: Int,
        options: MangaConversionOptions, fixedFramebuffer: Boolean): Sequence<QuantizedPage> = sequence {
        val auto = options.panelMode != "OFF" && options.orientation == "AUTO_FIT"
        val manualRotate = options.orientation == "LANDSCAPE" && width < height
        val manualViewWidth = if (manualRotate) height else width
        val manualViewHeight = if (manualRotate) width else height
        val sourceWhole=PageRegion(0,0,src.width,src.height)
        val sparseWhole=if (options.panelMode=="PANEL_BY_PANEL" && options.layout!="WEBTOON" &&
            src.height.toLong()<=src.width.toLong()*3 &&
            PanelSafeSlicePlanner.isSparse(sourceWhole) { x,y -> inkAt(src,x,y) }) sourceWhole else null
        val detectedPanels=if (sparseWhole!=null) listOf(DetectedPanel(sparseWhole,true)) else detectPanels(src,options)
        val panels=if(detectedPanels!=null && options.cropWhiteMargins)
            detectedPanels.map { if(it.preserveWhole) it else it.copy(region=trimDetectedPanel(src,it.region)) }
        else detectedPanels
        val plannedSlices: List<PanelFitSlice> = when {
            sparseWhole!=null -> listOf(PanelFitSlice(sparseWhole,
                if(auto) PanelAutoFit.landscapeForMaximumFill(sparseWhole,minOf(width,height),maxOf(width,height))
                else manualRotate))
            // Row by Row means exactly one screen per detected horizontal tier.
            // Never split a row again on its internal vertical panel gutters.
            panels != null && options.panelMode == "ROW_BY_ROW" && auto ->
                PanelAutoFit.plan(
                    panels.map { it.region }, minOf(width, height), maxOf(width, height),
                    options.rightToLeft, options.overlapPercent,
                    preserveWholePanels = true,
                )
            panels != null && options.panelMode == "ROW_BY_ROW" ->
                panels.map { PanelFitSlice(it.region, manualRotate) }
            // Row-by-Row never falls through to a non-row viewport slicer
            // if its horizontal detector cannot prove any valid boundaries.
            options.panelMode == "ROW_BY_ROW" && panels == null -> {
                val whole = PageRegion(0, 0, src.width, src.height)
                listOf(PanelFitSlice(whole,
                    if (auto) PanelAutoFit.landscapeFor(whole,
                        minOf(width, height), maxOf(width, height))
                    else manualRotate))
            }
            // Preserve existing safe-corridor splitting, then independently
            // maximize the displayed area of each resulting fragment.
            panels != null && options.panelMode == "PANEL_BY_PANEL" && auto ->
                PanelAutoFit.plan(
                    panels.map { it.region }, minOf(width, height), maxOf(width, height),
                    options.rightToLeft, options.overlapPercent,
                    preserveWholePanels = true,
                ).flatMapIndexed { index, fit ->
                    val vw = if (fit.landscape) maxOf(width, height) else minOf(width, height)
                    val vh = if (fit.landscape) minOf(width, height) else maxOf(width, height)
                    val parts = if(panels[index].preserveWhole) listOf(fit.region)
                    else safePanelSlices(src, fit.region, vw, vh, options.rightToLeft,
                        options.overlapPercent)
                    PanelAutoFit.refitFinalSlices(parts, minOf(width, height), maxOf(width, height))
                }
            panels != null -> panels.flatMap { panel ->
                if(panel.preserveWhole) listOf(panel.region)
                else safePanelSlices(src, panel.region, manualViewWidth, manualViewHeight,
                    options.rightToLeft, options.overlapPercent)
            }.map { PanelFitSlice(it, manualRotate) }
            else -> PageSlicePlanner.plan(
                src.width, src.height, manualViewWidth, manualViewHeight,
                options.layout, options.splitSpreads, options.rightToLeft,
                options.overlapPercent, if (auto) "PORTRAIT" else options.orientation,
            ).map { PanelFitSlice(it, manualRotate) }
        }
        val slices=if(options.panelMode=="PANEL_BY_PANEL" && panels!=null &&
            sparseWhole==null && options.layout!="WEBTOON" && plannedSlices.size<=32) {
            PanelReadableSliceRefiner.refine(plannedSlices,src.width,src.height,minOf(width,height),maxOf(width,height),
                inkAt={x,y -> inkAt(src,x,y)},protectedRegions=panels.filter { it.preserveWhole }.map { it.region },
                autoFit=auto,allowSingleEdgeZoom=panels.size==1 && panels[0].allowSingleEdgeZoom,
                recoverInnerPanels={ recoverInnerPanelsWithinRow(src,it,options.rightToLeft) },
                enlargeOversizedSplits=options.enlargeOversizedSplits,
                minimumScreenFillPercent=options.minimumScreenFillPercent,requireZoomGain=true)
        } else if(options.panelMode=="ROW_BY_ROW" && panels!=null &&
            options.enlargeOversizedSplits && options.layout!="WEBTOON") {
            PanelReadableSliceRefiner.refineRows(plannedSlices,src.width,src.height,minOf(width,height),maxOf(width,height),
                {x,y -> inkAt(src,x,y)},auto,options.minimumScreenFillPercent,
                panels.filter { it.preserveWhole }.map { it.region })
        } else plannedSlices
        // Shared opt-in framing: expand only confirmed, separate panels.
        // Never create a new cut or change default conversion output.
        val framedSlices = if (options.contextPeekPercent > 0 &&
            options.panelMode == "PANEL_BY_PANEL" && options.layout != "WEBTOON" &&
            panels != null && panels.size >= 2 && slices.size == panels.size && panels.none { it.preserveWhole }) {
            val expanded = PanelContextPeek.expand(
                slices.map { it.region }, src.width, src.height, options.contextPeekPercent)
            slices.mapIndexed { index, view -> view.copy(region = expanded[index]) }
        } else slices
        // Windows honors the shared option: insert one intact overview before
        // multiple rendered views, never before an already-unsplit page.
        val addOverview = options.showFullPageBeforeSplits && framedSlices.size > 1
        val displaySlices = if (addOverview)
            listOf(PanelFitSlice(PageRegion(0, 0, src.width, src.height), false)) + framedSlices
        else framedSlices
        for ((sliceIndex, slice) in displaySlices.withIndex()) {
            val isOverview = addOverview && sliceIndex == 0
            val region = slice.region
            val landscape = if (isOverview) false else if (auto) slice.landscape else manualRotate
            val frameWidth = if (auto && !fixedFramebuffer && landscape) maxOf(width, height) else width
            val frameHeight = if (auto && !fixedFramebuffer && landscape) minOf(width, height) else height
            val rotate = fixedFramebuffer && landscape && frameWidth < frameHeight
            val vw = if (rotate) frameHeight else frameWidth
            val vh = if (rotate) frameWidth else frameHeight
            // Already trimmed detected panels retain their safety padding.
            val r = when {
                isOverview || !options.cropWhiteMargins || panels!=null -> region
                options.panelMode=="PANEL_BY_PANEL" && options.layout!="WEBTOON" -> trimDetectedPanel(src,region)
                else -> trimWhite(src,region)
            }
            val scale = minOf(vw.toFloat() / r.width, vh.toFloat() / r.height)
            val dw = (r.width * scale).toInt().coerceIn(1, vw)
            val dh = (r.height * scale).toInt().coerceIn(1, vh)
            val frame = BufferedImage(frameWidth, frameHeight, BufferedImage.TYPE_INT_RGB)
            val g = frame.createGraphics()
            try {
                g.color = Color.WHITE
                g.fillRect(0, 0, frameWidth, frameHeight)
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                if (rotate) {
                    if (options.landscapeClockwise) {
                        g.translate(frameWidth, 0)
                        g.rotate(Math.PI / 2)
                    } else {
                        g.translate(0, frameHeight)
                        g.rotate(-Math.PI / 2)
                    }
                }
                val left = (vw - dw) / 2
                val top = (vh - dh) / 2
                g.drawImage(src, left, top, left + dw, top + dh,
                    r.left, r.top, r.right, r.bottom, null)
            } finally {
                g.dispose()
            }
            val gray = ByteArray(frameWidth * frameHeight)
            val boost = (options.contrast.coerceIn(0, 100) / 50f).coerceIn(0.15f, 2f)
            for (y in 0 until frameHeight) for (x in 0 until frameWidth) {
                val rgb = frame.getRGB(x, y)
                val lum = (((rgb ushr 16) and 255) * 299 + ((rgb ushr 8) and 255) * 587 + (rgb and 255) * 114) / 1000
                gray[y * frameWidth + x] = (128f + (lum - 128f) * boost).toInt().coerceIn(0, 255).toByte()
            }
            val quantized = GrayscaleConverter.quantize(
                frameWidth, frameHeight, gray, depth, options.renderAlgorithm, options.dither
            )
            val color = if (options.epubColor) ByteArrayOutputStream().use {
                check(ImageIO.write(frame, "png", it))
                it.toByteArray()
            } else null
            yield(if (color == null) quantized else quantized.copy(colorPng = color))
        }
    }
}
