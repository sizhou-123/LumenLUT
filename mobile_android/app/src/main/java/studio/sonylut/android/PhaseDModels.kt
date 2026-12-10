package studio.sonylut.android

import java.util.Properties

enum class DiffusionFilterType(
    val nativeId: Int,
    val title: String,
    val shortTitle: String,
    val defaultThreshold: Float
) {
    NONE(0, "关闭", "关闭", 0.55f),
    BLACK_MIST(1, "黑柔", "黑柔", 0.55f),
    WHITE_MIST(2, "白柔", "白柔", 0.22f),
    WARM_BLACK_MIST(3, "暖黑柔", "暖黑柔", 0.50f);

    companion object {
        fun fromNativeId(id: Int): DiffusionFilterType =
            entries.firstOrNull { it.nativeId == id } ?: NONE
    }
}

enum class DiffusionGrade(val label: String, val strength: Float) {
    OFF("关", 0f),
    EIGHTH("1/8", 0.22f),
    QUARTER("1/4", 0.42f),
    HALF("1/2", 0.68f),
    FULL("1", 0.95f)
}

data class FilmEffectsState(
    val diffusionType: DiffusionFilterType = DiffusionFilterType.NONE,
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
    fun sanitized(): FilmEffectsState {
        fun f(v: Float, def: Float, r: ClosedFloatingPointRange<Float>) =
            if (v.isFinite()) v.coerceIn(r) else def
        return copy(
            diffusionStrength = f(diffusionStrength, 0f, 0f..1f),
            diffusionRadius = f(diffusionRadius, 0.75f, 0.2f..1.5f),
            diffusionThreshold = f(diffusionThreshold, diffusionType.defaultThreshold, 0f..1f),
            diffusionWarmth = f(diffusionWarmth, 0.55f, 0f..1f),
            halationStrength = f(halationStrength, 0f, 0f..1f),
            halationRadius = f(halationRadius, 0.65f, 0.2f..1.5f),
            grainAmount = f(grainAmount, 0f, 0f..1f),
            grainSize = f(grainSize, 1f, 0.5f..2.5f),
            grainRoughness = f(grainRoughness, 0.35f, 0f..1f),
            grainColor = f(grainColor, 0.15f, 0f..1f)
        )
    }

    fun hasDiffusion(): Boolean = diffusionType != DiffusionFilterType.NONE && diffusionStrength > 1e-5f
    fun hasHalation(): Boolean = halationStrength > 1e-5f
    fun hasGlowPass(): Boolean = hasDiffusion() || hasHalation()
    fun hasGrain(): Boolean = grainAmount > 1e-5f
    fun isNeutral(): Boolean = !hasGlowPass() && !hasGrain()

    fun withDiffusionType(type: DiffusionFilterType): FilmEffectsState {
        if (type == DiffusionFilterType.NONE) {
            return copy(diffusionType = DiffusionFilterType.NONE, diffusionStrength = 0f)
        }
        val nextStrength = if (diffusionStrength <= 1e-5f) DiffusionGrade.QUARTER.strength else diffusionStrength
        return copy(
            diffusionType = type,
            diffusionStrength = nextStrength,
            diffusionThreshold = type.defaultThreshold
        ).sanitized()
    }

    fun withGrade(grade: DiffusionGrade): FilmEffectsState {
        if (grade == DiffusionGrade.OFF) {
            return copy(diffusionStrength = 0f)
        }
        val nextType = if (diffusionType == DiffusionFilterType.NONE) DiffusionFilterType.BLACK_MIST else diffusionType
        val nextThreshold = if (diffusionType == DiffusionFilterType.NONE) nextType.defaultThreshold else diffusionThreshold
        return copy(
            diffusionType = nextType,
            diffusionStrength = grade.strength,
            diffusionThreshold = nextThreshold
        ).sanitized()
    }
}

internal fun packPhaseBAndDParams(
    highlightRolloff: Float,
    gamutCompression: Float,
    highlights: Float,
    shadows: Float,
    hsl: MemoryHslState,
    film: FilmEffectsState = FilmEffectsState()
): DoubleArray {
    val base = packPhaseBParams(highlightRolloff, gamutCompression, highlights, shadows, hsl)
    val cleanFilm = film.sanitized()
    val out = DoubleArray(24)
    System.arraycopy(base, 0, out, 0, 13)
    out[13] = cleanFilm.diffusionType.nativeId.toDouble()
    out[14] = cleanFilm.diffusionStrength.toDouble()
    out[15] = cleanFilm.diffusionRadius.toDouble()
    out[16] = cleanFilm.diffusionThreshold.toDouble()
    out[17] = cleanFilm.diffusionWarmth.toDouble()
    out[18] = cleanFilm.halationStrength.toDouble()
    out[19] = cleanFilm.halationRadius.toDouble()
    out[20] = cleanFilm.grainAmount.toDouble()
    out[21] = cleanFilm.grainSize.toDouble()
    out[22] = cleanFilm.grainRoughness.toDouble()
    out[23] = cleanFilm.grainColor.toDouble()
    return out
}

internal fun writePhaseDProperties(p: Properties, rawFilm: FilmEffectsState) {
    val f = rawFilm.sanitized()
    p.setProperty("film.diffusionType", f.diffusionType.nativeId.toString())
    p.setProperty("film.diffusionStrength", f.diffusionStrength.toString())
    p.setProperty("film.diffusionRadius", f.diffusionRadius.toString())
    p.setProperty("film.diffusionThreshold", f.diffusionThreshold.toString())
    p.setProperty("film.diffusionWarmth", f.diffusionWarmth.toString())
    p.setProperty("film.halationStrength", f.halationStrength.toString())
    p.setProperty("film.halationRadius", f.halationRadius.toString())
    p.setProperty("film.grainAmount", f.grainAmount.toString())
    p.setProperty("film.grainSize", f.grainSize.toString())
    p.setProperty("film.grainRoughness", f.grainRoughness.toString())
    p.setProperty("film.grainColor", f.grainColor.toString())
}

internal fun readPhaseDProperties(p: Properties): FilmEffectsState {
    fun num(k: String, d: Float, r: ClosedFloatingPointRange<Float>) =
        p.getProperty(k)?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(r) ?: d
    val typeId = p.getProperty("film.diffusionType")?.toIntOrNull() ?: 0
    val type = DiffusionFilterType.fromNativeId(typeId)
    return FilmEffectsState(
        diffusionType = type,
        diffusionStrength = num("film.diffusionStrength", 0f, 0f..1f),
        diffusionRadius = num("film.diffusionRadius", 0.75f, 0.2f..1.5f),
        diffusionThreshold = num("film.diffusionThreshold", type.defaultThreshold, 0f..1f),
        diffusionWarmth = num("film.diffusionWarmth", 0.55f, 0f..1f),
        halationStrength = num("film.halationStrength", 0f, 0f..1f),
        halationRadius = num("film.halationRadius", 0.65f, 0.2f..1.5f),
        grainAmount = num("film.grainAmount", 0f, 0f..1f),
        grainSize = num("film.grainSize", 1f, 0.5f..2.5f),
        grainRoughness = num("film.grainRoughness", 0.35f, 0f..1f),
        grainColor = num("film.grainColor", 0.15f, 0f..1f)
    ).sanitized()
}
