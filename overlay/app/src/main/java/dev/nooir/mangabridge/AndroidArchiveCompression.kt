package dev.nooir.mangabridge

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.nooir.bridge.ArchivePage
import dev.nooir.bridge.SmartArchiveCompression
import dev.nooir.bridge.SmartArchiveEncoder
import java.io.ByteArrayOutputStream

/** Opt-in archive compression adapter. No conversion or UI defaults are changed here. */
object AndroidArchiveCompression {
    fun encode(page: ArchivePage, mode: SmartArchiveCompression.Mode): ArchivePage =
        SmartArchiveEncoder.encode(page,mode) { bytes ->
            val options=BitmapFactory.Options().apply {
                inScaled=false
                inPreferredConfig=Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)?.let { bitmap ->
                object : SmartArchiveEncoder.Decoded {
                    override val width get()=bitmap.width
                    override val height get()=bitmap.height
                    override fun row(y:Int,pixels:IntArray) {
                        bitmap.getPixels(pixels,0,width,0,y,width,1)
                    }
                    override fun jpeg(quality:Int):ByteArray? =
                        ByteArrayOutputStream().use { out ->
                            if(bitmap.compress(Bitmap.CompressFormat.JPEG,quality,out)) out.toByteArray() else null
                        }
                    override fun close() { bitmap.recycle() }
                }
            }
        }
}
