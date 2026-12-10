package studio.sonylut.android

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CancellationException

val jpegQualityChoices = listOf(95, 98, 100)

fun formatFileSize(bytes: Long): String = String.format(Locale.ROOT, "%.2f MiB", bytes / 1048576.0)

data class SourceFileInfo(
    val totalBytes: Long,
    val width: Int? = null,
    val height: Int? = null,
    val primaryJpegBytes: Long? = null,
    val xiaomiEditData: Boolean = false
) {
    val appendedBytes: Long get() = primaryJpegBytes?.let { (totalBytes - it).coerceAtLeast(0) } ?: 0
}

data class ExportReceipt(val width: Int, val height: Int, val bytes: Long, val quality: Int) {
    val summary: String get() = "${width}×${height} · ${formatFileSize(bytes)} · JPEG $quality"
}

/** Streaming inspection only: never decode a full photo or change its original bytes. */
fun inspectSourceFile(file: File, cancelled: () -> Boolean = { false }): SourceFileInfo {
    val total = file.length()
    var width: Int? = null
    var height: Int? = null
    var hasXiaomi = false
    try {
        file.inputStream().buffered(65536).use { stream ->
            var position = 0L
            fun readByte(): Int {
                if ((position and 65535L) == 0L && cancelled()) throw CancellationException()
                val value = stream.read()
                if (value < 0) throw EOFException()
                position++
                return value
            }
            if (readByte() != 0xff || readByte() != 0xd8) return SourceFileInfo(total)
            var pending: Int? = null
            while (true) {
                val marker = if (pending != null) {
                    val code = pending
                    pending = null
                    code
                } else {
                    if (readByte() != 0xff) throw IOException("Invalid JPEG marker")
                    var code = readByte()
                    while (code == 0xff) code = readByte()
                    code
                }
                if (marker == 0xd9) return SourceFileInfo(total, width, height, position, hasXiaomi)
                if (marker == 0x01 || marker in 0xd0..0xd7) continue
                val length = (readByte() shl 8) + readByte() - 2
                if (length < 0) throw IOException("Invalid JPEG segment")
                val payload = ByteArray(length) { readByte().toByte() }
                if (marker in listOf(0xc0, 0xc1, 0xc2, 0xc3, 0xc5, 0xc6, 0xc7, 0xc9, 0xca, 0xcb, 0xcd, 0xce, 0xcf) && length >= 5) {
                    height = ((payload[1].toInt() and 255) shl 8) + (payload[2].toInt() and 255)
                    width = ((payload[3].toInt() and 255) shl 8) + (payload[4].toInt() and 255)
                }
                if (marker == 0xe1 && payload.toString(Charsets.ISO_8859_1).contains("MiCamEdit")) hasXiaomi = true
                if (marker == 0xda) {
                    // Progressive/multi-scan JPEGs, stuffed FF bytes and restart markers are supported.
                    while (true) {
                        if (readByte() != 0xff) continue
                        var code = readByte()
                        while (code == 0xff) code = readByte()
                        if (code == 0 || code in 0xd0..0xd7) continue
                        pending = code
                        break
                    }
                }
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: IOException) {
        // Optional information must not prevent LibRaw/the JPEG decoder reporting real input errors.
        return SourceFileInfo(total, width, height)
    }
}
