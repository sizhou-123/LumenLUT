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
                LocalFiles(folder).importPhoto("photo.txt", source) { false }
            }
            assertTrue(closed)
            assertEquals(0, folder.listFiles()!!.size)
        } finally { folder.deleteRecursively() }
    }
    @Test fun detectsMultiBrandRawAndPhoneFormatsIncludingExtensionless() {
        val folder = Files.createTempDirectory("lut-multibrand").toFile()
        try {
            val files = LocalFiles(folder)
            val cr3 = ByteArray(32).apply {
                "ftyp".toByteArray().copyInto(this, 4)
                "crx ".toByteArray().copyInto(this, 8)
            }
            val raf = "FUJIFILMCCD-RAW 0201".toByteArray()
            val dng = byteArrayOf(0x49, 0x49, 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00)
            val orf = "IIRO\u0008\u0000\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
            val rw2 = byteArrayOf(0x49, 0x49, 0x55, 0x00, 0x08, 0x00, 0x00, 0x00)
            val heic = ByteArray(32).apply {
                "ftyp".toByteArray().copyInto(this, 4)
                "heic".toByteArray().copyInto(this, 8)
            }
            val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
            val webp = "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.ISO_8859_1)
            val jpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

            assertEquals("cr3", files.importPhoto("canon.CR3", ByteArrayInputStream(cr3)) { false }.extension)
            assertEquals("raf", files.importPhoto("fuji.RAF", ByteArrayInputStream(raf)) { false }.extension)
            assertEquals("dng", files.importPhoto("iphone.DNG", ByteArrayInputStream(dng)) { false }.extension)
            assertEquals("orf", files.importPhoto("om.ORF", ByteArrayInputStream(orf)) { false }.extension)
            assertEquals("rw2", files.importPhoto("lumix.RW2", ByteArrayInputStream(rw2)) { false }.extension)
            assertEquals("heic", files.importPhoto("phone.HEIC", ByteArrayInputStream(heic)) { false }.extension)
            assertEquals("png", files.importPhoto("shot.png", ByteArrayInputStream(png)) { false }.extension)
            assertEquals("webp", files.importPhoto("shot.webp", ByteArrayInputStream(webp)) { false }.extension)
            assertEquals("jpg", files.importPhoto("IMG_1001", ByteArrayInputStream(jpg)) { false }.extension)
            assertEquals("cr3", files.importPhoto("IMG_1002", ByteArrayInputStream(cr3)) { false }.extension)
            assertEquals("heic", files.importPhoto("IMG_1003", ByteArrayInputStream(heic)) { false }.extension)
            assertEquals("dng", files.importPhoto("IMG_1004", ByteArrayInputStream(dng)) { false }.extension)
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
