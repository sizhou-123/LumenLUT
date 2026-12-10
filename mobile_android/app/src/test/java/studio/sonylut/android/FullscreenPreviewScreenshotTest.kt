package studio.sonylut.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import org.junit.Rule
import org.junit.Test

internal fun fullscreenTestImage(): Bitmap {
    val bitmap = Bitmap.createBitmap(360, 240, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint()
    val colors = intArrayOf(0xff8eabb1.toInt(), 0xffc8ba9b.toInt(), 0xff6d8178.toInt(),
        0xff405a71.toInt(), 0xffa27970.toInt(), 0xffddd4bf.toInt())
    colors.forEachIndexed { index, color ->
        paint.color = color
        val left = (index % 3) * 120f
        val top = (index / 3) * 120f
        canvas.drawRect(left, top, left + 120, top + 120, paint)
    }
    return bitmap
}

class FullscreenPreviewScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 780, screenHeight = 1688,
            density = Density.XHIGH, locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )
    @Test fun fullscreenFit() {
        val image = fullscreenTestImage()
        paparazzi.snapshot { StudioTheme { FullscreenPreviewContent(image, "DSC01921.ARW", canCompare = true) } }
    }
    @Test fun fullscreenZoomed() {
        val image = fullscreenTestImage()
        val zoom = PhotoZoomState(2f)
        paparazzi.snapshot { StudioTheme { FullscreenPreviewContent(image, "DSC01921.ARW", canCompare = true, zoom = zoom) } }
    }
}

class LandscapeFullscreenScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 780, screenHeight = 1688,
            density = Density.XHIGH, orientation = ScreenOrientation.LANDSCAPE, locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )
    @Test fun fullscreenLandscape() {
        val image = fullscreenTestImage()
        paparazzi.snapshot { StudioTheme { FullscreenPreviewContent(image, "DSC01921.ARW", canCompare = true) } }
    }
}
