import dev.nooir.bridge.SmartArchiveCompression as S
import java.awt.image.BufferedImage
import java.awt.Color
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.random.Random

private fun encode(img:BufferedImage, format:String, quality:Float=1f):ByteArray {
    val out=ByteArrayOutputStream()
    if(format=="png") check(ImageIO.write(img,format,out)) else {
        val writer=ImageIO.getImageWritersByFormatName("jpeg").next()
        try { ImageIO.createImageOutputStream(out).use { stream ->
            writer.output=stream
            val p=writer.defaultWriteParam
            p.compressionMode=ImageWriteParam.MODE_EXPLICIT; p.compressionQuality=quality
            writer.write(null,javax.imageio.IIOImage(img,null,null),p)
        }} finally { writer.dispose() }
    }
    return out.toByteArray()
}
private fun row(img:BufferedImage):(Int,IntArray)->Unit = { y, dst -> img.getRGB(0,y,img.width,1,dst,0,img.width); Unit }
fun main() {
    val w=2400; val h=3200
    for(texture in listOf(false,true)) {
        val img=BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
        val rng=Random(49)
        val line=IntArray(w)
        for(y in 0 until h) {
            for(x in 0 until w) {
                val v=if(texture) (190+(x/60+y/80)%25+rng.nextInt(-12,13)).coerceIn(0,255) else 255
                line[x]=v*0x010101
            }
            img.setRGB(0,y,w,1,line,0,w)
        }
        val g=img.createGraphics()
        g.color=Color.BLACK
        for(y in 80 until h step 350) {g.drawRect(60,y,w-120,280); g.drawString("Fine dialogue 12345",100,y+50)}
        g.dispose()
        val png=encode(img,"png")
        val q=S.Quality(true,Double.POSITIVE_INFINITY,1.0,0.0,true)
        val original=S.Candidate("PNG",png,w,h,q)
        fun candidates()=sequence {
            for(quality in listOf(.95f,.88f,.78f)) {
                val jpeg=encode(img,"jpeg",quality)
                val decoded=ImageIO.read(ByteArrayInputStream(jpeg))
                val evidence=S.compare(w,h,row(img),row(decoded))
                decoded.flush()
                yield(S.Candidate("JPEG $quality",jpeg,w,h,evidence))
            }
        }
        val all=candidates().toList()
        val best=S.choose(original,all.asSequence(),S.Mode.BALANCED)
        check(S.zipPayloadSize(best.bytes)<=S.zipPayloadSize(png))
        check(best.width==w && best.height==h)
        check(S.choose(original,sequence { error("Original must bypass codecs") },S.Mode.ORIGINAL)===original)
        check(S.choose(original,sequenceOf(S.Candidate("bad",byteArrayOf(1),w,h,q.copy(exact=false,psnr=10.0))),S.Mode.SMALL)===original)
        check(S.choose(original,sequenceOf(S.Candidate("wrong size",byteArrayOf(1),w-1,h,q)),S.Mode.SMALL)===original)
        check(S.choose(original,sequenceOf(S.Candidate("alpha",byteArrayOf(1),w,h,q.copy(alphaMatches=false))),S.Mode.SMALL)===original)
        println("texture=$texture original="+S.zipPayloadSize(png)+" selected="+best.value+" bytes="+S.zipPayloadSize(best.bytes)+" PSNR="+best.quality.psnr)
        img.flush()
    }
    println("PASS shared selector: full resolution, actual JPEG decode, fallback, quality and alpha gates")
}
