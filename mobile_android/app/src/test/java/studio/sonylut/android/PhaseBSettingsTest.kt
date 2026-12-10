package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PhaseBSettingsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun phaseBAndMasksRoundTripThroughSessionAndPresets() {
        val root = temporary.newFolder("lib")
        val library = ImportLibrary(root)
        val presets = PresetStore(temporary.newFolder("presets"))
        val masks = listOf(
            MaskLayerState(
                id = "sky-1", kind = MaskKind.AUTO_SKY, name = "天空",
                enabled = true, inverted = false, opacity = 0.85f,
                exposure = -1.2f, contrast = 1.15f, saturation = 1.25f,
                highlights = -0.6f, shadows = 0.1f, temperature = -25f, tint = 5f,
                coverage = 0.38f
            ),
            MaskLayerState(
                id = "rad-1", kind = MaskKind.RADIAL_GRADIENT, name = "径向渐变 1",
                enabled = true, inverted = true, opacity = 0.7f, feather = 0.45f,
                x0 = 0.5f, y0 = 0.5f, x1 = 0.8f, y1 = 0.8f,
                exposure = -0.5f, contrast = 1.0f, saturation = 0.9f
            )
        )
        val session = SavedSession(
            pipelineVersion = 2,
            highlightRolloff = 0.65f,
            gamutCompression = 0.85f,
            highlights = -0.5f,
            shadows = 0.4f,
            memoryHsl = MemoryHslState(
                skin = HslBandState(0.1f, 0.25f, 0.15f),
                sky = HslBandState(-0.15f, 0.4f, -0.3f),
                foliage = HslBandState(0.2f, -0.1f, 0.05f)
            ),
            masks = masks
        )

        library.saveSession(session)
        assertEquals(session, ImportLibrary(root).loadSession())

        presets.save("日落风景+人物", session)
        val loadedPreset = PresetStore(presets.let { temporary.root.resolve("presets") }).entries().single()
        assertEquals(session.copy(photoId = null, lutId = null), loadedPreset.settings)
    }

    @Test fun corruptPhaseBValuesAndMaskLimitsAreSanitized() {
        val badMask = MaskLayerState(
            kind = MaskKind.AUTO_SKIN,
            name = "   ",
            opacity = Float.NaN,
            feather = -5f,
            exposure = 99f,
            contrast = 0.01f,
            saturation = 10f,
            highlights = -9f,
            shadows = 9f,
            temperature = 999f,
            tint = -999f
        ).sanitized()
        assertEquals("肤色", badMask.name)
        assertEquals(1f, badMask.opacity, 0f)
        assertEquals(0.05f, badMask.feather, 0f)
        assertEquals(4f, badMask.exposure, 0f)
        assertEquals(0.5f, badMask.contrast, 0f)
        assertEquals(2f, badMask.saturation, 0f)
        assertEquals(-1f, badMask.highlights, 0f)
        assertEquals(1f, badMask.shadows, 0f)
        assertEquals(100f, badMask.temperature, 0f)
        assertEquals(-100f, badMask.tint, 0f)

        val tooMany = (1..12).map { MaskLayerState(kind = MaskKind.LINEAR_GRADIENT, name = "M$it") }
        assertEquals(8 * 16, packMaskLayers(tooMany).size)
    }

    @Test fun parseDetectedRegionsFiltersInvalidEntries() {
        val raw = doubleArrayOf(
            0.0, 0.35, 0.88,
            99.0, 0.50, 0.90,
            2.0, 0.06, 0.72
        )
        val regions = parseDetectedRegions(raw)
        assertEquals(2, regions.size)
        assertEquals(MaskKind.AUTO_SKY, regions[0].kind)
        assertEquals(0.35f, regions[0].coverage, 1e-4f)
        assertEquals(MaskKind.AUTO_SKIN, regions[1].kind)
    }
}
