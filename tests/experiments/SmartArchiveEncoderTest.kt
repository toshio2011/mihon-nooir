import dev.nooir.bridge.*
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.imageio.IIOImage
import javax.imageio.ImageWriteParam
import kotlin.random.Random

private fun encode(image: BufferedImage, format: String, quality: Float): ByteArray {
    val bytes=ByteArrayOutputStream()
    val writer=ImageIO.getImageWritersByFormatName(format).next()
    try {
        ImageIO.createImageOutputStream(bytes).use { output ->
            writer.output=output
            val p=writer.defaultWriteParam
            p.compressionMode=ImageWriteParam.MODE_EXPLICIT
            p.compressionQuality=quality
            writer.write(null,IIOImage(image,null,null),p)
        }
    } finally { writer.dispose() }
    return bytes.toByteArray()
}
private fun decode(bytes: ByteArray): SmartArchiveEncoder.Decoded? =
    ImageIO.read(ByteArrayInputStream(bytes))?.let { image ->
        object : SmartArchiveEncoder.Decoded {
            override val width get()=image.width
            override val height get()=image.height
            override fun row(y:Int,pixels:IntArray) {
                image.getRGB(0,y,width,1,pixels,0,width)
            }
            override fun jpeg(quality:Int):ByteArray {
                val rgb=BufferedImage(width,height,BufferedImage.TYPE_INT_RGB)
                val g=rgb.createGraphics()
                try { g.drawImage(image,0,0,null) } finally { g.dispose() }
                return try { encode(rgb,"jpeg",quality/100f) } finally { rgb.flush() }
            }
            override fun close() { image.flush() }
        }
    }

fun main() {
    // Uncompressed input exercises the IDAT repacker, including transparent color samples.
    val source=BufferedImage(480,800,BufferedImage.TYPE_INT_ARGB)
    for(y in 0 until source.height) for(x in 0 until source.width)
        source.setRGB(x,y,((if(x<100) 120 else 255) shl 24) or ((x/20*9) shl 16) or ((y/40*11) shl 8) or 37)
    val raw=encode(source,"png",1f)
    val optimized=checkNotNull(PngLosslessRepack.optimize(raw))
    check(optimized.size<raw.size)
    check(PngLosslessRepack.optimize(raw.copyOf(raw.size-1))==null)
    check(PngLosslessRepack.optimize(raw.copyOf().also { it[20]=(it[20].toInt() xor 1).toByte() })==null)
    val page=ArchivePage("Color",raw,480,800,true)
    check(SmartArchiveEncoder.encode(page,SmartArchiveCompression.Mode.ORIGINAL) { error("Original must bypass decoding") }===page)
    check(SmartArchiveEncoder.encode(page,SmartArchiveCompression.Mode.BALANCED) { null }===page)
    for(mode in SmartArchiveCompression.Mode.values()) {
        val selected=SmartArchiveEncoder.encode(page,mode,::decode)
        check(selected.imageType==ArchiveImageType.PNG)
        check(selected.isCover && selected.chapter=="Color" && selected.width==480 && selected.height==800)
        check(SmartArchiveCompression.zipPayloadSize(selected.imagePng)<=SmartArchiveCompression.zipPayloadSize(raw))
        val restored=ImageIO.read(ByteArrayInputStream(selected.imagePng))
        for(y in 0 until source.height) for(x in 0 until source.width) check(source.getRGB(x,y)==restored.getRGB(x,y))
        restored.flush()
    }
    source.flush()

    // Actual full-resolution textured page. Compare several codecs via the production-facing API.
    val w=2400; val h=3200
    val texture=BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
    val rng=Random(49)
    val row=IntArray(w)
    for(y in 0 until h) {
        for(x in 0 until w) {
            val v=(190+(x/60+y/80)%25+rng.nextInt(-12,13)).coerceIn(0,255)
            row[x]=v*0x010101
        }
        texture.setRGB(0,y,w,1,row,0,w)
    }
    val g=texture.createGraphics()
    try {
        g.color=java.awt.Color.BLACK
        for(y in 80 until h step 350) { g.drawRect(60,y,w-120,280); g.drawString("Fine dialogue 12345",100,y+50) }
    } finally { g.dispose() }
    val baseline=ArchivePage("Texture",encode(texture,"png",.5f),w,h)
    texture.flush()
    val selected=SmartArchiveEncoder.encode(baseline,SmartArchiveCompression.Mode.BALANCED,::decode)
    check(selected.imageType==ArchiveImageType.JPEG)
    check(selected.width==w && selected.height==h)
    check(SmartArchiveCompression.zipPayloadSize(selected.imagePng)<SmartArchiveCompression.zipPayloadSize(baseline.imagePng))
    selected.validateImageType()
    for(format in listOf(ExportFormat.CBZ,ExportFormat.EPUB,ExportFormat.EPUB2)) {
        fun book(p:ArchivePage):ByteArray {
            val out=ByteArrayOutputStream()
            check(BookArchiveWriter.write(format,sequenceOf(page,p),out,ExtendedMetadata("Compression fixture"))==2)
            return out.toByteArray()
        }
        val originalBook=book(baseline)
        val optimizedBook=book(selected)
        check(optimizedBook.size<originalBook.size)
        println(format.name+" original="+originalBook.size+" selected="+optimizedBook.size)
    }
    println("PASS encoder API: PNG CRC validation, exact RGBA, failed decode fallback, original bypass, full-resolution JPEG and smaller CBZ/EPUB2/3")
}
