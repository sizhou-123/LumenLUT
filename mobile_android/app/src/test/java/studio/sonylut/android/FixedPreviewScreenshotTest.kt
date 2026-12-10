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
import java.io.File

private fun previewSnapshot(paparazzi: Paparazzi) {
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
    val photo = SavedAsset("sample.arw", "DSC01921.ARW", AssetKind.PHOTO, File("sample.arw"))
    paparazzi.snapshot {
        StudioTheme {
            StudioEditor(
                state = EditorState(photoName = photo.name, lutName = "Film Warm.cube",
                    raw = true, input = 0, output = 0, preview = bitmap, originalPreview = bitmap,
                    previewCurrent = true, status = "预览已更新，可继续调节或保存"),
                onPhoto = {}, onLut = {}, onInput = {}, onOutput = {},
                onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {},
                savedPhotos = listOf(photo), photoId = photo.id, onSelectSaved = {}
            )
        }
    }
}

class FixedPreviewScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 780, screenHeight = 1688,
            density = Density.XHIGH, locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )
    @Test fun portraitWithPreview() = previewSnapshot(paparazzi)
}

class LandscapePreviewScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 780, screenHeight = 1688,
            orientation = ScreenOrientation.LANDSCAPE, density = Density.XHIGH, locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )
    @Test fun landscapeWithPreview() = previewSnapshot(paparazzi)
}

class SmallPreviewScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 720, screenHeight = 1280,
            density = Density.XHIGH, fontScale = 1.3f, locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )
    @Test fun largeTextWithPreview() = previewSnapshot(paparazzi)
}
