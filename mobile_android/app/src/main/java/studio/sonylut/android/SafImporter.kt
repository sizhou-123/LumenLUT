package studio.sonylut.android

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID

class SafImporter(private val resolver: ContentResolver,private val work: File,private val library: File) {
    fun displayName(uri: Uri): String {
        val queried = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
        if (queried != null) return queried
        val fromPath = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.takeIf { it.isNotBlank() }
        return fromPath ?: "IMG_${System.currentTimeMillis()}"
    }
    fun photo(uri: Uri,cancelled: () -> Boolean): File = photo(uri,displayName(uri),cancelled)
    fun photo(uri: Uri,filename: String,cancelled: () -> Boolean): File {
        val files = LocalFiles(work)
        val stream = resolver.openInputStream(uri) ?: error("无法读取照片，请重新选择")
        val imported = files.importPhoto(filename, stream, cancelled)
        if (!PhotoFormats.isTranscodeRasterExtension(imported.extension)) return imported
        val transcoded = File(work, "${UUID.randomUUID()}.jpg")
        return try {
            PhotoTranscoder.transcodeToSrgbJpeg(imported, transcoded, cancelled)
        } finally {
            imported.delete()
        }
    }
    fun cube(uri: Uri, cancelled: () -> Boolean = { false }): File = cube(uri,displayName(uri),cancelled)
    fun cube(uri: Uri,name: String,cancelled: () -> Boolean = { false }): File {
        require(name.endsWith(".cube",true)) { "请选择 CUBE 文件" }
        library.mkdirs()
        val file=File(library,"${UUID.randomUUID()}.cube")
        try {
            val stream=resolver.openInputStream(uri) ?: error("无法读取 LUT")
            stream.use { input -> file.outputStream().use { output ->
                val buffer=ByteArray(256*1024)
                var total=0L
                while(true) {
                    if(cancelled()) throw java.util.concurrent.CancellationException("已取消 LUT 导入")
                    val count=input.read(buffer)
                    if(count<0) break
                    if(count==0) continue
                    total+=count
                    require(total<=32L*1024*1024) { "LUT 文件过大" }
                    output.write(buffer,0,count)
                }
            } }
            if (cancelled()) throw java.util.concurrent.CancellationException("已取消 LUT 导入")
            return file
        } catch(error: Throwable) {file.delete();throw error}
    }
}
