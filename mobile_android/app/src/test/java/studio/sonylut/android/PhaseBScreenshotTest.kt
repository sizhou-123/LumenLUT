package studio.sonylut.android

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class PhaseBScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar"
    )

    @Test fun toneWithPhaseBControls() {
        paparazzi.snapshot {
            StudioTheme {
                ToneOptionsCard(
                    state = EditorState(
                        photoName = "DSC01921.ARW",
                        lutName = "Kodak2383.cube",
                        input = 1,
                        output = 2,
                        raw = true,
                        contrast = 1.12f,
                        saturation = 1.08f,
                        vibrance = 0.28f,
                        colorDensity = 0.30f,
                        highlightRolloff = 0.55f,
                        gamutCompression = 1f,
                        highlights = -0.45f,
                        shadows = 0.35f,
                        memoryHsl = MemoryHslState(skin = HslBandState(0.05f, 0.15f, 0.1f))
                    ),
                    onContrast = {},
                    onSaturation = {},
                    onQuickTone = {},
                    onReset = {},
                    onPreview = {}
                )
            }
        }
    }

    @Test fun localMaskWorkbench() {
        val masks = listOf(
            MaskLayerState(
                id = "sky", kind = MaskKind.AUTO_SKY, name = "天空",
                coverage = 0.36f, exposure = -1.1f, contrast = 1.1f, saturation = 1.15f,
                highlights = -0.5f, temperature = -22f
            ),
            MaskLayerState(
                id = "subject", kind = MaskKind.AUTO_SUBJECT, name = "主体",
                coverage = 0.24f, exposure = 0.3f, shadows = 0.25f
            ),
            MaskLayerState(
                id = "skin", kind = MaskKind.AUTO_SKIN, name = "肤色",
                coverage = 0.05f
            )
        )
        paparazzi.snapshot {
            StudioTheme {
                LocalMaskWorkbenchCard(
                    state = EditorState(
                        photoName = "DSC01921.ARW",
                        lutName = "Kodak2383.cube",
                        input = 1,
                        output = 2,
                        raw = true,
                        masks = masks,
                        selectedMaskId = "sky",
                        showMaskOverlay = true
                    ),
                    onAnalyzeScene = {},
                    onAddMask = {},
                    onSelectMask = {},
                    onUpdateMask = { _, _, _ -> },
                    onRemoveMask = {},
                    onToggleMaskOverlay = {},
                    onPreview = {},
                    onPipelineVersion = {}
                )
            }
        }
    }
}
