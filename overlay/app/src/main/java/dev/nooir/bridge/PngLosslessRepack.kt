package dev.nooir.bridge

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/** Lossless candidate: recompress PNG scanlines without changing filters, samples,
 * palette, color metadata, dimensions or transparency. Invalid/oversized data is rejected.
 */
object PngLosslessRepack {
    private val signature = byteArrayOf(137.toByte(),80,78,71,13,10,26,10)
    private const val MAX_ENCODED = 32 * 1024 * 1024
    private const val MAX_INFLATED = 64 * 1024 * 1024
    private data class Chunk(val start: Int, val length: Int, val type: String)

    fun optimize(png: ByteArray): ByteArray? {
        if (png.size !in 33..MAX_ENCODED || !png.copyOfRange(0,8).contentEquals(signature)) return null
        return try { repack(png) } catch (_: IllegalArgumentException) { null }
        catch (_: java.util.zip.DataFormatException) { null }
    }

    private fun repack(png: ByteArray): ByteArray? {
        fun intAt(i: Int): Int =
            ((png[i].toInt() and 255) shl 24) or ((png[i+1].toInt() and 255) shl 16) or
            ((png[i+2].toInt() and 255) shl 8) or (png[i+3].toInt() and 255)
        val chunks = mutableListOf<Chunk>()
        val input = ByteArrayOutputStream()
        var pos = 8
        var sawData = false
        var endedData = false
        while (pos < png.size) {
            require(png.size-pos >= 12 && chunks.size < 10000)
            val len = intAt(pos)
            require(len >= 0 && len <= png.size-pos-12)
            val type = String(png,pos+4,4,Charsets.US_ASCII)
            val crc = CRC32().apply { update(png,pos+4,len+4) }
            require(crc.value.toInt() == intAt(pos+8+len))
            if (chunks.isEmpty()) require(type=="IHDR" && len==13)
            // Animated PNG is outside the static manga-page contract.
            if (type in setOf("acTL","fcTL","fdAT")) return null
            if (type=="IDAT") {
                require(!endedData)
                input.write(png,pos+8,len)
                sawData=true
            } else if (sawData) endedData=true
            chunks += Chunk(pos,len,type)
            pos += len+12
            if (type=="IEND") { require(len==0 && pos==png.size); break }
        }
        require(sawData && chunks.last().type=="IEND")
        val original=input.toByteArray()
        val compressed=ByteArrayOutputStream()
        val inflater=Inflater()
        val deflater=Deflater(Deflater.BEST_COMPRESSION)
        try {
            inflater.setInput(original)
            DeflaterOutputStream(compressed,deflater,8192).use { stream ->
                val buffer=ByteArray(8192)
                var total=0L
                while (!inflater.finished()) {
                    val n=inflater.inflate(buffer)
                    require(n>0 || inflater.finished())
                    total+=n
                    require(total<=MAX_INFLATED)
                    stream.write(buffer,0,n)
                }
                require(inflater.remaining==0 && total>0)
            }
        } finally { inflater.end(); deflater.end() }
        val data=compressed.toByteArray()
        val out=ByteArrayOutputStream()
        out.write(signature)
        fun writeInt(n:Int) { for(shift in listOf(24,16,8,0)) out.write((n ushr shift) and 255) }
        var written=false
        for(c in chunks) {
            if(c.type!="IDAT") out.write(png,c.start,c.length+12)
            else if(!written) {
                val type="IDAT".toByteArray(Charsets.US_ASCII)
                writeInt(data.size); out.write(type); out.write(data)
                writeInt(CRC32().apply { update(type); update(data) }.value.toInt())
                written=true
            }
        }
        return out.toByteArray().takeIf { !it.contentEquals(png) }
    }
}
