package studio.sonylut.android

/** Deliberately leaves exposure, LUT and RAW settings untouched. */
enum class QuickTone(val title: String, val contrast: Float, val saturation: Float) {
    NATURAL("自然", 1f, 1f), SOFT("柔和", .85f, .85f),
    VIVID("鲜明", 1.15f, 1.2f), MONO("黑白", 1f, 0f)
}
