package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException

class ExportInfoTest {
    private fun jpeg(progressive: Boolean = false): ByteArray =
        javaClass.getResourceAsStream("/jpeg-size/${if (progressive) "progressive" else "ordinary"}.jpg")!!.use { it.readBytes() }
    private fun file(bytes: ByteArray, action: (File) -> Unit) {
        val f = Files.createTempFile("jpeg-info", ".jpg").toFile()
        try { f.writeBytes(bytes); action(f) } finally { f.delete() }
    }
    @Test fun ordinaryJpegSizeAndDimensions() {
        val bytes = jpeg()
        file(bytes) { f ->
            val info = inspectSourceFile(f)
            assertEquals(16, info.width); assertEquals(12, info.height)
            assertEquals(bytes.size.toLong(), info.primaryJpegBytes)
            assertEquals(0L, info.appendedBytes); assertFalse(info.xiaomiEditData)
            assertArrayEquals(bytes, f.readBytes())
        }
    }
    @Test fun xiaomiAppendixIsMeasuredAndSurvivesLibraryStorage() {
        val photo = jpeg(); val payload = "XMP MiCamEdit:version=1".toByteArray()
        val header = byteArrayOf(-1, -31, 0, (payload.size + 2).toByte()) + payload
        val primary = photo.copyOfRange(0, 2) + header + photo.copyOfRange(2, photo.size)
        val original = primary + byteArrayOf(10, 2) + jpeg()
        file(original) { f ->
            val info = inspectSourceFile(f)
            assertTrue(info.xiaomiEditData)
            assertEquals(primary.size.toLong(), info.primaryJpegBytes)
            assertEquals((original.size - primary.size).toLong(), info.appendedBytes)
            val root = Files.createTempDirectory("source-library").toFile()
            try {
                val saved = ImportLibrary(root).add(f, "照片.jpg", AssetKind.PHOTO)
                assertArrayEquals(original, saved.file.readBytes())
                assertEquals(info, inspectSourceFile(saved.file))
            } finally { root.deleteRecursively() }
        }
    }
    @Test fun progressiveJpegHandlesMultipleScans() {
        val bytes=jpeg(true)
        file(bytes) { f -> assertEquals(bytes.size.toLong(), inspectSourceFile(f).primaryJpegBytes) }
    }
    @Test fun truncatedOrUnknownInputDoesNotInventAnAppendix() {
        file(jpeg().dropLast(2).toByteArray()) { f ->
            assertNull(inspectSourceFile(f).primaryJpegBytes); assertEquals(0L, inspectSourceFile(f).appendedBytes)
        }
        file(byteArrayOf(73,73,42,0,1,2,3)) { f ->
            assertEquals(SourceFileInfo(7), inspectSourceFile(f))
        }
    }
    @Test fun inspectorHonoursCancellation() {
        file(jpeg()) { f -> assertThrows(CancellationException::class.java) { inspectSourceFile(f) { true } } }
    }
    @Test fun qualityRestoresAndLegacySessionsDefaultTo95() {
        val root=Files.createTempDirectory("quality-session").toFile()
        try {
            val library=ImportLibrary(root)
            assertEquals(95, library.loadSession().jpegQuality)
            for (quality in listOf(95,98,100)) {
                library.saveSession(SavedSession(jpegQuality=quality))
                assertEquals(quality, ImportLibrary(root).loadSession().jpegQuality)
            }
            File(root,"editor-session.properties").writeText("strength=0.5\n")
            assertEquals(95, library.loadSession().jpegQuality)
            File(root,"editor-session.properties").writeText("jpegQuality=101\n")
            assertEquals(95, library.loadSession().jpegQuality)
        } finally { root.deleteRecursively() }
    }
    @Test fun receiptIncludesPixelsSizeAndQuality() {
        assertEquals("2304×4096 · 1.83 MiB · JPEG 95", ExportReceipt(2304,4096,1918214,95).summary)
    }
}
