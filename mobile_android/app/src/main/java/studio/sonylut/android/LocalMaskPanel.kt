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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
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
    onPipelineVersion: (Int) -> Unit
) {
    val enabled = !state.busy && state.photoName != null
    val v2Active = state.pipelineVersion == 2
    val selected = state.masks.firstOrNull { it.id == state.selectedMaskId } ?: state.masks.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPalette.WorkbenchBg),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "智能场景分区与蒙版",
                    color = StudioPalette.InkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "按天空、主体、肤色、植被等自动划分并独立调色",
                    color = StudioPalette.InkTertiary,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            PorcelainPillButton(
                onClick = { onToggleMaskOverlay(!state.showMaskOverlay) },
                enabled = enabled && v2Active && selected != null,
                emphasized = state.showMaskOverlay,
                modifier = Modifier.heightIn(min = 30.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (state.showMaskOverlay) StudioPalette.Copper else StudioPalette.InkTertiary)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (state.showMaskOverlay) "显区开" else "显区",
                    color = when {
                        !enabled || !v2Active || selected == null -> StudioPalette.InkDisabled
                        state.showMaskOverlay -> StudioPalette.Copper
                        else -> StudioPalette.InkPrimary
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (!v2Active) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.RecessedTrackSubtle,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.75.dp, StudioPalette.Hairline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "智能分区与局部蒙版仅在 v2 进阶引擎可用。",
                        modifier = Modifier.weight(1f),
                        color = StudioPalette.InkSecondary,
                        fontSize = 11.sp
                    )
                    PorcelainPillButton(
                        onClick = { onPipelineVersion(2) },
                        enabled = !state.busy,
                        emphasized = true,
                        modifier = Modifier.heightIn(min = 28.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "切至 v2",
                            color = if (!state.busy) StudioPalette.Copper else StudioPalette.InkDisabled,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Action row: Auto Scene Partition + Linear + Radial
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PorcelainPillButton(
                onClick = onAnalyzeScene,
                enabled = enabled,
                emphasized = true,
                modifier = Modifier
                    .weight(1.35f)
                    .heightIn(min = 34.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                SparklePresetIcon(
                    color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                    sizeDp = 13
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (state.analyzingScene) "识别中…" else "智能分区",
                    color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            PorcelainPillButton(
                onClick = { onAddMask(MaskKind.LINEAR_GRADIENT) },
                enabled = enabled && state.masks.size < 8,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "+ 线性",
                    color = if (enabled && state.masks.size < 8) StudioPalette.InkPrimary else StudioPalette.InkDisabled,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
            PorcelainPillButton(
                onClick = { onAddMask(MaskKind.RADIAL_GRADIENT) },
                enabled = enabled && state.masks.size < 8,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "+ 径向",
                    color = if (enabled && state.masks.size < 8) StudioPalette.InkPrimary else StudioPalette.InkDisabled,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        if (state.masks.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.RecessedTrackSubtle,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.75.dp, StudioPalette.Hairline)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (state.photoName == null) "请先在顶部选择照片" else "尚未创建局部蒙版",
                        color = StudioPalette.InkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "点击「智能分区」自动识别照片里的天空、主体、肤色、植被与亮暗区域；也可手动添加线性或径向渐变对特定方位精细调色。",
                        color = StudioPalette.InkSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.5.sp
                    )
                }
            }
        } else {
            // Horizontal mask region selector chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                state.masks.forEach { layer ->
                    val isSel = layer.id == selected?.id
                    val chipShape = RoundedCornerShape(12.dp)
                    Row(
                        modifier = Modifier
                            .clip(chipShape)
                            .background(if (isSel) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                            .border(
                                width = if (isSel) 1.25.dp else 0.75.dp,
                                color = if (isSel) StudioPalette.Copper else StudioPalette.Hairline,
                                shape = chipShape
                            )
                            .clickable(enabled = !state.busy) { onSelectMask(layer.id) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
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
                                "${layer.name} · ${(layer.coverage * 100f).roundToInt()}%"
                            } else {
                                layer.name
                            },
                            color = if (isSel) StudioPalette.Copper else StudioPalette.InkPrimary,
                            fontSize = 11.sp,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            if (selected != null) {
                val layerEnabled = state.canRender && !state.busy && v2Active
                val controlsActive = layerEnabled && selected.enabled

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = StudioPalette.RecessedTrackSubtle.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(0.75.dp, StudioPalette.Hairline)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selected.name,
                                    color = StudioPalette.InkPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (selected.kind.isAuto) "智能场景选区（3通道彩色导向边缘贴合）" else "几何渐变蒙版",
                                    color = StudioPalette.InkTertiary,
                                    fontSize = 10.sp
                                )
                            }
                            PorcelainPillButton(
                                onClick = {
                                    onUpdateMask(selected.copy(inverted = !selected.inverted), null, false)
                                },
                                enabled = layerEnabled,
                                emphasized = selected.inverted,
                                modifier = Modifier.heightIn(min = 28.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (selected.inverted) "已反转" else "反转",
                                    color = if (selected.inverted) StudioPalette.Copper else StudioPalette.InkPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            PorcelainPillButton(
                                onClick = {
                                    onUpdateMask(selected.resetGrading(), null, false)
                                },
                                enabled = controlsActive,
                                modifier = Modifier.heightIn(min = 28.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("重置", color = StudioPalette.InkSecondary, fontSize = 10.5.sp)
                            }
                            PorcelainPillButton(
                                onClick = { onRemoveMask(selected.id) },
                                enabled = !state.busy,
                                modifier = Modifier.heightIn(min = 28.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("移除", color = StudioPalette.StatusRose, fontSize = 10.5.sp)
                            }
                            Switch(
                                checked = selected.enabled,
                                onCheckedChange = { checked ->
                                    onUpdateMask(selected.copy(enabled = checked), null, false)
                                },
                                enabled = layerEnabled,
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

                        OpticalDialSlider(
                            label = "蒙版强度",
                            valueLabel = "${(selected.opacity * 100).roundToInt()}%",
                            value = selected.opacity,
                            range = 0f..1f,
                            enabled = controlsActive,
                            onChange = { onUpdateMask(selected.copy(opacity = it), "mask_opacity_${selected.id}", true) },
                            onFinish = onPreview,
                            defaultValue = 1f,
                            style = SliderStyle.STANDARD
                        )

                        OpticalDialSlider(
                            label = if (selected.kind.isAuto) "边缘柔和" else if (selected.kind == MaskKind.LINEAR_GRADIENT) "渐变羽化" else "椭圆半径 / 羽化",
                            valueLabel = "${(selected.feather * 100).roundToInt()}%",
                            value = selected.feather,
                            range = 0.05f..1f,
                            enabled = controlsActive,
                            onChange = { f ->
                                val updated = if (selected.kind == MaskKind.RADIAL_GRADIENT) {
                                    val rad = (0.14f + f * 0.36f).coerceIn(0.10f, 0.50f)
                                    val nx1 = if (selected.x0 + rad <= 1f) selected.x0 + rad else (selected.x0 - rad).coerceAtLeast(0f)
                                    val ny1 = if (selected.y0 + rad <= 1f) selected.y0 + rad else (selected.y0 - rad).coerceAtLeast(0f)
                                    selected.copy(
                                        feather = f,
                                        x1 = nx1,
                                        y1 = ny1
                                    )
                                } else {
                                    selected.copy(feather = f)
                                }
                                onUpdateMask(updated, "mask_feather_${selected.id}", true)
                            },
                            onFinish = onPreview,
                            defaultValue = 0.35f,
                            style = SliderStyle.STANDARD
                        )

                        if (selected.kind == MaskKind.LINEAR_GRADIENT) {
                            val midX = (selected.x0 + selected.x1) * 0.5f
                            val midY = (selected.y0 + selected.y1) * 0.5f
                            val gdx = selected.x1 - selected.x0
                            val gdy = selected.y1 - selected.y0
                            val halfLen = (hypot(gdx, gdy) * 0.5f).coerceIn(0.15f, 0.48f)
                            val angleDeg = (atan2(gdy, gdx) * (180.0 / PI)).toFloat()
                            val horizontalDominant = kotlin.math.abs(gdx) > kotlin.math.abs(gdy)
                            val centerVal = if (horizontalDominant) midX else midY
                            OpticalDialSlider(
                                label = "渐变方向",
                                valueLabel = "${angleDeg.roundToInt()}°",
                                value = angleDeg,
                                range = -180f..180f,
                                enabled = controlsActive,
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
                                    onUpdateMask(updated, "mask_angle_${selected.id}", true)
                                },
                                onFinish = onPreview,
                                defaultValue = 90f,
                                style = SliderStyle.STANDARD
                            )
                            OpticalDialSlider(
                                label = "中心位置",
                                valueLabel = "${(centerVal * 100).roundToInt()}%",
                                value = centerVal,
                                range = 0.1f..0.9f,
                                enabled = controlsActive,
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
                                    onUpdateMask(updated, "mask_pos_${selected.id}", true)
                                },
                                onFinish = onPreview,
                                defaultValue = if (horizontalDominant) 0.5f else 0.435f,
                                style = SliderStyle.STANDARD
                            )
                        } else if (selected.kind == MaskKind.RADIAL_GRADIENT) {
                            val rx = kotlin.math.abs(selected.x1 - selected.x0).coerceIn(0.10f, 0.50f)
                            val ry = kotlin.math.abs(selected.y1 - selected.y0).coerceIn(0.10f, 0.50f)
                            OpticalDialSlider(
                                label = "水平中心 (X)",
                                valueLabel = "${(selected.x0 * 100).roundToInt()}%",
                                value = selected.x0,
                                range = 0.05f..0.95f,
                                enabled = controlsActive,
                                onChange = { nx ->
                                    val nx1 = if (nx + rx <= 1f) nx + rx else (nx - rx).coerceAtLeast(0f)
                                    onUpdateMask(selected.copy(x0 = nx, x1 = nx1), "mask_posx_${selected.id}", true)
                                },
                                onFinish = onPreview,
                                defaultValue = 0.5f,
                                style = SliderStyle.STANDARD
                            )
                            OpticalDialSlider(
                                label = "纵向中心 (Y)",
                                valueLabel = "${(selected.y0 * 100).roundToInt()}%",
                                value = selected.y0,
                                range = 0.05f..0.95f,
                                enabled = controlsActive,
                                onChange = { ny ->
                                    val ny1 = if (ny + ry <= 1f) ny + ry else (ny - ry).coerceAtLeast(0f)
                                    onUpdateMask(selected.copy(y0 = ny, y1 = ny1), "mask_posy_${selected.id}", true)
                                },
                                onFinish = onPreview,
                                defaultValue = 0.5f,
                                style = SliderStyle.STANDARD
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.75.dp)
                                .background(StudioPalette.Hairline)
                        )

                        OpticalDialSlider(
                            label = "局部曝光",
                            valueLabel = String.format(Locale.CHINA, "%+.1f EV", selected.exposure),
                            value = selected.exposure,
                            range = -4f..4f,
                            enabled = controlsActive,
                            onChange = { onUpdateMask(selected.copy(exposure = it), "mask_ev_${selected.id}", true) },
                            onFinish = onPreview,
                            defaultValue = 0f,
                            style = SliderStyle.EXPOSURE
                        )
                        OpticalDialSlider(
                            label = "局部对比度",
                            valueLabel = "${(selected.contrast * 100).roundToInt()}%",
                            value = selected.contrast,
                            range = 0.5f..1.5f,
                            enabled = controlsActive,
                            onChange = { onUpdateMask(selected.copy(contrast = it), "mask_con_${selected.id}", true) },
                            onFinish = onPreview,
                            defaultValue = 1f,
                            style = SliderStyle.STANDARD
                        )
                        OpticalDialSlider(
                            label = "局部饱和度",
                            valueLabel = "${(selected.saturation * 100).roundToInt()}%",
                            value = selected.saturation,
                            range = 0f..2f,
                            enabled = controlsActive,
                            onChange = { onUpdateMask(selected.copy(saturation = it), "mask_sat_${selected.id}", true) },
                            onFinish = onPreview,
                            defaultValue = 1f,
                            style = SliderStyle.SATURATION
                        )
                        OpticalDialSlider(
                            label = "局部高光",
                            valueLabel = String.format(Locale.CHINA, "%+.0f%%", selected.highlights * 100f),
                            value = selected.highlights,
                            range = -1f..1f,
                            enabled = controlsActive,
                            onChange = { onUpdateMask(selected.copy(highlights = it), "mask_hi_${selected.id}", true) },
                            onFinish = onPreview,
                            defaultValue = 0f,
                            style = SliderStyle.STANDARD
                        )
                        OpticalDialSlider(
                            label = "局部阴影",
                            valueLabel = String.format(Locale.CHINA, "%+.0f%%", selected.shadows * 100f),
                            value = selected.shadows,
                            range = -1f..1f,
                            enabled = controlsActive,
                            onChange = { onUpdateMask(selected.copy(shadows = it), "mask_sh_${selected.id}", true) },
                            onFinish = onPreview,
                            defaultValue = 0f,
                            style = SliderStyle.STANDARD
                        )
                        OpticalDialSlider(
                            label = "局部冷暖",
                            valueLabel = String.format(Locale.CHINA, "%+.0f", selected.temperature),
                            value = selected.temperature,
                            range = -100f..100f,
                            enabled = controlsActive,
                            onChange = { onUpdateMask(selected.copy(temperature = it), "mask_temp_${selected.id}", true) },
                            onFinish = onPreview,
                            defaultValue = 0f,
                            style = SliderStyle.TEMPERATURE
                        )
                        OpticalDialSlider(
                            label = "局部色调",
                            valueLabel = String.format(Locale.CHINA, "%+.0f", selected.tint),
                            value = selected.tint,
                            range = -100f..100f,
                            enabled = controlsActive,
                            onChange = { onUpdateMask(selected.copy(tint = it), "mask_tint_${selected.id}", true) },
                            onFinish = onPreview,
                            defaultValue = 0f,
                            style = SliderStyle.TINT
                        )
                    }
                }
            }
        }
    }
}
