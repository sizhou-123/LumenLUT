package studio.sonylut.android

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import java.io.File

class AtelierShowcaseScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 780,
            screenHeight = 1688,
            density = Density.XHIGH,
            locale = "zh-rCN"
        ),
        theme = "android:Theme.Material.NoActionBar"
    )

    @Test
    fun whiteBalanceSpectrumControls() {
        paparazzi.snapshot {
            StudioTheme {
                RawWhiteBalanceCard(
                    state = EditorState(
                        photoName = "DSC01921.ARW",
                        lutName = "Film Warm.cube",
                        raw = true,
                        input = 1,
                        output = 2,
                        manualWhiteBalance = true,
                        temperature = 6200f,
                        tint = 14f
                    ),
                    onManualWhiteBalance = {},
                    onTemperature = {},
                    onTint = {},
                    onPreview = {}
                )
            }
        }
    }

    @Test
    fun fullAtelierWithLutFilmstrip() {
        val bitmap = fullscreenTestImage()
        val photo = SavedAsset("sample.arw", "DSC01921.ARW", AssetKind.PHOTO, File("sample.arw"))
        val luts = listOf(
            SavedAsset("lut-1.cube", "Film Warm.cube", AssetKind.LUT, File("lut-1.cube"), favorite = true),
            SavedAsset("lut-2.cube", "二级叠色-青橙色调.cube", AssetKind.LUT, File("lut-2.cube"), favorite = true),
            SavedAsset("lut-3.cube", "AC-Arri-Look-V2C.cube", AssetKind.LUT, File("lut-3.cube")),
            SavedAsset("lut-4.cube", "SL3SG3CtoVintage_709.cube", AssetKind.LUT, File("lut-4.cube"))
        )
        paparazzi.snapshot {
            StudioTheme {
                StudioEditor(
                    state = EditorState(
                        photoName = photo.name,
                        lutName = luts[0].name,
                        raw = true,
                        input = 1,
                        output = 2,
                        strength = 0.78f,
                        exposure = 0.3f,
                        preview = bitmap,
                        originalPreview = bitmap,
                        previewCurrent = true,
                        sourceInfo = SourceFileInfo(28400000L, 6000, 4000),
                        status = "预览已更新，可继续调节或保存"
                    ),
                    onPhoto = {}, onLut = {}, onInput = {}, onOutput = {},
                    onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                    onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {},
                    savedPhotos = listOf(photo),
                    savedLuts = luts,
                    photoId = photo.id,
                    lutId = luts[0].id,
                    onSelectSaved = {},
                    creativeTools = {
                        CreativeTools(
                            busy = false, canUndo = true, canRedo = false, canSave = true,
                            presets = emptyList(), luts = luts,
                            onUndo = {}, onRedo = {}, onSave = {}, onApply = {},
                            onDelete = {}, onSelect = {}, onUpdate = { _, _, _, _ -> }
                        )
                    }
                )
            }
        }
    }
}
