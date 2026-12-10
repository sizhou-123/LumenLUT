package studio.sonylut.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class SplashFrameState(
    val progress: Float,
    val ringSweep: Float,
    val bladeOpen: Float,
    val bladeSpinDeg: Float,
    val prismScale: Float,
    val prismAlpha: Float,
    val causticAlpha: Float,
    val bracketAlpha: Float,
    val titleAlpha: Float,
    val titleLiftPx: Float,
    val lineProgress: Float,
    val exitAlpha: Float,
    val irisScale: Float
)

internal object SplashTimeline {
    const val DURATION_MS = 1650

    private fun segment(t: Float, start: Float, end: Float): Float {
        if (t <= start) return 0f
        if (t >= end) return 1f
        return ((t - start) / (end - start)).coerceIn(0f, 1f)
    }

    private fun easeOutCubic(x: Float): Float {
        val u = 1f - x.coerceIn(0f, 1f)
        return 1f - u * u * u
    }

    private fun easeInOutCubic(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return if (c < 0.5f) 4f * c * c * c else 1f - (-2f * c + 2f).let { it * it * it } / 2f
    }

    fun evaluate(rawProgress: Float): SplashFrameState {
        val t = rawProgress.coerceIn(0f, 1f)
        val act1 = easeOutCubic(segment(t, 0.00f, 0.34f))
        val act2 = easeInOutCubic(segment(t, 0.18f, 0.64f))
        val act3 = easeOutCubic(segment(t, 0.48f, 0.82f))
        val exit = easeInOutCubic(segment(t, 0.82f, 1.00f))

        val causticPeak = easeOutCubic(segment(t, 0.22f, 0.62f)) * (1f - 0.65f * exit)
        return SplashFrameState(
            progress = t,
            ringSweep = act1 * 360f,
            bladeOpen = act2,
            bladeSpinDeg = act2 * 44f,
            prismScale = 0.72f + 0.28f * easeOutCubic(segment(t, 0.24f, 0.60f)),
            prismAlpha = easeOutCubic(segment(t, 0.20f, 0.52f)),
            causticAlpha = causticPeak.coerceIn(0f, 1f),
            bracketAlpha = easeOutCubic(segment(t, 0.04f, 0.30f)),
            titleAlpha = act3,
            titleLiftPx = (1f - act3) * 26f,
            lineProgress = easeOutCubic(segment(t, 0.56f, 0.84f)),
            exitAlpha = (1f - exit).coerceIn(0f, 1f),
            irisScale = 1f + 0.06f * exit
        )
    }
}

@Composable
internal fun OpticalSplashOverlay(
    onFinished: () -> Unit,
    progressOverride: Float? = null,
    modifier: Modifier = Modifier
) {
    var skipping by remember { mutableStateOf(false) }
    val anim = remember { Animatable(progressOverride ?: 0f) }

    if (progressOverride == null) {
        LaunchedEffect(Unit) {
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = SplashTimeline.DURATION_MS, easing = LinearEasing)
            )
            delay(30)
            onFinished()
        }
        LaunchedEffect(skipping) {
            if (skipping) {
                anim.stop()
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 180, easing = LinearEasing)
                )
                onFinished()
            }
        }
    }

    val frame = SplashTimeline.evaluate(progressOverride ?: anim.value)
    val darkBg = Color(0xFF111215)
    val copper = Color(0xFFD9632B)
    val copperSoft = Color(0xFFE9A36B)
    val glacierBlue = Color(0xFF5991BD)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("optical_splash_overlay")
            .graphicsLayer {
                alpha = frame.exitAlpha
                scaleX = frame.irisScale
                scaleY = frame.irisScale
            }
            .background(darkBg)
            .systemBarsPadding()
            .then(
                if (progressOverride == null) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures { skipping = true }
                    }
                } else Modifier
            )
    ) {
        // Background optical caustics + camera viewfinder brackets + lens emblem Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val minDim = size.minDimension
            val center = Offset(w * 0.5f, h * 0.44f)

            // Volumetric RGB prism caustics in darkroom
            if (frame.causticAlpha > 0.01f) {
                val r = minDim * (0.48f + 0.14f * frame.bladeOpen)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            copper.copy(alpha = 0.24f * frame.causticAlpha),
                            copperSoft.copy(alpha = 0.06f * frame.causticAlpha),
                            Color.Transparent
                        ),
                        center = Offset(center.x - minDim * 0.12f, center.y - minDim * 0.06f),
                        radius = r
                    ),
                    radius = r,
                    center = Offset(center.x - minDim * 0.12f, center.y - minDim * 0.06f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glacierBlue.copy(alpha = 0.22f * frame.causticAlpha),
                            Color(0xFF3E698F).copy(alpha = 0.05f * frame.causticAlpha),
                            Color.Transparent
                        ),
                        center = Offset(center.x + minDim * 0.14f, center.y + minDim * 0.09f),
                        radius = r * 0.92f
                    ),
                    radius = r * 0.92f,
                    center = Offset(center.x + minDim * 0.14f, center.y + minDim * 0.09f)
                )
            }

            // Viewfinder corner brackets matching camera optical sensor frame
            if (frame.bracketAlpha > 0.01f) {
                val insetX = 24.dp.toPx()
                val insetY = 24.dp.toPx()
                val leg = 18.dp.toPx()
                val stroke = 1.4.dp.toPx()
                val bCol = Color(0xFFB5B9C4).copy(alpha = 0.44f * frame.bracketAlpha)
                // Top-left
                drawLine(bCol, Offset(insetX, insetY), Offset(insetX + leg, insetY), stroke, StrokeCap.Round)
                drawLine(bCol, Offset(insetX, insetY), Offset(insetX, insetY + leg), stroke, StrokeCap.Round)
                // Top-right
                drawLine(bCol, Offset(w - insetX - leg, insetY), Offset(w - insetX, insetY), stroke, StrokeCap.Round)
                drawLine(bCol, Offset(w - insetX, insetY), Offset(w - insetX, insetY + leg), stroke, StrokeCap.Round)
                // Bottom-left
                drawLine(bCol, Offset(insetX, h - insetY), Offset(insetX + leg, h - insetY), stroke, StrokeCap.Round)
                drawLine(bCol, Offset(insetX, h - insetY - leg), Offset(insetX, h - insetY), stroke, StrokeCap.Round)
                // Bottom-right
                drawLine(bCol, Offset(w - insetX - leg, h - insetY), Offset(w - insetX, h - insetY), stroke, StrokeCap.Round)
                drawLine(bCol, Offset(w - insetX, h - insetY - leg), Offset(w - insetX, h - insetY), stroke, StrokeCap.Round)
            }

            // Central Sony α Optical Barrel + Copper Ring + Blades + Isometric 3D LUT Prism
            val lensR = minDim * 0.205f
            // Outer graphite barrel shadow & rim
            drawCircle(
                color = Color(0xFF191B22),
                radius = lensR * 1.12f,
                center = center
            )
            drawCircle(
                color = Color(0xFF2D313B).copy(alpha = 0.85f * frame.bracketAlpha),
                radius = lensR * 1.12f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Sweep-animated Sony α Caramel-Copper Mount Signature Ring
            if (frame.ringSweep > 0.5f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFFE88652),
                            copper,
                            Color(0xFFF3C6A6),
                            copper,
                            Color(0xFFCC5823),
                            Color(0xFFE88652)
                        ),
                        center = center
                    ),
                    startAngle = -90f,
                    sweepAngle = frame.ringSweep,
                    useCenter = false,
                    topLeft = Offset(center.x - lensR, center.y - lensR),
                    size = Size(lensR * 2f, lensR * 2f),
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Inner deep optical glass element
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF20242E), Color(0xFF15171D), Color(0xFF0E1014)),
                    center = Offset(center.x - lensR * 0.2f, center.y - lensR * 0.2f),
                    radius = lensR * 1.1f
                ),
                radius = lensR * 0.88f,
                center = center
            )

            // 6 Mechanical Optical Aperture Blades opening smoothly
            val openLerp = frame.bladeOpen
            val innerBladeR = lensR * (0.20f + 0.19f * openLerp)
            val outerBladeR = lensR * 0.84f
            val bladeAlpha = (0.35f + 0.55f * openLerp).coerceIn(0f, 1f)
            rotate(degrees = frame.bladeSpinDeg, pivot = center) {
                for (i in 0 until 6) {
                    val deg = i * 60.0
                    val a1 = (deg - 24.0 + 10.0 * openLerp) * PI / 180.0
                    val a2 = (deg + 34.0) * PI / 180.0
                    val p1 = Offset(
                        center.x + (innerBladeR * cos(a1)).toFloat(),
                        center.y + (innerBladeR * sin(a1)).toFloat()
                    )
                    val p2 = Offset(
                        center.x + (outerBladeR * cos(a2)).toFloat(),
                        center.y + (outerBladeR * sin(a2)).toFloat()
                    )
                    drawLine(
                        color = Color(0xFFC5C9D3).copy(alpha = bladeAlpha),
                        start = p1,
                        end = p2,
                        strokeWidth = 2.1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Center 3D Isometric LUT Prism Jewel
            if (frame.prismAlpha > 0.01f) {
                val s = lensR * 0.36f * frame.prismScale
                val hIso = s * 0.55f
                val vSide = s * 0.92f
                val topVertex = Offset(center.x, center.y - vSide * 0.95f)
                val leftTop = Offset(center.x - s * 0.88f, center.y - hIso * 0.45f)
                val rightTop = Offset(center.x + s * 0.88f, center.y - hIso * 0.45f)
                val midVertex = Offset(center.x, center.y + hIso * 0.10f)
                val leftBot = Offset(center.x - s * 0.88f, center.y + vSide * 0.52f)
                val rightBot = Offset(center.x + s * 0.88f, center.y + vSide * 0.52f)
                val botVertex = Offset(center.x, center.y + vSide * 0.98f)

                val pTop = Path().apply {
                    moveTo(topVertex.x, topVertex.y)
                    lineTo(rightTop.x, rightTop.y)
                    lineTo(midVertex.x, midVertex.y)
                    lineTo(leftTop.x, leftTop.y)
                    close()
                }
                val pLeft = Path().apply {
                    moveTo(leftTop.x, leftTop.y)
                    lineTo(midVertex.x, midVertex.y)
                    lineTo(botVertex.x, botVertex.y)
                    lineTo(leftBot.x, leftBot.y)
                    close()
                }
                val pRight = Path().apply {
                    moveTo(midVertex.x, midVertex.y)
                    lineTo(rightTop.x, rightTop.y)
                    lineTo(rightBot.x, rightBot.y)
                    lineTo(botVertex.x, botVertex.y)
                    close()
                }

                drawPath(pTop, color = copperSoft.copy(alpha = frame.prismAlpha))
                drawPath(pLeft, color = glacierBlue.copy(alpha = frame.prismAlpha))
                drawPath(pRight, color = copper.copy(alpha = frame.prismAlpha))

                // Specular edge glint on prism crest
                val rim = Path().apply {
                    moveTo(leftTop.x, leftTop.y)
                    lineTo(midVertex.x, midVertex.y)
                    lineTo(rightTop.x, rightTop.y)
                }
                drawPath(
                    path = rim,
                    color = Color.White.copy(alpha = 0.55f * frame.prismAlpha),
                    style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // Lens specular catchlight
            if (frame.bracketAlpha > 0.01f) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.72f * frame.bracketAlpha),
                    radius = 2.8.dp.toPx(),
                    center = Offset(center.x - lensR * 0.44f, center.y - lensR * 0.46f)
                )
            }
        }

        // Viewfinder micro HUD text in top corners
        if (frame.bracketAlpha > 0.01f) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 28.dp)
                    .alpha(frame.bracketAlpha),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "α · S-LOG3",
                    color = Color(0xFFB5B9C4).copy(alpha = 0.78f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "3D CUBE",
                    color = Color(0xFFB5B9C4).copy(alpha = 0.78f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp
                )
            }
        }

        // Act 3 Brand Wordmark + Calibrated Copper Spectrum Line positioned cleanly below lens center
        if (frame.titleAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .offset { IntOffset(0, (148.dp.toPx() + frame.titleLiftPx).roundToInt()) }
                        .alpha(frame.titleAlpha),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(copper)
                        )
                        Text(
                            text = "Sony LUT Studio",
                            color = Color(0xFFF4F3EF),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.5).sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "α · 3D CUBE COLOR ENGINE",
                        color = Color(0xFFA4A8B2),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.8.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .width((124f * frame.lineProgress).dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(glacierBlue, copperSoft, copper)
                                )
                            )
                    )
                }
            }
        }
    }
}
