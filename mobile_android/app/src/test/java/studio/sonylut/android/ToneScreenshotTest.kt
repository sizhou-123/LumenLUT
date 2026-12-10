package studio.sonylut.android
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class ToneScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(locale="zh-rCN"), theme="android:Theme.Material.NoActionBar")
    @Test fun toneControls() {
        paparazzi.snapshot { StudioTheme {
            ToneOptionsCard(EditorState(photoName="照片.jpg", lutName="风格.cube", input=0, output=0,
                contrast=1.15f, saturation=1.2f, vibrance=0.35f, colorDensity=0.25f), {}, {}, {}, {}, {})
        } }
    }
}
