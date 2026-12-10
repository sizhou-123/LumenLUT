package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.util.concurrent.CancellationException

class LocalFilesTest {
    @Test fun copiesStreamAndRejectsWrongHeader() {
        val folder = Files.createTempDirectory("lut-import").toFile()
        try {
            val files = LocalFiles(folder)
            val bytes = byteArrayOf(0xff.toByte(),0xd8.toByte(),0xff.toByte(),0)
            val imported = files.importPhoto("sample.JPG", object : java.io.FilterInputStream(ByteArrayInputStream(bytes)) { override fun markSupported() = false; override fun reset() { error("Stream cannot seek") } }) { false }
            assertArrayEquals(bytes, imported.readBytes())
            assertThrows(IllegalArgumentException::class.java) {
                files.importPhoto("bad.arw", ByteArrayInputStream(bytes)) { false }
            }
            assertEquals(1, folder.listFiles()!!.size)
            files.clear()
            assertEquals(0, folder.listFiles()!!.size)
        } finally { folder.deleteRecursively() }
    }
    @Test fun cancelledCopyCleansPartialFile() {
        val folder = Files.createTempDirectory("lut-cancel").toFile()
        try {
            assertThrows(CancellationException::class.java) {
                LocalFiles(folder).importPhoto("sample.jpg", ByteArrayInputStream(ByteArray(100))) { true }
            }
            assertEquals(0,folder.listFiles()!!.size)
        } finally { folder.deleteRecursively() }
    }
    @Test fun failedReadClosesSourceAndRemovesPartialCopy() {
        val folder=Files.createTempDirectory("lut-read-failure").toFile()
        var closed=false
        val source=object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException("permission or provider read failed")
            override fun close() {closed=true}
        }
        try {
            assertThrows(java.io.IOException::class.java) {LocalFiles(folder).importPhoto("photo.jpg",source) {false}}
            assertTrue(closed)
            assertEquals(0,folder.listFiles()!!.size)
        } finally {folder.deleteRecursively()}
    }
    @Test fun unsupportedTypeStillClosesInput() {
        val folder = Files.createTempDirectory("lut-type").toFile()
        var closed = false
        val source = object : ByteArrayInputStream(byteArrayOf(1)) {
            override fun close() { closed = true; super.close() }
        }
        try {
            assertThrows(IllegalArgumentException::class.java) {
                LocalFiles(folder).importPhoto("photo.png", source) { false }
            }
            assertTrue(closed)
            assertEquals(0, folder.listFiles()!!.size)
        } finally { folder.deleteRecursively() }
    }
    @Test fun staleRequestsCannotPublish() {
        val gate = RequestGate()
        val old = gate.next()
        val latest = gate.next()
        assertFalse(gate.isCurrent(old))
        assertTrue(gate.isCurrent(latest))
        gate.cancel()
        assertFalse(gate.isCurrent(latest))
    }
}
