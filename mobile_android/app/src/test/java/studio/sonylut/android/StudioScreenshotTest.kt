package studio.sonylut.android

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class StudioScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )

    @Test fun emptyEditor() { snapshot(EditorState()) }

    @Test fun selectedRaw() {
        snapshot(EditorState(
            photoName = "DSC01921.ARW",
            lutName = "Film Warm.cube",
            input = 1,
            output = 2,
            raw = true,
            status = "照片已导入，点击更新预览"
        ))
    }

    private fun snapshot(state: EditorState) {
        paparazzi.snapshot {
            StudioTheme {
                StudioEditor(
                    state = state,
                    onPhoto = {}, onLut = {}, onInput = {}, onOutput = {},
                    onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                    onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {}
                )
            }
        }
    }
}

class SmallStudioScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 720,
            screenHeight = 1280,
            density = com.android.resources.Density.XHIGH,
            fontScale = 1.3f,
            locale = "zh-rCN"
        ),
        theme = "android:Theme.Material.NoActionBar"
    )

    @Test fun smallScreenWithLargeText() {
        paparazzi.snapshot {
            StudioTheme {
                StudioEditor(
                    state = EditorState(status = "请选择照片与 LUT"),
                    onPhoto = {}, onLut = {}, onInput = {}, onOutput = {},
                    onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                    onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {}
                )
            }
        }
    }
}
