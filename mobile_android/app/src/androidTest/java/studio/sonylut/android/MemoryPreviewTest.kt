package studio.sonylut.android

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MemoryPreviewTest {
    @Test fun nativeBitmapHasCorrectChannelsOrientationAndCancellation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val work = File(context.cacheDir, "preview-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val photo = File(work, "red.jpg")
        val cube = File(work, "identity.cube").apply {
            writeText("LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n")
        }
        val input = Bitmap.createBitmap(32, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        photo.outputStream().use { input.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        input.recycle()
        val job = NativeCore.createJob()
        try {
            for (draft in listOf(true, false)) {
                val result = NativeCore.renderPreview(job, photo.path, cube.path, 0, 0, 1.0, 0.0, 800, 6, 0.0, 0.0, 1.0, 1.0, draft)
                try {
                    assertEquals(16, result.width); assertEquals(32, result.height)
                    assertEquals(Bitmap.Config.ARGB_8888, result.config)
                    val pixel = result.getPixel(0, 0)
                    assertEquals(255, Color.alpha(pixel))
                    assertTrue(Color.red(pixel) > 245 && Color.blue(pixel) < 10 && Color.green(pixel) < 10)
                } finally { result.recycle() }
            }
            assertEquals(setOf("red.jpg", "identity.cube"), work.list()!!.toSet())
            NativeCore.cancelJob(job)
            assertThrows(java.io.IOException::class.java) {
                NativeCore.renderPreview(job, photo.path, cube.path, 0, 0, 1.0, 0.0, 800, 1, 0.0, 0.0, 1.0, 1.0, true)
            }
        } finally { NativeCore.releaseJob(job); work.deleteRecursively() }
    }
}
