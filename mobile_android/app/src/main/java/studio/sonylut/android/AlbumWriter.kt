package studio.sonylut.android

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.util.UUID
import java.util.concurrent.CancellationException

class AlbumWriter(private val resolver: ContentResolver) {
    fun save(source: File, cancelled: () -> Boolean): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME,"SonyLUT_${System.currentTimeMillis()}_${UUID.randomUUID()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/SonyLUTStudio")
            put(MediaStore.Images.Media.IS_PENDING,1)
        }
        return publishPendingImage(
            create={resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values) ?: error("无法创建相册照片")},
            write={ uri ->
                source.inputStream().use { input ->
                    val stream=resolver.openOutputStream(uri) ?: error("无法写入相册")
                    stream.use { output ->
                        val buffer=ByteArray(256*1024)
                        while(true) {
                            if(cancelled()) throw CancellationException("已取消保存")
                            val count=input.read(buffer)
                            if(count<0) break
                            output.write(buffer,0,count)
                        }
                    }
                }
            },
            publish={ uri ->
                val published=ContentValues().apply {put(MediaStore.Images.Media.IS_PENDING,0)}
                check(resolver.update(uri,published,null,null)==1) {"相册发布失败"}
            },
            rollback={uri -> resolver.delete(uri,null,null)},
            cancelled=cancelled
        )
    }
}
