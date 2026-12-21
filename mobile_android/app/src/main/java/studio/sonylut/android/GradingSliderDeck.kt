package studio.sonylut.android

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

internal data class GradingParamSpec(
    val key: String,
    val label: String,
    val shortLabel: String = label,
    val valueLabel: String,
    val compactValue: String = valueLabel,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val defaultValue: Float,
    val enabled: Boolean,
    val hidden: Boolean,
    val style: SliderStyle = SliderStyle.STANDARD,
    val onChange: (Float) -> Unit,
    val onFinish: () -> Unit,
    val onToggleHidden: () -> Unit,
    val icon: (@Composable (Color) -> Unit)? = null
) {
    val modified: Boolean
        get() {
            val span = (range.endInclusive - range.start).coerceAtLeast(1e-5f)
            return abs(value - defaultValue) > span * 0.005f
        }
}

@Composable
internal fun VisibilityEyeIcon(
    hidden: Boolean,
    color: Color,
    sizeDp: Int = 14
) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = (sizeDp * 0.095f).coerceAtLeast(1.15f).dp.toPx()
        val eye = Path().apply {
            moveTo(w * 0.08f, h * 0.50f)
            quadraticBezierTo(w * 0.50f, h * 0.08f, w * 0.92f, h * 0.50f)
            quadraticBezierTo(w * 0.50f, h * 0.92f, w * 0.08f, h * 0.50f)
            close()
        }
        drawPath(
            path = eye,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        if (hidden) {
            drawLine(
                color = color,
                start = Offset(w * 0.16f, h * 0.84f),
                end = Offset(w * 0.84f, h * 0.16f),
                strokeWidth = stroke * 1.1f,
                cap = StrokeCap.Round
            )
        } else {
            drawCircle(
                color = color,
                radius = w * 0.145f,
                center = Offset(w * 0.50f, h * 0.50f)
            )
        }
    }
}

@Composable
internal fun ParameterEyeToggleButton(
    label: String,
    hidden: Boolean,
    enabled: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val actionDesc = if (hidden) "显示$label" else "隐藏$label"
    val iconColor by animateColorAsState(
        targetValue = when {
            !enabled && !hidden -> StudioPalette.InkDisabled
            !enabled && hidden -> StudioPalette.StatusRose.copy(alpha = 0.5f)
            hidden -> StudioPalette.StatusRose
            else -> StudioPalette.InkSecondary
        },
        animationSpec = tween(140),
        label = "eyeIconTint"
    )
    if (compact) {
        val bgColor by animateColorAsState(
            targetValue = if (hidden) StudioPalette.StatusRoseBg else Color.Transparent,
            animationSpec = tween(140),
            label = "eyeCompactBg"
        )
        Box(
            modifier = Modifier
                .heightIn(min = 20.dp)
                .widthIn(min = 20.dp)
                .clip(CircleShape)
                .background(bgColor)
                .semantics { contentDescription = actionDesc }
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 3.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            VisibilityEyeIcon(hidden = hidden, color = iconColor, sizeDp = 12)
        }
    } else {
        val bgColor by animateColorAsState(
            targetValue = when {
                hidden -> StudioPalette.StatusRoseBg
                !enabled -> Color.Transparent
                else -> StudioPalette.RecessedTrackSubtle
            },
            animationSpec = tween(140),
            label = "eyeHeaderBg"
        )
        val borderColor = when {
            hidden -> StudioPalette.StatusRose.copy(alpha = 0.45f)
            !enabled -> StudioPalette.Hairline
            else -> StudioPalette.HairlineStrong
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(bgColor)
                .border(0.75.dp, borderColor, RoundedCornerShape(7.dp))
                .semantics { contentDescription = actionDesc }
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            VisibilityEyeIcon(hidden = hidden, color = iconColor, sizeDp = 12)
        }
    }
}

@Composable
internal fun FocusedGradingDeck(
    params: List<GradingParamSpec>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (params.isEmpty()) return
    val active = params.firstOrNull { it.key == selectedKey } ?: params.first()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OpticalDialSlider(
            label = active.label,
            valueLabel = active.valueLabel,
            value = active.value,
            range = active.range,
            enabled = active.enabled,
            onChange = active.onChange,
            onFinish = active.onFinish,
            defaultValue = active.defaultValue,
            style = active.style,
            icon = active.icon,
            hidden = active.hidden,
            onToggleHidden = active.onToggleHidden,
            compact = true
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            params.forEach { spec ->
                GradingParamChip(
                    spec = spec,
                    selected = spec.key == active.key,
                    onSelect = { onSelect(spec.key) }
                )
            }
        }
    }
}

@Composable
private fun GradingParamChip(
    spec: GradingParamSpec,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val shape = RoundedCornerShape(11.dp)
    val bgColor = when {
        selected && spec.hidden -> StudioPalette.StatusRoseBg
        selected -> StudioPalette.CopperTint
        spec.hidden -> StudioPalette.RecessedTrack.copy(alpha = 0.85f)
        else -> StudioPalette.RecessedTrackSubtle
    }
    val borderColor = when {
        selected && spec.hidden -> StudioPalette.StatusRose.copy(alpha = 0.65f)
        selected -> StudioPalette.Copper
        spec.hidden -> StudioPalette.StatusRose.copy(alpha = 0.35f)
        spec.modified && spec.enabled -> StudioPalette.CopperBorder
        else -> StudioPalette.Hairline
    }
    val labelColor = when {
        !spec.enabled && !spec.hidden -> StudioPalette.InkDisabled
        spec.hidden -> StudioPalette.InkTertiary
        selected -> StudioPalette.Copper
        else -> StudioPalette.InkPrimary
    }
    val iconColor = when {
        !spec.enabled && !spec.hidden -> StudioPalette.InkDisabled
        spec.hidden -> StudioPalette.InkTertiary.copy(alpha = 0.65f)
        selected || spec.modified -> StudioPalette.Copper
        else -> StudioPalette.InkSecondary
    }
    val valueColor = when {
        !spec.enabled && !spec.hidden -> StudioPalette.InkDisabled
        spec.hidden -> StudioPalette.StatusRose.copy(alpha = 0.82f)
        spec.modified -> StudioPalette.Copper
        else -> StudioPalette.InkTertiary
    }

        Column(
            modifier = Modifier
                .widthIn(min = 72.dp)
                .clip(shape)
                .background(bgColor)
                .border(width = if (selected) 1.3.dp else 0.75.dp, color = borderColor, shape = shape)
                .clickable(onClick = onSelect)
                .padding(horizontal = 7.dp, vertical = 3.5.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (spec.icon != null) {
                spec.icon.invoke(iconColor)
            } else {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                spec.hidden -> StudioPalette.StatusRose.copy(alpha = 0.6f)
                                spec.modified && spec.enabled -> StudioPalette.Copper
                                else -> StudioPalette.InkDisabled.copy(alpha = 0.5f)
                            }
                        )
                )
            }
            if (spec.hidden || spec.modified) {
                Text(
                    text = spec.compactValue,
                    color = valueColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.alpha(if (spec.hidden) 0.78f else 1f),
                    style = TextStyle(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                        textDecoration = if (spec.hidden) TextDecoration.LineThrough else TextDecoration.None
                    )
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(StudioPalette.InkDisabled.copy(alpha = 0.38f))
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = spec.shortLabel,
                color = labelColor,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                textDecoration = if (spec.hidden) TextDecoration.LineThrough else TextDecoration.None
            )
            ParameterEyeToggleButton(
                label = spec.label,
                hidden = spec.hidden,
                enabled = spec.enabled,
                compact = true,
                onClick = spec.onToggleHidden
            )
        }
    }
}

@Composable
internal fun CompactActionChip(
    label: String,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    color: Color = when {
        !enabled -> StudioPalette.InkDisabled
        emphasized -> StudioPalette.Copper
        else -> StudioPalette.InkPrimary
    },
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val bg = when {
        !enabled -> StudioPalette.RecessedTrackSubtle
        emphasized -> StudioPalette.CopperTint
        else -> StudioPalette.RecessedTrackSubtle
    }
    val border = when {
        !enabled -> StudioPalette.Hairline
        emphasized -> StudioPalette.CopperBorder
        else -> StudioPalette.HairlineStrong
    }
    Row(
        modifier = Modifier
            .heightIn(min = 26.dp)
            .clip(CircleShape)
            .background(bg)
            .border(0.75.dp, border, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (leading != null) leading()
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}
