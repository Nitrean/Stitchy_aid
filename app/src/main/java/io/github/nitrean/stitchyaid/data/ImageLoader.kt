package io.github.nitrean.stitchyaid.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import io.github.nitrean.stitchyaid.core.image.RgbImage
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.max

/** Turns picture and PDF files into plain [RgbImage]s for the pattern scanner. */
object ImageLoader {
    /** Big enough to read every square of a large chart photo, small enough to stay quick. */
    private const val MAX_SIDE = 2200

    fun decodePicture(bytes: ByteArray): RgbImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var bitmap: Bitmap? = null
        if (bounds.outWidth > 0) {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        }
        // HEIC and some other formats only decode through ImageDecoder.
        if (bitmap == null && Build.VERSION.SDK_INT >= 28) {
            bitmap = runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val s = info.size
                    val k = max(1, max(s.width, s.height) / MAX_SIDE)
                    d.setTargetSize(s.width / k, s.height / k)
                }
            }.getOrNull()
        }
        bitmap ?: return null
        return toRgb(rotateByExif(bitmap, bytes))
    }

    private fun rotateByExif(bitmap: Bitmap, bytes: ByteArray): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    }

    fun toRgb(bitmap: Bitmap): RgbImage {
        val b = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return RgbImage(b.width, b.height, px)
    }

    fun toBitmap(img: RgbImage): Bitmap {
        val bmp = Bitmap.createBitmap(img.width, img.height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(img.pixels, 0, img.width, 0, 0, img.width, img.height)
        return bmp
    }

    /** An opened PDF: small previews of each page, and full pages on request. */
    class PdfPages(context: Context, bytes: ByteArray) : AutoCloseable {
        private val file = File(context.cacheDir, "import.pdf").apply { writeBytes(bytes) }
        private val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        private val renderer = PdfRenderer(fd)
        val count: Int get() = renderer.pageCount

        @Synchronized
        fun render(index: Int, maxSide: Int): Bitmap {
            renderer.openPage(index).use { page ->
                val k = maxSide.toFloat() / max(page.width, page.height)
                val bmp = Bitmap.createBitmap(max(1, (page.width * k).toInt()), max(1, (page.height * k).toInt()), Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bmp
            }
        }

        /**
         * Renders one small part of a page ([left], [top], [width], [height] in PDF units from the
         * top left) into a [side] × [side] picture, as RGB pixels. Used to copy chart symbols.
         */
        @Synchronized
        fun renderRegion(index: Int, left: Float, top: Float, width: Float, height: Float, side: Int): IntArray {
            renderer.openPage(index).use { page ->
                val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                val m = android.graphics.Matrix()
                m.setTranslate(-left, -top)
                m.postScale(side / width, side / height)
                page.render(bmp, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val px = IntArray(side * side)
                bmp.getPixels(px, 0, side, 0, 0, side, side)
                bmp.recycle()
                for (i in px.indices) px[i] = px[i] and 0xFFFFFF
                return px
            }
        }

        override fun close() {
            runCatching { renderer.close() }
            runCatching { fd.close() }
            file.delete()
        }
    }
}
