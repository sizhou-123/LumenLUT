package studio.sonylut.android

import java.io.InputStream
import java.io.ByteArrayOutputStream

fun InputStream.readLimited(limit: Int, cancelled: () -> Boolean = { false }): ByteArray {
    require(limit >= 0)
    val output=ByteArrayOutputStream()
    val buffer=ByteArray(minOf(65536,limit))
    while(output.size()<limit) {
        if (cancelled()) throw java.util.concurrent.CancellationException("读取已取消")
        val count=read(buffer,0,minOf(buffer.size,limit-output.size()))
        if(count<0) break
        if(count>0) output.write(buffer,0,count)
    }
    return output.toByteArray()
}
