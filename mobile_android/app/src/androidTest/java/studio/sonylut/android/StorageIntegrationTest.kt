package studio.sonylut.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.graphics.Bitmap
import android.provider.MediaStore
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class StorageIntegrationTest {
    @Test fun publishesToMediaStoreAndCanReadThroughContentUri() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val resolver=context.contentResolver
        val file=File(context.cacheDir,"storage-test.jpg")
        val bitmap=Bitmap.createBitmap(8,6,Bitmap.Config.ARGB_8888)
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.JPEG,95,it)}
        bitmap.recycle()
        val uri=AlbumWriter(resolver).save(file) {false}
        val second=AlbumWriter(resolver).save(file) {false}
        assertNotEquals(uri,second)
        val work=File(context.cacheDir,"storage-test-import")
        try {
            resolver.query(uri,arrayOf(MediaStore.Images.Media.IS_PENDING),null,null,null)!!.use {
                assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0))
            }
            val imported=SafImporter(resolver,work,File(context.filesDir,"test-luts")).photo(uri) {false}
            assertTrue(imported.length()>0)
        } finally {resolver.delete(second,null,null);resolver.delete(uri,null,null);file.delete();work.deleteRecursively()}
    }
    @Test fun nativeLibraryLoadsAndValidatesInputs() {
        assertTrue(NativeCore.version().startsWith("0.21.4"))
        assertThrows(IllegalArgumentException::class.java) {
            NativeCore.renderPixel("bad cube",doubleArrayOf(0.0,0.0,0.0),0,0,1.0,0.0)
        }
    }
    @Test fun jpegQualityReachesNativeAndInvalidValueIsRejected() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val work=File(context.cacheDir,"quality-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val source=File(work,"source.jpg")
        val bitmap=Bitmap.createBitmap(16,12,Bitmap.Config.ARGB_8888)
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG,100,it) }; bitmap.recycle()
        val cube=File(work,"identity.cube").apply { writeText("LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n") }
        val profile=File(work,"srgb.icc")
        context.assets.open("srgb.icc").use { input -> profile.outputStream().use { input.copyTo(it) } }
        val job=NativeCore.createJob()
        try {
            for (quality in listOf(95,98,100)) {
                val output=File(work,"quality-$quality.jpg")
                NativeCore.renderFile(job,source.path,cube.path,output.path,profile.path,0,0,1.0,0.0,0,1,0.0,0.0,quality)
                val info=inspectSourceFile(output)
                assertEquals(16,info.width);assertEquals(12,info.height)
                assertTrue(output.length()>0)
            }
            val invalid=File(work,"invalid.jpg")
            val error=assertThrows(java.io.IOException::class.java) {
                NativeCore.renderFile(job,source.path,cube.path,invalid.path,profile.path,0,0,1.0,0.0,0,1,0.0,0.0,0)
            }
            assertTrue(error.message.orEmpty().contains("Invalid JPEG quality"));assertFalse(invalid.exists())
        } finally { NativeCore.releaseJob(job);work.deleteRecursively() }
    }
}
