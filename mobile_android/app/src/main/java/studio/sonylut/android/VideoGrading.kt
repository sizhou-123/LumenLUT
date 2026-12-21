package studio.sonylut.android

import studio.sonylut.android.gpu.ColorMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal object VideoParamKeys {
    const val STRENGTH = "video.strength"
    const val EXPOSURE = "video.exposure"
    const val CONTRAST = "video.contrast"
    const val HIGHLIGHTS = "video.highlights"
    const val SHADOWS = "video.shadows"
    const val SATURATION = "video.saturation"
    const val VIBRANCE = "video.vibrance"
    const val TEMPERATURE = "video.temperature"
    const val TINT = "video.tint"
}

internal data class VideoGradingParams(
    val inputSpace: Int = 0,
    val strength: Float = 1f,
    val exposure: Float = 0f,
    val contrast: Float = 1f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val saturation: Float = 1f,
    val vibrance: Float = 0f,
    val temperature: Float = 6500f,
    val tint: Float = 0f,
    val hiddenParams: Set<String> = emptySet()
) {
    fun sanitized(): VideoGradingParams = copy(
        inputSpace = if (inputSpace in ColorSpaces.VALID_INPUT_IDS) inputSpace else 0,
        strength = if (strength.isFinite()) strength.coerceIn(0f, 1f) else 1f,
        exposure = if (exposure.isFinite()) exposure.coerceIn(-4f, 4f) else 0f,
        contrast = if (contrast.isFinite()) contrast.coerceIn(0.5f, 1.5f) else 1f,
        highlights = if (highlights.isFinite()) highlights.coerceIn(-1f, 1f) else 0f,
        shadows = if (shadows.isFinite()) shadows.coerceIn(-1f, 1f) else 0f,
        saturation = if (saturation.isFinite()) saturation.coerceIn(0f, 2f) else 1f,
        vibrance = if (vibrance.isFinite()) vibrance.coerceIn(-1f, 1f) else 0f,
        temperature = if (temperature.isFinite()) temperature.coerceIn(2000f, 10000f) else 6500f,
        tint = if (tint.isFinite()) tint.coerceIn(-100f, 100f) else 0f
    )

    fun effective(showOriginal: Boolean = false): EffectiveVideoGrading {
        val clean = sanitized()
        if (showOriginal) {
            return EffectiveVideoGrading(
                inputSpace = clean.inputSpace,
                strength = 0f,
                exposure = 0f,
                contrast = 1f,
                highlights = 0f,
                shadows = 0f,
                saturation = 1f,
                vibrance = 0f,
                applyWb = false,
                wbMatrix = ColorMath.identityMatrix3,
                showOriginal = true
            )
        }
        val effTemp = if (VideoParamKeys.TEMPERATURE in clean.hiddenParams) 6500f else clean.temperature
        val effTint = if (VideoParamKeys.TINT in clean.hiddenParams) 0f else clean.tint
        val applyWb = abs(effTemp - 6500f) > 1f || abs(effTint) > 0.1f
        val wbMatrix = if (applyWb) {
            ColorMath.bradfordAdaptation(
                ColorMath.whitePointForTemperature(effTemp.toDouble(), effTint.toDouble()),
                ColorMath.jpegRefWhite
            )
        } else {
            ColorMath.identityMatrix3
        }
        return EffectiveVideoGrading(
            inputSpace = clean.inputSpace,
            strength = if (VideoParamKeys.STRENGTH in clean.hiddenParams) 0f else clean.strength,
            exposure = if (VideoParamKeys.EXPOSURE in clean.hiddenParams) 0f else clean.exposure,
            contrast = if (VideoParamKeys.CONTRAST in clean.hiddenParams) 1f else clean.contrast,
            highlights = if (VideoParamKeys.HIGHLIGHTS in clean.hiddenParams) 0f else clean.highlights,
            shadows = if (VideoParamKeys.SHADOWS in clean.hiddenParams) 0f else clean.shadows,
            saturation = if (VideoParamKeys.SATURATION in clean.hiddenParams) 1f else clean.saturation,
            vibrance = if (VideoParamKeys.VIBRANCE in clean.hiddenParams) 0f else clean.vibrance,
            applyWb = applyWb,
            wbMatrix = wbMatrix,
            showOriginal = false
        )
    }

    fun hasAnyAdjustment(): Boolean {
        val clean = sanitized()
        return abs(clean.strength - 1f) > 1e-4f ||
            abs(clean.exposure) > 1e-4f ||
            abs(clean.contrast - 1f) > 1e-4f ||
            abs(clean.highlights) > 1e-4f ||
            abs(clean.shadows) > 1e-4f ||
            abs(clean.saturation - 1f) > 1e-4f ||
            abs(clean.vibrance) > 1e-4f ||
            abs(clean.temperature - 6500f) > 1f ||
            abs(clean.tint) > 0.1f ||
            clean.hiddenParams.isNotEmpty()
    }
}

internal data class EffectiveVideoGrading(
    val inputSpace: Int = 0,
    val strength: Float = 1f,
    val exposure: Float = 0f,
    val contrast: Float = 1f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val saturation: Float = 1f,
    val vibrance: Float = 0f,
    val applyWb: Boolean = false,
    val wbMatrix: FloatArray = ColorMath.identityMatrix3,
    val showOriginal: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EffectiveVideoGrading) return false
        return inputSpace == other.inputSpace &&
            strength == other.strength &&
            exposure == other.exposure &&
            contrast == other.contrast &&
            highlights == other.highlights &&
            shadows == other.shadows &&
            saturation == other.saturation &&
            vibrance == other.vibrance &&
            applyWb == other.applyWb &&
            showOriginal == other.showOriginal &&
            wbMatrix.contentEquals(other.wbMatrix)
    }

    override fun hashCode(): Int {
        var r = inputSpace
        r = 31 * r + strength.hashCode()
        r = 31 * r + exposure.hashCode()
        r = 31 * r + contrast.hashCode()
        r = 31 * r + highlights.hashCode()
        r = 31 * r + shadows.hashCode()
        r = 31 * r + saturation.hashCode()
        r = 31 * r + vibrance.hashCode()
        r = 31 * r + applyWb.hashCode()
        r = 31 * r + showOriginal.hashCode()
        r = 31 * r + wbMatrix.contentHashCode()
        return r
    }
}

internal data class VideoTrimRange(
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long
) {
    val startUs: Long get() = startMs * 1000L
    val endUs: Long get() = endMs * 1000L
    val trimmedDurationMs: Long get() = (endMs - startMs).coerceAtLeast(1L)
    val trimmedDurationUs: Long get() = trimmedDurationMs * 1000L
    val isTrimmed: Boolean get() = startMs > 0L || endMs < durationMs

    fun progress(rebasedPtsUs: Long): Int =
        (rebasedPtsUs.toDouble() * 100.0 / trimmedDurationUs.toDouble()).toInt().coerceIn(0, 99)

    companion object {
        const val MIN_SPAN_MS = 200L

        fun full(durationUs: Long): VideoTrimRange {
            val durMs = (durationUs / 1000L).coerceAtLeast(1L)
            return VideoTrimRange(0L, durMs, durMs)
        }

        fun normalized(startMs: Long, endMs: Long, durationUs: Long): VideoTrimRange {
            val durMs = (durationUs / 1000L).coerceAtLeast(1L)
            val minSpan = min(MIN_SPAN_MS, durMs)
            var s = startMs.coerceIn(0L, (durMs - minSpan).coerceAtLeast(0L))
            var e = endMs.coerceIn(minSpan, durMs)
            if (e - s < minSpan) {
                if (s + minSpan <= durMs) e = s + minSpan
                else s = (e - minSpan).coerceAtLeast(0L)
            }
            return VideoTrimRange(s, e, durMs)
        }
    }
}

/**
 * Pure Kotlin CPU reference implementation matching VideoGl.FRAGMENT bit-for-bit in floating point,
 * used to verify all 7 brand Log spaces, WB, exposure, highlights/shadows, S-curve contrast,
 * vibrance/saturation, and eye-hide bypass in JVM unit tests.
 */
internal object VideoColorReference {
    private const val PI_F = PI.toFloat()

    private fun clamp01(v: Float) = v.coerceIn(0f, 1f)
    private fun safeCbrt(x: Float) = if (x > 0f) cbrt(x.toDouble()).toFloat() else 0f
    private fun signedCbrt(x: Float) = cbrt(x.toDouble()).toFloat()
    private fun log10Safe(x: Float) = log10(max(x, 1e-12f).toDouble()).toFloat()

    private fun wrapAngleDiff(a: Float, b: Float): Float {
        var d = ((a - b + PI_F) % (2f * PI_F))
        if (d < 0f) d += 2f * PI_F
        return d - PI_F
    }

    private fun smoothstepUnit(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun srgbToLinear(v: Float): Float {
        val x = clamp01(v)
        return if (x <= 0.04045f) x / 12.92f else ((x + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }

    private fun linearToSrgb(v: Float): Float {
        val x = clamp01(v)
        return if (x <= 0.0031308f) 12.92f * x else (1.055 * x.toDouble().pow(1.0 / 2.4) - 0.055).toFloat()
    }

    private fun mulRowMat(
        r00: Float, r01: Float, r02: Float,
        r10: Float, r11: Float, r12: Float,
        r20: Float, r21: Float, r22: Float,
        v: FloatArray
    ) = floatArrayOf(
        r00 * v[0] + r01 * v[1] + r02 * v[2],
        r10 * v[0] + r11 * v[1] + r12 * v[2],
        r20 * v[0] + r21 * v[1] + r22 * v[2]
    )

    private fun mulColMat3(m: FloatArray, v: FloatArray) = floatArrayOf(
        m[0] * v[0] + m[3] * v[1] + m[6] * v[2],
        m[1] * v[0] + m[4] * v[1] + m[7] * v[2],
        m[2] * v[0] + m[5] * v[1] + m[8] * v[2]
    )

    private fun xyzToSrgbLinear(xyz: FloatArray) = mulRowMat(
        3.2406255f, -1.537208f, -0.4986286f,
        -0.9689307f, 1.875756f, 0.041517524f,
        0.05571012f, -0.20402105f, 1.0569959f, xyz
    )

    private fun srgbLinearToXyz(rgb: FloatArray) = mulRowMat(
        0.4124f, 0.3576f, 0.1805f,
        0.2126f, 0.7152f, 0.0722f,
        0.0193f, 0.1192f, 0.9505f, rgb
    )

    private fun xyzToWorkingRgb(xyz: FloatArray, space: Int): FloatArray = when (space) {
        1 -> mulRowMat(
            1.846779f, -0.52598614f, -0.21054521f,
            -0.44415325f, 1.2594429f, 0.14939997f,
            0.040855423f, 0.01564089f, 0.8682072f, xyz
        )
        2 -> mulRowMat(
            3.24097f, -1.5373832f, -0.49861076f,
            -0.96924365f, 1.8759675f, 0.041555058f,
            0.05563008f, -0.20397696f, 1.0569715f, xyz
        )
        3, 4 -> mulRowMat(
            1.4898182f, -0.2608959f, -0.14242652f,
            -0.45816657f, 1.2616278f, 0.15962364f,
            -0.07034967f, 0.22155766f, 0.7761816f, xyz
        )
        5, 6, 7, 9 -> mulRowMat(
            1.7166512f, -0.35567078f, -0.2533663f,
            -0.6666843f, 1.6164812f, 0.015768547f,
            0.017639857f, -0.042770613f, 0.94210315f, xyz
        )
        8 -> mulRowMat(
            1.5890118f, -0.3132045f, -0.18096486f,
            -0.5340529f, 1.3960115f, 0.10245767f,
            0.011179449f, 0.0031941282f, 0.90553534f, xyz
        )
        else -> xyzToSrgbLinear(xyz)
    }

    private fun workingRgbToXyz(rgb: FloatArray, space: Int): FloatArray = when (space) {
        1 -> mulRowMat(
            0.5990839f, 0.24892552f, 0.10244649f,
            0.21507582f, 0.8850685f, -0.10014432f,
            -0.03206585f, -0.02765839f, 1.148782f, rgb
        )
        2 -> mulRowMat(
            0.4123908f, 0.35758433f, 0.18048079f,
            0.21263901f, 0.71516865f, 0.07219232f,
            0.019330818f, 0.11919478f, 0.95053214f, rgb
        )
        3, 4 -> mulRowMat(
            0.7160497f, 0.12968348f, 0.104722805f,
            0.26126134f, 0.86964214f, -0.1309035f,
            -0.009676347f, -0.23648164f, 1.3352157f, rgb
        )
        5, 6, 7, 9 -> mulRowMat(
            0.63695806f, 0.1446169f, 0.16888097f,
            0.2627002f, 0.67799807f, 0.059301715f,
            0f, 0.028072692f, 1.0609851f, rgb
        )
        8 -> mulRowMat(
            0.67964447f, 0.15221141f, 0.11860005f,
            0.26068556f, 0.7748945f, -0.035580013f,
            -0.009310198f, -0.0046124673f, 1.1029804f, rgb
        )
        else -> srgbLinearToXyz(rgb)
    }

    internal fun encodeChannel(v: Float, space: Int): Float = when (space) {
        1 -> if (v >= 0.01125f) {
            ((420.0 + log10(max((v + 0.01) / 0.19, 1e-12)) * 261.5) / 1023.0).toFloat()
        } else {
            ((v * (171.2102946929 - 95.0) / 0.01125 + 95.0) / 1023.0).toFloat()
        }
        2 -> max(v, 0f).toDouble().pow(1.0 / 2.4).toFloat()
        3 -> {
            val x = v / 0.9f
            if (x < 0f) -(0.24136077f * log10Safe(-x * 87.099375f + 1f) - 0.092864125f)
            else 0.24136077f * log10Safe(x * 87.099375f + 1f) + 0.092864125f
        }
        4 -> {
            val x = v / 0.9f
            when {
                x < -0.014f -> -0.36726845f * log10Safe(-x * 14.98325f + 1f) + 0.12783901f
                x <= 0.014f -> 1.9754798f * x + 0.12512219f
                else -> 0.36726845f * log10Safe(x * 14.98325f + 1f) + 0.12240537f
            }
        }
        5 -> if (v < 0.328f) {
            0.6353861f * signedCbrt(v + 0.0075f)
        } else {
            0.14662756f * ln(max(v, 1e-12f)) + 0.6050831f
        }
        6 -> if (v < 0.00089f) 8.735631f * v + 0.092864f
        else 0.344676f * log10Safe(0.555556f * v + 0.009468f) + 0.790453f
        7 -> if (v < 0.000889f) 8.799461f * v + 0.092864f
        else 0.245281f * log10Safe(5.555556f * v + 0.064829f) + 0.384316f
        8 -> if (v < 0.01f) 5.6f * v + 0.125f
        else 0.241514f * log10Safe(v + 0.00873f) + 0.598206f
        9 -> {
            val r0 = -0.05641088f
            val rt = 0.01f
            val sigma = 47.287113f
            val beta = 0.00964052f
            val gamma = 0.08550479f
            val delta = 0.69336945f
            when {
                v >= rt -> gamma * log2(max(v + beta, 1e-12f).toDouble()).toFloat() + delta
                v >= r0 -> { val d = v - r0; sigma * d * d }
                else -> 0f
            }
        }
        else -> if (v <= 0.0031308f) 12.92f * v else (1.055 * max(v, 0f).toDouble().pow(1.0 / 2.4) - 0.055).toFloat()
    }

    internal fun decodeChannel(v: Float, space: Int): Float = when (space) {
        1 -> if (v >= (171.2102946929 / 1023.0).toFloat()) {
            (10.0.pow((v * 1023.0 - 420.0) / 261.5) * 0.19 - 0.01).toFloat()
        } else {
            ((v * 1023.0 - 95.0) * 0.01125 / (171.2102946929 - 95.0)).toFloat()
        }
        2 -> max(v, 0f).toDouble().pow(2.4).toFloat()
        3 -> {
            val x = if (v < 0.092864125f) {
                -((10.0.pow(((0.092864125f - v) / 0.24136077f).toDouble()) - 1.0) / 87.09937546).toFloat()
            } else {
                ((10.0.pow(((v - 0.092864125f) / 0.24136077f).toDouble()) - 1.0) / 87.09937546).toFloat()
            }
            x * 0.9f
        }
        4 -> {
            val x = when {
                v < 0.097465473f -> -((10.0.pow(((0.12783901f - v) / 0.36726845f).toDouble()) - 1.0) / 14.98325).toFloat()
                v <= 0.15277891f -> (v - 0.12512219f) / 1.9754798f
                else -> ((10.0.pow(((v - 0.12240537f) / 0.36726845f).toDouble()) - 1.0) / 14.98325).toFloat()
            }
            x * 0.9f
        }
        5 -> if (v < 0.44183773f) {
            val t = v / 0.6353861f
            t * t * t - 0.0075f
        } else {
            exp(((v - 0.6050831f) / 0.14662756f).toDouble()).toFloat()
        }
        6 -> if (v < 0.10053778f) (v - 0.092864f) / 8.735631f
        else ((10.0.pow(((v - 0.790453f) / 0.344676f).toDouble()) - 0.009468) / 0.555556).toFloat()
        7 -> if (v < 0.100686684f) (v - 0.092864f) / 8.799461f
        else ((10.0.pow(((v - 0.384316f) / 0.245281f).toDouble()) - 0.064829) / 5.555556).toFloat()
        8 -> if (v < 0.181f) (v - 0.125f) / 5.6f
        else (10.0.pow(((v - 0.598206f) / 0.241514f).toDouble()) - 0.00873).toFloat()
        9 -> {
            val r0 = -0.05641088f
            val rt = 0.01f
            val sigma = 47.287113f
            val beta = 0.00964052f
            val gamma = 0.08550479f
            val delta = 0.69336945f
            val pt = sigma * (rt - r0) * (rt - r0)
            when {
                v >= pt -> (2.0.pow(((v - delta) / gamma).toDouble()) - beta).toFloat()
                v >= 0f -> sqrt((v / sigma).toDouble()).toFloat() + r0
                else -> r0
            }
        }
        else -> if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }

    private fun decodeSpace(rgb: FloatArray, space: Int): FloatArray =
        workingRgbToXyz(
            floatArrayOf(decodeChannel(rgb[0], space), decodeChannel(rgb[1], space), decodeChannel(rgb[2], space)),
            space
        )

    private fun encodeSpace(xyz: FloatArray, space: Int): FloatArray {
        val rgb = xyzToWorkingRgb(xyz, space)
        return floatArrayOf(encodeChannel(rgb[0], space), encodeChannel(rgb[1], space), encodeChannel(rgb[2], space))
    }

    private fun compressGamutLinear(xyz: FloatArray, space: Int, strength: Float): FloatArray {
        if (strength <= 1e-6f) return xyz
        val rgb = xyzToWorkingRgb(xyz, space)
        val ach = max(rgb[0], max(rgb[1], rgb[2]))
        if (ach <= 1e-9f) return floatArrayOf(0f, 0f, 0f)
        val threshold = 1f - 0.08f * strength
        val span = 1f - threshold
        var changed = false
        for (c in 0..2) {
            val dist = (ach - rgb[c]) / ach
            if (dist > threshold) {
                val excess = (dist - threshold) / span
                val compressed = threshold + span * (excess / (1f + excess))
                rgb[c] = ach * (1f - compressed)
                changed = true
            }
        }
        return if (!changed) xyz else workingRgbToXyz(rgb, space)
    }

    private fun applyHighlightRolloff(linIn: FloatArray, strength: Float): FloatArray {
        if (strength <= 1e-6f) return floatArrayOf(clamp01(linIn[0]), clamp01(linIn[1]), clamp01(linIn[2]))
        val lin = linIn.copyOf()
        val t = min(1f, 4f * strength)
        val head = 0.28f * strength + 0.12f * t * (2f - t)
        val knee = 1f - head
        val peak = max(0f, max(lin[0], max(lin[1], lin[2])))
        if (peak > knee) {
            val luma = max(0f, 0.2126f * lin[0] + 0.7152f * lin[1] + 0.0722f * lin[2])
            val over = (peak - knee) / ((peak - knee) + head)
            val desat = (0.55f * strength * over).coerceIn(0f, 0.75f)
            for (c in 0..2) lin[c] = lin[c] + (luma - lin[c]) * desat
        }
        val out = FloatArray(3)
        for (c in 0..2) {
            val x = max(0f, lin[c])
            out[c] = if (x <= knee) x else {
                val d = x - knee
                clamp01(knee + head * (d / (d + head)))
            }
        }
        return out
    }

    private fun srgbToOklab(rgb: FloatArray): FloatArray {
        val lr = srgbToLinear(rgb[0])
        val lg = srgbToLinear(rgb[1])
        val lb = srgbToLinear(rgb[2])
        val l = safeCbrt(0.41222147f * lr + 0.53633255f * lg + 0.051445995f * lb)
        val m = safeCbrt(0.2119035f * lr + 0.6806995f * lg + 0.10739696f * lb)
        val s = safeCbrt(0.08830246f * lr + 0.28171885f * lg + 0.6299787f * lb)
        return floatArrayOf(
            clamp01(0.21045426f * l + 0.7936178f * m - 0.004072047f * s),
            1.9779985f * l - 2.4285922f * m + 0.4505937f * s,
            0.025904037f * l + 0.78277177f * m - 0.8086758f * s
        )
    }

    private fun linearAtChroma(L: Float, d: FloatArray, t: Float): FloatArray {
        val v0 = L + t * d[0]
        val v1 = L + t * d[1]
        val v2 = L + t * d[2]
        val c = floatArrayOf(v0 * v0 * v0, v1 * v1 * v1, v2 * v2 * v2)
        return mulRowMat(
            4.0767417f, -3.3077116f, 0.23096993f,
            -1.268438f, 2.6097574f, -0.3413194f,
            -0.0041960864f, -0.7034186f, 1.7076147f, c
        )
    }

    private fun gamutMargin(c: FloatArray, relief: Float): Float =
        min(min(c[0] + relief * c[1], min(c[1], c[2])), 1f - max(c[0], max(c[1], c[2])))

    private fun oklabToSrgbGamutSafe(lightness: Float, a: Float, b: Float): FloatArray {
        val L = clamp01(lightness)
        if (L == 0f || L == 1f) return floatArrayOf(L, L, L)
        val d = floatArrayOf(
            0.39633778f * a + 0.21580376f * b,
            -0.105561346f * a - 0.06385417f * b,
            -0.08948418f * a - 1.2914855f * b
        )
        var rgb = linearAtChroma(L, d, 1f)
        if (gamutMargin(rgb, 0f) < -1e-7f) {
            val relief = if (b < 0f) 0.10f * smoothstepUnit(-0.120f, -0.104f, a / -b) else 0f
            if (gamutMargin(rgb, relief) < 0f) {
                var lo = 0f
                var hi = 1f
                var inside = floatArrayOf(L * L * L, L * L * L, L * L * L)
                var outside = rgb
                repeat(10) {
                    val mid = 0.5f * (lo + hi)
                    val cand = linearAtChroma(L, d, mid)
                    if (gamutMargin(cand, relief) >= 0f) { lo = mid; inside = cand }
                    else { hi = mid; outside = cand }
                }
                var frac = 1f
                for (c in 0..2) {
                    val x = inside[c] + if (c == 0) relief * inside[1] else 0f
                    val y = outside[c] + if (c == 0) relief * outside[1] else 0f
                    if (y < 0f) frac = min(frac, x / (x - y))
                    if (outside[c] > 1f) frac = min(frac, (1f - inside[c]) / (outside[c] - inside[c]))
                }
                rgb = linearAtChroma(L, d, lo + (hi - lo) * frac)
            }
        }
        return floatArrayOf(linearToSrgb(rgb[0]), linearToSrgb(rgb[1]), linearToSrgb(rgb[2]))
    }

    private fun applyHighlightsShadows(srgb: FloatArray, highlights: Float, shadows: Float): FloatArray {
        if (abs(highlights) <= 1e-6f && abs(shadows) <= 1e-6f) return srgb
        val lRef = clamp01(0.2126f * srgb[0] + 0.7152f * srgb[1] + 0.0722f * srgb[2])
        val lab = srgbToOklab(srgb)
        val hiW = smoothstepUnit(0.42f, 0.95f, lRef).toDouble().pow(1.2).toFloat()
        val shW = (1f - smoothstepUnit(0.04f, 0.56f, lRef)).toDouble().pow(1.2).toFloat()
        val deltaL = highlights * 0.24f * hiW * (1f - lab[0] * 0.35f) +
            shadows * 0.28f * shW * (1f - lab[0] * 0.50f)
        val newL = clamp01(lab[0] + deltaL)
        val chromaScale = (1f + 0.12f * deltaL).coerceIn(0.75f, 1.25f)
        return oklabToSrgbGamutSafe(newL, lab[1] * chromaScale, lab[2] * chromaScale)
    }

    private fun adjustTone(rgbIn: FloatArray, contrast: Float, saturation: Float, vibrance: Float): FloatArray {
        if (contrast == 1f && saturation == 1f && vibrance == 0f) return rgbIn
        val rgb = rgbIn.copyOf()
        if (contrast > 1f) {
            val k = (contrast - 1f) * 9.6f
            if (k > 1e-6f) {
                val s0 = 1f / (1f + exp(0.5 * k).toFloat())
                val span = 1f - 2f * s0
                for (c in 0..2) {
                    val x = clamp01(rgb[c])
                    val sx = 1f / (1f + exp((-k * (x - 0.5f)).toDouble()).toFloat())
                    rgb[c] = clamp01((sx - s0) / span)
                }
            }
        } else if (contrast < 1f) {
            val a = (1f - contrast) * 0.14f
            for (c in 0..2) {
                val x = clamp01(rgb[c])
                rgb[c] = clamp01(x + a * sin((2.0 * PI * x)).toFloat())
            }
        }
        if (saturation == 1f && vibrance == 0f) return rgb
        val lab = srgbToOklab(rgb)
        val L = lab[0]; var a = lab[1]; var b = lab[2]
        if (saturation == 0f) {
            val mono = linearToSrgb(L * L * L)
            return floatArrayOf(mono, mono, mono)
        }
        val chroma = hypot(a.toDouble(), b.toDouble()).toFloat()
        if (chroma > 1e-8f) {
            var vibScale = 1f
            if (vibrance != 0f) {
                val lowChromaWeight = 1f - clamp01(chroma / 0.32f)
                var skinProtect = 1f
                if (vibrance > 0f) {
                    val dHue = wrapAngleDiff(atan2(b, a), 0.85f)
                    skinProtect = 1f - 0.65f * exp((-(dHue * dHue) / (2f * 0.35f * 0.35f)).toDouble()).toFloat()
                }
                vibScale = 1f + vibrance * (0.35f + 0.65f * lowChromaWeight) * skinProtect
            }
            val chromaScale = max(0f, saturation * vibScale)
            a *= chromaScale
            b *= chromaScale
        }
        return oklabToSrgbGamutSafe(L, a, b)
    }

    /** Evaluates the exact video grading pipeline on a single encoded RGB pixel [0, 1]. */
    fun evalPixel(
        baseRgb: FloatArray,
        grading: EffectiveVideoGrading,
        lut: ((FloatArray) -> FloatArray)? = null
    ): FloatArray {
        val base = floatArrayOf(baseRgb[0], baseRgb[1], baseRgb[2])
        if (grading.showOriginal) return base

        var work = base
        val preGrade = grading.applyWb || abs(grading.exposure) > 1e-6f
        if (preGrade) {
            var xyz = decodeSpace(base, grading.inputSpace)
            if (grading.applyWb) xyz = mulColMat3(grading.wbMatrix, xyz)
            if (abs(grading.exposure) > 1e-6f) {
                val gain = 2.0.pow(grading.exposure.coerceIn(-4f, 4f).toDouble()).toFloat()
                xyz = floatArrayOf(xyz[0] * gain, xyz[1] * gain, xyz[2] * gain)
            }
            work = if (grading.inputSpace != 0) {
                xyz = compressGamutLinear(xyz, grading.inputSpace, 0.5f)
                encodeSpace(xyz, grading.inputSpace)
            } else {
                var lin = xyzToSrgbLinear(xyz)
                if (grading.exposure > 0f) {
                    lin = applyHighlightRolloff(lin, (grading.exposure * 0.22f).coerceIn(0f, 0.40f))
                }
                floatArrayOf(linearToSrgb(lin[0]), linearToSrgb(lin[1]), linearToSrgb(lin[2]))
            }
        }

        val clampedWork = floatArrayOf(clamp01(work[0]), clamp01(work[1]), clamp01(work[2]))
        var graded = if (lut != null && grading.strength > 1e-6f) {
            val lutOut = lut(clampedWork)
            val amt = clamp01(grading.strength)
            floatArrayOf(
                clampedWork[0] + (clamp01(lutOut[0]) - clampedWork[0]) * amt,
                clampedWork[1] + (clamp01(lutOut[1]) - clampedWork[1]) * amt,
                clampedWork[2] + (clamp01(lutOut[2]) - clampedWork[2]) * amt
            )
        } else {
            clampedWork
        }

        if (abs(grading.highlights) > 1e-6f || abs(grading.shadows) > 1e-6f) {
            graded = applyHighlightsShadows(graded, grading.highlights, grading.shadows)
        }
        if (abs(grading.contrast - 1f) > 1e-6f || abs(grading.saturation - 1f) > 1e-6f || abs(grading.vibrance) > 1e-6f) {
            graded = adjustTone(graded, grading.contrast, grading.saturation, grading.vibrance)
        }
        return floatArrayOf(clamp01(graded[0]), clamp01(graded[1]), clamp01(graded[2]))
    }
}
