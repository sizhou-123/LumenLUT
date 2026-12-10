package studio.sonylut.android

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class FullStudioScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 3600, locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )

    @Test fun previewAndWhiteBalance() {
        val bitmap = android.graphics.Bitmap.createBitmap(360, 240, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint()
        val colors = intArrayOf(0xff8eabb1.toInt(), 0xffc8ba9b.toInt(), 0xff6d8178.toInt(), 0xff405a71.toInt(), 0xffa27970.toInt(), 0xffddd4bf.toInt())
        colors.forEachIndexed { index, color ->
            paint.color = color
            val left = (index % 3) * 120f
            val top = (index / 3) * 120f
            canvas.drawRect(left, top, left + 120, top + 120, paint)
        }
        paparazzi.snapshot {
            StudioTheme {
                StudioEditor(
                    state = EditorState(
                        photoName = "色块测试样张.ARW", lutName = "Film Warm.cube",
                        preview = bitmap, previewCurrent = true, input = 1, output = 2,
                        strength = .7f, exposure = .3f, raw = true, manualWhiteBalance = true,
                        temperature = 5200f, tint = 8f, status = "预览已更新"
                    ),
                    onPhoto = {}, onLut = {}, onInput = {}, onOutput = {},
                    onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                    onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {}
                )
            }
        }
    }
}
