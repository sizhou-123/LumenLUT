package studio.sonylut.android

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.ide.common.rendering.api.SessionParams
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class PhaseDScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(locale = "zh-rCN"),
        theme = "android:Theme.Material.NoActionBar",
        renderingMode = SessionParams.RenderingMode.V_SCROLL
    )

    @Test fun filmEffectsAtmospherePanel() {
        paparazzi.snapshot {
            StudioTheme {
                Box(modifier = Modifier.padding(14.dp)) {
                    FilmEffectsPanel(
                        state = EditorState(
                            photoName = "DSC01921.ARW",
                            lutName = "Kodak2383.cube",
                            input = 1,
                            output = 2,
                            raw = true,
                            pipelineVersion = 2,
                            filmEffects = FilmEffectsState(
                                diffusionType = DiffusionFilterType.WARM_BLACK_MIST,
                                diffusionStrength = 0.42f,
                                diffusionRadius = 0.85f,
                                diffusionThreshold = 0.50f,
                                diffusionWarmth = 0.60f,
                                halationStrength = 0.45f,
                                halationRadius = 0.70f,
                                grainAmount = 0.35f,
                                grainSize = 1.15f,
                                grainRoughness = 0.40f,
                                grainColor = 0.18f
                            )
                        ),
                        onFilmEffects = { _, _ -> },
                        onResetFilmEffects = {},
                        onPreview = {},
                        onPipelineVersion = {}
                    )
                }
            }
        }
    }
}
