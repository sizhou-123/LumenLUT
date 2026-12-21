package studio.sonylut.android

/** Explicit spaces are required before any LUT operation. */
enum class InputSpace {
    SRGB,
    SLOG3_SGAMUT3_CINE,
    CANON_LOG2,
    CANON_LOG3,
    NIKON_NLOG,
    FUJI_FLOG,
    FUJI_FLOG2,
    PANASONIC_VLOG,
    APPLE_LOG
}
enum class OutputSpace { SRGB, REC709_GAMMA24 }
enum class PhotoKind { JPEG, RAW }

data class RenderParameters(
    val inputSpace: InputSpace,
    val outputSpace: OutputSpace,
    val strength: Double = 1.0,
    val exposureEv: Double = 0.0,
) {
    init {
        require(strength.isFinite() && strength in 0.0..1.0)
        require(exposureEv.isFinite() && exposureEv in -16.0..16.0)
    }

    fun validateFor(kind: PhotoKind) {
        require(kind != PhotoKind.JPEG || inputSpace == InputSpace.SRGB) {
            "此 LUT 仅适用于 RAW 显影链路"
        }
    }
}
