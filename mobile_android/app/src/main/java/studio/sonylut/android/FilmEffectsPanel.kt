package studio.sonylut.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun FilmEffectsPanel(
    state: EditorState,
    onFilmEffects: (FilmEffectsState, String?) -> Unit,
    onResetFilmEffects: () -> Unit,
    onPreview: () -> Unit,
    onPipelineVersion: (Int) -> Unit
) {
    val enabled = state.canRender && !state.busy
    val v2Active = state.pipelineVersion == 2
    val activeEnabled = enabled && v2Active
    val film = state.filmEffects.sanitized()
    val canReset = activeEnabled && film != FilmEffectsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPalette.WorkbenchBg),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "光学柔光与胶片氛围",
                    color = StudioPalette.InkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "黑柔 · 白柔 · 暖黑柔 · 胶片红晕 · 物理颗粒",
                    color = StudioPalette.InkTertiary,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            PorcelainPillButton(
                onClick = onResetFilmEffects,
                enabled = canReset,
                emphasized = false,
                modifier = Modifier.heightIn(min = 30.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "重置氛围",
                    color = if (canReset) StudioPalette.InkPrimary else StudioPalette.InkDisabled,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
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
                        text = "黑柔/白柔、红晕与物理颗粒仅在 v2 进阶引擎可用。",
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

        // Card 1: Optical Diffusion (Black Mist / White Mist / Warm Black Mist)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = StudioPalette.GlassCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.75.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "光学柔光滤镜",
                        color = StudioPalette.InkPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (film.diffusionType == DiffusionFilterType.NONE) "未启用"
                        else "${film.diffusionType.title} ${(film.diffusionStrength * 100).toInt()}%",
                        color = if (film.hasDiffusion()) StudioPalette.Copper else StudioPalette.InkTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DiffusionFilterType.entries.forEach { type ->
                        val selected = film.diffusionType == type
                        FilmOptionChip(
                            label = type.shortTitle,
                            selected = selected,
                            enabled = activeEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onFilmEffects(film.withDiffusionType(type), null)
                            }
                        )
                    }
                }

                if (film.diffusionType != DiffusionFilterType.NONE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiffusionGrade.entries.forEach { grade ->
                            val selected = abs(film.diffusionStrength - grade.strength) < 0.04f
                            FilmOptionChip(
                                label = grade.label,
                                selected = selected,
                                enabled = activeEnabled,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onFilmEffects(film.withGrade(grade), null)
                                }
                            )
                        }
                    }

                    OpticalDialSlider(
                        label = "柔光强度",
                        valueLabel = "${(film.diffusionStrength * 100).toInt()}%",
                        value = film.diffusionStrength,
                        range = 0f..1f,
                        enabled = activeEnabled,
                        onChange = { onFilmEffects(film.copy(diffusionStrength = it), "filmDiffStrength") },
                        onFinish = onPreview,
                        defaultValue = DiffusionGrade.QUARTER.strength,
                        style = SliderStyle.STANDARD,
                        icon = { tint -> TabFilmIcon(color = tint, sizeDp = 13) }
                    )

                    OpticalDialSlider(
                        label = "光晕范围",
                        valueLabel = String.format(Locale.CHINA, "%.2f", film.diffusionRadius),
                        value = film.diffusionRadius,
                        range = 0.2f..1.5f,
                        enabled = activeEnabled,
                        onChange = { onFilmEffects(film.copy(diffusionRadius = it), "filmDiffRadius") },
                        onFinish = onPreview,
                        defaultValue = 0.75f,
                        style = SliderStyle.STANDARD,
                        icon = { tint -> TabFilmIcon(color = tint, sizeDp = 13) }
                    )

                    OpticalDialSlider(
                        label = "高光阈值",
                        valueLabel = "${(film.diffusionThreshold * 100).toInt()}%",
                        value = film.diffusionThreshold,
                        range = 0f..1f,
                        enabled = activeEnabled,
                        onChange = { onFilmEffects(film.copy(diffusionThreshold = it), "filmDiffThresh") },
                        onFinish = onPreview,
                        defaultValue = film.diffusionType.defaultThreshold,
                        style = SliderStyle.STANDARD,
                        icon = { tint -> HighlightsIcon(color = tint, sizeDp = 13) }
                    )

                    if (film.diffusionType == DiffusionFilterType.WARM_BLACK_MIST) {
                        OpticalDialSlider(
                            label = "暖色偏色",
                            valueLabel = "${(film.diffusionWarmth * 100).toInt()}%",
                            value = film.diffusionWarmth,
                            range = 0f..1f,
                            enabled = activeEnabled,
                            onChange = { onFilmEffects(film.copy(diffusionWarmth = it), "filmDiffWarmth") },
                            onFinish = onPreview,
                            defaultValue = 0.55f,
                            style = SliderStyle.TEMPERATURE,
                            icon = { tint -> TemperatureIcon(color = tint, sizeDp = 13) }
                        )
                    }
                }
            }
        }

        // Card 2: Film Halation
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = StudioPalette.GlassCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.75.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "胶片红晕（Halation）",
                        color = StudioPalette.InkPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "强光边缘红橙散射 · 可与柔光叠加",
                        color = StudioPalette.InkTertiary,
                        fontSize = 10.sp
                    )
                }

                OpticalDialSlider(
                    label = "红晕强度",
                    valueLabel = "${(film.halationStrength * 100).toInt()}%",
                    value = film.halationStrength,
                    range = 0f..1f,
                    enabled = activeEnabled,
                    onChange = { onFilmEffects(film.copy(halationStrength = it), "filmHalStrength") },
                    onFinish = onPreview,
                    defaultValue = 0f,
                    style = SliderStyle.STANDARD,
                    icon = { tint -> HighlightsIcon(color = tint, sizeDp = 13) }
                )

                if (film.hasHalation()) {
                    OpticalDialSlider(
                        label = "扩散范围",
                        valueLabel = String.format(Locale.CHINA, "%.2f", film.halationRadius),
                        value = film.halationRadius,
                        range = 0.2f..1.5f,
                        enabled = activeEnabled,
                        onChange = { onFilmEffects(film.copy(halationRadius = it), "filmHalRadius") },
                        onFinish = onPreview,
                        defaultValue = 0.65f,
                        style = SliderStyle.STANDARD,
                        icon = { tint -> TabFilmIcon(color = tint, sizeDp = 13) }
                    )
                }
            }
        }

        // Card 3: Physical Film Grain
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = StudioPalette.GlassCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.75.dp, StudioPalette.Hairline)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "物理胶片颗粒",
                        color = StudioPalette.InkPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "中间调显著 · 纯黑纯白衰减",
                        color = StudioPalette.InkTertiary,
                        fontSize = 10.sp
                    )
                }

                OpticalDialSlider(
                    label = "颗粒强度",
                    valueLabel = "${(film.grainAmount * 100).toInt()}%",
                    value = film.grainAmount,
                    range = 0f..1f,
                    enabled = activeEnabled,
                    onChange = { onFilmEffects(film.copy(grainAmount = it), "filmGrainAmount") },
                    onFinish = onPreview,
                    defaultValue = 0f,
                    style = SliderStyle.STANDARD,
                    icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 13) }
                )

                if (film.hasGrain()) {
                    OpticalDialSlider(
                        label = "颗粒大小",
                        valueLabel = String.format(Locale.CHINA, "%.2f", film.grainSize),
                        value = film.grainSize,
                        range = 0.5f..2.5f,
                        enabled = activeEnabled,
                        onChange = { onFilmEffects(film.copy(grainSize = it), "filmGrainSize") },
                        onFinish = onPreview,
                        defaultValue = 1.0f,
                        style = SliderStyle.STANDARD,
                        icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 13) }
                    )

                    OpticalDialSlider(
                        label = "粗糙度",
                        valueLabel = "${(film.grainRoughness * 100).toInt()}%",
                        value = film.grainRoughness,
                        range = 0f..1f,
                        enabled = activeEnabled,
                        onChange = { onFilmEffects(film.copy(grainRoughness = it), "filmGrainRoughness") },
                        onFinish = onPreview,
                        defaultValue = 0.35f,
                        style = SliderStyle.STANDARD,
                        icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 13) }
                    )

                    OpticalDialSlider(
                        label = "色彩颗粒",
                        valueLabel = "${(film.grainColor * 100).toInt()}%",
                        value = film.grainColor,
                        range = 0f..1f,
                        enabled = activeEnabled,
                        onChange = { onFilmEffects(film.copy(grainColor = it), "filmGrainColor") },
                        onFinish = onPreview,
                        defaultValue = 0.15f,
                        style = SliderStyle.SATURATION,
                        icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 13) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FilmOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = when {
        !enabled -> StudioPalette.RecessedTrackSubtle
        selected -> StudioPalette.CopperTint
        else -> StudioPalette.RecessedTrackSubtle
    }
    val border = when {
        !enabled -> StudioPalette.Hairline
        selected -> StudioPalette.CopperBorder
        else -> StudioPalette.Hairline
    }
    val ink = when {
        !enabled -> StudioPalette.InkDisabled
        selected -> StudioPalette.Copper
        else -> StudioPalette.InkPrimary
    }
    Box(
        modifier = modifier
            .heightIn(min = 30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(0.8.dp, border, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = ink,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
