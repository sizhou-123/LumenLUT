package studio.sonylut.android

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class NormalizedCrop(
    val u0: Float,
    val v0: Float,
    val u1: Float,
    val v1: Float
) {
    fun contains(inner: NormalizedCrop): Boolean =
        u0 <= inner.u0 + 1e-4f &&
            v0 <= inner.v0 + 1e-4f &&
            u1 >= inner.u1 - 1e-4f &&
            v1 >= inner.v1 - 1e-4f
}

internal data class TileRequest(
    val crop: NormalizedCrop,
    val maxTileEdge: Int
)

internal object ViewportTileCalculator {
    fun calculateVisibleViewportExact(
        bounds: PreviewBounds,
        transform: PreviewTransform
    ): NormalizedCrop? {
        if (bounds.width <= 0f || bounds.height <= 0f || bounds.imageWidth <= 0f || bounds.imageHeight <= 0f) return null
        val fit = min(bounds.width / bounds.imageWidth, bounds.height / bounds.imageHeight)
        val scaledW = bounds.imageWidth * fit * transform.scale
        val scaledH = bounds.imageHeight * fit * transform.scale
        if (scaledW <= 1f || scaledH <= 1f) return null
        val u0 = (0.5f + (-bounds.width * 0.5f - transform.x) / scaledW).coerceIn(0f, 0.99f)
        val u1 = (0.5f + (bounds.width * 0.5f - transform.x) / scaledW).coerceIn(u0 + 0.01f, 1f)
        val v0 = (0.5f + (-bounds.height * 0.5f - transform.y) / scaledH).coerceIn(0f, 0.99f)
        val v1 = (0.5f + (bounds.height * 0.5f - transform.y) / scaledH).coerceIn(v0 + 0.01f, 1f)
        return NormalizedCrop(u0, v0, u1, v1)
    }

    /**
     * Computes the normalized image-space crop visible inside the preview viewport when zoomed in.
     * Returns null when scale < minScaleTrigger or when the source image has no higher resolution
     * than the currently loaded preview frame.
     */
    fun calculateVisibleCrop(
        bounds: PreviewBounds,
        transform: PreviewTransform,
        fullWidth: Int,
        fullHeight: Int,
        previewWidth: Int,
        previewHeight: Int,
        marginFraction: Float = 0.15f,
        minScaleTrigger: Float = 1.75f,
        maxTileEdge: Int = 1200
    ): TileRequest? {
        if (transform.scale < minScaleTrigger) return null
        if (bounds.width <= 0f || bounds.height <= 0f || bounds.imageWidth <= 0f || bounds.imageHeight <= 0f) return null
        if (fullWidth <= 0 || fullHeight <= 0 || previewWidth <= 0 || previewHeight <= 0) return null
        val fullMax = max(fullWidth, fullHeight)
        val prevMax = max(previewWidth, previewHeight)
        if (fullMax <= (prevMax * 1.25f).roundToInt()) return null

        val fit = min(bounds.width / bounds.imageWidth, bounds.height / bounds.imageHeight)
        val scaledW = bounds.imageWidth * fit * transform.scale
        val scaledH = bounds.imageHeight * fit * transform.scale
        if (scaledW <= 1f || scaledH <= 1f) return null

        var u0 = 0.5f + (-bounds.width * 0.5f - transform.x) / scaledW
        var u1 = 0.5f + (bounds.width * 0.5f - transform.x) / scaledW
        var v0 = 0.5f + (-bounds.height * 0.5f - transform.y) / scaledH
        var v1 = 0.5f + (bounds.height * 0.5f - transform.y) / scaledH

        val spanU = max(0.02f, u1 - u0)
        val spanV = max(0.02f, v1 - v0)
        val padU = spanU * marginFraction.coerceIn(0f, 0.25f)
        val padV = spanV * marginFraction.coerceIn(0f, 0.25f)

        u0 = (u0 - padU).coerceIn(0f, 0.99f)
        u1 = (u1 + padU).coerceIn(u0 + 0.01f, 1f)
        v0 = (v0 - padV).coerceIn(0f, 0.99f)
        v1 = (v1 + padV).coerceIn(v0 + 0.01f, 1f)

        if (u1 - u0 >= 0.98f && v1 - v0 >= 0.98f) return null

        return TileRequest(
            crop = NormalizedCrop(u0, v0, u1, v1),
            maxTileEdge = maxTileEdge.coerceIn(256, 2048)
        )
    }
}
