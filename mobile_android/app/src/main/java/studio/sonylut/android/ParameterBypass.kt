package studio.sonylut.android

import kotlin.math.abs
import kotlin.math.hypot

internal object ParamKeys {
    // Color
    const val STRENGTH = "strength"
    const val EXPOSURE = "exposure"

    // Tone
    const val CONTRAST = "contrast"
    const val SATURATION = "saturation"
    const val VIBRANCE = "vibrance"
    const val COLOR_DENSITY = "colorDensity"
    const val HIGHLIGHTS = "highlights"
    const val SHADOWS = "shadows"
    const val HIGHLIGHT_ROLLOFF = "highlightRolloff"
    const val GAMUT_COMPRESSION = "gamutCompression"

    // Memory HSL
    const val HSL_SKIN_HUE = "hsl.skin.hue"
    const val HSL_SKIN_SAT = "hsl.skin.sat"
    const val HSL_SKIN_LUM = "hsl.skin.lum"
    const val HSL_SKY_HUE = "hsl.sky.hue"
    const val HSL_SKY_SAT = "hsl.sky.sat"
    const val HSL_SKY_LUM = "hsl.sky.lum"
    const val HSL_FOLIAGE_HUE = "hsl.foliage.hue"
    const val HSL_FOLIAGE_SAT = "hsl.foliage.sat"
    const val HSL_FOLIAGE_LUM = "hsl.foliage.lum"

    // White Balance
    const val WB_TEMPERATURE = "wb.temperature"
    const val WB_TINT = "wb.tint"

    // Film Effects
    const val FILM_DIFF_STRENGTH = "film.diffusionStrength"
    const val FILM_DIFF_RADIUS = "film.diffusionRadius"
    const val FILM_DIFF_THRESHOLD = "film.diffusionThreshold"
    const val FILM_DIFF_WARMTH = "film.diffusionWarmth"
    const val FILM_HAL_STRENGTH = "film.halationStrength"
    const val FILM_HAL_RADIUS = "film.halationRadius"
    const val FILM_GRAIN_AMOUNT = "film.grainAmount"
    const val FILM_GRAIN_SIZE = "film.grainSize"
    const val FILM_GRAIN_ROUGHNESS = "film.grainRoughness"
    const val FILM_GRAIN_COLOR = "film.grainColor"

    // Local Mask fields
    const val MASK_OPACITY = "opacity"
    const val MASK_FEATHER = "feather"
    const val MASK_ANGLE = "angle"
    const val MASK_POS = "pos"
    const val MASK_POS_X = "posX"
    const val MASK_POS_Y = "posY"
    const val MASK_EXPOSURE = "exposure"
    const val MASK_CONTRAST = "contrast"
    const val MASK_SATURATION = "saturation"
    const val MASK_HIGHLIGHTS = "highlights"
    const val MASK_SHADOWS = "shadows"
    const val MASK_TEMPERATURE = "temperature"
    const val MASK_TINT = "tint"

    fun maskKey(maskId: String, field: String): String = "mask.$maskId.$field"

    fun isFilmKey(key: String): Boolean = key.startsWith("film.")

    fun isWbKey(key: String): Boolean = key == WB_TEMPERATURE || key == WB_TINT

    fun isMaskKey(key: String, maskId: String): Boolean = key.startsWith("mask.$maskId.")

    fun hslKeysForBand(bandIdx: Int): Set<String> = when (bandIdx) {
        0 -> setOf(HSL_SKIN_HUE, HSL_SKIN_SAT, HSL_SKIN_LUM)
        1 -> setOf(HSL_SKY_HUE, HSL_SKY_SAT, HSL_SKY_LUM)
        else -> setOf(HSL_FOLIAGE_HUE, HSL_FOLIAGE_SAT, HSL_FOLIAGE_LUM)
    }

    fun maskGradingKeys(maskId: String): Set<String> = setOf(
        maskKey(maskId, MASK_EXPOSURE),
        maskKey(maskId, MASK_CONTRAST),
        maskKey(maskId, MASK_SATURATION),
        maskKey(maskId, MASK_HIGHLIGHTS),
        maskKey(maskId, MASK_SHADOWS),
        maskKey(maskId, MASK_TEMPERATURE),
        maskKey(maskId, MASK_TINT)
    )

    fun pruneHiddenForMask(hidden: Set<String>, maskId: String): Set<String> {
        if (hidden.isEmpty()) return hidden
        val prefix = "mask.$maskId."
        return hidden.filterNot { it.startsWith(prefix) }.toSet()
    }
}

internal data class EffectiveGradingParams(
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
    val manualWhiteBalance: Boolean,
    val temperature: Float,
    val tint: Float,
    val memoryHsl: MemoryHslState,
    val masks: List<MaskLayerState>,
    val filmEffects: FilmEffectsState
)

private fun resolveHslBand(
    band: HslBandState,
    hidden: Set<String>,
    hueKey: String,
    satKey: String,
    lumKey: String
): HslBandState {
    val clean = band.sanitized()
    return HslBandState(
        hue = if (hueKey in hidden) 0f else clean.hue,
        saturation = if (satKey in hidden) 0f else clean.saturation,
        luminance = if (lumKey in hidden) 0f else clean.luminance
    )
}

private fun resolveMask(layer: MaskLayerState, hidden: Set<String>): MaskLayerState {
    var m = layer.sanitized()
    val id = m.id
    if (ParamKeys.maskKey(id, ParamKeys.MASK_OPACITY) in hidden) {
        m = m.copy(opacity = 0f)
    }
    val featherHidden = ParamKeys.maskKey(id, ParamKeys.MASK_FEATHER) in hidden
    if (m.kind == MaskKind.LINEAR_GRADIENT) {
        if (featherHidden) {
            m = m.copy(feather = 0.35f)
        }
        if (ParamKeys.maskKey(id, ParamKeys.MASK_ANGLE) in hidden) {
            val midX = (m.x0 + m.x1) * 0.5f
            val midY = (m.y0 + m.y1) * 0.5f
            val halfLen = (hypot(m.x1 - m.x0, m.y1 - m.y0) * 0.5f).coerceIn(0.15f, 0.48f)
            m = m.copy(
                x0 = midX.coerceIn(0f, 1f),
                y0 = (midY - halfLen).coerceIn(0f, 1f),
                x1 = midX.coerceIn(0f, 1f),
                y1 = (midY + halfLen).coerceIn(0f, 1f)
            )
        }
        if (ParamKeys.maskKey(id, ParamKeys.MASK_POS) in hidden) {
            val midX = (m.x0 + m.x1) * 0.5f
            val midY = (m.y0 + m.y1) * 0.5f
            val horizontalDominant = abs(m.x1 - m.x0) > abs(m.y1 - m.y0)
            m = if (horizontalDominant) {
                val minShift = maxOf(-m.x0, -m.x1)
                val maxShift = minOf(1f - m.x0, 1f - m.x1)
                val shiftX = (0.5f - midX).coerceIn(minShift, maxShift)
                m.copy(x0 = m.x0 + shiftX, x1 = m.x1 + shiftX)
            } else {
                val minShift = maxOf(-m.y0, -m.y1)
                val maxShift = minOf(1f - m.y0, 1f - m.y1)
                val shiftY = (0.435f - midY).coerceIn(minShift, maxShift)
                m.copy(y0 = m.y0 + shiftY, y1 = m.y1 + shiftY)
            }
        }
    } else if (m.kind == MaskKind.RADIAL_GRADIENT) {
        val rx = abs(m.x1 - m.x0).coerceIn(0.10f, 0.50f)
        val ry = abs(m.y1 - m.y0).coerceIn(0.10f, 0.50f)
        if (ParamKeys.maskKey(id, ParamKeys.MASK_POS_X) in hidden) {
            val nx = 0.5f
            val nx1 = if (nx + rx <= 1f) nx + rx else (nx - rx).coerceAtLeast(0f)
            m = m.copy(x0 = nx, x1 = nx1)
        }
        if (ParamKeys.maskKey(id, ParamKeys.MASK_POS_Y) in hidden) {
            val ny = 0.5f
            val ny1 = if (ny + ry <= 1f) ny + ry else (ny - ry).coerceAtLeast(0f)
            m = m.copy(y0 = ny, y1 = ny1)
        }
        if (featherHidden) {
            val f = 0.35f
            val rad = (0.14f + f * 0.36f).coerceIn(0.10f, 0.50f)
            val nx1 = if (m.x0 + rad <= 1f) m.x0 + rad else (m.x0 - rad).coerceAtLeast(0f)
            val ny1 = if (m.y0 + rad <= 1f) m.y0 + rad else (m.y0 - rad).coerceAtLeast(0f)
            m = m.copy(feather = f, x1 = nx1, y1 = ny1)
        }
    } else {
        if (featherHidden) {
            m = m.copy(feather = 0.35f)
        }
    }
    return m.copy(
        exposure = if (ParamKeys.maskKey(id, ParamKeys.MASK_EXPOSURE) in hidden) 0f else m.exposure,
        contrast = if (ParamKeys.maskKey(id, ParamKeys.MASK_CONTRAST) in hidden) 1f else m.contrast,
        saturation = if (ParamKeys.maskKey(id, ParamKeys.MASK_SATURATION) in hidden) 1f else m.saturation,
        highlights = if (ParamKeys.maskKey(id, ParamKeys.MASK_HIGHLIGHTS) in hidden) 0f else m.highlights,
        shadows = if (ParamKeys.maskKey(id, ParamKeys.MASK_SHADOWS) in hidden) 0f else m.shadows,
        temperature = if (ParamKeys.maskKey(id, ParamKeys.MASK_TEMPERATURE) in hidden) 0f else m.temperature,
        tint = if (ParamKeys.maskKey(id, ParamKeys.MASK_TINT) in hidden) 0f else m.tint
    ).sanitized()
}

internal fun resolveEffectiveParams(session: SavedSession, isRaw: Boolean): EffectiveGradingParams {
    val hidden = session.hiddenParams
    val cleanHsl = session.memoryHsl.sanitized()
    val effectiveHsl = MemoryHslState(
        skin = resolveHslBand(cleanHsl.skin, hidden, ParamKeys.HSL_SKIN_HUE, ParamKeys.HSL_SKIN_SAT, ParamKeys.HSL_SKIN_LUM),
        sky = resolveHslBand(cleanHsl.sky, hidden, ParamKeys.HSL_SKY_HUE, ParamKeys.HSL_SKY_SAT, ParamKeys.HSL_SKY_LUM),
        foliage = resolveHslBand(cleanHsl.foliage, hidden, ParamKeys.HSL_FOLIAGE_HUE, ParamKeys.HSL_FOLIAGE_SAT, ParamKeys.HSL_FOLIAGE_LUM)
    )

    val tempHidden = ParamKeys.WB_TEMPERATURE in hidden
    val tintHidden = ParamKeys.WB_TINT in hidden
    val effManualWb: Boolean
    val effTemp: Float
    val effTint: Float
    when {
        !session.manualWhiteBalance -> {
            effManualWb = false
            effTemp = session.temperature
            effTint = session.tint
        }
        tempHidden && tintHidden -> {
            effManualWb = false
            effTemp = if (isRaw) 5500f else 6500f
            effTint = 0f
        }
        tintHidden -> {
            effManualWb = true
            effTemp = session.temperature
            effTint = 0f
        }
        tempHidden -> {
            if (abs(session.tint) < 1e-5f) {
                effManualWb = false
                effTemp = if (isRaw) 5500f else 6500f
                effTint = 0f
            } else {
                effManualWb = true
                effTemp = if (isRaw) 5500f else 6500f
                effTint = session.tint
            }
        }
        else -> {
            effManualWb = true
            effTemp = session.temperature
            effTint = session.tint
        }
    }

    val cleanFilm = session.filmEffects.sanitized()
    val effFilm = cleanFilm.copy(
        diffusionStrength = if (ParamKeys.FILM_DIFF_STRENGTH in hidden) 0f else cleanFilm.diffusionStrength,
        diffusionRadius = if (ParamKeys.FILM_DIFF_RADIUS in hidden) 0.75f else cleanFilm.diffusionRadius,
        diffusionThreshold = if (ParamKeys.FILM_DIFF_THRESHOLD in hidden) cleanFilm.diffusionType.defaultThreshold else cleanFilm.diffusionThreshold,
        diffusionWarmth = if (ParamKeys.FILM_DIFF_WARMTH in hidden) 0f else cleanFilm.diffusionWarmth,
        halationStrength = if (ParamKeys.FILM_HAL_STRENGTH in hidden) 0f else cleanFilm.halationStrength,
        halationRadius = if (ParamKeys.FILM_HAL_RADIUS in hidden) 0.65f else cleanFilm.halationRadius,
        grainAmount = if (ParamKeys.FILM_GRAIN_AMOUNT in hidden) 0f else cleanFilm.grainAmount,
        grainSize = if (ParamKeys.FILM_GRAIN_SIZE in hidden) 1f else cleanFilm.grainSize,
        grainRoughness = if (ParamKeys.FILM_GRAIN_ROUGHNESS in hidden) 0.35f else cleanFilm.grainRoughness,
        grainColor = if (ParamKeys.FILM_GRAIN_COLOR in hidden) 0f else cleanFilm.grainColor
    ).sanitized()

    val effMasks = session.masks.map { resolveMask(it, hidden) }

    return EffectiveGradingParams(
        strength = if (ParamKeys.STRENGTH in hidden) 0f else session.strength,
        exposure = if (ParamKeys.EXPOSURE in hidden) 0f else session.exposure,
        contrast = if (ParamKeys.CONTRAST in hidden) 1f else session.contrast,
        saturation = if (ParamKeys.SATURATION in hidden) 1f else session.saturation,
        vibrance = if (ParamKeys.VIBRANCE in hidden) 0f else session.vibrance,
        colorDensity = if (ParamKeys.COLOR_DENSITY in hidden) 0f else session.colorDensity,
        highlightRolloff = if (ParamKeys.HIGHLIGHT_ROLLOFF in hidden) 0f else session.highlightRolloff,
        gamutCompression = if (ParamKeys.GAMUT_COMPRESSION in hidden) 0f else session.gamutCompression,
        highlights = if (ParamKeys.HIGHLIGHTS in hidden) 0f else session.highlights,
        shadows = if (ParamKeys.SHADOWS in hidden) 0f else session.shadows,
        manualWhiteBalance = effManualWb,
        temperature = effTemp,
        tint = effTint,
        memoryHsl = effectiveHsl,
        masks = effMasks,
        filmEffects = effFilm
    )
}

internal fun SavedSession.toEffectiveSession(isRaw: Boolean): SavedSession {
    val eff = resolveEffectiveParams(this, isRaw)
    return copy(
        strength = eff.strength,
        exposure = eff.exposure,
        contrast = eff.contrast,
        saturation = eff.saturation,
        vibrance = eff.vibrance,
        colorDensity = eff.colorDensity,
        highlightRolloff = eff.highlightRolloff,
        gamutCompression = eff.gamutCompression,
        highlights = eff.highlights,
        shadows = eff.shadows,
        manualWhiteBalance = eff.manualWhiteBalance,
        temperature = eff.temperature,
        tint = eff.tint,
        memoryHsl = eff.memoryHsl,
        masks = eff.masks,
        filmEffects = eff.filmEffects,
        hiddenParams = emptySet()
    )
}

internal fun unhideChangedHsl(
    hidden: Set<String>,
    old: MemoryHslState,
    next: MemoryHslState
): Set<String> {
    if (hidden.isEmpty()) return hidden
    val toRemove = mutableSetOf<String>()
    if (old.skin.hue != next.skin.hue) toRemove.add(ParamKeys.HSL_SKIN_HUE)
    if (old.skin.saturation != next.skin.saturation) toRemove.add(ParamKeys.HSL_SKIN_SAT)
    if (old.skin.luminance != next.skin.luminance) toRemove.add(ParamKeys.HSL_SKIN_LUM)
    if (old.sky.hue != next.sky.hue) toRemove.add(ParamKeys.HSL_SKY_HUE)
    if (old.sky.saturation != next.sky.saturation) toRemove.add(ParamKeys.HSL_SKY_SAT)
    if (old.sky.luminance != next.sky.luminance) toRemove.add(ParamKeys.HSL_SKY_LUM)
    if (old.foliage.hue != next.foliage.hue) toRemove.add(ParamKeys.HSL_FOLIAGE_HUE)
    if (old.foliage.saturation != next.foliage.saturation) toRemove.add(ParamKeys.HSL_FOLIAGE_SAT)
    if (old.foliage.luminance != next.foliage.luminance) toRemove.add(ParamKeys.HSL_FOLIAGE_LUM)
    return if (toRemove.isEmpty()) hidden else hidden - toRemove
}

internal fun unhideChangedFilm(
    hidden: Set<String>,
    old: FilmEffectsState,
    next: FilmEffectsState
): Set<String> {
    if (hidden.isEmpty()) return hidden
    val toRemove = mutableSetOf<String>()
    if (old.diffusionType != next.diffusionType || old.diffusionStrength != next.diffusionStrength) {
        toRemove.add(ParamKeys.FILM_DIFF_STRENGTH)
    }
    if (old.diffusionRadius != next.diffusionRadius) toRemove.add(ParamKeys.FILM_DIFF_RADIUS)
    if (old.diffusionThreshold != next.diffusionThreshold) toRemove.add(ParamKeys.FILM_DIFF_THRESHOLD)
    if (old.diffusionWarmth != next.diffusionWarmth) toRemove.add(ParamKeys.FILM_DIFF_WARMTH)
    if (old.halationStrength != next.halationStrength) toRemove.add(ParamKeys.FILM_HAL_STRENGTH)
    if (old.halationRadius != next.halationRadius) toRemove.add(ParamKeys.FILM_HAL_RADIUS)
    if (old.grainAmount != next.grainAmount) toRemove.add(ParamKeys.FILM_GRAIN_AMOUNT)
    if (old.grainSize != next.grainSize) toRemove.add(ParamKeys.FILM_GRAIN_SIZE)
    if (old.grainRoughness != next.grainRoughness) toRemove.add(ParamKeys.FILM_GRAIN_ROUGHNESS)
    if (old.grainColor != next.grainColor) toRemove.add(ParamKeys.FILM_GRAIN_COLOR)
    return if (toRemove.isEmpty()) hidden else hidden - toRemove
}

internal fun unhideChangedMask(
    hidden: Set<String>,
    old: MaskLayerState,
    next: MaskLayerState
): Set<String> {
    if (hidden.isEmpty()) return hidden
    val id = next.id
    val toRemove = mutableSetOf<String>()
    if (old.opacity != next.opacity) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_OPACITY))
    if (old.feather != next.feather) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_FEATHER))
    if (next.kind == MaskKind.LINEAR_GRADIENT) {
        val oldDx = old.x1 - old.x0
        val oldDy = old.y1 - old.y0
        val newDx = next.x1 - next.x0
        val newDy = next.y1 - next.y0
        if (oldDx != newDx || oldDy != newDy) {
            toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_ANGLE))
        }
        val oldMidX = (old.x0 + old.x1) * 0.5f
        val oldMidY = (old.y0 + old.y1) * 0.5f
        val newMidX = (next.x0 + next.x1) * 0.5f
        val newMidY = (next.y0 + next.y1) * 0.5f
        if (abs(oldMidX - newMidX) > 1e-5f || abs(oldMidY - newMidY) > 1e-5f) {
            toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_POS))
        }
    } else if (next.kind == MaskKind.RADIAL_GRADIENT) {
        if (old.x0 != next.x0) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_POS_X))
        if (old.y0 != next.y0) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_POS_Y))
    }
    if (old.exposure != next.exposure) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_EXPOSURE))
    if (old.contrast != next.contrast) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_CONTRAST))
    if (old.saturation != next.saturation) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_SATURATION))
    if (old.highlights != next.highlights) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_HIGHLIGHTS))
    if (old.shadows != next.shadows) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_SHADOWS))
    if (old.temperature != next.temperature) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_TEMPERATURE))
    if (old.tint != next.tint) toRemove.add(ParamKeys.maskKey(id, ParamKeys.MASK_TINT))
    return if (toRemove.isEmpty()) hidden else hidden - toRemove
}

private val HIDDEN_KEY_REGEX = Regex("[A-Za-z0-9._-]+")
private const val MAX_HIDDEN_KEY_LEN = 120
private const val MAX_HIDDEN_KEYS = 200

internal fun encodeHiddenParams(hidden: Set<String>): String =
    hidden
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.length <= MAX_HIDDEN_KEY_LEN && HIDDEN_KEY_REGEX.matches(it) }
        .distinct()
        .sorted()
        .take(MAX_HIDDEN_KEYS)
        .joinToString(",")

internal fun decodeHiddenParams(raw: String?): Set<String> {
    if (raw.isNullOrBlank()) return emptySet()
    return raw.split(',')
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.length <= MAX_HIDDEN_KEY_LEN && HIDDEN_KEY_REGEX.matches(it) }
        .take(MAX_HIDDEN_KEYS)
        .toSet()
}
