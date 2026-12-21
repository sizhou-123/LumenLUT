package studio.sonylut.android

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lumina Atelier Design System — Sony α Daylight Gallery & Unified Glass Workbench
 *
 * Sunlit ivory-parchment gallery canvas paired with a single seamless top-lit
 * glass workbench sheet, warm Sony α caramel-copper optical accents (#D9632B),
 * satin obsidian focal actions, and vertical hairline dial sliders.
 */
internal object StudioPalette {
    // Daylight gallery atmospheric backgrounds (warm ivory parchment)
    val BackgroundTop = Color(0xFF0B0E12)
    val BackgroundBase = Color(0xFF0B0E12)
    val BackgroundBottom = Color(0xFF0B0E12)
    val PhotoStage = Color(0xFF090B0E)
    // Strictly zero-chroma neutral dark stages for loaded photo & fullscreen inspection
    val PhotoStageLoaded = Color(0xFF050608)
    val FullscreenStage = Color(0xFF141414)
    val FullscreenChromeBg = Color(0xCC262626)
    val FullscreenChromeBorder = Color(0x38FFFFFF)
    val FullscreenInk = Color(0xFFF2F2F2)
    val FullscreenInkMuted = Color(0xFFA8A8A8)

    // Seamless glass workbench & translucent surfaces
    val WorkbenchBg = Color(0xFF12161C)
    val WorkbenchBgBottom = Color(0xFF12161C)
    val GlassCard = Color(0xFF191E25)
    val GlassCardBottom = Color(0xFF191E25)
    val GlassCardStrong = Color(0xFF1D232B)
    val GlassOverlay = Color(0xED151A20)
    val GlassOverlayDarkText = Color(0xFFF3F3F1)
    val RecessedTrack = Color(0xFF0B0E12)
    val RecessedTrackSubtle = Color(0xFF20262E)
    val ActivePillWhite = Color(0xFF39424F)
    val BottomDockBg = Color(0xFF101419)

    // Specular & hairline borders
    val SpecularTop = Color(0x28FFFFFF)
    val SpecularBottom = Color(0x12FFFFFF)
    val Hairline = Color(0x19FFFFFF)
    val HairlineStrong = Color(0x37FFFFFF)
    val GlassOverlayBorder = Color(0x36FFFFFF)

    // Typography inks
    val InkPrimary = Color(0xFFF5F5F3)
    val InkSecondary = Color(0xFFB9C1CC)
    val InkTertiary = Color(0xFF97A2B1)
    val InkDisabled = Color(0xFF788391)

    // Sony α Caramel-Copper primary optical accent (mount-ring signature)
    val Copper = Color(0xFFFF905F)
    val CopperSoft = Color(0xFFFFB382)
    val CopperTint = Color(0xFF42291F)
    val CopperBorder = Color(0xFF8A5035)
    val OpticalBlue = Color(0xFF87C6FF)

    // Unified accent aliases so all controls harmonize under Sony α Copper
    val SapphireTop = CopperSoft
    val SapphireBottom = Color(0xFFFF7847)
    val SapphireSolid = Copper
    val SapphireTint = CopperTint
    val SapphireBorder = CopperBorder
    val OnSapphire = Color(0xFF211209)

    // Satin Obsidian hero action
    val ObsidianTop = Color(0xFF383F4B)
    val ObsidianBottom = Color(0xFF29313D)
    val ObsidianShadow = Color(0x46121317)

    // Refined semantic tones
    val RawBadgeBg = Color(0xFF382920)
    val RawBadgeBorder = Color(0xFF744B33)
    val RawBadgeInk = Color(0xFFFFA975)

    val StatusEmerald = Color(0xFF64DDB2)
    val StatusEmeraldBg = Color(0x151E9E63)
    val StatusEmeraldBorder = Color(0x471E9E63)

    val StatusRose = Color(0xFFFF848A)
    val StatusRoseBg = Color(0x14C73B4B)
    val StatusAmber = Color(0xFFFFB471)
    val StarGold = Color(0xFFFFD476)

    // Ambient warm shadow tint
    val ShadowAmbient = Color(0x1A000000)
    val ShadowSpot = Color(0x22000000)
    val SapphireShadow = Color(0x36D9632B)

    val BackgroundBrush = Brush.verticalGradient(
        colors = listOf(BackgroundTop, BackgroundBase, BackgroundBottom)
    )

    val WorkbenchBrush = Brush.verticalGradient(
        colors = listOf(WorkbenchBg, WorkbenchBgBottom)
    )

    val GlassCardBrush = Brush.verticalGradient(
        colors = listOf(GlassCard, GlassCardBottom)
    )

    val GlassBorderBrush = Brush.verticalGradient(
        colors = listOf(SpecularTop, Color(0x18FFFFFF), SpecularBottom)
    )

    val OverlayBorderBrush = Brush.verticalGradient(
        colors = listOf(Color(0x3AFFFFFF), Color(0x22FFFFFF), Color(0x2218191D))
    )

    val ObsidianGradientBrush = Brush.verticalGradient(
        colors = listOf(ObsidianTop, ObsidianBottom)
    )

    val ObsidianSpecularBorder = Brush.verticalGradient(
        colors = listOf(Color(0x4DFFFFFF), Color(0x18FFFFFF), Color(0x33000000))
    )
}

@Composable
internal fun Modifier.pressableScale(
    enabled: Boolean = true,
    pressedScale: Float = 0.975f
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
        label = "pressableScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
internal fun WorkbenchSheet(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = StudioPalette.ShadowAmbient,
                spotColor = StudioPalette.ShadowSpot
            )
            .clip(shape)
            .background(StudioPalette.WorkbenchBrush)
            .border(BorderStroke(1.dp, StudioPalette.GlassBorderBrush), shape),
        color = Color.Transparent,
        shape = shape
    ) {
        Column(content = content)
    }
}

@Composable
internal fun PorcelainCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    elevation: Dp = 5.dp,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = StudioPalette.ShadowAmbient,
                spotColor = StudioPalette.ShadowSpot
            )
            .clip(shape)
            .background(StudioPalette.GlassCardBrush)
            .border(BorderStroke(1.dp, StudioPalette.GlassBorderBrush), shape),
        color = Color.Transparent,
        shape = shape,
        content = content
    )
}

@Composable
internal fun FrostedOverlayPill(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
    content: @Composable RowScope.() -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) StudioPalette.ObsidianBottom.copy(alpha = 0.90f) else StudioPalette.GlassOverlay,
        animationSpec = tween(180),
        label = "overlayPillBg"
    )
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .then(if (onClick != null) Modifier.pressableScale() else Modifier)
            .shadow(
                elevation = 5.dp,
                shape = shape,
                ambientColor = Color(0x26000000),
                spotColor = Color(0x30000000)
            )
            .clip(shape)
            .background(bgColor)
            .border(
                width = 0.85.dp,
                brush = if (active) StudioPalette.ObsidianSpecularBorder else StudioPalette.OverlayBorderBrush,
                shape = shape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            content = content
        )
    }
}

@Composable
internal fun PorcelainPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled -> StudioPalette.RecessedTrackSubtle
            emphasized -> StudioPalette.CopperTint
            else -> StudioPalette.GlassCardStrong
        },
        animationSpec = tween(180),
        label = "pillBtnBg"
    )
    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .pressableScale(enabled = enabled)
            .then(
                if (enabled) Modifier.shadow(
                    elevation = 4.dp,
                    shape = shape,
                    ambientColor = StudioPalette.ShadowAmbient,
                    spotColor = StudioPalette.ShadowSpot
                ) else Modifier
            )
            .clip(shape)
            .background(bgColor)
            .border(
                width = 0.95.dp,
                brush = when {
                    !enabled -> Brush.verticalGradient(listOf(StudioPalette.Hairline, StudioPalette.Hairline))
                    emphasized -> Brush.verticalGradient(listOf(StudioPalette.CopperBorder, StudioPalette.Copper.copy(alpha = 0.45f)))
                    else -> StudioPalette.GlassBorderBrush
                },
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

@Composable
internal fun SapphireHeroButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .pressableScale(enabled = enabled)
            .then(
                if (enabled) Modifier.shadow(
                    elevation = 9.dp,
                    shape = shape,
                    ambientColor = StudioPalette.ObsidianShadow,
                    spotColor = StudioPalette.ObsidianShadow
                ) else Modifier
            )
            .clip(shape)
            .then(
                if (enabled) Modifier.background(StudioPalette.Copper)
                else Modifier.background(StudioPalette.RecessedTrack)
            )
            .border(
                width = 0.9.dp,
                brush = if (enabled) StudioPalette.ObsidianSpecularBorder
                else Brush.verticalGradient(listOf(StudioPalette.Hairline, StudioPalette.Hairline)),
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

@Composable
internal fun <T> SegmentedPorcelainControl(
    options: List<Pair<T, String>>,
    selected: T?,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    pillHeight: Dp = 32.dp,
    fontSizeSp: Float = 12f,
    leading: (@Composable (T, Boolean) -> Unit)? = null
) {
    val outerShape = RoundedCornerShape(9.dp)
    val innerShape = RoundedCornerShape(9.dp)

    Box(
        modifier = modifier
            .clip(outerShape)
            .background(if (enabled) StudioPalette.RecessedTrack else StudioPalette.RecessedTrackSubtle)
            .border(0.75.dp, StudioPalette.Hairline, outerShape)
            .padding(3.dp)
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, (value, title) ->
                val isSelected = value == selected
                val nextSelected = index + 1 < options.size && options[index + 1].first == selected

                val pillBg by animateColorAsState(
                    targetValue = when {
                        isSelected && enabled -> StudioPalette.ActivePillWhite
                        isSelected -> StudioPalette.ActivePillWhite.copy(alpha = 0.65f)
                        else -> Color.Transparent
                    },
                    animationSpec = tween(180),
                    label = "segPillBg"
                )
                val textColor by animateColorAsState(
                    targetValue = when {
                        !enabled -> StudioPalette.InkDisabled
                        isSelected -> StudioPalette.InkPrimary
                        else -> StudioPalette.InkSecondary
                    },
                    animationSpec = tween(180),
                    label = "segText"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = pillHeight)
                        .then(
                            if (isSelected && enabled) Modifier.shadow(
                                elevation = 3.dp,
                                shape = innerShape,
                                ambientColor = StudioPalette.ShadowAmbient,
                                spotColor = StudioPalette.ShadowSpot
                            ) else Modifier
                        )
                        .clip(innerShape)
                        .background(pillBg)
                        .then(
                            if (isSelected) Modifier.border(
                                0.75.dp,
                                StudioPalette.GlassBorderBrush,
                                innerShape
                            ) else Modifier
                        )
                        .clickable(enabled = enabled) { onSelect(value) }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (leading != null) {
                            leading(value, isSelected)
                        }
                        Text(
                            text = title,
                            color = textColor,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp + 2.5f).sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (index < options.lastIndex) {
                    val showDivider = !isSelected && !nextSelected
                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .height(12.dp)
                            .background(if (showDivider) StudioPalette.HairlineStrong else Color.Transparent)
                    )
                }
            }
        }
    }
}

@Composable
internal fun StudioSheetDialog(
    onDismiss: () -> Unit,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    headerIcon: (@Composable () -> Unit)? = null,
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(26.dp)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 20.dp,
                        shape = shape,
                        ambientColor = Color(0x28121418),
                        spotColor = Color(0x34121418)
                    )
                    .clip(shape)
                    .background(StudioPalette.GlassCardStrong)
                    .border(BorderStroke(1.dp, StudioPalette.GlassBorderBrush), shape),
                color = Color.Transparent,
                shape = shape
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (headerIcon != null) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(StudioPalette.RecessedTrackSubtle)
                                    .border(0.75.dp, StudioPalette.Hairline, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                headerIcon()
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = title,
                                    color = StudioPalette.InkPrimary,
                                    fontSize = 16.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.2).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (badge != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(StudioPalette.CopperTint)
                                            .padding(horizontal = 7.dp, vertical = 1.5.dp)
                                    ) {
                                        Text(
                                            text = badge,
                                            color = StudioPalette.Copper,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            if (subtitle != null) {
                                Text(
                                    text = subtitle,
                                    color = StudioPalette.InkTertiary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(StudioPalette.RecessedTrackSubtle)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            CloseMiniIcon(color = StudioPalette.InkSecondary, sizeDp = 13)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.75.dp)
                            .background(StudioPalette.Hairline)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content
                    )

                    if (footer != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.75.dp)
                                .background(StudioPalette.Hairline)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(StudioPalette.BackgroundTop)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                            content = footer
                        )
                    }
                }
            }
        }
    }
}

// --- Film Swatch Palette Generator ---

internal fun lutFilmGradient(name: String): List<Color> {
    val lower = name.lowercase()
    return when {
        lower.contains("mono") || lower.contains("黑白") ->
            listOf(Color(0xFF282A30), Color(0xFF7B7E88), Color(0xFFD8D6D0))
        lower.contains("青橙") || lower.contains("teal") ->
            listOf(Color(0xFF3E848C), Color(0xFFD5B796), Color(0xFFD97248))
        lower.contains("warm") || lower.contains("暖") || lower.contains("日落") ->
            listOf(Color(0xFF7D6B5D), Color(0xFFE0A96D), Color(0xFFC96843))
        lower.contains("vintage") || lower.contains("复古") || lower.contains("胶片") || lower.contains("film") ->
            listOf(Color(0xFF5D766D), Color(0xFFD6C29F), Color(0xFF9E6B5B))
        lower.contains("arri") || lower.contains("cine") || lower.contains("709") || lower.contains("slog") ->
            listOf(Color(0xFF394E6B), Color(0xFF9EB4C8), Color(0xFFD8BF9D))
        lower.contains("elixir") ->
            listOf(Color(0xFF6B5B7B), Color(0xFFD8B094), Color(0xFF4F7A82))
        else -> {
            val presets = listOf(
                listOf(Color(0xFF4F7694), Color(0xFFD7B68C), Color(0xFF936153)),
                listOf(Color(0xFF5A7B6F), Color(0xFFD5C49E), Color(0xFF4B6174)),
                listOf(Color(0xFF83687B), Color(0xFFDDAE8A), Color(0xFF4E6B84)),
                listOf(Color(0xFF4C7D87), Color(0xFFCEBC98), Color(0xFFD27D57))
            )
            presets[abs(name.hashCode()) % presets.size]
        }
    }
}

// --- Bespoke Optical Vector Icons & Swatches ---

@Composable
internal fun PrismaticApertureMark(sizeDp: Int = 26) = AlphaApertureMark(sizeDp)

@Composable
internal fun AlphaApertureMark(sizeDp: Int = 26) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)

        // Outer Sony α caramel-copper mount signature ring
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    Color(0xFFE88652),
                    Color(0xFFD9632B),
                    Color(0xFFF3C6A6),
                    Color(0xFFD9632B),
                    Color(0xFFCC5823),
                    Color(0xFFE88652)
                ),
                center = c
            ),
            radius = r * 0.96f,
            center = c,
            style = Stroke(width = (sizeDp * 0.085f).coerceAtLeast(1.6f).dp.toPx())
        )

        // Inner pearlescent optical lens glass
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFF2EFE9), Color(0xFFD8D3C9)),
                center = Offset(c.x - r * 0.22f, c.y - r * 0.24f),
                radius = r * 1.15f
            ),
            radius = r * 0.80f,
            center = c
        )

        // 7 crisp graphite optical aperture blades
        val bladeStroke = (sizeDp * 0.044f).coerceAtLeast(1.0f).dp.toPx()
        val innerR = r * 0.30f
        val outerR = r * 0.76f
        for (i in 0 until 7) {
            val a1 = (i * (360.0 / 7.0) - 20.0) * PI / 180.0
            val a2 = (i * (360.0 / 7.0) + 34.0) * PI / 180.0
            val p1 = Offset(c.x + (innerR * cos(a1)).toFloat(), c.y + (innerR * sin(a1)).toFloat())
            val p2 = Offset(c.x + (outerR * cos(a2)).toFloat(), c.y + (outerR * sin(a2)).toFloat())
            drawLine(
                color = Color(0xFF2B2E36).copy(alpha = 0.62f),
                start = p1,
                end = p2,
                strokeWidth = bladeStroke,
                cap = StrokeCap.Round
            )
        }

        // Luminous circular inner aperture
        drawCircle(color = Color(0xFFFFFFFF), radius = innerR * 0.92f, center = c)
        drawCircle(
            color = StudioPalette.Copper.copy(alpha = 0.38f),
            radius = innerR * 0.92f,
            center = c,
            style = Stroke(width = bladeStroke * 0.85f)
        )

        // Studio specular catchlight
        drawCircle(
            color = Color(0xE0FFFFFF),
            radius = r * 0.14f,
            center = Offset(c.x - r * 0.32f, c.y - r * 0.34f)
        )
    }
}

@Composable
internal fun TabColorIcon(color: Color, sizeDp: Int = 16) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.35.dp.toPx()
        drawCircle(color, radius = w * 0.21f, center = Offset(w * 0.50f, h * 0.35f), style = Stroke(stroke))
        drawCircle(color, radius = w * 0.21f, center = Offset(w * 0.35f, h * 0.63f), style = Stroke(stroke))
        drawCircle(color, radius = w * 0.21f, center = Offset(w * 0.65f, h * 0.63f), style = Stroke(stroke))
    }
}

@Composable
internal fun TabToneIcon(color: Color, sizeDp: Int = 16) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.38f
        drawCircle(color, radius = r, center = c, style = Stroke(1.35.dp.toPx()))
        drawArc(
            color = color,
            startAngle = 90f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(c.x - r, c.y - r),
            size = Size(r * 2f, r * 2f)
        )
    }
}

@Composable
internal fun TabWbIcon(color: Color, sizeDp: Int = 16) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val stroke = 1.3.dp.toPx()
        val r = size.minDimension * 0.22f
        drawCircle(color, radius = r, center = c, style = Stroke(stroke))
        val rIn = size.minDimension * 0.34f
        val rOut = size.minDimension * 0.45f
        for (i in 0 until 8) {
            val a = i * 45.0 * PI / 180.0
            drawLine(
                color = color,
                start = Offset(c.x + (rIn * cos(a)).toFloat(), c.y + (rIn * sin(a)).toFloat()),
                end = Offset(c.x + (rOut * cos(a)).toFloat(), c.y + (rOut * sin(a)).toFloat()),
                strokeWidth = stroke * 0.9f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun TabExportIcon(color: Color, sizeDp: Int = 16) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.35.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.14f, h * 0.22f),
            size = Size(w * 0.72f, h * 0.62f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = Stroke(stroke)
        )
        drawLine(color, Offset(w * 0.50f, h * 0.58f), Offset(w * 0.50f, h * 0.10f), stroke, StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.34f, h * 0.26f)
            lineTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.66f, h * 0.26f)
        }
        drawPath(arrow, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun LutPaletteSwatch(seed: String, sizeDp: Int = 14) {
    val colors = remember(seed) {
        if (seed.isBlank()) listOf(StudioPalette.InkDisabled, StudioPalette.RecessedTrack, StudioPalette.InkDisabled)
        else lutFilmGradient(seed)
    }
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawArc(color = colors[0], startAngle = -90f, sweepAngle = 120f, useCenter = true, topLeft = Offset.Zero, size = size)
        drawArc(color = colors[1], startAngle = 30f, sweepAngle = 120f, useCenter = true, topLeft = Offset.Zero, size = size)
        drawArc(color = colors[2], startAngle = 150f, sweepAngle = 120f, useCenter = true, topLeft = Offset.Zero, size = size)
        drawCircle(color = Color.White.copy(alpha = 0.75f), radius = r - 0.5.dp.toPx(), center = c, style = Stroke(width = 1.dp.toPx()))
    }
}

@Composable
internal fun StarVectorIcon(filled: Boolean, color: Color, sizeDp: Int = 16) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val outerR = size.minDimension * 0.44f
        val innerR = outerR * 0.44f
        val path = Path()
        for (i in 0 until 10) {
            val angle = (-90.0 + i * 36.0) * PI / 180.0
            val rad = if (i % 2 == 0) outerR else innerR
            val x = c.x + (rad * cos(angle)).toFloat()
            val y = c.y + (rad * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        if (filled) {
            drawPath(path, color = color)
        } else {
            drawPath(path, color = color, style = Stroke(width = 1.35.dp.toPx(), join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun SearchLensIcon(color: Color, sizeDp: Int = 14) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val stroke = 1.4.dp.toPx()
        val r = size.minDimension * 0.29f
        val c = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(color = color, radius = r, center = c, style = Stroke(width = stroke))
        drawLine(
            color = color,
            start = Offset(c.x + r * 0.72f, c.y + r * 0.72f),
            end = Offset(size.width * 0.86f, size.height * 0.86f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun CloseMiniIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val stroke = 1.5.dp.toPx()
        val p1 = size.width * 0.24f
        val p2 = size.width * 0.76f
        drawLine(color, Offset(p1, p1), Offset(p2, p2), stroke, StrokeCap.Round)
        drawLine(color, Offset(p2, p1), Offset(p1, p2), stroke, StrokeCap.Round)
    }
}

@Composable
internal fun SplitCompareIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.25.dp.toPx()
        drawRoundRect(
            color = color.copy(alpha = 0.24f),
            topLeft = Offset(w * 0.10f, h * 0.18f),
            size = Size(w * 0.40f, h * 0.64f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.10f, h * 0.18f),
            size = Size(w * 0.80f, h * 0.64f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = Stroke(width = stroke)
        )
        drawLine(color, Offset(w * 0.50f, h * 0.08f), Offset(w * 0.50f, h * 0.92f), stroke * 1.1f, StrokeCap.Round)
    }
}

@Composable
internal fun StrengthIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.3.dp.toPx()
        drawCircle(color, radius = w * 0.29f, center = Offset(w * 0.42f, h * 0.52f), style = Stroke(stroke))
        drawCircle(color, radius = w * 0.29f, center = Offset(w * 0.60f, h * 0.52f), style = Stroke(stroke))
    }
}

@Composable
internal fun ExposureSunIcon(color: Color, sizeDp: Int = 13) = TabWbIcon(color, sizeDp)

@Composable
internal fun ContrastDiscIcon(color: Color, sizeDp: Int = 13) = TabToneIcon(color, sizeDp)

@Composable
internal fun SaturationPrismIcon(color: Color, sizeDp: Int = 13) = TabColorIcon(color, sizeDp)

@Composable
internal fun VibranceSparkIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val stroke = 1.25.dp.toPx()
        drawCircle(color, radius = size.minDimension * 0.36f, center = c, style = Stroke(stroke))
        val d = size.minDimension * 0.19f
        drawLine(color, Offset(c.x - d, c.y), Offset(c.x + d, c.y), stroke * 0.9f, StrokeCap.Round)
        drawLine(color, Offset(c.x, c.y - d), Offset(c.x, c.y + d), stroke * 0.9f, StrokeCap.Round)
    }
}

@Composable
internal fun ColorDensityIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.25.dp.toPx()
        val drop = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            cubicTo(w * 0.78f, h * 0.46f, w * 0.80f, h * 0.78f, w * 0.50f, h * 0.86f)
            cubicTo(w * 0.20f, h * 0.78f, w * 0.22f, h * 0.46f, w * 0.50f, h * 0.14f)
            close()
        }
        drawPath(drop, color = color, style = Stroke(stroke, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.32f, h * 0.62f), Offset(w * 0.68f, h * 0.62f), stroke * 0.95f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.38f, h * 0.74f), Offset(w * 0.62f, h * 0.74f), stroke * 0.95f, StrokeCap.Round)
    }
}

@Composable
internal fun TemperatureIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.3.dp.toPx()
        drawLine(color, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.66f), stroke, StrokeCap.Round)
        drawCircle(color, radius = w * 0.18f, center = Offset(w * 0.50f, h * 0.74f), style = Stroke(stroke))
        drawLine(color, Offset(w * 0.66f, h * 0.30f), Offset(w * 0.80f, h * 0.30f), stroke * 0.85f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.66f, h * 0.46f), Offset(w * 0.76f, h * 0.46f), stroke * 0.85f, StrokeCap.Round)
    }
}

@Composable
internal fun TintDropletIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            cubicTo(w * 0.76f, h * 0.44f, w * 0.80f, h * 0.76f, w * 0.50f, h * 0.86f)
            cubicTo(w * 0.20f, h * 0.76f, w * 0.24f, h * 0.44f, w * 0.50f, h * 0.14f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = 1.3.dp.toPx(), join = StrokeJoin.Round))
    }
}

@Composable
internal fun UndoIcon(color: Color, sizeDp: Int = 14) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.45.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.38f, h * 0.22f)
            lineTo(w * 0.16f, h * 0.42f)
            lineTo(w * 0.38f, h * 0.62f)
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val curve = Path().apply {
            moveTo(w * 0.20f, h * 0.42f)
            lineTo(w * 0.62f, h * 0.42f)
            cubicTo(w * 0.84f, h * 0.42f, w * 0.86f, h * 0.78f, w * 0.58f, h * 0.78f)
            lineTo(w * 0.42f, h * 0.78f)
        }
        drawPath(curve, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun RedoIcon(color: Color, sizeDp: Int = 14) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.45.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.62f, h * 0.22f)
            lineTo(w * 0.84f, h * 0.42f)
            lineTo(w * 0.62f, h * 0.62f)
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val curve = Path().apply {
            moveTo(w * 0.80f, h * 0.42f)
            lineTo(w * 0.38f, h * 0.42f)
            cubicTo(w * 0.16f, h * 0.42f, w * 0.14f, h * 0.78f, w * 0.42f, h * 0.78f)
            lineTo(w * 0.58f, h * 0.78f)
        }
        drawPath(curve, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun SparklePresetIcon(color: Color, sizeDp: Int = 14) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.35.dp.toPx()
        val mainStar = Path().apply {
            moveTo(w * 0.46f, h * 0.14f)
            quadraticBezierTo(w * 0.48f, h * 0.46f, w * 0.80f, h * 0.48f)
            quadraticBezierTo(w * 0.48f, h * 0.50f, w * 0.46f, h * 0.82f)
            quadraticBezierTo(w * 0.44f, h * 0.50f, w * 0.12f, h * 0.48f)
            quadraticBezierTo(w * 0.44f, h * 0.46f, w * 0.46f, h * 0.14f)
            close()
        }
        drawPath(mainStar, color, style = Stroke(stroke, join = StrokeJoin.Round))
        val miniX = w * 0.80f
        val miniY = h * 0.22f
        val d = w * 0.09f
        drawLine(color, Offset(miniX - d, miniY), Offset(miniX + d, miniY), stroke * 0.9f, StrokeCap.Round)
        drawLine(color, Offset(miniX, miniY - d), Offset(miniX, miniY + d), stroke * 0.9f, StrokeCap.Round)
    }
}

@Composable
internal fun FolderSlidersIcon(color: Color, sizeDp: Int = 14) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.35.dp.toPx()
        val folder = Path().apply {
            moveTo(w * 0.12f, h * 0.28f)
            lineTo(w * 0.12f, h * 0.78f)
            quadraticBezierTo(w * 0.12f, h * 0.86f, w * 0.20f, h * 0.86f)
            lineTo(w * 0.80f, h * 0.86f)
            quadraticBezierTo(w * 0.88f, h * 0.86f, w * 0.88f, h * 0.78f)
            lineTo(w * 0.88f, h * 0.36f)
            quadraticBezierTo(w * 0.88f, h * 0.28f, w * 0.80f, h * 0.28f)
            lineTo(w * 0.48f, h * 0.28f)
            lineTo(w * 0.40f, h * 0.18f)
            lineTo(w * 0.20f, h * 0.18f)
            quadraticBezierTo(w * 0.12f, h * 0.18f, w * 0.12f, h * 0.28f)
            close()
        }
        drawPath(folder, color, style = Stroke(stroke, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.30f, h * 0.50f), Offset(w * 0.70f, h * 0.50f), stroke * 0.85f, StrokeCap.Round)
        drawCircle(color, radius = w * 0.055f, center = Offset(w * 0.44f, h * 0.50f))
        drawLine(color, Offset(w * 0.30f, h * 0.68f), Offset(w * 0.70f, h * 0.68f), stroke * 0.85f, StrokeCap.Round)
        drawCircle(color, radius = w * 0.055f, center = Offset(w * 0.60f, h * 0.68f))
    }
}

@Composable
internal fun SplitHandleIcon(color: Color, sizeDp: Int = 15) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        val left = Path().apply {
            moveTo(w * 0.38f, h * 0.28f)
            lineTo(w * 0.16f, h * 0.50f)
            lineTo(w * 0.38f, h * 0.72f)
        }
        val right = Path().apply {
            moveTo(w * 0.62f, h * 0.28f)
            lineTo(w * 0.84f, h * 0.50f)
            lineTo(w * 0.62f, h * 0.72f)
        }
        drawPath(left, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(right, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun TabMaskIcon(color: Color, sizeDp: Int = 14) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.3.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.14f, h * 0.16f),
            size = Size(w * 0.72f, h * 0.68f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = Stroke(stroke)
        )
        drawCircle(color = color, radius = w * 0.18f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(stroke))
    }
}

@Composable
internal fun HighlightsIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.25.dp.toPx()
        drawCircle(color, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(stroke))
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(w * 0.24f, h * 0.24f),
            size = Size(w * 0.52f, h * 0.52f)
        )
    }
}

@Composable
internal fun ShadowsIcon(color: Color, sizeDp: Int = 13) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.25.dp.toPx()
        drawCircle(color, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(stroke))
        drawArc(
            color = color,
            startAngle = 90f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(w * 0.24f, h * 0.24f),
            size = Size(w * 0.52f, h * 0.52f)
        )
    }
}

@Composable
internal fun TabFilmIcon(color: Color, sizeDp: Int = 12) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.2.dp.toPx()
        // Outer soft halo ring + inner starlight dot
        drawCircle(
            color = color.copy(alpha = 0.55f),
            radius = w * 0.39f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(stroke * 0.85f)
        )
        drawCircle(
            color = color,
            radius = w * 0.17f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(stroke)
        )
        drawCircle(
            color = color,
            radius = w * 0.06f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
    }
}

