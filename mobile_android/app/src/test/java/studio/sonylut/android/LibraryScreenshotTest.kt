package studio.sonylut.android

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test
import java.io.File

class LibraryScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar")

    @Test fun editorWithSavedImports() {
        val photo = SavedAsset("photo.jpg", "旅行照片.jpg", AssetKind.PHOTO, File("photo.jpg"))
        val lut = SavedAsset("film.cube", "胶片风格.cube", AssetKind.LUT, File("film.cube"))
        paparazzi.snapshot { StudioTheme {
            StudioEditor(EditorState(photoName = photo.name, lutName = lut.name, input = 0, output = 0,
                status = "已恢复上次选择，可继续调色"), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                savedPhotos = listOf(photo), savedLuts = listOf(lut), photoId = photo.id, lutId = lut.id,
                onSelectSaved = {}, onRemoveSaved = {})
        } }
    }
}
