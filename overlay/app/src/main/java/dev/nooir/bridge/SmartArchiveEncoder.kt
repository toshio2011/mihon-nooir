package dev.nooir.bridge

import java.util.concurrent.CancellationException

/** A platform codec decodes and encodes one page at a time. */
object SmartArchiveEncoder {
    interface Decoded : AutoCloseable {
        val width: Int
        val height: Int
        fun row(y: Int, pixels: IntArray)
        fun jpeg(quality: Int): ByteArray?
    }
    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Original returns without touching the codecs. Candidate failures keep the baseline. */
    fun encode(page: ArchivePage, mode: SmartArchiveCompression.Mode,
        decode: (ByteArray) -> Decoded?): ArchivePage {
        if (mode == SmartArchiveCompression.Mode.ORIGINAL || page.imageType != ArchiveImageType.PNG) return page
        val original = attempt { decode(page.imagePng) } ?: return page
        return original.use { source ->
            if (source.width != page.width || source.height != page.height) return@use page
            val baseline = SmartArchiveCompression.Candidate(ArchiveImageType.PNG, page.imagePng,
                page.width, page.height, SmartArchiveCompression.Quality(true, Double.POSITIVE_INFINITY, 1.0, 0.0, true))
            fun candidate(bytes: ByteArray, type: ArchiveImageType): SmartArchiveCompression.Candidate<ArchiveImageType>? {
                val decoded = attempt { decode(bytes) } ?: return null
                return decoded.use { target ->
                    if (target.width != page.width || target.height != page.height) return@use null
                    val q = attempt { SmartArchiveCompression.compare(page.width,page.height,source::row,target::row) }
                        ?: return@use null
                    // Never label a changed image as lossless PNG.
                    if (type == ArchiveImageType.PNG && !q.exact) return@use null
                    SmartArchiveCompression.Candidate(type,bytes,target.width,target.height,q)
                }
            }
            val alternatives = sequence {
                attempt { PngLosslessRepack.optimize(page.imagePng) }?.let { bytes ->
                    candidate(bytes,ArchiveImageType.PNG)?.let { yield(it) }
                }
                val qualities = when(mode) {
                    SmartArchiveCompression.Mode.HIGH -> listOf(95)
                    SmartArchiveCompression.Mode.BALANCED -> listOf(95,88)
                    SmartArchiveCompression.Mode.SMALL -> listOf(95,88,78)
                    SmartArchiveCompression.Mode.ORIGINAL -> emptyList()
                }
                for (quality in qualities) {
                    val bytes = attempt { source.jpeg(quality) } ?: continue
                    candidate(bytes,ArchiveImageType.JPEG)?.let { yield(it) }
                }
            }
            val best = SmartArchiveCompression.choose(baseline,alternatives,mode)
            if (best === baseline) page else page.copy(imagePng=best.bytes,imageType=best.value)
        }
    }
}
