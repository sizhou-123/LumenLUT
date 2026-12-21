package studio.sonylut.android

import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.CancellationException

/** Streams are copied without seeking. Only app-owned working files are removed. */
class LocalFiles(private val directory: File) {
    init { require(directory.isDirectory || directory.mkdirs()) }

    fun importPhoto(name: String, source: InputStream, cancelled: () -> Boolean): File {
        val rawExtension = name.substringAfterLast('.', "").lowercase().takeIf { name.contains('.') && it.isNotEmpty() }
        if (rawExtension != null && rawExtension !in PhotoFormats.ALL_IMPORT_EXTENSIONS) {
            source.use { throw IllegalArgumentException("暂不支持该照片格式，请选择主流相机 RAW 或 JPEG/HEIC/PNG/WebP 照片") }
        }
        val tempFile = File(directory, "${UUID.randomUUID()}.${rawExtension ?: "bin"}")
        var destination = tempFile
        try {
            source.use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var total = 0L
                    while (true) {
                        if (cancelled()) throw CancellationException("已取消导入")
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        total += count
                        require(total <= 512L * 1024 * 1024) { "照片文件超过 512 MB" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            val header = tempFile.inputStream().use { it.readLimited(64) }
            val resolvedExt = PhotoFormats.resolveExtension(header, rawExtension)
            if (rawExtension == null || resolvedExt != rawExtension) {
                destination = File(directory, "${UUID.randomUUID()}.$resolvedExt")
                check(tempFile.renameTo(destination)) { "无法整理临时照片文件" }
            }
            if (cancelled()) throw CancellationException("已取消导入")
            return destination
        } catch (error: Throwable) {
            tempFile.delete()
            if (destination != tempFile) destination.delete()
            throw error
        }
    }

    fun clear() {
        directory.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
    }
}
