package studio.sonylut.android

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class SplashAnimationScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )

    @Test fun splashAct1CopperRing() = snapshotAt(0.22f)
    @Test fun splashAct2AperturePrism() = snapshotAt(0.50f)
    @Test fun splashAct3WordmarkReady() = snapshotAt(0.78f)
    @Test fun splashAct4IrisDissolve() = snapshotAt(0.92f)

    private fun snapshotAt(progress: Float) {
        paparazzi.snapshot {
            StudioTheme {
                OpticalSplashOverlay(
                    onFinished = {},
                    progressOverride = progress
                )
            }
        }
    }
}
