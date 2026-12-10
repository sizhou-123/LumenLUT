package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.sonylut.android.gpu.ColorMath
import studio.sonylut.android.gpu.GpuHdrCodec
import studio.sonylut.android.gpu.GpuShaders
import studio.sonylut.android.gpu.GpuUniformSnapshot
import java.io.File
import java.util.Properties
import kotlin.math.abs

class PhaseDSettingsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun filmEffectsSanitizationGradesAndPacking() {
        val dirty = FilmEffectsState(
            diffusionType = DiffusionFilterType.WARM_BLACK_MIST,
            diffusionStrength = Float.NaN,
            diffusionRadius = 9f,
            diffusionThreshold = -2f,
            diffusionWarmth = 3f,
            halationStrength = 2f,
            halationRadius = 0f,
            grainAmount = -1f,
            grainSize = 99f,
            grainRoughness = Float.POSITIVE_INFINITY,
            grainColor = -0.2f
        ).sanitized()

        assertEquals(0f, dirty.diffusionStrength, 0f)
        assertEquals(1.5f, dirty.diffusionRadius, 0f)
        assertEquals(0f, dirty.diffusionThreshold, 0f)
        assertEquals(1f, dirty.diffusionWarmth, 0f)
        assertEquals(1f, dirty.halationStrength, 0f)
        assertEquals(0.2f, dirty.halationRadius, 0f)
        assertEquals(0f, dirty.grainAmount, 0f)
        assertEquals(2.5f, dirty.grainSize, 0f)
        assertEquals(0.35f, dirty.grainRoughness, 0f)
        assertEquals(0f, dirty.grainColor, 0f)

        val activated = FilmEffectsState().withDiffusionType(DiffusionFilterType.BLACK_MIST)
        assertEquals(DiffusionFilterType.BLACK_MIST, activated.diffusionType)
        assertEquals(DiffusionGrade.QUARTER.strength, activated.diffusionStrength, 1e-5f)
        assertEquals(DiffusionFilterType.BLACK_MIST.defaultThreshold, activated.diffusionThreshold, 1e-5f)
        assertTrue(activated.hasDiffusion())

        val half = activated.withGrade(DiffusionGrade.HALF)
        assertEquals(DiffusionGrade.HALF.strength, half.diffusionStrength, 1e-5f)

        val disabled = half.withDiffusionType(DiffusionFilterType.NONE)
        assertEquals(DiffusionFilterType.NONE, disabled.diffusionType)
        assertEquals(0f, disabled.diffusionStrength, 0f)
        assertTrue(disabled.isNeutral())

        // 13-element Phase B backward compatibility + 24-element Phase B+D packing
        val hsl = MemoryHslState(skin = HslBandState(0.1f, -0.2f, 0.05f))
        val legacyArr = packPhaseBParams(0.45f, 0.9f, -0.3f, 0.2f, hsl)
        assertEquals(13, legacyArr.size)
        val combinedArr = packPhaseBAndDParams(
            0.45f, 0.9f, -0.3f, 0.2f, hsl,
            FilmEffectsState(
                diffusionType = DiffusionFilterType.WHITE_MIST,
                diffusionStrength = 0.68f,
                diffusionRadius = 1.1f,
                diffusionThreshold = 0.22f,
                diffusionWarmth = 0.4f,
                halationStrength = 0.35f,
                halationRadius = 0.8f,
                grainAmount = 0.5f,
                grainSize = 1.4f,
                grainRoughness = 0.6f,
                grainColor = 0.25f
            )
        )
        assertEquals(24, combinedArr.size)
        for (i in 0 until 13) assertEquals(legacyArr[i], combinedArr[i], 1e-9)
        assertEquals(2.0, combinedArr[13], 1e-9)
        assertEquals(0.68, combinedArr[14], 1e-5)
        assertEquals(0.35, combinedArr[18], 1e-5)
        assertEquals(0.50, combinedArr[20], 1e-5)
        assertEquals(0.25, combinedArr[23], 1e-5)
    }

    @Test fun sessionPresetsHistoryAndAutoResetHandlePhaseDAndLegacyFiles() {
        val libRoot = temporary.newFolder("lib")
        val library = ImportLibrary(libRoot)
        val presetDir = temporary.newFolder("presets")
        val presets = PresetStore(presetDir)

        // Legacy properties without film.* keys must load cleanly with neutral defaults
        val legacyProps = Properties().apply {
            setProperty("name", "老预设")
            setProperty("version", "2")
        }
        File(presetDir, "11111111-1111-1111-1111-111111111111.properties").outputStream().use {
            legacyProps.store(it, null)
        }
        val loadedLegacy = presets.entries().single { it.name == "老预设" }
        assertTrue(loadedLegacy.settings.filmEffects.isNeutral())

        // Round-trip full Phase D session & preset
        val film = FilmEffectsState(
            diffusionType = DiffusionFilterType.WARM_BLACK_MIST,
            diffusionStrength = 0.68f,
            diffusionRadius = 1.05f,
            diffusionThreshold = 0.50f,
            diffusionWarmth = 0.72f,
            halationStrength = 0.48f,
            halationRadius = 0.85f,
            grainAmount = 0.38f,
            grainSize = 1.25f,
            grainRoughness = 0.42f,
            grainColor = 0.20f
        )
        val session = SavedSession(pipelineVersion = 2, filmEffects = film)
        library.saveSession(session)
        assertEquals(session, ImportLibrary(libRoot).loadSession())

        presets.save("夜景黑柔红晕", session)
        val loadedNew = PresetStore(presetDir).entries().single { it.name == "夜景黑柔红晕" }
        assertEquals(film, loadedNew.settings.filmEffects)

        // Undo/redo & auto-reset on photo change
        val history = EditHistory()
        history.reset(SavedSession())
        history.record(session, "film")
        assertTrue(history.canUndo)
        assertEquals(FilmEffectsState(), history.undo()!!.filmEffects)
        assertEquals(film, history.redo()!!.filmEffects)

        val newPhoto = SavedAsset("p2.arw", "p2.arw", AssetKind.PHOTO, File(libRoot, "p2.arw"))
        assertTrue(session.forSelection(newPhoto).filmEffects.isNeutral())
        // Verify seal prevents merging discrete switches even under same key
        val black = SavedSession(pipelineVersion = 2, filmEffects = FilmEffectsState(diffusionType = DiffusionFilterType.BLACK_MIST, diffusionStrength = 0.42f))
        val white = SavedSession(pipelineVersion = 2, filmEffects = FilmEffectsState(diffusionType = DiffusionFilterType.WHITE_MIST, diffusionStrength = 0.42f))
        history.seal()
        history.record(black, "filmDiscrete")
        history.seal()
        history.record(white, "filmDiscrete")
        assertEquals(black.filmEffects, history.undo()!!.filmEffects)
    }

    @Test fun gpuGlowKeyDirtyCheckHdrCodecAndShaders() {
        fun buildSnap(
            zoom: Float = 1f,
            showOrig: Boolean = false,
            grain: Float = 0f,
            diffType: DiffusionFilterType = DiffusionFilterType.BLACK_MIST,
            diffStrength: Float = 0.42f,
            diffRadius: Float = 0.75f,
            diffWarmth: Float = 0.55f,
            halStrength: Float = 0f,
            halRadius: Float = 0.65f,
            exposure: Float = 0f,
            version: Int = 2
        ) = GpuUniformSnapshot.build(
            inputSpace = 1, outputSpace = 2, pipelineVersion = version, isRaw = true,
            strength = 1f, exposure = exposure, contrast = 1f, saturation = 1f,
            vibrance = 0f, colorDensity = 0f, highlightRolloff = 0.35f, gamutCompression = 1f,
            highlights = 0f, shadows = 0f, manualWb = false, temperature = 5500f, tint = 0f,
            asShotWhite = ColorMath.d65White, memoryHsl = MemoryHslState(),
            masks = emptyList(), selectedMaskId = null, showMaskOverlay = false,
            showOriginal = showOrig, splitEnabled = false, splitFraction = 0.5f,
            zoomScale = zoom, zoomOffsetX = zoom * 10f, zoomOffsetY = 0f,
            viewWidth = 1080f, viewHeight = 900f, imageWidth = 1600f, imageHeight = 1066f,
            filmEffects = FilmEffectsState(
                diffusionType = diffType,
                diffusionStrength = diffStrength,
                diffusionRadius = diffRadius,
                diffusionWarmth = diffWarmth,
                halationStrength = halStrength,
                halationRadius = halRadius,
                grainAmount = grain
            )
        )

        val baseSnap = buildSnap()
        val kBase = baseSnap.glowCacheKey(1, 1, 0, 0)
        val gBase = baseSnap.gradedSmallCacheKey(1, 1, 0, 0)
        val kZoom = buildSnap(zoom = 4f, showOrig = true, grain = 0.8f).glowCacheKey(1, 1, 0, 0)
        assertEquals("Zoom/compare/grain must not invalidate offscreen glow pyramid", kBase, kZoom)

        // Strength scrub while already active must reuse cached pyramid and graded small FBO
        val kDiffStrengthScrub = buildSnap(diffStrength = 0.68f).glowCacheKey(1, 1, 0, 0)
        assertEquals("Active diffusion strength scrub must keep glow cache key", kBase, kDiffStrengthScrub)
        val kHalBase = buildSnap(halStrength = 0.35f).glowCacheKey(1, 1, 0, 0)
        val kHalScrub = buildSnap(halStrength = 0.80f).glowCacheKey(1, 1, 0, 0)
        assertEquals("Active halation strength scrub must keep glow cache key", kHalBase, kHalScrub)

        // Enabling 0 -> active must invalidate glow key while keeping gradedSmall key
        val kOffToOn = buildSnap(diffStrength = 0f)
        assertNotEquals(kOffToOn.glowCacheKey(1, 1, 0, 0), kBase)
        assertEquals(gBase, kOffToOn.gradedSmallCacheKey(1, 1, 0, 0))

        // Radius / warmth must invalidate glow key while keeping gradedSmall key
        val kRadiusSnap = buildSnap(diffRadius = 1.25f)
        assertNotEquals(kBase, kRadiusSnap.glowCacheKey(1, 1, 0, 0))
        assertEquals(gBase, kRadiusSnap.gradedSmallCacheKey(1, 1, 0, 0))

        val kWarmSnap = buildSnap(diffType = DiffusionFilterType.WARM_BLACK_MIST, diffWarmth = 0.9f)
        assertNotEquals(kBase, kWarmSnap.glowCacheKey(1, 1, 0, 0))
        assertEquals(gBase, kWarmSnap.gradedSmallCacheKey(1, 1, 0, 0))

        // Exposure change must invalidate both gradedSmall and glow key
        val kExpSnap = buildSnap(exposure = 0.5f)
        assertNotEquals(gBase, kExpSnap.gradedSmallCacheKey(1, 1, 0, 0))
        assertNotEquals(kBase, kExpSnap.glowCacheKey(1, 1, 0, 0))

        val v1Snap = buildSnap(version = 1, diffStrength = 0.8f, grain = 0.8f)
        assertFalse(v1Snap.hasGlowPass())
        assertFalse(v1Snap.hasGrain())

        // Reinhard HDR codec accuracy across [0, 8.0]
        for (x in listOf(0f, 0.05f, 0.5f, 1.0f, 2.5f, 6.0f)) {
            val enc = GpuHdrCodec.encodeReinhard(x)
            assertTrue(enc in 0f..1f)
            val dec = GpuHdrCodec.decodeReinhard(enc)
            assertTrue("HDR codec round-trip failed for $x -> $dec", abs(dec - x) < 1e-4f)
        }

        // Verify all Phase D shaders satisfy GLSL ES 3.00 constraints
        for (src in listOf(
            GpuShaders.OFFSCREEN_VERTEX_SHADER,
            GpuShaders.GLOW_GRADED_FRAGMENT_SHADER,
            GpuShaders.GLOW_EXTRACT_FRAGMENT_SHADER,
            GpuShaders.PYRAMID_DOWNSAMPLE_FRAGMENT_SHADER,
            GpuShaders.PYRAMID_UPSAMPLE_FRAGMENT_SHADER,
            GpuShaders.FRAGMENT_SHADER
        )) {
            assertTrue(src.startsWith("#version 300 es"))
            assertFalse(src.contains("cbrt("))
            assertFalse(src.contains("log10("))
        }
    }
}
