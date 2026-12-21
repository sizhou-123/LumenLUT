package studio.sonylut.android

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import com.android.resources.ScreenOrientation
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test

class ModeHeaderTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 470, screenHeight = 720, orientation = ScreenOrientation.LANDSCAPE,
            density = Density.XHIGH, locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )

    @Test fun bothModes() {
        paparazzi.snapshot {
            StudioTheme {
                Column(Modifier.background(StudioPalette.BackgroundBase)) {
                    MediaModeHeader(MediaMode.PHOTO, false, null, null, {}, {})
                    MediaModeHeader(MediaMode.VIDEO, false, null, null, {}, {})
                    MediaModeHeader(MediaMode.PHOTO, false, "DSC01921.ARW", "RAW · 6000×4000", {}, {})
                    MediaModeHeader(MediaMode.VIDEO, false, "C0010.MP4", "1920×1080 · 02:15", {}, {})
                }
            }
        }
    }
}
