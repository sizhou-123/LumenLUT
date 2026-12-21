package studio.sonylut.android

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class ScopeMode(val chipLabel: String, val badgeLabel: String) {
    OFF("直方图", ""),
    HISTOGRAM("RGB", "RGB 直方图"),
    WAVEFORM("波形", "亮度波形");

    fun next(): ScopeMode = when (this) {
        OFF -> HISTOGRAM
        HISTOGRAM -> WAVEFORM
        WAVEFORM -> OFF
    }
}

internal data class ImageScopeData(
    val histR: FloatArray,
    val histG: FloatArray,
    val histB: FloatArray,
    val histLuma: FloatArray,
    val waveCols: Int,
    val waveRows: Int,
    val waveGrid: FloatArray,
    val highlightClipPct: Float,
    val shadowClipPct: Float
)

internal object ImageScopeCalculator {
    const val HIST_BINS = 64
    const val WAVE_COLS = 64
    const val WAVE_ROWS = 28

    fun computeFromBitmap(bitmap: Bitmap): ImageScopeData {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return empty()
        val stepX = max(1, w / 160)
        val stepY = max(1, h / 120)
        val sw = (w + stepX - 1) / stepX
        val sh = (h + stepY - 1) / stepY
        val sampled = IntArray(sw * sh)
        val rowBuf = IntArray(w)
        var sy = 0
        var y = 0
        while (y < h && sy < sh) {
            bitmap.getPixels(rowBuf, 0, w, 0, y, w, 1)
            var sx = 0
            var x = 0
            while (x < w && sx < sw) {
                sampled[sy * sw + sx] = rowBuf[x]
                x += stepX
                sx++
            }
            y += stepY
            sy++
        }
        return computeFromArgb(sampled, sw, sh)
    }

    fun computeFromArgb(pixels: IntArray, width: Int, height: Int): ImageScopeData {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return empty()
        val rawR = IntArray(HIST_BINS)
        val rawG = IntArray(HIST_BINS)
        val rawB = IntArray(HIST_BINS)
        val rawL = IntArray(HIST_BINS)
        val wave = IntArray(WAVE_COLS * WAVE_ROWS)

        val total = width * height
        var hiClip = 0
        var loClip = 0

        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val argb = pixels[rowOff + x]
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                val luma = ((2126 * r + 7152 * g + 722 * b) / 10000).coerceIn(0, 255)

                if (r >= 253 || g >= 253 || b >= 253) hiClip++
                if (r <= 2 && g <= 2 && b <= 2) loClip++

                rawR[(r * HIST_BINS) / 256]++
                rawG[(g * HIST_BINS) / 256]++
                rawB[(b * HIST_BINS) / 256]++
                rawL[(luma * HIST_BINS) / 256]++

                val col = ((x * WAVE_COLS) / width).coerceIn(0, WAVE_COLS - 1)
                val row = ((luma * WAVE_ROWS) / 256).coerceIn(0, WAVE_ROWS - 1)
                wave[row * WAVE_COLS + col]++
            }
        }

        val maxHist = max(
            1,
            max(
                max(rawR.maxOrNull() ?: 1, rawG.maxOrNull() ?: 1),
                max(rawB.maxOrNull() ?: 1, rawL.maxOrNull() ?: 1)
            )
        ).toFloat()

        fun normalizeHist(src: IntArray): FloatArray {
            val out = FloatArray(HIST_BINS)
            for (i in 0 until HIST_BINS) {
                val prev = src[max(0, i - 1)]
                val cur = src[i]
                val next = src[min(HIST_BINS - 1, i + 1)]
                val smoothed = (prev + cur * 2 + next) * 0.25f
                out[i] = (smoothed / maxHist).coerceIn(0f, 1f)
            }
            return out
        }

        val waveNorm = FloatArray(WAVE_COLS * WAVE_ROWS)
        val colMaxes = IntArray(WAVE_COLS) { 1 }
        for (c in 0 until WAVE_COLS) {
            var m = 1
            for (r in 0 until WAVE_ROWS) {
                val v = wave[r * WAVE_COLS + c]
                if (v > m) m = v
            }
            colMaxes[c] = m
        }
        for (r in 0 until WAVE_ROWS) {
            for (c in 0 until WAVE_COLS) {
                val ratio = wave[r * WAVE_COLS + c].toFloat() / colMaxes[c].toFloat()
                waveNorm[r * WAVE_COLS + c] = sqrt(ratio.coerceIn(0f, 1f))
            }
        }

        return ImageScopeData(
            histR = normalizeHist(rawR),
            histG = normalizeHist(rawG),
            histB = normalizeHist(rawB),
            histLuma = normalizeHist(rawL),
            waveCols = WAVE_COLS,
            waveRows = WAVE_ROWS,
            waveGrid = waveNorm,
            highlightClipPct = hiClip * 100f / total.toFloat(),
            shadowClipPct = loClip * 100f / total.toFloat()
        )
    }

    fun empty(): ImageScopeData = ImageScopeData(
        histR = FloatArray(HIST_BINS),
        histG = FloatArray(HIST_BINS),
        histB = FloatArray(HIST_BINS),
        histLuma = FloatArray(HIST_BINS),
        waveCols = WAVE_COLS,
        waveRows = WAVE_ROWS,
        waveGrid = FloatArray(WAVE_COLS * WAVE_ROWS),
        highlightClipPct = 0f,
        shadowClipPct = 0f
    )
}

@Composable
internal fun ImageScopeOverlay(
    mode: ScopeMode,
    data: ImageScopeData?,
    modifier: Modifier = Modifier
) {
    if (mode == ScopeMode.OFF || data == null) return
    val shape = RoundedCornerShape(9.dp)
    Column(
        modifier = modifier
            .width(136.dp)
            .clip(shape)
            .background(Color(0xC80D1015))
            .border(0.75.dp, Color(0x44FFFFFF), shape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = mode.badgeLabel,
                color = Color(0xFFEAECEF),
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (data.highlightClipPct >= 1f || data.shadowClipPct >= 1f) {
                Text(
                    text = buildString {
                        if (data.shadowClipPct >= 1f) append("暗${data.shadowClipPct.toInt()}% ")
                        if (data.highlightClipPct >= 1f) append("亮${data.highlightClipPct.toInt()}%")
                    }.trim(),
                    color = StudioPalette.Copper,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
        ) {
            val w = size.width
            val h = size.height
            // Subtle 25/50/75% reference grid lines
            val gridColor = Color(0x22FFFFFF)
            for (g in 1..3) {
                val gx = w * g / 4f
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 0.7f)
            }
            drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 0.7f)

            if (mode == ScopeMode.HISTOGRAM) {
                fun drawCurve(bins: FloatArray, fill: Color, stroke: Color) {
                    if (bins.isEmpty()) return
                    val fillPath = Path().apply {
                        moveTo(0f, h)
                        for (i in bins.indices) {
                            val x = w * i.toFloat() / (bins.size - 1).coerceAtLeast(1)
                            val y = h * (1f - bins[i].coerceIn(0f, 1f))
                            lineTo(x, y)
                        }
                        lineTo(w, h)
                        close()
                    }
                    val linePath = Path().apply {
                        for (i in bins.indices) {
                            val x = w * i.toFloat() / (bins.size - 1).coerceAtLeast(1)
                            val y = h * (1f - bins[i].coerceIn(0f, 1f))
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                    }
                    drawPath(fillPath, color = fill)
                    drawPath(
                        linePath,
                        color = stroke,
                        style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                drawCurve(data.histR, Color(0x30FF5555), Color(0xCCFF6B6B))
                drawCurve(data.histG, Color(0x3055FF88), Color(0xCC62E68A))
                drawCurve(data.histB, Color(0x305599FF), Color(0xCC6AA8FF))
                drawCurve(data.histLuma, Color(0x18FFFFFF), Color(0x99FFFFFF))
            } else {
                val cellW = w / data.waveCols.toFloat()
                val cellH = h / data.waveRows.toFloat()
                for (r in 0 until data.waveRows) {
                    val y = h - (r + 1) * cellH
                    for (c in 0 until data.waveCols) {
                        val intensity = data.waveGrid[r * data.waveCols + c]
                        if (intensity > 0.04f) {
                            drawRect(
                                color = Color(0xFFD9A36A).copy(alpha = (intensity * 0.92f).coerceIn(0.08f, 0.95f)),
                                topLeft = Offset(c * cellW, y),
                                size = Size(cellW + 0.5f, cellH + 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}
