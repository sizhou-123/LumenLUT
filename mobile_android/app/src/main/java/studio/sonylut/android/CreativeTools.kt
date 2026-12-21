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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

@Composable
fun CreativeTools(
    busy: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    canSave: Boolean,
    presets: List<PersonalPreset>,
    luts: List<SavedAsset>,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: (String) -> Unit,
    onApply: (PersonalPreset) -> Unit,
    onDelete: (PersonalPreset) -> Unit,
    onSelect: (SavedAsset) -> Unit,
    onUpdate: (SavedAsset, String, String, Boolean) -> Unit,
    onImportLut: () -> Unit = {},
    onRestoreBundled: (() -> Unit)? = null,
    onBatchImportLuts: (() -> Unit)? = null,
    onExportPresets: (() -> Unit)? = null,
    onImportPresets: (() -> Unit)? = null
) {
    var panel by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<SavedAsset?>(null) }
    var editName by remember { mutableStateOf("") }
    var editCategory by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<PersonalPreset?>(null) }

    // Flush-mounted top utility strip integrated directly inside WorkbenchSheet (zero capsule stack)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UtilityDockButton(
            label = "撤销",
            enabled = canUndo && !busy,
            modifier = Modifier.weight(1f),
            onClick = onUndo
        ) { tint -> UndoIcon(color = tint, sizeDp = 14) }

        UtilityDivider()

        UtilityDockButton(
            label = "重做",
            enabled = canRedo && !busy,
            modifier = Modifier.weight(1f),
            onClick = onRedo
        ) { tint -> RedoIcon(color = tint, sizeDp = 14) }

        UtilityDivider()

        UtilityDockButton(
            label = "个人预设",
            enabled = !busy,
            modifier = Modifier.weight(1.18f),
            onClick = { panel = "presets" }
        ) { tint -> SparklePresetIcon(color = tint, sizeDp = 14) }

        UtilityDivider()

        UtilityDockButton(
            label = "整理 LUT",
            enabled = !busy,
            modifier = Modifier.weight(1.18f),
            onClick = { panel = "luts" }
        ) { tint -> FolderSlidersIcon(color = tint, sizeDp = 14) }
    }

    if (panel.isNotEmpty()) {
        val isPresets = panel == "presets"
        StudioSheetDialog(
            onDismiss = { panel = "" },
            title = if (isPresets) "个人预设" else "LUT 收藏与分类",
            subtitle = if (isPresets) "保存并一键套用你的 LUT 与参数配方" else "管理星标收藏、分组标签或恢复内置",
            badge = if (isPresets) "${presets.size}" else "${luts.size}",
            headerIcon = {
                if (isPresets) SparklePresetIcon(color = StudioPalette.Copper, sizeDp = 15)
                else FolderSlidersIcon(color = StudioPalette.Copper, sizeDp = 15)
            },
            footer = {
                if (isPresets) {
                    if (onImportPresets != null) {
                        TextButton(onClick = { panel = ""; onImportPresets() }, enabled = !busy) {
                            Text("导入 JSON", color = StudioPalette.InkSecondary, fontSize = 12.sp)
                        }
                    }
                    if (onExportPresets != null) {
                        TextButton(
                            onClick = { panel = ""; onExportPresets() },
                            enabled = !busy && presets.isNotEmpty()
                        ) {
                            Text(
                                "导出备份",
                                color = if (!busy && presets.isNotEmpty()) StudioPalette.Copper else StudioPalette.InkDisabled,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    if (onRestoreBundled != null) {
                        TextButton(onClick = { onRestoreBundled() }, enabled = !busy) {
                            Text("恢复内置", color = StudioPalette.InkSecondary, fontSize = 12.sp)
                        }
                    }
                    if (onBatchImportLuts != null) {
                        TextButton(onClick = { panel = ""; onBatchImportLuts() }, enabled = !busy) {
                            Text("批量/ZIP", color = StudioPalette.Copper, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    PorcelainPillButton(
                        onClick = { panel = ""; onImportLut() },
                        enabled = !busy,
                        emphasized = true,
                        modifier = Modifier.heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "导入新 LUT",
                            color = if (!busy) StudioPalette.Copper else StudioPalette.InkDisabled,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                TextButton(onClick = { panel = "" }) {
                    Text("关闭", color = StudioPalette.InkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        ) {
            if (isPresets) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("新预设名称", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = porcelainTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                SapphireHeroButton(
                    onClick = { onSave(name); name = "" },
                    enabled = canSave && name.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "保存当前 LUT 和参数",
                        color = if (canSave && name.isNotBlank() && !busy) StudioPalette.OnSapphire else StudioPalette.InkDisabled,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (presets.isEmpty()) {
                    Text(
                        text = "调好照片后，输入名称保存一套预设。",
                        color = StudioPalette.InkSecondary,
                        fontSize = 12.5.sp
                    )
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(presets, key = { it.id }) { preset ->
                        val summary = remember(preset) { presetSummary(preset.settings) }
                        Surface(
                            color = StudioPalette.RecessedTrackSubtle,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.75.dp, StudioPalette.Hairline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = !busy) { onApply(preset); panel = "" }
                                        .padding(vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = preset.name,
                                        color = StudioPalette.InkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = summary,
                                        color = StudioPalette.InkTertiary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { deleting = preset },
                                    enabled = !busy
                                ) {
                                    Text("删除", color = StudioPalette.StatusRose, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("搜索名称或分类", fontSize = 12.sp) },
                    leadingIcon = { SearchLensIcon(color = StudioPalette.InkTertiary, sizeDp = 14) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = porcelainTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PorcelainFilterChip(
                        selected = favorites,
                        label = "只看收藏",
                        onClick = { favorites = !favorites }
                    )
                    PorcelainFilterChip(
                        selected = category.isEmpty(),
                        label = "全部分类",
                        onClick = { category = "" }
                    )
                    luts.map { it.category }.filter { it.isNotBlank() }.distinct().sorted().forEach { c ->
                        PorcelainFilterChip(
                            selected = category == c,
                            label = c,
                            onClick = { category = c }
                        )
                    }
                }
                val visible = luts.filter {
                    (!favorites || it.favorite) &&
                        (category.isEmpty() || it.category == category) &&
                        ("${it.name} ${it.category}".contains(search, true))
                }.sortedWith(compareByDescending<SavedAsset> { it.favorite }.thenBy { it.category }.thenBy { it.name })
                if (visible.isEmpty()) {
                    Text(
                        text = "没有匹配的 LUT，可从 LUT 库导入。",
                        color = StudioPalette.InkSecondary,
                        fontSize = 12.5.sp
                    )
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(visible, key = { it.id }) { asset ->
                        val filmColors = remember(asset.name) { lutFilmGradient(asset.name) }
                        Surface(
                            color = StudioPalette.RecessedTrackSubtle,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.75.dp, StudioPalette.Hairline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(28.dp)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Brush.linearGradient(filmColors))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = !busy) { onSelect(asset); panel = "" }
                                        .padding(vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = asset.name,
                                        color = StudioPalette.InkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (asset.category.isNotBlank()) {
                                        Text(
                                            text = asset.category,
                                            color = StudioPalette.InkSecondary,
                                            fontSize = 10.5.sp
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(enabled = !busy) {
                                            onUpdate(asset, asset.name, asset.category, !asset.favorite)
                                        }
                                        .padding(7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    StarVectorIcon(
                                        filled = asset.favorite,
                                        color = if (asset.favorite) StudioPalette.StarGold else StudioPalette.InkTertiary,
                                        sizeDp = 16
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        editing = asset
                                        editName = asset.name
                                        editCategory = asset.category
                                    },
                                    enabled = !busy,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("整理", color = StudioPalette.Copper, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { asset ->
        StudioSheetDialog(
            onDismiss = { editing = null },
            title = "名称与分类",
            subtitle = "自定义 LUT 显示名称与分组标签",
            footer = {
                TextButton(onClick = { editing = null }) {
                    Text("取消", color = StudioPalette.InkSecondary)
                }
                Spacer(Modifier.width(4.dp))
                TextButton(
                    onClick = {
                        onUpdate(asset, editName, editCategory, asset.favorite)
                        editing = null
                    },
                    enabled = editName.isNotBlank() && !busy
                ) {
                    Text("保存", color = StudioPalette.Copper, fontWeight = FontWeight.SemiBold)
                }
            }
        ) {
            OutlinedTextField(
                value = editName,
                onValueChange = { editName = it.take(100) },
                label = { Text("LUT 名称", fontSize = 12.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = porcelainTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = editCategory,
                onValueChange = { editCategory = it.take(40) },
                label = { Text("分类，例如人像、风景", fontSize = 12.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = porcelainTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    deleting?.let { preset ->
        StudioSheetDialog(
            onDismiss = { deleting = null },
            title = "删除预设？",
            footer = {
                TextButton(onClick = { deleting = null }) {
                    Text("取消", color = StudioPalette.InkSecondary)
                }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = { onDelete(preset); deleting = null }) {
                    Text("删除", color = StudioPalette.StatusRose, fontWeight = FontWeight.SemiBold)
                }
            }
        ) {
            Text(
                text = "确认删除个人预设“${preset.name}”？",
                color = StudioPalette.InkSecondary,
                fontSize = 13.5.sp
            )
        }
    }
}

private fun presetSummary(settings: SavedSession): String {
    val parts = mutableListOf<String>()
    if (settings.pipelineVersion == 1) {
        parts.add("v1 经典")
    }
    parts.add("强度 ${(settings.strength * 100).toInt()}%")
    if (abs(settings.exposure) >= 0.05f) {
        parts.add(String.format(Locale.CHINA, "曝光 %+.1f EV", settings.exposure))
    }
    if (abs(settings.contrast - 1f) >= 0.02f) {
        parts.add("对比 ${(settings.contrast * 100).toInt()}%")
    }
    if (abs(settings.saturation - 1f) >= 0.02f) {
        parts.add("饱和 ${(settings.saturation * 100).toInt()}%")
    }
    if (settings.pipelineVersion == 2 && abs(settings.vibrance) >= 0.02f) {
        parts.add(String.format(Locale.CHINA, "自然饱和 %+.0f%%", settings.vibrance * 100f))
    }
    if (settings.pipelineVersion == 2 && settings.colorDensity >= 0.02f) {
        parts.add("色彩密度 ${(settings.colorDensity * 100).toInt()}%")
    }
    return parts.joinToString(" · ")
}

@Composable
private fun UtilityDockButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val tint = if (enabled) StudioPalette.InkPrimary else StudioPalette.InkDisabled
    Row(
        modifier = modifier
            .heightIn(min = 27.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        icon(tint)
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun UtilityDivider() {
    Box(
        modifier = Modifier
            .width(0.8.dp)
            .height(13.dp)
            .background(StudioPalette.Hairline)
    )
}

@Composable
private fun PorcelainFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) StudioPalette.Copper else StudioPalette.RecessedTrackSubtle)
            .border(
                width = 0.75.dp,
                color = if (selected) StudioPalette.Copper else StudioPalette.Hairline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) StudioPalette.OnSapphire else StudioPalette.InkSecondary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun porcelainTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = StudioPalette.Copper,
    unfocusedBorderColor = StudioPalette.HairlineStrong,
    focusedLabelColor = StudioPalette.Copper,
    unfocusedLabelColor = StudioPalette.InkSecondary,
    focusedTextColor = StudioPalette.InkPrimary,
    unfocusedTextColor = StudioPalette.InkPrimary,
    cursorColor = StudioPalette.Copper
)
