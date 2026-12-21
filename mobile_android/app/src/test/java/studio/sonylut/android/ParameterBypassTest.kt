package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.sonylut.android.gpu.GpuUniformSnapshot

class ParameterBypassTest {
    @get:Rule val temp = TemporaryFolder()

    private fun richSession() = SavedSession(
        photoId = "p1.arw",
        lutId = "l1.cube",
        input = 1,
        output = 2,
        strength = 0.75f,
        exposure = 1.2f,
        manualWhiteBalance = true,
        temperature = 6800f,
        tint = 18f,
        jpegQuality = 98,
        contrast = 1.22f,
        saturation = 1.35f,
        pipelineVersion = 2,
        vibrance = 0.42f,
        colorDensity = 0.55f,
        highlightRolloff = 0.6f,
        gamutCompression = 0.85f,
        highlights = -0.45f,
        shadows = 0.35f,
        memoryHsl = MemoryHslState(
            skin = HslBandState(0.12f, -0.15f, 0.08f),
            sky = HslBandState(-0.1f, 0.25f, -0.05f),
            foliage = HslBandState(0.05f, 0.2f, 0.1f)
        ),
        masks = listOf(
            MaskLayerState(
                id = "m1",
                kind = MaskKind.LINEAR_GRADIENT,
                name = "线性渐变 1",
                enabled = true,
                opacity = 0.8f,
                feather = 0.6f,
                x0 = 0.2f, y0 = 0.2f, x1 = 0.8f, y1 = 0.6f,
                exposure = -1.1f, contrast = 1.15f, saturation = 1.25f,
                highlights = -0.5f, shadows = 0.2f, temperature = -22f, tint = 12f
            ),
            MaskLayerState(
                id = "m2",
                kind = MaskKind.RADIAL_GRADIENT,
                name = "径向渐变 1",
                enabled = true,
                opacity = 0.9f,
                feather = 0.7f,
                x0 = 0.3f, y0 = 0.4f, x1 = 0.65f, y1 = 0.75f,
                exposure = 0.8f, contrast = 1.1f, saturation = 0.9f,
                highlights = 0.1f, shadows = 0.3f, temperature = 15f, tint = -8f
            )
        ),
        filmEffects = FilmEffectsState(
            diffusionType = DiffusionFilterType.WARM_BLACK_MIST,
            diffusionStrength = 0.55f,
            diffusionRadius = 1.05f,
            diffusionThreshold = 0.38f,
            diffusionWarmth = 0.72f,
            halationStrength = 0.48f,
            halationRadius = 0.95f,
            grainAmount = 0.42f,
            grainSize = 1.6f,
            grainRoughness = 0.68f,
            grainColor = 0.33f
        )
    )

    @Test fun hidingGlobalParametersMapsToNeutralAndUnhidingRestoresOriginal() {
        val base = richSession()
        val allGlobalKeys = setOf(
            ParamKeys.STRENGTH, ParamKeys.EXPOSURE, ParamKeys.CONTRAST, ParamKeys.SATURATION,
            ParamKeys.VIBRANCE, ParamKeys.COLOR_DENSITY, ParamKeys.HIGHLIGHTS, ParamKeys.SHADOWS,
            ParamKeys.HIGHLIGHT_ROLLOFF, ParamKeys.GAMUT_COMPRESSION
        )
        val effHidden = resolveEffectiveParams(base.copy(hiddenParams = allGlobalKeys), isRaw = true)
        assertEquals(0f, effHidden.strength, 0f)
        assertEquals(0f, effHidden.exposure, 0f)
        assertEquals(1f, effHidden.contrast, 0f)
        assertEquals(1f, effHidden.saturation, 0f)
        assertEquals(0f, effHidden.vibrance, 0f)
        assertEquals(0f, effHidden.colorDensity, 0f)
        assertEquals(0f, effHidden.highlights, 0f)
        assertEquals(0f, effHidden.shadows, 0f)
        assertEquals(0f, effHidden.highlightRolloff, 0f)
        assertEquals(0f, effHidden.gamutCompression, 0f)

        val effRestored = resolveEffectiveParams(base.copy(hiddenParams = emptySet()), isRaw = true)
        assertEquals(base.strength, effRestored.strength, 0f)
        assertEquals(base.exposure, effRestored.exposure, 0f)
        assertEquals(base.contrast, effRestored.contrast, 0f)
        assertEquals(base.saturation, effRestored.saturation, 0f)
        assertEquals(base.vibrance, effRestored.vibrance, 0f)
        assertEquals(base.colorDensity, effRestored.colorDensity, 0f)
        assertEquals(base.highlights, effRestored.highlights, 0f)
        assertEquals(base.shadows, effRestored.shadows, 0f)
        assertEquals(base.highlightRolloff, effRestored.highlightRolloff, 0f)
        assertEquals(base.gamutCompression, effRestored.gamutCompression, 0f)
    }

    @Test fun whiteBalanceBypassHandlesSingleAndBothChannels() {
        val base = richSession()

        // Only tint hidden -> keep temperature, zero tint
        val tintOff = resolveEffectiveParams(base.copy(hiddenParams = setOf(ParamKeys.WB_TINT)), isRaw = true)
        assertTrue(tintOff.manualWhiteBalance)
        assertEquals(6800f, tintOff.temperature, 0f)
        assertEquals(0f, tintOff.tint, 0f)

        // Only temperature hidden with tint != 0 -> reference kelvin + keep tint
        val tempOffRaw = resolveEffectiveParams(base.copy(hiddenParams = setOf(ParamKeys.WB_TEMPERATURE)), isRaw = true)
        assertTrue(tempOffRaw.manualWhiteBalance)
        assertEquals(5500f, tempOffRaw.temperature, 0f)
        assertEquals(18f, tempOffRaw.tint, 0f)

        val tempOffJpeg = resolveEffectiveParams(base.copy(hiddenParams = setOf(ParamKeys.WB_TEMPERATURE)), isRaw = false)
        assertTrue(tempOffJpeg.manualWhiteBalance)
        assertEquals(6500f, tempOffJpeg.temperature, 0f)
        assertEquals(18f, tempOffJpeg.tint, 0f)

        // Only temperature hidden with tint == 0 -> disable manual WB
        val tempOffZeroTint = resolveEffectiveParams(
            base.copy(tint = 0f, hiddenParams = setOf(ParamKeys.WB_TEMPERATURE)),
            isRaw = true
        )
        assertFalse(tempOffZeroTint.manualWhiteBalance)

        // Both hidden -> disable manual WB
        val bothOff = resolveEffectiveParams(
            base.copy(hiddenParams = setOf(ParamKeys.WB_TEMPERATURE, ParamKeys.WB_TINT)),
            isRaw = true
        )
        assertFalse(bothOff.manualWhiteBalance)
    }

    @Test fun hslAndFilmEffectsBypassIndependently() {
        val base = richSession()
        val eff = resolveEffectiveParams(
            base.copy(
                hiddenParams = setOf(
                    ParamKeys.HSL_SKIN_SAT,
                    ParamKeys.HSL_SKY_HUE,
                    ParamKeys.HSL_FOLIAGE_LUM,
                    ParamKeys.FILM_DIFF_STRENGTH,
                    ParamKeys.FILM_DIFF_WARMTH,
                    ParamKeys.FILM_HAL_RADIUS,
                    ParamKeys.FILM_GRAIN_AMOUNT,
                    ParamKeys.FILM_GRAIN_COLOR
                )
            ),
            isRaw = true
        )
        assertEquals(0.12f, eff.memoryHsl.skin.hue, 0f)
        assertEquals(0f, eff.memoryHsl.skin.saturation, 0f)
        assertEquals(0.08f, eff.memoryHsl.skin.luminance, 0f)
        assertEquals(0f, eff.memoryHsl.sky.hue, 0f)
        assertEquals(0.25f, eff.memoryHsl.sky.saturation, 0f)
        assertEquals(0f, eff.memoryHsl.foliage.luminance, 0f)

        assertFalse(eff.filmEffects.hasDiffusion())
        assertEquals(0f, eff.filmEffects.diffusionStrength, 0f)
        assertEquals(0f, eff.filmEffects.diffusionWarmth, 0f)
        assertEquals(1.05f, eff.filmEffects.diffusionRadius, 0f)
        assertEquals(0.48f, eff.filmEffects.halationStrength, 0f)
        assertEquals(0.65f, eff.filmEffects.halationRadius, 0f)
        assertFalse(eff.filmEffects.hasGrain())
        assertEquals(0f, eff.filmEffects.grainAmount, 0f)
        assertEquals(0f, eff.filmEffects.grainColor, 0f)
        assertEquals(1.6f, eff.filmEffects.grainSize, 0f)
    }

    @Test fun multipleMasksBypassIndependentlyAndCpuMatchesGpu() {
        val base = richSession().copy(
            hiddenParams = setOf(
                ParamKeys.maskKey("m1", ParamKeys.MASK_EXPOSURE),
                ParamKeys.maskKey("m1", ParamKeys.MASK_CONTRAST),
                ParamKeys.maskKey("m1", ParamKeys.MASK_OPACITY),
                ParamKeys.maskKey("m1", ParamKeys.MASK_FEATHER),
                ParamKeys.maskKey("m1", ParamKeys.MASK_ANGLE),
                ParamKeys.maskKey("m1", ParamKeys.MASK_POS),
                ParamKeys.maskKey("m2", ParamKeys.MASK_POS_X),
                ParamKeys.maskKey("m2", ParamKeys.MASK_POS_Y),
                ParamKeys.STRENGTH,
                ParamKeys.FILM_GRAIN_AMOUNT
            )
        )
        val eff = resolveEffectiveParams(base, isRaw = true)

        val m1 = eff.masks.first { it.id == "m1" }
        val m2 = eff.masks.first { it.id == "m2" }
        assertEquals(0f, m1.opacity, 0f)
        assertEquals(0.35f, m1.feather, 0f)
        assertEquals(0f, m1.exposure, 0f)
        assertEquals(1f, m1.contrast, 0f)
        assertEquals(1.25f, m1.saturation, 0f)
        // m1 linear angle reset -> vertical (x0 == x1)
        assertEquals(m1.x0, m1.x1, 1e-4f)
        // m1 vertical center reset -> 0.435f
        assertEquals(0.435f, (m1.y0 + m1.y1) * 0.5f, 1e-3f)

        // m2 untouched grading & radial center reset to 0.5
        assertEquals(0.8f, m2.exposure, 0f)
        assertEquals(0.5f, m2.x0, 1e-4f)
        assertEquals(0.5f, m2.y0, 1e-4f)

        // CPU packed arrays vs GPU Uniform Snapshot consistency
        val cpuPhaseBD = packPhaseBAndDParams(
            eff.highlightRolloff, eff.gamutCompression, eff.highlights, eff.shadows, eff.memoryHsl, eff.filmEffects
        )
        val cpuMasks = packMaskLayers(eff.masks)
        val gpu = GpuUniformSnapshot.build(
            inputSpace = 1, outputSpace = 2, pipelineVersion = 2, isRaw = true,
            strength = eff.strength, exposure = eff.exposure,
            contrast = eff.contrast, saturation = eff.saturation,
            vibrance = eff.vibrance, colorDensity = eff.colorDensity,
            highlightRolloff = eff.highlightRolloff, gamutCompression = eff.gamutCompression,
            highlights = eff.highlights, shadows = eff.shadows,
            manualWb = eff.manualWhiteBalance, temperature = eff.temperature, tint = eff.tint,
            asShotWhite = doubleArrayOf(0.9505, 1.0, 1.0890),
            memoryHsl = eff.memoryHsl, masks = eff.masks, selectedMaskId = "m1",
            showMaskOverlay = false, showOriginal = false, splitEnabled = false, splitFraction = 0.5f,
            zoomScale = 1f, zoomOffsetX = 0f, zoomOffsetY = 0f,
            viewWidth = 800f, viewHeight = 600f, imageWidth = 800f, imageHeight = 600f,
            filmEffects = eff.filmEffects
        )
        assertEquals(cpuPhaseBD[0].toFloat(), gpu.highlightRolloff, 1e-6f)
        assertEquals(cpuPhaseBD[1].toFloat(), gpu.gamutCompression, 1e-6f)
        assertEquals(cpuPhaseBD[2].toFloat(), gpu.highlights, 1e-6f)
        assertEquals(cpuPhaseBD[3].toFloat(), gpu.shadows, 1e-6f)
        assertEquals(cpuPhaseBD[14].toFloat(), gpu.diffusionStrength, 1e-6f)
        assertEquals(cpuPhaseBD[20].toFloat(), gpu.grainAmount, 1e-6f)
        assertEquals(0f, gpu.strength, 0f)
        assertEquals(0f, gpu.grainAmount, 0f)
        assertEquals(cpuMasks[3].toFloat(), gpu.masks[0].opacity, 1e-6f)
        assertEquals(cpuMasks[9].toFloat(), gpu.masks[0].exposure, 1e-6f)
        assertEquals(cpuMasks[10].toFloat(), gpu.masks[0].contrast, 1e-6f)
        assertEquals(cpuMasks[16 + 9].toFloat(), gpu.masks[1].exposure, 1e-6f)
    }

    @Test fun persistenceEffectiveSessionSelectionClearAndAutoUnhide() {
        val root = temp.newFolder("lib")
        val lib = ImportLibrary(root)
        val hiddenSet = setOf(ParamKeys.EXPOSURE, ParamKeys.maskKey("m1", ParamKeys.MASK_TINT))
        val session = richSession().copy(hiddenParams = hiddenSet)
        lib.saveSession(session)
        assertEquals(hiddenSet, ImportLibrary(root).loadSession().hiddenParams)

        val presetDir = temp.newFolder("presets")
        val store = PresetStore(presetDir)
        val effectivePreset = session.toEffectiveSession(isRaw = true)
        assertTrue(effectivePreset.hiddenParams.isEmpty())
        assertEquals(0f, effectivePreset.exposure, 0f)
        assertEquals(0f, effectivePreset.masks.first().tint, 0f)
        store.save("所见即所得", effectivePreset)
        val loadedPreset = store.entries().single()
        assertTrue(loadedPreset.settings.hiddenParams.isEmpty())
        assertEquals(0f, loadedPreset.settings.exposure, 0f)

        // Switching photo or LUT clears hiddenParams
        val newPhoto = SavedAsset("other.jpg", "other.jpg", AssetKind.PHOTO, temp.newFile("other.jpg"))
        assertTrue(session.forSelection(newPhoto).hiddenParams.isEmpty())
        val newLut = SavedAsset("other.cube", "other.cube", AssetKind.LUT, temp.newFile("other.cube"), 0, 0)
        assertTrue(session.forSelection(newLut).hiddenParams.isEmpty())

        // Auto-unhide helpers only remove changed channels
        val hslHidden = setOf(ParamKeys.HSL_SKIN_HUE, ParamKeys.HSL_SKIN_SAT)
        val nextHsl = session.memoryHsl.copy(skin = session.memoryHsl.skin.copy(hue = 0.2f))
        assertEquals(setOf(ParamKeys.HSL_SKIN_SAT), unhideChangedHsl(hslHidden, session.memoryHsl, nextHsl))

        val filmHidden = setOf(ParamKeys.FILM_HAL_STRENGTH, ParamKeys.FILM_GRAIN_AMOUNT)
        val nextFilm = session.filmEffects.copy(halationStrength = 0.7f)
        assertEquals(setOf(ParamKeys.FILM_GRAIN_AMOUNT), unhideChangedFilm(filmHidden, session.filmEffects, nextFilm))

        val m1 = session.masks.first()
        val maskHidden = setOf(ParamKeys.maskKey("m1", ParamKeys.MASK_EXPOSURE), ParamKeys.maskKey("m1", ParamKeys.MASK_CONTRAST))
        assertEquals(
            setOf(ParamKeys.maskKey("m1", ParamKeys.MASK_CONTRAST)),
            unhideChangedMask(maskHidden, m1, m1.copy(exposure = 0.5f))
        )

        // Prune hidden keys when mask removed
        assertEquals(setOf(ParamKeys.EXPOSURE), ParamKeys.pruneHiddenForMask(hiddenSet, "m1"))

        // Decode filters unsafe tokens
        assertEquals(
            setOf(ParamKeys.EXPOSURE, ParamKeys.maskKey("m1", ParamKeys.MASK_TINT)),
            decodeHiddenParams("exposure, mask.m1.tint, bad key!, ,../../x")
        )
    }
}
