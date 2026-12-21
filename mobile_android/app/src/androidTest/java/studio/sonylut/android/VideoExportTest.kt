package studio.sonylut.android

import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class VideoExportTest {
    @Test fun rotatedClipChangesRedToBlueAndKeepsAudioOnlyWhenRequested() {
        val test = InstrumentationRegistry.getInstrumentation()
        val ctx = test.targetContext
        val source = File.createTempFile("input", ".mp4", ctx.cacheDir)
        val lut = File.createTempFile("swap", ".cube", ctx.cacheDir)
        try {
            test.context.assets.open("portrait.mp4").use { input ->
                source.outputStream().use { output -> input.copyTo(output) }
            }
            lut.printWriter().use { out ->
                out.println("LUT_3D_SIZE 2")
                for (b in 0..1) for (g in 0..1) for (r in 0..1) out.println("$b $g $r")
            }
            val cube = VideoCube(SavedAsset(lut.name, lut.name, AssetKind.LUT, lut))
            val input = Uri.fromFile(source)
            val spec = ctx.inspectVideo(input)
            assertTrue(spec.portraitRotation)
            assertTrue(spec.canCopyAudio)
            for (keepAudio in listOf(true, false)) {
                val progress = mutableListOf<Int>()
                val result = VideoExport(ctx, input, spec, cube, if (keepAudio) 1f else 0f,
                    keepAudio, { false }, { progress.add(it) }).save()
                try {
                    val actual = ctx.inspectVideo(result)
                    assertEquals(spec.rotation, actual.rotation)
                    assertEquals(spec.width, actual.width)
                    assertEquals(spec.height, actual.height)
                    assertEquals(keepAudio, actual.hasAudio)
                    assertEquals(spec.durationUs.toDouble(), actual.durationUs.toDouble(), 90_000.0)
                    assertTrue(progress.isNotEmpty() && progress.last() >= 85)
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(ctx, result)
                        val frame = checkNotNull(retriever.getFrameAtTime(400000, MediaMetadataRetriever.OPTION_CLOSEST))
                        val pixel = frame.getPixel(frame.width / 2, frame.height / 2)
                        frame.recycle()
                        if (keepAudio) assertTrue(Color.blue(pixel) > Color.red(pixel) + 100)
                        else assertTrue(Color.red(pixel) > Color.blue(pixel) + 100)
                    } finally { retriever.release() }
                } finally { ctx.contentResolver.delete(result, null, null) }
            }
            // Also verify trimmed export duration and grading parameters
            val trim = VideoTrimRange.normalized(300L, 1_100L, spec.durationUs)
            val trimmedGrading = VideoGradingParams(
                strength = 1f,
                exposure = 0.4f,
                contrast = 1.15f,
                hiddenParams = setOf(VideoParamKeys.CONTRAST)
            ).effective()
            val trimmedUri = VideoExport(
                ctx, input, spec, cube, trimmedGrading, true, trim, { false }, {}
            ).save()
            try {
                val trimmedSpec = ctx.inspectVideo(trimmedUri)
                assertTrue(trimmedSpec.hasAudio)
                assertEquals(trim.trimmedDurationUs.toDouble(), trimmedSpec.durationUs.toDouble(), 250_000.0)
            } finally {
                ctx.contentResolver.delete(trimmedUri, null, null)
            }
        } finally {
            source.delete()
            lut.delete()
        }
    }
}
