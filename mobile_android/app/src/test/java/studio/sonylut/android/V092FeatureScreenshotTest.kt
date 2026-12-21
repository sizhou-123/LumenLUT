package studio.sonylut.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import java.io.File

private fun makeScopeChart(): Bitmap = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).also { bmp ->
    val c = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    for (x in 0 until 240 step 4) {
        val t = x / 240f
        val r = (40 + t * 200).toInt().coerceIn(0, 255)
        val g = (80 + (1f - t) * 140).toInt().coerceIn(0, 255)
        val b = (110 + t * 110).toInt().coerceIn(0, 255)
        paint.color = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        c.drawRect(x.toFloat(), 0f, (x + 4).toFloat(), 320f, paint)
    }
    paint.color = 0xFFF4EFE6.toInt()
    c.drawCircle(120f, 160f, 52f, paint)
}

class V092FeatureScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(density = Density.XXHIGH),
        theme = "android:Theme.Material.NoActionBar"
    )

    @Test
    fun videoGradingPanelWithTrimAndHidden() {
        val clip = Clip(
            uri = Uri.EMPTY,
            name = "A7C2_SLog3_0042.MP4",
            spec = VideoSettings(1920, 1080, 0, 25_000_000L, 30, 35_000_000, "audio/opus")
        )
        val grading = VideoGradingParams(
            inputSpace = 1,
            strength = 0.85f,
            exposure = 0.65f,
            contrast = 1.18f,
            highlights = -0.35f,
            shadows = 0.25f,
            saturation = 1.12f,
            vibrance = 0.20f,
            temperature = 6100f,
            tint = 8f,
            hiddenParams = setOf(VideoParamKeys.HIGHLIGHTS, VideoParamKeys.TINT)
        )
        val trim = VideoTrimRange.normalized(3_000L, 18_000L, 25_000_000L)
        paparazzi.snapshot {
            StudioTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(StudioPalette.BackgroundBase)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    VideoGradingPanel(
                        clip = clip,
                        lutName = "Sony SLog3 Kodak 2383.cube",
                        hasLuts = true,
                        grading = grading,
                        trim = trim,
                        selectedParamKey = VideoParamKeys.EXPOSURE,
                        positionMs = 8_500L,
                        playing = false,
                        audio = true,
                        original = false,
                        busy = false,
                        previewFailed = false,
                        onTogglePlay = {},
                        onSeek = {},
                        onTrimChange = {},
                        onBrowseLuts = {},
                        onImportLut = {},
                        onSelectParam = {},
                        onGradingChange = {},
                        onToggleHidden = {},
                        onToggleOriginal = {},
                        onResetGrading = {},
                        onToggleAudio = {}
                    )
                }
            }
        }
    }

    @Test
    fun photoEditorWithHistogramScope() {
        val chart = makeScopeChart()
        val state = EditorState(
            photoName = "DSC01921.ARW",
            lutName = "Film Warm.cube",
            raw = true,
            input = 1,
            output = 2,
            preview = chart,
            originalPreview = chart,
            previewCurrent = true,
            strength = 0.8f,
            exposure = 0.35f
        )
        paparazzi.snapshot {
            StudioTheme {
                StudioEditor(
                    state = state,
                    onPhoto = {}, onLut = {}, onInput = {}, onOutput = {},
                    onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                    onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {},
                    initialScopeMode = ScopeMode.HISTOGRAM
                )
            }
        }
    }

    @Test
    fun photoEditorWithWaveformScope() {
        val chart = makeScopeChart()
        val state = EditorState(
            photoName = "DSC01921.ARW",
            lutName = "Film Warm.cube",
            raw = true,
            input = 1,
            output = 2,
            preview = chart,
            originalPreview = chart,
            previewCurrent = true,
            strength = 0.8f,
            exposure = 0.35f
        )
        paparazzi.snapshot {
            StudioTheme {
                StudioEditor(
                    state = state,
                    onPhoto = {}, onLut = {}, onInput = {}, onOutput = {},
                    onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                    onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {},
                    initialScopeMode = ScopeMode.WAVEFORM
                )
            }
        }
    }

    @Test
    fun exportTabWithBatchCard() {
        val chart = makeScopeChart()
        val state = EditorState(
            photoName = "DSC01921.ARW",
            lutName = "Film Warm.cube",
            raw = true,
            input = 1,
            output = 2,
            preview = chart,
            originalPreview = chart,
            previewCurrent = true,
            jpegQuality = 98
        )
        val savedPhotos = listOf(
            SavedAsset("p1.arw", "DSC01921.ARW", AssetKind.PHOTO, File("p1.arw")),
            SavedAsset("p2.arw", "DSC01922.ARW", AssetKind.PHOTO, File("p2.arw")),
            SavedAsset("p3.jpg", "IMG0041.JPG", AssetKind.PHOTO, File("p3.jpg"))
        )
        paparazzi.snapshot {
            StudioTheme {
                StudioEditor(
                    state = state,
                    onPhoto = {}, onLut = {}, onInput = {}, onOutput = {},
                    onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                    onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {},
                    savedPhotos = savedPhotos,
                    photoId = "p1.arw",
                    initialTabIndex = 5
                )
            }
        }
    }
}
