package studio.sonylut.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test
import java.io.File

class DarkroomScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )

    private val luts = listOf("Cine Warm", "Teal Orange", "Film Mono", "Portrait", "Soft Blue").map {
        SavedAsset(it, "$it.cube", AssetKind.LUT, File("$it.cube"))
    }

    @Test fun importHome() = render(true)
    @Test fun gradingStudio() = render(false)
    @Test fun toneControls() = render(false, 1)

    private fun render(home: Boolean, tab: Int = 0) {
        paparazzi.snapshot {
            StudioTheme {
                val resources = androidx.compose.ui.platform.LocalContext.current.resources
                val frame = if (home) null else androidx.compose.runtime.remember {
                    val art = BitmapFactory.decodeResource(
                        resources, R.drawable.studio_dusk
                    )
                    Bitmap.createBitmap(art, 0, art.height / 9, art.width, art.width * 2 / 3)
                }
                StudioEditor(
                    state = if (home) EditorState() else EditorState(
                        photoName = "DSC01921.ARW", raw = true, lutName = luts.first().name,
                        preview = frame, originalPreview = frame, input = 1, output = 2,
                        strength = .78f, previewCurrent = true, status = "预览已更新，可长按画面查看原图"
                    ),
                    startOnHome = home, initialTabIndex = tab, savedLuts = luts,
                    lutId = if (home) null else luts.first().id, onSelectSaved = {},
                    onPhoto = {}, onLut = {}, onInput = {}, onOutput = {}, onStrength = {},
                    onExposure = {}, onManualWhiteBalance = {}, onTemperature = {}, onTint = {},
                    onPreview = {}, onSave = {}, onCancel = {},
                    creativeTools = {
                        CreativeTools(false, true, false, true, emptyList(), luts,
                            {}, {}, {}, {}, {}, {}, { _, _, _, _ -> })
                    }
                )
            }
        }
    }
}
