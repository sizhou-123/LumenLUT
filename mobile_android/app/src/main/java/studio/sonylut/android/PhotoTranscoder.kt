package studio.sonylut.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.concurrent.CancellationException

/**
 * Converts phone raster formats (HEIC/HEIF/HIF/PNG/WebP) into a standard sRGB JPEG
 * while normalizing orientation and preserving key capture EXIF tags.
 */
internal object PhotoTranscoder {
    private const val MAX_PIXELS = 100_000_000L

    private val COPIED_EXIF_TAGS = listOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_WHITE_BALANCE
    )

    fun transcodeToSrgbJpeg(
        source: File,
        destination: File,
        cancelled: () -> Boolean = { false }
    ): File {
        if (cancelled()) throw CancellationException("已取消导入")
        var decoded: Bitmap? = null
        var flattened: Bitmap? = null
        try {
            val imageSource = ImageDecoder.createSource(source)
            decoded = ImageDecoder.decodeBitmap(imageSource) { decoder, info, _ ->
                if (cancelled()) throw CancellationException("已取消导入")
                val w = info.size.width.toLong()
                val h = info.size.height.toLong()
                require(w > 0 && h > 0 && w * h <= MAX_PIXELS) { "照片像素过大" }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
            if (cancelled()) throw CancellationException("已取消导入")
            val toWrite = if (decoded.hasAlpha()) {
                val rgb = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
                Canvas(rgb).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(decoded, 0f, 0f, null)
                }
                flattened = rgb
                rgb
            } else {
                decoded
            }
            destination.outputStream().buffered(256 * 1024).use { output ->
                check(toWrite.compress(Bitmap.CompressFormat.JPEG, 99, output)) { "无法转换该照片格式" }
            }
            if (cancelled()) throw CancellationException("已取消导入")
            copyExifMetadata(source, destination)
            return destination
        } catch (error: Throwable) {
            destination.delete()
            throw error
        } finally {
            flattened?.recycle()
            decoded?.recycle()
        }
    }

    private fun copyExifMetadata(source: File, destination: File) {
        runCatching {
            val srcExif = ExifInterface(source.path)
            val dstExif = ExifInterface(destination.path)
            for (tag in COPIED_EXIF_TAGS) {
                val value = srcExif.getAttribute(tag)
                if (!value.isNullOrEmpty()) dstExif.setAttribute(tag, value)
            }
            dstExif.setAttribute(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL.toString()
            )
            dstExif.saveAttributes()
        }
    }
}
