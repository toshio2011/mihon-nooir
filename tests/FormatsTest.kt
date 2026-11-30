import dev.nooir.bridge.*
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import java.io.ByteArrayInputStream

fun contents(bytes: ByteArray): Map<String,ByteArray> {
 val files=linkedMapOf<String,ByteArray>()
 ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
  while (true) {
   val e=z.nextEntry ?: break
   files[e.name]=z.readBytes()
  }
 }
 return files
}
fun main() {
 val m=ExtendedMetadata("A & B <Test>", "Writer", "Artist", "A description <&>", listOf("Action", "Fantasy"), "Publisher", "ja", "Manga Title", "id-123", "https://example.org")
 for (fmt in listOf(ExportFormat.CBZ, ExportFormat.EPUB)) {
  val out=ByteArrayOutputStream()
  val n=BookArchiveWriter.write(fmt, sequenceOf(
    ArchivePage("Chapter 1", byteArrayOf(1,2,3), 480,800),
    ArchivePage("Chapter 2", byteArrayOf(4,5,6), 480,800)
  ),out,m)
  check(n==2)
  val files=contents(out.toByteArray())
  if(fmt==ExportFormat.CBZ) {
   val c=String(files.getValue("ComicInfo.xml"))
   check(c.contains("A &amp; B &lt;Test&gt;")); check(c.contains("Bookmark=\"Chapter 2\"")); check(files.containsKey("nooir-metadata.json"))
  } else {
   check(files.keys.first()=="mimetype"); check(String(files.getValue("mimetype"))=="application/epub+zip")
   val opf=String(files.getValue("OEBPS/package.opf"))
   check(opf.contains("<dc:creator>Writer</dc:creator>")); check(opf.contains("<dc:description>A description &lt;&amp;&gt;</dc:description>")); check(opf.contains("page-progression-direction=\"rtl\""))
   check(String(files.getValue("OEBPS/nav.xhtml")).contains("Chapter 2"))
   check(files.containsKey("META-INF/nooir-metadata.json"))
  }
 }
 // EPUB 3 must not output empty Dublin Core elements (EPUBCheck RSC-005).
 val sparse = ByteArrayOutputStream()
 val sparseMeta = m.copy(title = "", author = "", publisher = "", rights = "", description = "", language = "", genres = emptyList())
 check(BookArchiveWriter.write(ExportFormat.EPUB,
    sequenceOf(ArchivePage("Page", byteArrayOf(1,2,3), 480,800)), sparse, sparseMeta) == 1)
 val sparseOpf = String(contents(sparse.toByteArray()).getValue("OEBPS/package.opf"))
 check(sparseOpf.contains("<dc:title>Untitled</dc:title>"))
 check(sparseOpf.contains("<dc:language>und</dc:language>"))
 for (tag in listOf("creator", "publisher", "rights", "description", "subject")) {
   check(!sparseOpf.contains("<dc:" + tag + ">")) { "Unexpected empty optional EPUB 3 field: " + tag }
 }
 // Every device picker consumes this shared list; keep XTEink and BOOX adjacent.
 val ids=NooirDeviceProfiles.builtins.map { it.id }
 val xteinkIds=listOf("X4","X3","X4_PRO","X4_CLASSIC")
 val booxIds=ids.filter { it.startsWith("BOOX_") }
 check(ids.size==ids.distinct().size) { "Duplicate device ID" }
 check(ids.take(xteinkIds.size)==xteinkIds) { "Keep existing XTEink order and default" }
 check(booxIds.isNotEmpty() && ids.drop(xteinkIds.size).take(booxIds.size)==booxIds) {
  "BOOX presets must be contiguous immediately after XTEink"
 }
 check("BOOX_PICCO" in booxIds)
 check(NooirDeviceProfiles.forId("BOOX_PICCO").let {
  it.width==480 && it.height==800 && it.autoFormat==ExportFormat.EPUB &&
   it.formats==setOf(ExportFormat.EPUB,ExportFormat.EPUB2) && !it.xteinkWifi
 }) { "Picco compatibility must not change when reordering" }
 // Firmware choice is model-specific, never inferred from BOOX branding.
 val piccoCrossPoint=NooirDeviceProfiles.crossPointId("BOOX_PICCO")
 check(NooirDeviceProfiles.isCrossPoint(piccoCrossPoint))
 check(NooirDeviceProfiles.stockId(piccoCrossPoint)=="BOOX_PICCO")
 check(NooirDeviceProfiles.forId(piccoCrossPoint).let {
  it.width==480 && it.height==800 && it.xteinkWifi &&
   it.autoFormat==ExportFormat.XTCH &&
   it.formats==setOf(ExportFormat.EPUB,ExportFormat.EPUB2,ExportFormat.XTC,ExportFormat.XTCH)
 })
 check(ExportFormat.XTC.resolved(piccoCrossPoint)==ExportFormat.XTC)
 check(ExportFormat.XTCH.resolved(piccoCrossPoint)==ExportFormat.XTCH)
 check(runCatching { ExportFormat.XTC.resolved("BOOX_PICCO") }.isFailure)
 for(id in booxIds.filter { it!="BOOX_PICCO" }) {
  check(!NooirDeviceProfiles.supportsFirmwareChoice(id))
  check(!NooirDeviceProfiles.forId(id).xteinkWifi)
  check(runCatching { NooirDeviceProfiles.forId(id+":CROSSPOINT") }.isFailure)
  check(NooirDeviceProfiles.transferHint(id).contains("BOOXDrop"))
 }
 check(NooirDeviceProfiles.transferHint("BOOX_PICCO").contains("Tiles"))
 check(NooirDeviceProfiles.transferHint("KINDLE_PW12").contains("Send to Kindle"))
 check(NooirDeviceProfiles.transferHint("KOBO_CLARA_BW").contains("USB"))
 val newReaders=linkedMapOf("X4_CLASSIC_CP" to (480 to 800),
  "SEEED_STICKY_CP" to (480 to 800), "M5_PAPERMONO_CP" to (480 to 800),
  "METALIO_EINK4_CP" to (480 to 800), "EEGO_A4_CP" to (552 to 768),
  "ONEPAGE_CP" to (480 to 800))
 val additionalIds=newReaders.keys.drop(1).map(NooirDeviceProfiles::stockId)
 check(ids.drop(xteinkIds.size+booxIds.size).take(additionalIds.size)==additionalIds)
 for((id,dimensions) in newReaders) {
  val p=NooirDeviceProfiles.forId(id)
  check(p.width==dimensions.first && p.height==dimensions.second)
  val stockId=NooirDeviceProfiles.stockId(id)
  val stock=NooirDeviceProfiles.forId(stockId)
  check(stockId != id && NooirDeviceProfiles.crossPointId(stockId)==id && NooirDeviceProfiles.crossPointId(id)==id)
  check(NooirDeviceProfiles.isCrossPoint(id) && !NooirDeviceProfiles.isCrossPoint(stockId))
  check(NooirDeviceProfiles.supportsFirmwareChoice(stockId))
  check(p.name==stock.name && !p.name.endsWith("(CrossPoint)"))
  check(stock.width==p.width && stock.height==p.height && !stock.xteinkWifi)
  check(stock.autoFormat==ExportFormat.EPUB && stock.formats==setOf(ExportFormat.EPUB,ExportFormat.EPUB2))
  check(stock.note.contains("unverified"))
  check(ExportFormat.AUTO.resolved(stockId)==ExportFormat.EPUB)
  check(runCatching { ExportFormat.XTC.resolved(stockId) }.isFailure)
  check(runCatching { ExportFormat.XTCH.resolved(stockId) }.isFailure)
  check(NooirDeviceProfiles.builtins.count { it.name==stock.name }==1)
  check(id !in ids && stockId in ids)
  check(p.xteinkWifi && p.autoFormat==ExportFormat.XTCH)
  check(p.formats==setOf(ExportFormat.XTC,ExportFormat.XTCH,ExportFormat.EPUB,ExportFormat.EPUB2))
  check(ExportFormat.XTC.resolved(id)==ExportFormat.XTC)
  check(ExportFormat.XTCH.resolved(id)==ExportFormat.XTCH)
  check(NooirDeviceProfiles.supportsFirmwareChoice(id))
  check(runCatching { ExportFormat.CBZ.resolved(id) }.isFailure)
 }
 println("PASS: six legacy CrossPoint IDs preserved; single hardware entry, explicit firmware choice, stock fallback and picker order")
 println("PASS: model-specific firmware profile and external transfer guidance")
 println("PASS: shared device ordering and Picco compatibility")
 check(ExportFormat.AUTO.resolved("X4")==ExportFormat.XTCH)
 check(ExportFormat.AUTO.resolved("X3")==ExportFormat.XTCH)
 check(ExportFormat.AUTO.resolved("X4_PRO")==ExportFormat.XTCH)
 check(NooirDeviceProfiles.forId("X4_PRO").width==480)
 check(NooirDeviceProfiles.forId("X4_PRO").height==800)
 check(ExportFormat.AUTO.resolved("KINDLE_PW12")==ExportFormat.EPUB)
 check(ExportFormat.AUTO.resolved("KOBO_CLARA_BW")==ExportFormat.CBZ)
 check(ExportFormat.AUTO.resolved("BOOX_PALMA")==ExportFormat.CBZ)
 check(NooirDeviceProfiles.forId("CUSTOM:600x800").width==600)
 check(ExportFormat.AUTO.resolved("CUSTOM:600x800")==ExportFormat.EPUB)
 check(runCatching { ExportFormat.XTCH.resolved("KINDLE_PW12") }.isFailure)
 check(runCatching { ExportFormat.EPUB.resolved("MISSING") }.isFailure)
 check(runCatching { NooirDeviceProfiles.custom(4096,4096) }.isFailure)
 check(runCatching { ExportFormat.XTCH.resolved("CUSTOM:480x801") }.isFailure)
 check(ExportFormat.EPUB2.resolved("CUSTOM:480x801")==ExportFormat.EPUB2)
 check(!NooirDeviceProfiles.forId("KINDLE_PW12").xteinkWifi)
 check(NooirDeviceProfiles.forId("X4").xteinkWifi)
 mixedArchiveRegression(m)
 println("EPUB/CBZ metadata and TOC tests passed")
}

// Actual decodable PNG/JPEG, both cover choices, chapter grouping, legacy defaults.
private fun mixedArchiveRegression(meta: ExtendedMetadata) {
 val width=2400; val height=3200
 val bitmap=java.awt.image.BufferedImage(width,height,java.awt.image.BufferedImage.TYPE_BYTE_GRAY)
 val g=bitmap.createGraphics()
 try {
  g.color=java.awt.Color.WHITE; g.fillRect(0,0,width,height)
  g.color=java.awt.Color.BLACK
  g.drawString("Small dialogue and line art",40,40)
  g.drawLine(20,60,width-20,height-20)
 } finally { g.dispose() }
 fun encode(format:String)=ByteArrayOutputStream().also {
  check(javax.imageio.ImageIO.write(bitmap,format,it))
 }.toByteArray()
 val png=encode("png"); val jpg=encode("jpeg")
 bitmap.flush()
 fun pages(jpegCover:Boolean)=sequenceOf(
  ArchivePage("A",if(jpegCover) jpg else png,width,height,true,if(jpegCover) ArchiveImageType.JPEG else ArchiveImageType.PNG),
  ArchivePage("A",if(jpegCover) png else jpg,width,height,false,if(jpegCover) ArchiveImageType.PNG else ArchiveImageType.JPEG),
  ArchivePage("B",png,width,height))
 val outputDir=System.getenv("NOOIR_OUTPUT_DIR")?.let { java.io.File(it).apply { mkdirs() } }
 for(fmt in listOf(ExportFormat.CBZ,ExportFormat.EPUB,ExportFormat.EPUB2))
  for(group in if(fmt==ExportFormat.CBZ) listOf(1) else listOf(0,1,2))
   for(jpegCover in listOf(false,true)) {
    val out=ByteArrayOutputStream()
    check(BookArchiveWriter.write(fmt,pages(jpegCover),out,meta,group)==3)
    val bytes=out.toByteArray()
    val entries=contents(bytes)
    val prefix=if(fmt==ExportFormat.CBZ) "pages/" else "OEBPS/images/"
    val suffixes=if(jpegCover) listOf("jpg","png","png") else listOf("png","jpg","png")
    for((i,ext) in suffixes.withIndex()) {
     val name="p%05d.%s".format(i+1,ext)
     val encoded=entries.getValue(prefix+name)
     check(encoded.contentEquals(if(ext=="jpg") jpg else png))
     val decoded=javax.imageio.ImageIO.read(ByteArrayInputStream(encoded))
     check(decoded.width==width && decoded.height==height)
     decoded.flush()
     if(fmt!=ExportFormat.CBZ) {
      val opf=String(entries.getValue("OEBPS/package.opf"))
      check(opf.contains("href=\"images/$name\" media-type=\"image/"+(if(ext=="jpg") "jpeg" else "png")+"\""))
      check(entries.filterKeys { it.startsWith("OEBPS/text/") }.values.any { String(it).contains("../images/$name") })
     }
    }
    if(fmt==ExportFormat.CBZ) check(String(entries.getValue("ComicInfo.xml")).contains("PageCount>3<"))
    if(fmt!=ExportFormat.CBZ && group==1 && jpegCover) {
     outputDir?.resolve("MihonNooir_Mixed_"+fmt.name+".epub")?.writeBytes(bytes)
    }
   }
 val invalid=ArchivePage("A",png,width,height,false,ArchiveImageType.JPEG)
 check(runCatching { BookArchiveWriter.write(ExportFormat.CBZ,sequenceOf(invalid),ByteArrayOutputStream(),meta) }.isFailure)
 // Stream a synthetic 200-page archive using two pre-encoded fixtures.
 val longOut=ByteArrayOutputStream()
 check(BookArchiveWriter.write(ExportFormat.CBZ,sequence {
  repeat(200) { i ->
   yield(ArchivePage("Chapter "+(i/20),if(i%2==0) png else jpg,width,height,
    imageType=if(i%2==0) ArchiveImageType.PNG else ArchiveImageType.JPEG))
  }
 },longOut,meta)==200)
 val longEntries=contents(longOut.toByteArray())
 check(longEntries.keys.count { it.startsWith("pages/") }==200)
 check(longEntries.getValue("pages/p00200.jpg").contentEquals(jpg))
 println("PASS mixed PNG/JPEG CBZ, EPUB2/3 (grouped and single), both cover types, invalid JPEG and 200-page archive")
}
