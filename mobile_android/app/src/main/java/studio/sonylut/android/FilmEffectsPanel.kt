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
    onPipelineVersion: (Int) -> Unit,
    onToggleParamHidden: (String) -> Unit = {}
) {
    val enabled = state.canRender && !state.busy
    val v2Active = state.pipelineVersion == 2
    val activeEnabled = enabled && v2Active
    val film = state.filmEffects.sanitized()
    val hidden = state.hiddenParams
    val hasFilmHidden = hidden.any { ParamKeys.isFilmKey(it) }
    val canReset = activeEnabled && (film != FilmEffectsState() || hasFilmHidden)

    var group by remember { mutableStateOf(0) } // 0: 光学柔光, 1: 胶片红晕, 2: 物理颗粒
    var selectedDiffKey by remember { mutableStateOf(ParamKeys.FILM_DIFF_STRENGTH) }
    var selectedHalKey by remember { mutableStateOf(ParamKeys.FILM_HAL_STRENGTH) }
    var selectedGrainKey by remember { mutableStateOf(ParamKeys.FILM_GRAIN_AMOUNT) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPalette.WorkbenchBg),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Row 1: Compact 3-group selector + reset button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 28.dp)
                    .clip(CircleShape)
                    .background(StudioPalette.RecessedTrack)
                    .border(0.75.dp, StudioPalette.Hairline, CircleShape)
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val groups = listOf(
                    Triple(0, "光学柔光", film.hasDiffusion() && ParamKeys.FILM_DIFF_STRENGTH !in hidden),
                    Triple(1, "胶片红晕", film.hasHalation() && ParamKeys.FILM_HAL_STRENGTH !in hidden),
                    Triple(2, "物理颗粒", film.hasGrain() && ParamKeys.FILM_GRAIN_AMOUNT !in hidden)
                )
                groups.forEach { (idx, title, activeDot) ->
                    val sel = group == idx
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (sel) StudioPalette.ActivePillWhite else Color.Transparent)
                            .clickable { group = idx }
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (activeDot) {
                            Box(
                                modifier = Modifier
                                    .size(4.5.dp)
                                    .clip(CircleShape)
                                    .background(StudioPalette.Copper)
                            )
                            androidx.compose.foundation.layout.Spacer(Modifier.width(3.dp))
                        }
                        Text(
                            text = title,
                            color = if (sel) StudioPalette.Copper else StudioPalette.InkSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            CompactActionChip(
                label = "重置氛围",
                enabled = canReset,
                color = if (canReset) StudioPalette.InkPrimary else StudioPalette.InkDisabled,
                onClick = onResetFilmEffects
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
                        text = "黑柔/白柔、红晕与物理颗粒仅在 v2 进阶引擎可用。",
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

        when (group) {
            0 -> {
                // Single scrollable chip row: filter type + grade presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DiffusionFilterType.entries.forEach { type ->
                        FilmOptionChip(
                            label = type.shortTitle,
                            selected = film.diffusionType == type,
                            enabled = activeEnabled,
                            onClick = { onFilmEffects(film.withDiffusionType(type), null) }
                        )
                    }
                    if (film.diffusionType != DiffusionFilterType.NONE) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(16.dp)
                                .background(StudioPalette.HairlineStrong)
                        )
                        DiffusionGrade.entries.forEach { grade ->
                            FilmOptionChip(
                                label = grade.label,
                                selected = abs(film.diffusionStrength - grade.strength) < 0.04f,
                                enabled = activeEnabled,
                                onClick = { onFilmEffects(film.withGrade(grade), null) }
                            )
                        }
                    }
                }

                val diffParams = buildList {
                    add(
                        GradingParamSpec(
                            key = ParamKeys.FILM_DIFF_STRENGTH,
                            label = "柔光强度",
                            shortLabel = "强度",
                            valueLabel = "${(film.diffusionStrength * 100).toInt()}%",
                            value = film.diffusionStrength,
                            range = 0f..1f,
                            defaultValue = DiffusionGrade.QUARTER.strength,
                            enabled = activeEnabled,
                            hidden = ParamKeys.FILM_DIFF_STRENGTH in hidden,
                            style = SliderStyle.STANDARD,
                            onChange = { nextStrength ->
                                val nextType = if (film.diffusionType == DiffusionFilterType.NONE && nextStrength > 0f) {
                                    DiffusionFilterType.BLACK_MIST
                                } else {
                                    film.diffusionType
                                }
                                onFilmEffects(
                                    film.copy(diffusionType = nextType, diffusionStrength = nextStrength),
                                    "filmDiffStrength"
                                )
                            },
                            onFinish = onPreview,
                            onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_DIFF_STRENGTH) },
                            icon = { tint -> TabFilmIcon(color = tint, sizeDp = 12) }
                        )
                    )
                    add(
                        GradingParamSpec(
                            key = ParamKeys.FILM_DIFF_RADIUS,
                            label = "光晕范围",
                            shortLabel = "范围",
                            valueLabel = String.format(Locale.CHINA, "%.2f", film.diffusionRadius),
                            value = film.diffusionRadius,
                            range = 0.2f..1.5f,
                            defaultValue = 0.75f,
                            enabled = activeEnabled && film.diffusionType != DiffusionFilterType.NONE,
                            hidden = ParamKeys.FILM_DIFF_RADIUS in hidden,
                            style = SliderStyle.STANDARD,
                            onChange = { onFilmEffects(film.copy(diffusionRadius = it), "filmDiffRadius") },
                            onFinish = onPreview,
                            onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_DIFF_RADIUS) },
                            icon = { tint -> TabFilmIcon(color = tint, sizeDp = 12) }
                        )
                    )
                    add(
                        GradingParamSpec(
                            key = ParamKeys.FILM_DIFF_THRESHOLD,
                            label = "高光阈值",
                            shortLabel = "阈值",
                            valueLabel = "${(film.diffusionThreshold * 100).toInt()}%",
                            value = film.diffusionThreshold,
                            range = 0f..1f,
                            defaultValue = film.diffusionType.defaultThreshold,
                            enabled = activeEnabled && film.diffusionType != DiffusionFilterType.NONE,
                            hidden = ParamKeys.FILM_DIFF_THRESHOLD in hidden,
                            style = SliderStyle.STANDARD,
                            onChange = { onFilmEffects(film.copy(diffusionThreshold = it), "filmDiffThresh") },
                            onFinish = onPreview,
                            onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_DIFF_THRESHOLD) },
                            icon = { tint -> HighlightsIcon(color = tint, sizeDp = 12) }
                        )
                    )
                    if (film.diffusionType == DiffusionFilterType.WARM_BLACK_MIST) {
                        add(
                            GradingParamSpec(
                                key = ParamKeys.FILM_DIFF_WARMTH,
                                label = "暖色偏色",
                                shortLabel = "暖色",
                                valueLabel = "${(film.diffusionWarmth * 100).toInt()}%",
                                value = film.diffusionWarmth,
                                range = 0f..1f,
                                defaultValue = 0.55f,
                                enabled = activeEnabled,
                                hidden = ParamKeys.FILM_DIFF_WARMTH in hidden,
                                style = SliderStyle.TEMPERATURE,
                                onChange = { onFilmEffects(film.copy(diffusionWarmth = it), "filmDiffWarmth") },
                                onFinish = onPreview,
                                onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_DIFF_WARMTH) },
                                icon = { tint -> TemperatureIcon(color = tint, sizeDp = 12) }
                            )
                        )
                    }
                }
                FocusedGradingDeck(
                    params = diffParams,
                    selectedKey = selectedDiffKey,
                    onSelect = { selectedDiffKey = it }
                )
            }
            1 -> {
                val halParams = listOf(
                    GradingParamSpec(
                        key = ParamKeys.FILM_HAL_STRENGTH,
                        label = "红晕强度",
                        shortLabel = "强度",
                        valueLabel = "${(film.halationStrength * 100).toInt()}%",
                        value = film.halationStrength,
                        range = 0f..1f,
                        defaultValue = 0f,
                        enabled = activeEnabled,
                        hidden = ParamKeys.FILM_HAL_STRENGTH in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onFilmEffects(film.copy(halationStrength = it), "filmHalStrength") },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_HAL_STRENGTH) },
                        icon = { tint -> HighlightsIcon(color = tint, sizeDp = 12) }
                    ),
                    GradingParamSpec(
                        key = ParamKeys.FILM_HAL_RADIUS,
                        label = "扩散范围",
                        shortLabel = "范围",
                        valueLabel = String.format(Locale.CHINA, "%.2f", film.halationRadius),
                        value = film.halationRadius,
                        range = 0.2f..1.5f,
                        defaultValue = 0.65f,
                        enabled = activeEnabled && film.hasHalation(),
                        hidden = ParamKeys.FILM_HAL_RADIUS in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onFilmEffects(film.copy(halationRadius = it), "filmHalRadius") },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_HAL_RADIUS) },
                        icon = { tint -> TabFilmIcon(color = tint, sizeDp = 12) }
                    )
                )
                FocusedGradingDeck(
                    params = halParams,
                    selectedKey = selectedHalKey,
                    onSelect = { selectedHalKey = it }
                )
            }
            else -> {
                val grainParams = listOf(
                    GradingParamSpec(
                        key = ParamKeys.FILM_GRAIN_AMOUNT,
                        label = "颗粒强度",
                        shortLabel = "强度",
                        valueLabel = "${(film.grainAmount * 100).toInt()}%",
                        value = film.grainAmount,
                        range = 0f..1f,
                        defaultValue = 0f,
                        enabled = activeEnabled,
                        hidden = ParamKeys.FILM_GRAIN_AMOUNT in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onFilmEffects(film.copy(grainAmount = it), "filmGrainAmount") },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_GRAIN_AMOUNT) },
                        icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 12) }
                    ),
                    GradingParamSpec(
                        key = ParamKeys.FILM_GRAIN_SIZE,
                        label = "颗粒大小",
                        shortLabel = "大小",
                        valueLabel = String.format(Locale.CHINA, "%.2f", film.grainSize),
                        value = film.grainSize,
                        range = 0.5f..2.5f,
                        defaultValue = 1.0f,
                        enabled = activeEnabled && film.hasGrain(),
                        hidden = ParamKeys.FILM_GRAIN_SIZE in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onFilmEffects(film.copy(grainSize = it), "filmGrainSize") },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_GRAIN_SIZE) },
                        icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 12) }
                    ),
                    GradingParamSpec(
                        key = ParamKeys.FILM_GRAIN_ROUGHNESS,
                        label = "粗糙度",
                        valueLabel = "${(film.grainRoughness * 100).toInt()}%",
                        value = film.grainRoughness,
                        range = 0f..1f,
                        defaultValue = 0.35f,
                        enabled = activeEnabled && film.hasGrain(),
                        hidden = ParamKeys.FILM_GRAIN_ROUGHNESS in hidden,
                        style = SliderStyle.STANDARD,
                        onChange = { onFilmEffects(film.copy(grainRoughness = it), "filmGrainRoughness") },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_GRAIN_ROUGHNESS) },
                        icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 12) }
                    ),
                    GradingParamSpec(
                        key = ParamKeys.FILM_GRAIN_COLOR,
                        label = "色彩颗粒",
                        shortLabel = "色彩",
                        valueLabel = "${(film.grainColor * 100).toInt()}%",
                        value = film.grainColor,
                        range = 0f..1f,
                        defaultValue = 0.15f,
                        enabled = activeEnabled && film.hasGrain(),
                        hidden = ParamKeys.FILM_GRAIN_COLOR in hidden,
                        style = SliderStyle.SATURATION,
                        onChange = { onFilmEffects(film.copy(grainColor = it), "filmGrainColor") },
                        onFinish = onPreview,
                        onToggleHidden = { onToggleParamHidden(ParamKeys.FILM_GRAIN_COLOR) },
                        icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 12) }
                    )
                )
                FocusedGradingDeck(
                    params = grainParams,
                    selectedKey = selectedGrainKey,
                    onSelect = { selectedGrainKey = it }
                )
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
            .heightIn(min = 25.dp)
            .clip(CircleShape)
            .background(bg)
            .border(0.8.dp, border, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = ink,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
