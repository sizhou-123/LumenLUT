package studio.sonylut.android

import java.util.Properties
import java.util.UUID

data class HslBandState(
    val hue: Float = 0f,
    val saturation: Float = 0f,
    val luminance: Float = 0f
) {
    fun sanitized() = HslBandState(
        hue = if (hue.isFinite()) hue.coerceIn(-1f, 1f) else 0f,
        saturation = if (saturation.isFinite()) saturation.coerceIn(-1f, 1f) else 0f,
        luminance = if (luminance.isFinite()) luminance.coerceIn(-1f, 1f) else 0f
    )
    fun isNeutral(): Boolean = hue == 0f && saturation == 0f && luminance == 0f
}

data class MemoryHslState(
    val skin: HslBandState = HslBandState(),
    val sky: HslBandState = HslBandState(),
    val foliage: HslBandState = HslBandState()
) {
    fun sanitized() = MemoryHslState(skin.sanitized(), sky.sanitized(), foliage.sanitized())
    fun isNeutral(): Boolean = skin.isNeutral() && sky.isNeutral() && foliage.isNeutral()
}

enum class MaskKind(val nativeId: Int, val title: String, val isAuto: Boolean) {
    AUTO_SKY(0, "天空", true),
    AUTO_SUBJECT(1, "主体", true),
    AUTO_SKIN(2, "肤色", true),
    AUTO_FOLIAGE(3, "植被", true),
    AUTO_HIGHLIGHTS(4, "高光区", true),
    AUTO_SHADOWS(5, "暗部区", true),
    LINEAR_GRADIENT(6, "线性渐变", false),
    RADIAL_GRADIENT(7, "径向渐变", false);

    companion object {
        fun fromNativeId(id: Int): MaskKind? = entries.firstOrNull { it.nativeId == id }
    }
}

data class DetectedSceneRegion(
    val kind: MaskKind,
    val coverage: Float,
    val confidence: Float
)

data class MaskLayerState(
    val id: String = UUID.randomUUID().toString(),
    val kind: MaskKind = MaskKind.AUTO_SKY,
    val name: String = kind.title,
    val enabled: Boolean = true,
    val inverted: Boolean = false,
    val opacity: Float = 1f,
    val feather: Float = 0.35f,
    val x0: Float = 0.5f,
    val y0: Float = if (kind == MaskKind.LINEAR_GRADIENT) 0.15f else 0.5f,
    val x1: Float = if (kind == MaskKind.LINEAR_GRADIENT) 0.5f else 0.85f,
    val y1: Float = if (kind == MaskKind.LINEAR_GRADIENT) 0.72f else 0.85f,
    val exposure: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val coverage: Float? = null
) {
    fun sanitized(): MaskLayerState {
        fun f(v: Float, def: Float, r: ClosedFloatingPointRange<Float>) =
            if (v.isFinite()) v.coerceIn(r) else def
        return copy(
            name = name.trim().take(32).ifEmpty { kind.title },
            opacity = f(opacity, 1f, 0f..1f),
            feather = f(feather, 0.35f, 0.05f..1f),
            x0 = f(x0, 0.5f, 0f..1f),
            y0 = f(y0, 0.5f, 0f..1f),
            x1 = f(x1, 0.5f, 0f..1f),
            y1 = f(y1, 0.75f, 0f..1f),
            exposure = f(exposure, 0f, -4f..4f),
            contrast = f(contrast, 1f, 0.5f..1.5f),
            saturation = f(saturation, 1f, 0f..2f),
            highlights = f(highlights, 0f, -1f..1f),
            shadows = f(shadows, 0f, -1f..1f),
            temperature = f(temperature, 0f, -100f..100f),
            tint = f(tint, 0f, -100f..100f),
            coverage = coverage?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
        )
    }

    fun resetGrading(): MaskLayerState = copy(
        exposure = 0f,
        contrast = 1f,
        saturation = 1f,
        highlights = 0f,
        shadows = 0f,
        temperature = 0f,
        tint = 0f
    )
}

internal fun packPhaseBParams(
    highlightRolloff: Float,
    gamutCompression: Float,
    highlights: Float,
    shadows: Float,
    hsl: MemoryHslState
): DoubleArray {
    val cleanHsl = hsl.sanitized()
    fun clamp(v: Float, def: Float, lo: Float, hi: Float) =
        (if (v.isFinite()) v.coerceIn(lo, hi) else def).toDouble()
    return doubleArrayOf(
        clamp(highlightRolloff, 0.35f, 0f, 1f),
        clamp(gamutCompression, 1f, 0f, 1f),
        clamp(highlights, 0f, -1f, 1f),
        clamp(shadows, 0f, -1f, 1f),
        cleanHsl.skin.hue.toDouble(),
        cleanHsl.skin.saturation.toDouble(),
        cleanHsl.skin.luminance.toDouble(),
        cleanHsl.sky.hue.toDouble(),
        cleanHsl.sky.saturation.toDouble(),
        cleanHsl.sky.luminance.toDouble(),
        cleanHsl.foliage.hue.toDouble(),
        cleanHsl.foliage.saturation.toDouble(),
        cleanHsl.foliage.luminance.toDouble()
    )
}

internal fun packMaskLayers(masks: List<MaskLayerState>): DoubleArray {
    val limited = masks.take(8)
    val out = DoubleArray(limited.size * 16)
    limited.forEachIndexed { idx, raw ->
        val m = raw.sanitized()
        val base = idx * 16
        out[base + 0] = m.kind.nativeId.toDouble()
        out[base + 1] = if (m.enabled) 1.0 else 0.0
        out[base + 2] = if (m.inverted) 1.0 else 0.0
        out[base + 3] = m.opacity.toDouble()
        out[base + 4] = m.feather.toDouble()
        out[base + 5] = m.x0.toDouble()
        out[base + 6] = m.y0.toDouble()
        out[base + 7] = m.x1.toDouble()
        out[base + 8] = m.y1.toDouble()
        out[base + 9] = m.exposure.toDouble()
        out[base + 10] = m.contrast.toDouble()
        out[base + 11] = m.saturation.toDouble()
        out[base + 12] = m.highlights.toDouble()
        out[base + 13] = m.shadows.toDouble()
        out[base + 14] = m.temperature.toDouble()
        out[base + 15] = m.tint.toDouble()
    }
    return out
}

internal fun parseDetectedRegions(raw: DoubleArray): List<DetectedSceneRegion> {
    val regions = mutableListOf<DetectedSceneRegion>()
    var i = 0
    while (i + 2 < raw.size) {
        val kind = MaskKind.fromNativeId(raw[i].toInt())
        val cov = raw[i + 1].toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val conf = raw[i + 2].toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        if (kind != null && kind.isAuto) {
            regions.add(DetectedSceneRegion(kind, cov, conf))
        }
        i += 3
    }
    return regions
}

internal fun writePhaseBProperties(p: Properties, session: SavedSession) {
    fun s(v: Float, def: Float, r: ClosedFloatingPointRange<Float>) =
        (if (v.isFinite()) v.coerceIn(r) else def).toString()
    p.setProperty("highlightRolloff", s(session.highlightRolloff, 0.35f, 0f..1f))
    p.setProperty("gamutCompression", s(session.gamutCompression, 1f, 0f..1f))
    p.setProperty("highlights", s(session.highlights, 0f, -1f..1f))
    p.setProperty("shadows", s(session.shadows, 0f, -1f..1f))
    val hsl = session.memoryHsl.sanitized()
    p.setProperty("hsl.skin", "${hsl.skin.hue},${hsl.skin.saturation},${hsl.skin.luminance}")
    p.setProperty("hsl.sky", "${hsl.sky.hue},${hsl.sky.saturation},${hsl.sky.luminance}")
    p.setProperty("hsl.foliage", "${hsl.foliage.hue},${hsl.foliage.saturation},${hsl.foliage.luminance}")
    val masks = session.masks.take(8).map { it.sanitized() }
    p.setProperty("masks.count", masks.size.toString())
    masks.forEachIndexed { idx, m ->
        val prefix = "mask.$idx."
        p.setProperty("${prefix}id", m.id)
        p.setProperty("${prefix}kind", m.kind.nativeId.toString())
        p.setProperty("${prefix}name", m.name)
        p.setProperty("${prefix}enabled", m.enabled.toString())
        p.setProperty("${prefix}inverted", m.inverted.toString())
        p.setProperty("${prefix}opacity", m.opacity.toString())
        p.setProperty("${prefix}feather", m.feather.toString())
        p.setProperty("${prefix}geo", "${m.x0},${m.y0},${m.x1},${m.y1}")
        p.setProperty("${prefix}tone", "${m.exposure},${m.contrast},${m.saturation},${m.highlights},${m.shadows},${m.temperature},${m.tint}")
        m.coverage?.let { p.setProperty("${prefix}coverage", it.toString()) }
    }
}

internal data class PhaseBFields(
    val highlightRolloff: Float,
    val gamutCompression: Float,
    val highlights: Float,
    val shadows: Float,
    val memoryHsl: MemoryHslState,
    val masks: List<MaskLayerState>
)

internal fun readPhaseBProperties(p: Properties, isLegacyFile: Boolean): PhaseBFields {
    fun num(k: String, d: Float, r: ClosedFloatingPointRange<Float>) =
        p.getProperty(k)?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(r) ?: d
    fun band(k: String): HslBandState {
        val parts = p.getProperty(k)?.split(',')?.mapNotNull { it.toFloatOrNull() } ?: return HslBandState()
        if (parts.size < 3) return HslBandState()
        return HslBandState(parts[0], parts[1], parts[2]).sanitized()
    }
    val defaultRolloff = if (isLegacyFile && p.getProperty("highlightRolloff") == null) 0f else 0.35f
    val defaultGamut = if (isLegacyFile && p.getProperty("gamutCompression") == null) 0f else 1f
    val count = (p.getProperty("masks.count")?.toIntOrNull() ?: 0).coerceIn(0, 8)
    val masks = (0 until count).mapNotNull { idx ->
        val prefix = "mask.$idx."
        val kindId = p.getProperty("${prefix}kind")?.toIntOrNull() ?: return@mapNotNull null
        val kind = MaskKind.fromNativeId(kindId) ?: return@mapNotNull null
        val geo = p.getProperty("${prefix}geo")?.split(',')?.mapNotNull { it.toFloatOrNull() }.orEmpty()
        val tone = p.getProperty("${prefix}tone")?.split(',')?.mapNotNull { it.toFloatOrNull() }.orEmpty()
        MaskLayerState(
            id = p.getProperty("${prefix}id")?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            kind = kind,
            name = p.getProperty("${prefix}name")?.takeIf { it.isNotBlank() } ?: kind.title,
            enabled = p.getProperty("${prefix}enabled") != "false",
            inverted = p.getProperty("${prefix}inverted") == "true",
            opacity = num("${prefix}opacity", 1f, 0f..1f),
            feather = num("${prefix}feather", 0.35f, 0.05f..1f),
            x0 = geo.getOrNull(0) ?: 0.5f,
            y0 = geo.getOrNull(1) ?: 0.5f,
            x1 = geo.getOrNull(2) ?: 0.5f,
            y1 = geo.getOrNull(3) ?: 0.75f,
            exposure = tone.getOrNull(0) ?: 0f,
            contrast = tone.getOrNull(1) ?: 1f,
            saturation = tone.getOrNull(2) ?: 1f,
            highlights = tone.getOrNull(3) ?: 0f,
            shadows = tone.getOrNull(4) ?: 0f,
            temperature = tone.getOrNull(5) ?: 0f,
            tint = tone.getOrNull(6) ?: 0f,
            coverage = p.getProperty("${prefix}coverage")?.toFloatOrNull()
        ).sanitized()
    }
    return PhaseBFields(
        highlightRolloff = num("highlightRolloff", defaultRolloff, 0f..1f),
        gamutCompression = num("gamutCompression", defaultGamut, 0f..1f),
        highlights = num("highlights", 0f, -1f..1f),
        shadows = num("shadows", 0f, -1f..1f),
        memoryHsl = MemoryHslState(band("hsl.skin"), band("hsl.sky"), band("hsl.foliage")),
        masks = masks
    )
}
