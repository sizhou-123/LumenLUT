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

private fun phone(short: Int, long: Int, landscape: Boolean = false, font: Float = 1f) = Paparazzi(
    deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = short, screenHeight = long,
        orientation = if (landscape) ScreenOrientation.LANDSCAPE else ScreenOrientation.PORTRAIT,
        density = Density.XHIGH, fontScale = font, locale = "zh-rCN"),
    theme = "android:Theme.Material.NoActionBar"
)

private fun Paparazzi.photoArea(vertical: Boolean) {
    val chart = if (vertical) Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888).also {
        val c = Canvas(it)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val colors = listOf(0xff587487,0xff88a6b1,0xffdfd3bf,0xffd2966c,0xff936551,0xff463d45)
        colors.forEachIndexed { index, rgb ->
            paint.color = rgb.toInt()
            c.drawRect(0f, index * 60f, 240f, index * 60f + 60f, paint)
        }
        paint.color = 0xfff8f2e7.toInt()
        c.drawCircle(120f,180f,60f,paint)
    } else fullscreenTestImage()
    val photo = SavedAsset("image.arw","DSC01921.ARW", AssetKind.PHOTO, File("image.arw"))
    val lut = SavedAsset("film.cube","Film Warm.cube",AssetKind.LUT,File("film.cube"))
    snapshot {
        StudioTheme {
            StudioEditor(
                state = EditorState(photoName = photo.name, lutName = lut.name, raw = true,
                    input = 1, output = 2, preview = chart, originalPreview = chart,
                    previewCurrent = true, status = "预览已更新，可继续调节或保存"),
                onPhoto = {}, onVideo = {}, onLut = {}, onInput = {}, onOutput = {},
                onStrength = {}, onExposure = {}, onManualWhiteBalance = {}, onTemperature = {},
                onTint = {}, onPreview = {}, onSave = {}, onCancel = {},
                savedPhotos = listOf(photo), savedLuts = listOf(lut), photoId = photo.id,
                lutId = lut.id, onSelectSaved = {},
                creativeTools = {
                    CreativeTools(false,true,false,true,emptyList(),listOf(lut),
                        {},{},{},{},{},{},{_,_,_,_->})
                }
            )
        }
    }
}

class PhotoAreaTallTest {
    @get:Rule val paparazzi = phone(780,1688)
    @Test fun portrait() = paparazzi.photoArea(true)
    @Test fun horizontal() = paparazzi.photoArea(false)
}

class PhotoAreaSmallTest {
    @get:Rule val paparazzi = phone(720,1280,font=1.3f)
    @Test fun compact() = paparazzi.photoArea(true)
}

class PhotoAreaWideTest {
    @get:Rule val paparazzi = phone(780,1688,landscape=true)
    @Test fun landscape() = paparazzi.photoArea(false)
}
