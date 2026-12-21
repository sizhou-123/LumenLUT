package studio.sonylut.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import java.io.File

private fun makeTestChart(): Bitmap = Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888).also { bmp ->
    val c = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val colors = listOf(0xff587487, 0xff88a6b1, 0xffdfd3bf, 0xffd2966c, 0xff936551, 0xff463d45)
    colors.forEachIndexed { idx, rgb ->
        paint.color = rgb.toInt()
        c.drawRect(0f, idx * 60f, 240f, idx * 60f + 60f, paint)
    }
    paint.color = 0xfff8f2e7.toInt()
    c.drawCircle(120f, 180f, 58f, paint)
}

private fun sampleState(hidden: Set<String> = emptySet()): EditorState {
    val chart = makeTestChart()
    return EditorState(
        photoName = "DSC01921.ARW",
        lutName = "Film Warm.cube",
        raw = true,
        input = 1,
        output = 2,
        preview = chart,
        originalPreview = chart,
        previewCurrent = true,
        strength = 0.72f,
        exposure = 0.6f,
        contrast = 1.18f,
        saturation = 1.12f,
        vibrance = 0.35f,
        colorDensity = 0.25f,
        highlights = -0.4f,
        shadows = 0.3f,
        manualWhiteBalance = true,
        temperature = 6200f,
        tint = 14f,
        memoryHsl = MemoryHslState(
            skin = HslBandState(0.1f, -0.15f, 0.08f),
            sky = HslBandState(-0.08f, 0.2f, 0f)
        ),
        masks = listOf(
            MaskLayerState(id = "sky", kind = MaskKind.AUTO_SKY, name = "天空", coverage = 0.36f, exposure = -0.8f, contrast = 1.12f),
            MaskLayerState(id = "sub", kind = MaskKind.AUTO_SUBJECT, name = "主体", coverage = 0.24f)
        ),
        selectedMaskId = "sky",
        showMaskOverlay = true,
        filmEffects = FilmEffectsState(
            diffusionType = DiffusionFilterType.WARM_BLACK_MIST,
            diffusionStrength = 0.42f,
            diffusionRadius = 0.85f,
            diffusionThreshold = 0.50f,
            diffusionWarmth = 0.60f,
            halationStrength = 0.45f,
            grainAmount = 0.35f
        ),
        hiddenParams = hidden,
        status = "GPU 实时预览已同步"
    )
}

class SliderRedesignScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 780,
            screenHeight = 1688,
            density = Density.XHIGH,
            locale = "zh-rCN"
        ),
        theme = "android:Theme.Material.NoActionBar"
    )

    private fun renderTab(tabIndex: Int, hidden: Set<String>) {
        val photo = SavedAsset("image.arw", "DSC01921.ARW", AssetKind.PHOTO, File("image.arw"))
        val lut = SavedAsset("film.cube", "Film Warm.cube", AssetKind.LUT, File("film.cube"))
        val lut2 = SavedAsset("cine.cube", "青橙电影.cube", AssetKind.LUT, File("cine.cube"), favorite = true)
        paparazzi.snapshot {
            StudioTheme {
                StudioEditor(
                    state = sampleState(hidden),
                    onPhoto = {}, onVideo = {}, onLut = {}, onInput = {}, onOutput = {},
                    onStrength = {}, onExposure = {}, onManualWhiteBalance = {}, onTemperature = {},
                    onTint = {}, onPreview = {}, onSave = {}, onCancel = {},
                    savedPhotos = listOf(photo), savedLuts = listOf(lut, lut2),
                    photoId = photo.id, lutId = lut.id, onSelectSaved = {},
                    creativeTools = {
                        CreativeTools(false, true, false, true, emptyList(), listOf(lut, lut2), {}, {}, {}, {}, {}, {}, { _, _, _, _ -> })
                    },
                    initialTabIndex = tabIndex
                )
            }
        }
    }

    @Test fun colorTabPortraitWithHidden() = renderTab(0, setOf(ParamKeys.EXPOSURE))

    @Test fun toneTabPortraitWithHidden() = renderTab(1, setOf(ParamKeys.SATURATION))

    @Test fun localTabPortrait() = renderTab(2, setOf(ParamKeys.maskKey("sky", ParamKeys.MASK_CONTRAST)))

    @Test fun filmTabPortrait() = renderTab(3, setOf(ParamKeys.FILM_DIFF_WARMTH))

    @Test fun wbTabPortrait() = renderTab(4, setOf(ParamKeys.WB_TINT))

    @Test fun toneMemoryHslCard() {
        paparazzi.snapshot {
            StudioTheme {
                Box(Modifier.background(StudioPalette.WorkbenchBg).padding(12.dp)) {
                    ToneOptionsCard(
                        state = sampleState(setOf(ParamKeys.HSL_SKIN_SAT)),
                        onContrast = {}, onSaturation = {}, onQuickTone = {},
                        onReset = {}, onPreview = {}, initialSubMode = 1
                    )
                }
            }
        }
    }
}
