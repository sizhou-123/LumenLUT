package studio.sonylut.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class BatchPhotoFailure(val name: String, val reason: String)

data class BatchExportState(
    val running: Boolean = false,
    val total: Int = 0,
    val completed: Int = 0,
    val succeeded: Int = 0,
    val currentName: String? = null,
    val failures: List<BatchPhotoFailure> = emptyList(),
    val cancelled: Boolean = false,
    val finished: Boolean = false
) {
    val progressFraction: Float
        get() = if (total <= 0) 0f else (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

internal object BatchExportPlanner {
    fun validateAsset(asset: SavedAsset, inputSpace: Int?, outputSpace: Int?): String? {
        if (asset.kind != AssetKind.PHOTO) return "非照片文件"
        if (!asset.file.isFile) return "文件不存在或已被移除"
        if (inputSpace !in ColorSpaces.VALID_INPUT_IDS || outputSpace !in ColorSpaces.VALID_OUTPUT_IDS) {
            return "未指定有效的 LUT 输入/输出色彩空间"
        }
        if (!PhotoFormats.isRawFile(asset.file) && inputSpace != 0) {
            return "Log 输入空间仅支持 RAW 照片（普通照片请切至 sRGB 输入）"
        }
        return null
    }
}

@Composable
internal fun BatchExportDialog(
    photos: List<SavedAsset>,
    activePhotoId: String?,
    lutName: String?,
    inputSpace: Int?,
    outputSpace: Int?,
    jpegQuality: Int,
    state: BatchExportState,
    onStart: (List<SavedAsset>) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember(photos) {
        mutableStateOf(
            photos.filter { BatchExportPlanner.validateAsset(it, inputSpace, outputSpace) == null }
                .map { it.id }
                .toSet()
        )
    }

    StudioSheetDialog(
        onDismiss = { if (!state.running) onDismiss() },
        title = "批量套用并导出",
        subtitle = buildString {
            append(lutName ?: "未选 LUT")
            append(" · JPEG $jpegQuality")
            if (inputSpace != null && outputSpace != null) {
                append(" · ${ColorSpaces.inputShortLabel(inputSpace)}→${ColorSpaces.outputShortLabel(outputSpace)}")
            }
        },
        badge = "${selectedIds.size}/${photos.size}",
        footer = {
            if (state.running) {
                TextButton(onClick = onCancel) {
                    Text("取消队列", color = StudioPalette.StatusRose, fontWeight = FontWeight.SemiBold)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("关闭", color = StudioPalette.InkSecondary)
                }
                Spacer(Modifier.width(6.dp))
                val chosen = photos.filter { it.id in selectedIds }
                SapphireHeroButton(
                    onClick = { onStart(chosen) },
                    enabled = chosen.isNotEmpty() && lutName != null && inputSpace != null && outputSpace != null,
                    modifier = Modifier.heightIn(min = 36.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "导出 ${chosen.size} 张",
                        color = if (chosen.isNotEmpty() && lutName != null) StudioPalette.OnSapphire else StudioPalette.InkDisabled,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    ) {
        if (state.running) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "正在串行导出（${state.completed}/${state.total}）· 逐张释放内存防闪退",
                    color = StudioPalette.InkPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = StudioPalette.Copper,
                    trackColor = StudioPalette.RecessedTrack
                )
                state.currentName?.let {
                    Text(
                        text = "当前：$it",
                        color = StudioPalette.InkSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            if (state.finished) {
                val summaryColor = when {
                    state.cancelled -> StudioPalette.Copper
                    state.failures.isEmpty() -> StudioPalette.StatusEmerald
                    else -> StudioPalette.StatusRose
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = StudioPalette.RecessedTrackSubtle,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, summaryColor.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = buildString {
                                if (state.cancelled) append("队列已取消：")
                                else append("批量导出完成：")
                                append("成功 ${state.succeeded} 张")
                                if (state.failures.isNotEmpty()) append("，失败 ${state.failures.size} 张")
                            },
                            color = summaryColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        state.failures.take(5).forEach { fail ->
                            Text(
                                text = "· ${fail.name}：${fail.reason}",
                                color = StudioPalette.InkSecondary,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (state.failures.size > 5) {
                            Text(
                                text = "另有 ${state.failures.size - 5} 张未成功",
                                color = StudioPalette.InkTertiary,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactActionChip(
                    label = "全选可用",
                    emphasized = false,
                    onClick = {
                        selectedIds = photos
                            .filter { BatchExportPlanner.validateAsset(it, inputSpace, outputSpace) == null }
                            .map { it.id }
                            .toSet()
                    }
                )
                CompactActionChip(
                    label = "清空",
                    emphasized = false,
                    onClick = { selectedIds = emptySet() }
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "隐藏项导出不生效",
                    color = StudioPalette.InkTertiary,
                    fontSize = 10.5.sp
                )
            }

            if (photos.isEmpty()) {
                Text("照片库为空，请先导入照片。", color = StudioPalette.InkSecondary, fontSize = 12.5.sp)
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(photos, key = { it.id }) { asset ->
                        val incompatibleReason = BatchExportPlanner.validateAsset(asset, inputSpace, outputSpace)
                        val checked = asset.id in selectedIds
                        val isCurrent = asset.id == activePhotoId
                        Surface(
                            color = if (checked) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                0.75.dp,
                                if (checked) StudioPalette.Copper else StudioPalette.Hairline
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = incompatibleReason == null) {
                                        selectedIds = if (checked) selectedIds - asset.id else selectedIds + asset.id
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(if (checked) StudioPalette.Copper else Color.Transparent)
                                        .border(
                                            1.2.dp,
                                            when {
                                                incompatibleReason != null -> StudioPalette.InkDisabled
                                                checked -> StudioPalette.Copper
                                                else -> StudioPalette.InkTertiary
                                            },
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (checked) CheckIcon(color = StudioPalette.OnSapphire)
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = if (isCurrent) "${asset.name}（当前）" else asset.name,
                                        color = if (incompatibleReason != null) StudioPalette.InkDisabled else StudioPalette.InkPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = incompatibleReason
                                            ?: if (PhotoFormats.isRawFile(asset.file)) "RAW · 全尺寸显影" else "JPEG · 标准画质",
                                        color = if (incompatibleReason != null) StudioPalette.StatusRose else StudioPalette.InkTertiary,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
