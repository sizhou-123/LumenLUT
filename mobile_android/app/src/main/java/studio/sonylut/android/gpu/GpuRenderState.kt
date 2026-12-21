package studio.sonylut.android.gpu

import studio.sonylut.android.ColorSpaces
import studio.sonylut.android.FilmEffectsState
import studio.sonylut.android.MaskLayerState
import studio.sonylut.android.MemoryHslState
import kotlin.math.abs
import kotlin.math.max

internal object GpuHdrCodec {
    fun encodeReinhard(x: Float): Float {
        val c = x.coerceAtLeast(0f)
        return c / (1f + c)
    }

    fun decodeReinhard(y: Float): Float {
        val c = y.coerceIn(0f, 0.9999f)
        return c / max(1f - c, 1e-4f)
    }
}

internal data class GpuGradedSmallKey(
    val baseVersion: Long,
    val lutVersion: Long,
    val guidedVersion: Long,
    val maskVersion: Long,
    val inputSpace: Int,
    val outputSpace: Int,
    val pipelineVersion: Int,
    val isRaw: Boolean,
    val strength: Float,
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val vibrance: Float,
    val colorDensity: Float,
    val highlightRolloff: Float,
    val gamutCompression: Float,
    val highlights: Float,
    val shadows: Float,
    val manualWb: Boolean,
    val temperature: Float,
    val tint: Float,
    val hslNeutral: Boolean,
    val hslKey: String,
    val masksKey: String
)

internal data class GpuGlowKey(
    val gradedKey: GpuGradedSmallKey,
    val hasDiffusion: Boolean,
    val diffusionType: Int,
    val diffusionRadius: Float,
    val diffusionThreshold: Float,
    val diffusionWarmth: Float,
    val hasHalation: Boolean,
    val halationRadius: Float
)

internal data class GpuMaskUniform(
    val kind: Int,
    val enabled: Boolean,
    val inverted: Boolean,
    val opacity: Float,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val feather: Float,
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val highlights: Float,
    val shadows: Float,
    val hasWb: Boolean,
    val wbMatrix: FloatArray
)

internal data class GpuUniformSnapshot(
    val inputSpace: Int,
    val outputSpace: Int,
    val pipelineVersion: Int,
    val isRaw: Boolean,
    val strength: Float,
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val vibrance: Float,
    val colorDensity: Float,
    val highlightRolloff: Float,
    val gamutCompression: Float,
    val highlights: Float,
    val shadows: Float,
    val manualWb: Boolean,
    val temperature: Float,
    val tint: Float,
    val asShotWhite: DoubleArray,
    val wbMatrix: FloatArray,
    val hslSkin: FloatArray,
    val hslSky: FloatArray,
    val hslFoliage: FloatArray,
    val hslNeutral: Boolean,
    val masks: List<GpuMaskUniform>,
    val overlayMaskIndex: Int,
    val showOriginal: Boolean,
    val splitEnabled: Boolean,
    val splitFraction: Float,
    val zoomScale: Float,
    val zoomOffsetX: Float,
    val zoomOffsetY: Float,
    val viewWidth: Float,
    val viewHeight: Float,
    val imageWidth: Float,
    val imageHeight: Float,
    val diffusionType: Int = 0,
    val diffusionStrength: Float = 0f,
    val diffusionRadius: Float = 0.75f,
    val diffusionThreshold: Float = 0.55f,
    val diffusionWarmth: Float = 0.55f,
    val halationStrength: Float = 0f,
    val halationRadius: Float = 0.65f,
    val grainAmount: Float = 0f,
    val grainSize: Float = 1f,
    val grainRoughness: Float = 0.35f,
    val grainColor: Float = 0.15f
) {
    fun hasDiffusion(): Boolean = pipelineVersion == 2 && diffusionType in 1..3 && diffusionStrength > 1e-5f
    fun hasHalation(): Boolean = pipelineVersion == 2 && halationStrength > 1e-5f
    fun hasGlowPass(): Boolean = hasDiffusion() || hasHalation()
    fun hasGrain(): Boolean = pipelineVersion == 2 && grainAmount > 1e-5f

    fun gradedSmallCacheKey(
        baseVersion: Long,
        lutVersion: Long,
        guidedVersion: Long,
        maskVersion: Long
    ): GpuGradedSmallKey = GpuGradedSmallKey(
        baseVersion = baseVersion,
        lutVersion = lutVersion,
        guidedVersion = guidedVersion,
        maskVersion = maskVersion,
        inputSpace = inputSpace,
        outputSpace = outputSpace,
        pipelineVersion = pipelineVersion,
        isRaw = isRaw,
        strength = strength,
        exposure = exposure,
        contrast = contrast,
        saturation = saturation,
        vibrance = vibrance,
        colorDensity = colorDensity,
        highlightRolloff = highlightRolloff,
        gamutCompression = gamutCompression,
        highlights = highlights,
        shadows = shadows,
        manualWb = manualWb,
        temperature = temperature,
        tint = tint,
        hslNeutral = hslNeutral,
        hslKey = "${hslSkin.joinToString(",")}|${hslSky.joinToString(",")}|${hslFoliage.joinToString(",")}",
        masksKey = masks.joinToString(";") { m ->
            if (!m.enabled) "off"
            else "${m.kind},${m.inverted},${m.opacity},${m.x0},${m.y0},${m.x1},${m.y1},${m.feather},${m.exposure},${m.contrast},${m.saturation},${m.highlights},${m.shadows},${m.hasWb},${m.wbMatrix.joinToString(",")}"
        }
    )

    fun glowCacheKey(
        baseVersion: Long,
        lutVersion: Long,
        guidedVersion: Long,
        maskVersion: Long
    ): GpuGlowKey = GpuGlowKey(
        gradedKey = gradedSmallCacheKey(baseVersion, lutVersion, guidedVersion, maskVersion),
        hasDiffusion = hasDiffusion(),
        diffusionType = if (hasDiffusion()) diffusionType else 0,
        diffusionRadius = if (hasDiffusion()) diffusionRadius else 0.75f,
        diffusionThreshold = if (hasDiffusion()) diffusionThreshold else 0.55f,
        diffusionWarmth = if (hasDiffusion()) diffusionWarmth else 0.55f,
        hasHalation = hasHalation(),
        halationRadius = if (hasHalation()) halationRadius else 0.65f
    )

    companion object {
        fun build(
            inputSpace: Int,
            outputSpace: Int,
            pipelineVersion: Int,
            isRaw: Boolean,
            strength: Float,
            exposure: Float,
            contrast: Float,
            saturation: Float,
            vibrance: Float,
            colorDensity: Float,
            highlightRolloff: Float,
            gamutCompression: Float,
            highlights: Float,
            shadows: Float,
            manualWb: Boolean,
            temperature: Float,
            tint: Float,
            asShotWhite: DoubleArray,
            memoryHsl: MemoryHslState,
            masks: List<MaskLayerState>,
            selectedMaskId: String?,
            showMaskOverlay: Boolean,
            showOriginal: Boolean,
            splitEnabled: Boolean,
            splitFraction: Float,
            zoomScale: Float,
            zoomOffsetX: Float,
            zoomOffsetY: Float,
            viewWidth: Float,
            viewHeight: Float,
            imageWidth: Float,
            imageHeight: Float,
            filmEffects: FilmEffectsState = FilmEffectsState()
        ): GpuUniformSnapshot {
            val v2 = pipelineVersion == 2
            val wbActive = manualWb && (isRaw || v2)
            val wbMatrix = if (v2 && wbActive && temperature != 0f) {
                val srcWhite = ColorMath.whitePointForTemperature(temperature.toDouble(), tint.toDouble())
                val dstWhite = if (isRaw) asShotWhite else ColorMath.jpegRefWhite
                ColorMath.bradfordAdaptation(srcWhite, dstWhite)
            } else {
                ColorMath.identityMatrix3
            }

            val cleanHsl = memoryHsl.sanitized()
            val cleanMasks = if (v2) masks.take(8).map { it.sanitized() } else emptyList()
            val packedMasks = cleanMasks.map { m ->
                val hasWb = abs(m.temperature) > 1e-5f || abs(m.tint) > 1e-5f
                GpuMaskUniform(
                    kind = m.kind.nativeId,
                    enabled = m.enabled,
                    inverted = m.inverted,
                    opacity = m.opacity,
                    x0 = m.x0,
                    y0 = m.y0,
                    x1 = m.x1,
                    y1 = m.y1,
                    feather = m.feather,
                    exposure = m.exposure,
                    contrast = m.contrast,
                    saturation = m.saturation,
                    highlights = m.highlights,
                    shadows = m.shadows,
                    hasWb = hasWb,
                    wbMatrix = if (hasWb) ColorMath.maskWbMatrix(m.temperature.toDouble(), m.tint.toDouble()) else ColorMath.identityMatrix3
                )
            }
            val overlayIdx = if (v2 && showMaskOverlay) cleanMasks.indexOfFirst { it.id == selectedMaskId } else -1
            val cleanFilm = if (v2) filmEffects.sanitized() else FilmEffectsState()

            return GpuUniformSnapshot(
                inputSpace = inputSpace,
                outputSpace = outputSpace,
                pipelineVersion = pipelineVersion.coerceIn(1, 2),
                isRaw = isRaw,
                strength = strength.coerceIn(0f, 1f),
                exposure = exposure.coerceIn(-16f, 16f),
                contrast = contrast.coerceIn(0.5f, 1.5f),
                saturation = saturation.coerceIn(0f, 2f),
                vibrance = vibrance.coerceIn(-1f, 1f),
                colorDensity = colorDensity.coerceIn(0f, 1f),
                highlightRolloff = highlightRolloff.coerceIn(0f, 1f),
                gamutCompression = gamutCompression.coerceIn(0f, 1f),
                highlights = highlights.coerceIn(-1f, 1f),
                shadows = shadows.coerceIn(-1f, 1f),
                manualWb = wbActive,
                temperature = temperature,
                tint = tint,
                asShotWhite = asShotWhite.copyOf(),
                wbMatrix = wbMatrix,
                hslSkin = floatArrayOf(cleanHsl.skin.hue, cleanHsl.skin.saturation, cleanHsl.skin.luminance),
                hslSky = floatArrayOf(cleanHsl.sky.hue, cleanHsl.sky.saturation, cleanHsl.sky.luminance),
                hslFoliage = floatArrayOf(cleanHsl.foliage.hue, cleanHsl.foliage.saturation, cleanHsl.foliage.luminance),
                hslNeutral = cleanHsl.isNeutral(),
                masks = packedMasks,
                overlayMaskIndex = overlayIdx,
                showOriginal = showOriginal,
                splitEnabled = splitEnabled,
                splitFraction = splitFraction.coerceIn(0.05f, 0.95f),
                zoomScale = zoomScale.coerceIn(1f, 8f),
                zoomOffsetX = zoomOffsetX,
                zoomOffsetY = zoomOffsetY,
                viewWidth = viewWidth,
                viewHeight = viewHeight,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
                diffusionType = cleanFilm.diffusionType.nativeId,
                diffusionStrength = cleanFilm.diffusionStrength,
                diffusionRadius = cleanFilm.diffusionRadius,
                diffusionThreshold = cleanFilm.diffusionThreshold,
                diffusionWarmth = cleanFilm.diffusionWarmth,
                halationStrength = cleanFilm.halationStrength,
                halationRadius = cleanFilm.halationRadius,
                grainAmount = cleanFilm.grainAmount,
                grainSize = cleanFilm.grainSize,
                grainRoughness = cleanFilm.grainRoughness,
                grainColor = cleanFilm.grainColor
            )
        }
    }
}

internal object GpuPreviewLifecycle {
    fun shouldPushUniforms(
        shouldUseGpu: Boolean,
        hasPhoto: Boolean,
        isRaw: Boolean,
        inputSpace: Int?,
        outputSpace: Int?
    ): Boolean =
        shouldUseGpu &&
            hasPhoto &&
            inputSpace in ColorSpaces.VALID_INPUT_IDS &&
            outputSpace in ColorSpaces.VALID_OUTPUT_IDS &&
            (isRaw || inputSpace == 0)

    fun isPreviewActive(
        shouldUseGpu: Boolean,
        surfaceReady: Boolean,
        baseUploaded: Boolean,
        frameDrawn: Boolean
    ): Boolean = shouldUseGpu && surfaceReady && baseUploaded && frameDrawn

    fun isLiveForAssets(
        shouldUseGpu: Boolean,
        surfaceReady: Boolean,
        baseUploaded: Boolean,
        currentLutPath: String?,
        uploadedLutKey: String?,
        currentBaseKey: String?,
        uploadedBaseKey: String?
    ): Boolean =
        shouldUseGpu &&
            surfaceReady &&
            baseUploaded &&
            currentLutPath != null &&
            uploadedLutKey == currentLutPath &&
            currentBaseKey != null &&
            uploadedBaseKey == currentBaseKey

    fun canDrawFrame(
        hasSnapshot: Boolean,
        hasBase: Boolean,
        hasLut: Boolean,
        strength: Float
    ): Boolean = hasSnapshot && hasBase && (hasLut || strength <= 0f)
}
