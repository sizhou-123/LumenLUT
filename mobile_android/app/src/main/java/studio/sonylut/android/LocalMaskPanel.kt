package studio.sonylut.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun LocalMaskWorkbenchCard(
    state: EditorState,
    onAnalyzeScene: () -> Unit,
    onAddMask: (MaskKind) -> Unit,
    onSelectMask: (String) -> Unit,
    onUpdateMask: (MaskLayerState, String?, Boolean) -> Unit,
    onRemoveMask: (String) -> Unit,
    onToggleMaskOverlay: (Boolean) -> Unit,
    onPreview: () -> Unit,
    onPipelineVersion: (Int) -> Unit,
    onToggleParamHidden: (String) -> Unit = {}
) {
    val enabled = !state.busy && state.photoName != null
    val v2Active = state.pipelineVersion == 2
    val selected = state.masks.firstOrNull { it.id == state.selectedMaskId } ?: state.masks.firstOrNull()
    var selectedField by remember { mutableStateOf(ParamKeys.MASK_EXPOSURE) }
    val hidden = state.hiddenParams

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPalette.WorkbenchBg),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Row 1: Compact single-line action strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1.25f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 28.dp)
                        .clip(CircleShape)
                        .background(if (enabled) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                        .border(0.75.dp, if (enabled) StudioPalette.CopperBorder else StudioPalette.Hairline, CircleShape)
                        .clickable(enabled = enabled, onClick = onAnalyzeScene)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    SparklePresetIcon(
                        color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                        sizeDp = 12
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (state.analyzingScene) "识别中…" else "智能分区",
                        color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            CompactActionChip(
                label = "+ 线性",
                enabled = enabled && state.masks.size < 8,
                onClick = { onAddMask(MaskKind.LINEAR_GRADIENT) }
            )
            CompactActionChip(
                label = "+ 径向",
                enabled = enabled && state.masks.size < 8,
                onClick = { onAddMask(MaskKind.RADIAL_GRADIENT) }
            )
            CompactActionChip(
                label = if (state.showMaskOverlay) "显区开" else "显区",
                enabled = enabled && v2Active && selected != null,
                emphasized = state.showMaskOverlay,
                leading = {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (state.showMaskOverlay) StudioPalette.Copper else StudioPalette.InkTertiary)
                    )
                },
                onClick = { onToggleMaskOverlay(!state.showMaskOverlay) }
            )
        }

        if (!v2Active) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.RecessedTrackSubtle,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.75.dp, StudioPalette.Hairline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "智能分区与局部蒙版仅在 v2 进阶引擎可用。",
                        modifier = Modifier.weight(1f),
                        color = StudioPalette.InkSecondary,
                        fontSize = 10.5.sp
                    )
                    PorcelainPillButton(
                        onClick = { onPipelineVersion(2) },
                        enabled = !state.busy,
                        emphasized = true,
                        modifier = Modifier.heightIn(min = 24.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "切至 v2",
                            color = if (!state.busy) StudioPalette.Copper else StudioPalette.InkDisabled,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (state.masks.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.RecessedTrackSubtle,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.75.dp, StudioPalette.Hairline)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = if (state.photoName == null) "请先在顶部选择照片" else "尚未创建局部蒙版",
                        color = StudioPalette.InkPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "点击「智能分区」自动识别天空、主体、肤色与植被；也可添加线性或径向渐变独立调色。",
                        color = StudioPalette.InkSecondary,
                        fontSize = 10.5.sp,
                        lineHeight = 14.5.sp
                    )
                }
            }
        } else if (selected != null) {
            val layerEnabled = state.canRender && !state.busy && v2Active
            val controlsActive = layerEnabled && selected.enabled
            val maskId = selected.id

            // Row 2: Horizontal mask chips + compact quick actions for the active mask
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.masks.forEach { layer ->
                        val isSel = layer.id == selected.id
                        val chipShape = CircleShape
                        Row(
                            modifier = Modifier
                                .height(26.dp)
                                .clip(chipShape)
                                .background(if (isSel) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                                .border(
                                    width = if (isSel) 1.2.dp else 0.75.dp,
                                    color = if (isSel) StudioPalette.Copper else StudioPalette.Hairline,
                                    shape = chipShape
                                )
                                .clickable(enabled = !state.busy) { onSelectMask(layer.id) }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            !layer.enabled -> StudioPalette.InkDisabled
                                            isSel -> StudioPalette.Copper
                                            else -> StudioPalette.StatusEmerald
                                        }
                                    )
                            )
                            Text(
                                text = if (layer.coverage != null) {
                                    "${layer.name} ${(layer.coverage * 100f).roundToInt()}%"
                                } else {
                                    layer.name
                                },
                                color = if (isSel) StudioPalette.Copper else StudioPalette.InkPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
                CompactActionChip(
                    label = if (selected.inverted) "已反转" else "反转",
                    enabled = layerEnabled,
                    emphasized = selected.inverted,
                    onClick = { onUpdateMask(selected.copy(inverted = !selected.inverted), null, false) }
                )
                CompactActionChip(
                    label = "重置",
                    enabled = layerEnabled,
                    color = if (layerEnabled) StudioPalette.InkSecondary else StudioPalette.InkDisabled,
                    onClick = { onUpdateMask(selected.resetGrading(), "mask_reset", false) }
                )
                CompactActionChip(
                    label = "移除",
                    enabled = !state.busy,
                    color = if (!state.busy) StudioPalette.StatusRose else StudioPalette.InkDisabled,
                    onClick = { onRemoveMask(maskId) }
                )
                Box(
                    modifier = Modifier.size(width = 40.dp, height = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Switch(
                        checked = selected.enabled,
                        onCheckedChange = { checked ->
                            onUpdateMask(selected.copy(enabled = checked), null, false)
                        },
                        enabled = layerEnabled,
                        modifier = Modifier.graphicsLayer { scaleX = 0.78f; scaleY = 0.78f },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = StudioPalette.Copper,
                            checkedBorderColor = StudioPalette.Copper,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = StudioPalette.RecessedTrack,
                            uncheckedBorderColor = StudioPalette.HairlineStrong
                        )
                    )
                }
            }

            // Build GradingParamSpec list (high-frequency grading params first, then mask geometry)
            val params = buildList {
                fun mk(field: String) = ParamKeys.maskKey(maskId, field)

                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_EXPOSURE),
                        label = "局部曝光",
                        shortLabel = "曝光",
                        valueLabel = String.format(Locale.CHINA, "%+.1f EV", selected.exposure),
                        compactValue = String.format(Locale.CHINA, "%+.1f", selected.exposure),
                        value = selected.exposure,
                        range = -4f..4f,
                        defaultValue = 0f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_EXPOSURE) in hidden,
                        style = SliderStyle.EXPOSURE,
                        onChange = { onUpdateMask(selected.copy(exposure = it), "mask_ev_$maskId", true) },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_EXPOSURE)) },
                        icon = { tint -> ExposureSunIcon(color = tint, sizeDp = 12) }
                    )
                )
                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_CONTRAST),
                        label = "局部对比度",
                        shortLabel = "对比度",
                        valueLabel = "${(selected.contrast * 100).roundToInt()}%",
                        value = selected.contrast,
                        range = 0.5f..1.5f,
                        defaultValue = 1f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_CONTRAST) in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onUpdateMask(selected.copy(contrast = it), "mask_con_$maskId", true) },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_CONTRAST)) },
                        icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 12) }
                    )
                )
                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_SATURATION),
                        label = "局部饱和度",
                        shortLabel = "饱和度",
                        valueLabel = "${(selected.saturation * 100).roundToInt()}%",
                        value = selected.saturation,
                        range = 0f..2f,
                        defaultValue = 1f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_SATURATION) in hidden,
                        style = SliderStyle.SATURATION,
                        onChange = { onUpdateMask(selected.copy(saturation = it), "mask_sat_$maskId", true) },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_SATURATION)) },
                        icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 12) }
                    )
                )
                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_HIGHLIGHTS),
                        label = "局部高光",
                        shortLabel = "高光",
                        valueLabel = String.format(Locale.CHINA, "%+.0f%%", selected.highlights * 100f),
                        value = selected.highlights,
                        range = -1f..1f,
                        defaultValue = 0f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_HIGHLIGHTS) in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onUpdateMask(selected.copy(highlights = it), "mask_hi_$maskId", true) },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_HIGHLIGHTS)) },
                        icon = { tint -> HighlightsIcon(color = tint, sizeDp = 12) }
                    )
                )
                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_SHADOWS),
                        label = "局部阴影",
                        shortLabel = "阴影",
                        valueLabel = String.format(Locale.CHINA, "%+.0f%%", selected.shadows * 100f),
                        value = selected.shadows,
                        range = -1f..1f,
                        defaultValue = 0f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_SHADOWS) in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onUpdateMask(selected.copy(shadows = it), "mask_sh_$maskId", true) },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_SHADOWS)) },
                        icon = { tint -> ShadowsIcon(color = tint, sizeDp = 12) }
                    )
                )
                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_TEMPERATURE),
                        label = "局部冷暖",
                        shortLabel = "冷暖",
                        valueLabel = String.format(Locale.CHINA, "%+.0f", selected.temperature),
                        value = selected.temperature,
                        range = -100f..100f,
                        defaultValue = 0f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_TEMPERATURE) in hidden,
                        style = SliderStyle.TEMPERATURE,
                        onChange = { onUpdateMask(selected.copy(temperature = it), "mask_temp_$maskId", true) },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_TEMPERATURE)) },
                        icon = { tint -> TemperatureIcon(color = tint, sizeDp = 12) }
                    )
                )
                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_TINT),
                        label = "局部色调",
                        shortLabel = "色调",
                        valueLabel = String.format(Locale.CHINA, "%+.0f", selected.tint),
                        value = selected.tint,
                        range = -100f..100f,
                        defaultValue = 0f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_TINT) in hidden,
                        style = SliderStyle.TINT,
                        onChange = { onUpdateMask(selected.copy(tint = it), "mask_tint_$maskId", true) },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_TINT)) },
                        icon = { tint -> TintDropletIcon(color = tint, sizeDp = 12) }
                    )
                )
                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_OPACITY),
                        label = "蒙版强度",
                        shortLabel = "强度",
                        valueLabel = "${(selected.opacity * 100).roundToInt()}%",
                        value = selected.opacity,
                        range = 0f..1f,
                        defaultValue = 1f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_OPACITY) in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onUpdateMask(selected.copy(opacity = it), "mask_opacity_$maskId", true) },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_OPACITY)) },
                        icon = { tint -> StrengthIcon(color = tint, sizeDp = 12) }
                    )
                )
                add(
                    GradingParamSpec(
                        key = mk(ParamKeys.MASK_FEATHER),
                        label = if (selected.kind.isAuto) "边缘柔和" else if (selected.kind == MaskKind.LINEAR_GRADIENT) "渐变羽化" else "椭圆半径 / 羽化",
                        shortLabel = if (selected.kind.isAuto) "边缘" else if (selected.kind == MaskKind.LINEAR_GRADIENT) "羽化" else "半径",
                        valueLabel = "${(selected.feather * 100).roundToInt()}%",
                        value = selected.feather,
                        range = 0.05f..1f,
                        defaultValue = 0.35f,
                        enabled = controlsActive,
                        hidden = mk(ParamKeys.MASK_FEATHER) in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { f ->
                            val updated = if (selected.kind == MaskKind.RADIAL_GRADIENT) {
                                val rad = (0.14f + f * 0.36f).coerceIn(0.10f, 0.50f)
                                val nx1 = if (selected.x0 + rad <= 1f) selected.x0 + rad else (selected.x0 - rad).coerceAtLeast(0f)
                                val ny1 = if (selected.y0 + rad <= 1f) selected.y0 + rad else (selected.y0 - rad).coerceAtLeast(0f)
                                selected.copy(feather = f, x1 = nx1, y1 = ny1)
                            } else {
                                selected.copy(feather = f)
                            }
                            onUpdateMask(updated, "mask_feather_$maskId", true)
                        },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_FEATHER)) }
                    )
                )
                if (selected.kind == MaskKind.LINEAR_GRADIENT) {
                    val midX = (selected.x0 + selected.x1) * 0.5f
                    val midY = (selected.y0 + selected.y1) * 0.5f
                    val gdx = selected.x1 - selected.x0
                    val gdy = selected.y1 - selected.y0
                    val halfLen = (hypot(gdx, gdy) * 0.5f).coerceIn(0.15f, 0.48f)
                    val angleDeg = (atan2(gdy, gdx) * (180.0 / PI)).toFloat()
                    val horizontalDominant = abs(gdx) > abs(gdy)
                    val centerVal = if (horizontalDominant) midX else midY
                    add(
                        GradingParamSpec(
                            key = mk(ParamKeys.MASK_ANGLE),
                            label = "渐变方向",
                            shortLabel = "方向",
                            valueLabel = "${angleDeg.roundToInt()}°",
                            value = angleDeg,
                            range = -180f..180f,
                            defaultValue = 90f,
                            enabled = controlsActive,
                            hidden = mk(ParamKeys.MASK_ANGLE) in hidden,
                            style = SliderStyle.STANDARD,
                            onChange = { deg ->
                                val rad = deg * (PI / 180.0)
                                val dx = (cos(rad) * halfLen).toFloat()
                                val dy = (sin(rad) * halfLen).toFloat()
                                val updated = selected.copy(
                                    x0 = (midX - dx).coerceIn(0f, 1f),
                                    y0 = (midY - dy).coerceIn(0f, 1f),
                                    x1 = (midX + dx).coerceIn(0f, 1f),
                                    y1 = (midY + dy).coerceIn(0f, 1f)
                                )
                                onUpdateMask(updated, "mask_angle_$maskId", true)
                            },
                            onFinish = onPreview,
                            onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_ANGLE)) }
                        )
                    )
                    add(
                        GradingParamSpec(
                            key = mk(ParamKeys.MASK_POS),
                            label = "中心位置",
                            shortLabel = "位置",
                            valueLabel = "${(centerVal * 100).roundToInt()}%",
                            value = centerVal,
                            range = 0.1f..0.9f,
                            defaultValue = if (horizontalDominant) 0.5f else 0.435f,
                            enabled = controlsActive,
                            hidden = mk(ParamKeys.MASK_POS) in hidden,
                            style = SliderStyle.STANDARD,
                            onChange = { nextPos ->
                                val updated = if (horizontalDominant) {
                                    val minShift = maxOf(-selected.x0, -selected.x1)
                                    val maxShift = minOf(1f - selected.x0, 1f - selected.x1)
                                    val shiftX = (nextPos - midX).coerceIn(minShift, maxShift)
                                    selected.copy(x0 = selected.x0 + shiftX, x1 = selected.x1 + shiftX)
                                } else {
                                    val minShift = maxOf(-selected.y0, -selected.y1)
                                    val maxShift = minOf(1f - selected.y0, 1f - selected.y1)
                                    val shiftY = (nextPos - midY).coerceIn(minShift, maxShift)
                                    selected.copy(y0 = selected.y0 + shiftY, y1 = selected.y1 + shiftY)
                                }
                                onUpdateMask(updated, "mask_pos_$maskId", true)
                            },
                            onFinish = onPreview,
                            onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_POS)) }
                        )
                    )
                } else if (selected.kind == MaskKind.RADIAL_GRADIENT) {
                    val rx = abs(selected.x1 - selected.x0).coerceIn(0.10f, 0.50f)
                    val ry = abs(selected.y1 - selected.y0).coerceIn(0.10f, 0.50f)
                    add(
                        GradingParamSpec(
                            key = mk(ParamKeys.MASK_POS_X),
                            label = "水平中心 (X)",
                            shortLabel = "中心X",
                            valueLabel = "${(selected.x0 * 100).roundToInt()}%",
                            value = selected.x0,
                            range = 0.05f..0.95f,
                            defaultValue = 0.5f,
                            enabled = controlsActive,
                            hidden = mk(ParamKeys.MASK_POS_X) in hidden,
                            style = SliderStyle.STANDARD,
                            onChange = { nx ->
                                val nx1 = if (nx + rx <= 1f) nx + rx else (nx - rx).coerceAtLeast(0f)
                                onUpdateMask(selected.copy(x0 = nx, x1 = nx1), "mask_posx_$maskId", true)
                            },
                            onFinish = onPreview,
                            onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_POS_X)) }
                        )
                    )
                    add(
                        GradingParamSpec(
                            key = mk(ParamKeys.MASK_POS_Y),
                            label = "纵向中心 (Y)",
                            shortLabel = "中心Y",
                            valueLabel = "${(selected.y0 * 100).roundToInt()}%",
                            value = selected.y0,
                            range = 0.05f..0.95f,
                            defaultValue = 0.5f,
                            enabled = controlsActive,
                            hidden = mk(ParamKeys.MASK_POS_Y) in hidden,
                            style = SliderStyle.STANDARD,
                            onChange = { ny ->
                                val ny1 = if (ny + ry <= 1f) ny + ry else (ny - ry).coerceAtLeast(0f)
                                onUpdateMask(selected.copy(y0 = ny, y1 = ny1), "mask_posy_$maskId", true)
                            },
                            onFinish = onPreview,
                            onToggleHidden = { onToggleParamHidden(mk(ParamKeys.MASK_POS_Y)) }
                        )
                    )
                }
            }

            val selectedKey = ParamKeys.maskKey(maskId, selectedField)
            FocusedGradingDeck(
                params = params,
                selectedKey = selectedKey,
                onSelect = { fullKey ->
                    selectedField = fullKey.substringAfterLast('.')
                }
            )
        }
    }
}
