package dev.nooir.bridge

import java.util.zip.Deflater
import kotlin.math.log10

/** Experimental shared selection policy. Platform codecs supply decoded rows. */
object SmartArchiveCompression {
    enum class Mode { ORIGINAL, HIGH, BALANCED, SMALL }
    data class Quality(val exact: Boolean, val psnr: Double, val darkRecall: Double,
        val worstTileMse: Double, val alphaMatches: Boolean)
    data class Candidate<T>(val value: T, val bytes: ByteArray, val width: Int, val height: Int,
        val quality: Quality)

    // Measure the actual raw DEFLATE payload used by the existing ZIP writers.
    // PNG and JPG names have equal length; final book metadata still needs checking.
    fun zipPayloadSize(bytes: ByteArray): Long {
        val d = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            d.setInput(bytes); d.finish()
            val scratch = ByteArray(8192)
            var size = 0L
            while (!d.finished()) {
                val n = d.deflate(scratch)
                check(n > 0 || d.finished())
                size += n
            }
            return size
        } finally { d.end() }
    }

    /** Evaluate decoded ARGB rows, with bounded scratch space and no resolution change. */
    fun compare(width: Int, height: Int, original: (Int, IntArray) -> Unit,
        candidate: (Int, IntArray) -> Unit): Quality {
        require(width > 0 && height > 0)
        val a = IntArray(width); val b = IntArray(width)
        val tiles = (width - 1) / 128 + 1
        val errors = LongArray(tiles); val counts = LongArray(tiles)
        var total = 0L; var worst = 0.0; var dark = 0L; var retained = 0L
        var alpha = true
        for (y in 0 until height) {
            original(y,a); candidate(y,b)
            for (x in 0 until width) {
                val p = a[x]; val q = b[x]
                if (p ushr 24 != q ushr 24) alpha = false
                val dr = ((p ushr 16) and 255) - ((q ushr 16) and 255)
                val dg = ((p ushr 8) and 255) - ((q ushr 8) and 255)
                val db = (p and 255) - (q and 255)
                val err = (dr*dr+dg*dg+db*db).toLong()
                total += err; errors[x/128] += err; counts[x/128] += 3L
                fun luma(v:Int) = (((v ushr 16) and 255)*299+((v ushr 8) and 255)*587+(v and 255)*114)/1000
                if (luma(p)<80) { dark++; if(luma(q)<128) retained++ }
            }
            if (y%128==127 || y==height-1) {
                for(i in errors.indices) worst=maxOf(worst, errors[i].toDouble()/counts[i])
                errors.fill(0); counts.fill(0)
            }
        }
        val mse = total.toDouble()/(width.toLong()*height*3)
        return Quality(total==0L && alpha, if(mse==0.0) Double.POSITIVE_INFINITY else 10*log10(65025/mse),
            if(dark==0L) 1.0 else retained.toDouble()/dark, worst, alpha)
    }

    private fun accepts(q: Quality, mode: Mode): Boolean {
        if (!q.alphaMatches) return false
        if (q.exact) return true
        return when(mode) {
            Mode.ORIGINAL -> false
            Mode.HIGH -> q.psnr>=42 && q.darkRecall>=.999 && q.worstTileMse<=100
            Mode.BALANCED -> q.psnr>=36 && q.darkRecall>=.995 && q.worstTileMse<=225
            Mode.SMALL -> q.psnr>=32 && q.darkRecall>=.990 && q.worstTileMse<=400
        }
    }

    /** Original always wins ties. A lossy choice must beat lossless by >3%. */
    fun <T> choose(original: Candidate<T>, alternatives: Sequence<Candidate<T>>, mode: Mode): Candidate<T> {
        if(mode==Mode.ORIGINAL) return original
        val baseline=zipPayloadSize(original.bytes)
        var best=original; var bestSize=baseline
        var lossless=original; var losslessSize=baseline
        for(c in alternatives) {
            if(c.width!=original.width || c.height!=original.height || c.bytes.isEmpty() || !accepts(c.quality,mode)) continue
            val size=zipPayloadSize(c.bytes)
            if(size<bestSize) { best=c; bestSize=size }
            if(c.quality.exact && size<losslessSize) { lossless=c; losslessSize=size }
        }
        return if(!best.quality.exact && losslessSize<=bestSize*1.03) lossless else best
    }
}
