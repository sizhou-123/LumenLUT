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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ImportedLibraryPanel(
    photos: List<SavedAsset>,
    luts: List<SavedAsset>,
    photoId: String?,
    lutId: String?,
    busy: Boolean,
    onSelect: (SavedAsset) -> Unit,
    onRemove: (SavedAsset) -> Unit,
    onPhoto: () -> Unit,
    onLut: () -> Unit,
    opened: AssetKind? = null,
    onOpenedChange: ((AssetKind?) -> Unit)? = null,
    showShelf: Boolean = true
) {
    var internalOpened by remember { mutableStateOf<AssetKind?>(null) }
    val activeOpened = if (onOpenedChange != null) opened else internalOpened
    val setOpened: (AssetKind?) -> Unit = { next ->
        if (onOpenedChange != null) onOpenedChange(next) else internalOpened = next
    }
    var removing by remember { mutableStateOf<SavedAsset?>(null) }

    // Flush embedded recessed quick-shelf bar inside WorkbenchSheet (no bulky floating capsules)
    if (showShelf) Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioPalette.RecessedTrackSubtle)
            .border(0.75.dp, StudioPalette.Hairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LibraryShelfSegment(
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = "已导入照片（${photos.size}）" },
            title = "照片库",
            count = photos.size,
            hasActive = photoId != null,
            enabled = !busy,
            icon = {
                PhotoIcon(
                    color = if (photoId != null) StudioPalette.Copper else StudioPalette.InkSecondary,
                    sizeDp = 12
                )
            },
            onClick = { setOpened(AssetKind.PHOTO) }
        )
        Box(
            modifier = Modifier
                .width(0.8.dp)
                .height(14.dp)
                .background(StudioPalette.HairlineStrong)
        )
        LibraryShelfSegment(
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = "已导入 LUT（${luts.size}）" },
            title = "LUT 库",
            count = luts.size,
            hasActive = lutId != null,
            enabled = !busy,
            icon = {
                CubeLutIcon(
                    color = if (lutId != null) StudioPalette.Copper else StudioPalette.InkSecondary,
                    sizeDp = 12
                )
            },
            onClick = { setOpened(AssetKind.LUT) }
        )
    }

    activeOpened?.let { kind ->
        val entries = if (kind == AssetKind.PHOTO) {
            photos
        } else {
            luts.sortedWith(
                compareByDescending<SavedAsset> { it.favorite }
                    .thenBy { it.category }
                    .thenBy { it.name }
            )
        }
        val selected = if (kind == AssetKind.PHOTO) photoId else lutId
        StudioSheetDialog(
            onDismiss = { setOpened(null) },
            title = if (kind == AssetKind.PHOTO) "已导入照片" else "LUT 库",
            subtitle = "已缓存在 App 内，下次打开可直接使用",
            badge = "${entries.size}",
            headerIcon = {
                if (kind == AssetKind.PHOTO) PhotoIcon(color = StudioPalette.Copper, sizeDp = 15)
                else CubeLutIcon(color = StudioPalette.Copper, sizeDp = 15)
            },
            footer = {
                TextButton(onClick = { setOpened(null) }) {
                    Text("关闭", color = StudioPalette.InkSecondary, fontSize = 12.5.sp)
                }
                Spacer(Modifier.width(4.dp))
                PorcelainPillButton(
                    onClick = {
                        setOpened(null)
                        if (kind == AssetKind.PHOTO) onPhoto() else onLut()
                    },
                    enabled = !busy,
                    emphasized = true,
                    modifier = Modifier.heightIn(min = 34.dp),
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "导入新文件",
                        color = if (!busy) StudioPalette.Copper else StudioPalette.InkDisabled,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        ) {
            if (entries.isEmpty()) {
                Text(
                    text = "还没有保存的文件，导入后会自动保存在 App 内，下次打开可直接使用。",
                    color = StudioPalette.InkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 350.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entries, key = { it.id }) { asset ->
                        val isActive = asset.id == selected
                        val statusText = buildString {
                            append(if (isActive) "当前使用" else "点击切换")
                            if (kind == AssetKind.LUT && asset.category.isNotBlank()) {
                                append(" · ")
                                append(asset.category)
                            }
                        }
                        Surface(
                            color = if (isActive) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = 0.85.dp,
                                color = if (isActive) StudioPalette.CopperBorder else StudioPalette.Hairline
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (kind == AssetKind.LUT) {
                                    val filmColors = remember(asset.name) { lutFilmGradient(asset.name) }
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(Brush.linearGradient(filmColors))
                                            .border(0.75.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(7.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (isActive) StudioPalette.Copper else StudioPalette.InkDisabled)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = !busy) {
                                            setOpened(null)
                                            onSelect(asset)
                                        }
                                        .padding(vertical = 10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (kind == AssetKind.LUT && asset.favorite) {
                                            StarVectorIcon(filled = true, color = StudioPalette.StarGold, sizeDp = 12)
                                        }
                                        Text(
                                            text = asset.name,
                                            color = StudioPalette.InkPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = statusText,
                                        fontSize = 11.sp,
                                        color = if (isActive) StudioPalette.Copper else StudioPalette.InkTertiary
                                    )
                                }
                                TextButton(
                                    onClick = { removing = asset },
                                    enabled = !busy
                                ) {
                                    Text(
                                        text = "移除",
                                        fontSize = 12.sp,
                                        color = StudioPalette.InkSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    removing?.let { asset ->
        StudioSheetDialog(
            onDismiss = { removing = null },
            title = "移除已导入文件？",
            footer = {
                TextButton(onClick = { removing = null }) {
                    Text("取消", color = StudioPalette.InkSecondary)
                }
                Spacer(Modifier.width(4.dp))
                TextButton(
                    onClick = { removing = null; onRemove(asset) },
                    enabled = !busy
                ) {
                    Text("移除", color = StudioPalette.StatusRose, fontWeight = FontWeight.SemiBold)
                }
            }
        ) {
            Text(
                text = "将从 App 内移除“${asset.name}”，手机中的原文件不受影响。",
                color = StudioPalette.InkSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }
    }
}

@Composable
private fun LibraryShelfSegment(
    modifier: Modifier,
    title: String,
    count: Int,
    hasActive: Boolean,
    enabled: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .heightIn(min = 29.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        icon()
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = if (enabled) StudioPalette.InkPrimary else StudioPalette.InkDisabled,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (hasActive) StudioPalette.CopperTint else StudioPalette.ActivePillWhite)
                .border(0.6.dp, if (hasActive) StudioPalette.CopperBorder else StudioPalette.Hairline, CircleShape)
                .padding(horizontal = 6.5.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$count",
                color = when {
                    !enabled -> StudioPalette.InkDisabled
                    hasActive -> StudioPalette.Copper
                    else -> StudioPalette.InkSecondary
                },
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}
