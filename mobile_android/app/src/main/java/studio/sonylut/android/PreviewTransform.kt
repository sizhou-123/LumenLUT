package studio.sonylut.android

import kotlin.math.max
import kotlin.math.min

data class PreviewBounds(
    val width: Float, val height: Float, val imageWidth: Float, val imageHeight: Float
)

/** All coordinates are display pixels. This never reads or resamples image pixels. */
data class PreviewTransform(val scale: Float = 1f, val x: Float = 0f, val y: Float = 0f) {
    fun adjusted(
        bounds: PreviewBounds,
        zoomFactor: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f,
        centroidX: Float = bounds.width / 2f,
        centroidY: Float = bounds.height / 2f
    ): PreviewTransform {
        val nextScale = (scale * zoomFactor).coerceIn(1f, 8f)
        if (bounds.width <= 0 || bounds.height <= 0 || bounds.imageWidth <= 0 || bounds.imageHeight <= 0) {
            return PreviewTransform(nextScale)
        }
        val fit = min(bounds.width / bounds.imageWidth, bounds.height / bounds.imageHeight)
        val limitX = max(0f, (bounds.imageWidth * fit * nextScale - bounds.width) / 2f)
        val limitY = max(0f, (bounds.imageHeight * fit * nextScale - bounds.height) / 2f)
        val ratio = nextScale / scale
        val pivotX = centroidX - bounds.width / 2f
        val pivotY = centroidY - bounds.height / 2f
        return PreviewTransform(
            nextScale,
            if (limitX > 0f) (pivotX - (pivotX - x) * ratio + panX).coerceIn(-limitX, limitX) else 0f,
            if (limitY > 0f) (pivotY - (pivotY - y) * ratio + panY).coerceIn(-limitY, limitY) else 0f
        )
    }
}
