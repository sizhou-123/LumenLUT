package studio.sonylut.android

import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.CancellationException

/** Streams are copied without seeking. Only app-owned working files are removed. */
class LocalFiles(private val directory: File) {
    init { require(directory.isDirectory || directory.mkdirs()) }

    fun importPhoto(name: String, source: InputStream, cancelled: () -> Boolean): File {
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension !in setOf("arw", "jpg", "jpeg")) {
            source.use { throw IllegalArgumentException("请选择 ARW 或 JPEG 照片") }
        }
        val destination = File(directory, "${UUID.randomUUID()}.$extension")
        try {
            source.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(256*1024)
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
            val header = destination.inputStream().use { it.readLimited(4) }
            val jpeg = header.size >= 3 && header[0] == 0xff.toByte() && header[1] == 0xd8.toByte() && header[2] == 0xff.toByte()
            val tiff = header.contentEquals(byteArrayOf(0x49, 0x49, 0x2a, 0)) || header.contentEquals(byteArrayOf(0x4d, 0x4d, 0, 0x2a))
            require(if (extension == "arw") tiff else jpeg) { "文件内容与照片类型不一致" }
            if (cancelled()) throw CancellationException("已取消导入")
            return destination
        } catch (error: Throwable) {
            destination.delete()
            throw error
        }
    }

    fun clear() {
        directory.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
    }
}
