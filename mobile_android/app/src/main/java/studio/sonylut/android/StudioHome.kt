package studio.sonylut.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun StudioSignature(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        listOf(0xFFFF6746, 0xFFFF9661, 0xFFFFD799).forEachIndexed { i, color ->
            val x = i * w * .25f
            drawPath(Path().apply {
                moveTo(x, .92f*h)
                lineTo(x + w*.28f, .08f*h)
                lineTo(x + w*.49f, .08f*h)
                lineTo(x + w*.21f, .92f*h)
                close()
            }, Color(color))
        }
    }
}

@Composable
private fun OpenArrow(ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val a = size.width * .19f
        val b = size.width - a
        val pen = size.width * .08f
        drawLine(ink, Offset(a,b), Offset(b,a), pen, StrokeCap.Round)
        drawLine(ink, Offset(a,a), Offset(b,a), pen, StrokeCap.Round)
        drawLine(ink, Offset(b,a), Offset(b,b), pen, StrokeCap.Round)
    }
}

@Composable
internal fun StudioHome(
    state: EditorState, photoCount: Int, luts: List<SavedAsset>,
    onPhoto: () -> Unit, onLut: () -> Unit, onStudio: () -> Unit,
    onLibrary: (AssetKind) -> Unit, onSelect: (SavedAsset) -> Unit,
    onCancel: () -> Unit, onRetry: () -> Unit,
    onVideo: (() -> Unit)? = null
) {
    val ink = StudioPalette.InkPrimary
    val enabled = !state.busy
    BoxWithConstraints(Modifier.fillMaxSize().background(StudioPalette.BackgroundBase)
        .statusBarsPadding().navigationBarsPadding()) {
        val wide = maxWidth >= 620.dp && maxWidth > maxHeight
        val coverHeight = if (wide) maxHeight.coerceAtLeast(260.dp)
            else minOf(maxWidth * 1.23f, maxHeight * .60f).coerceIn(300.dp, 610.dp)
        val cover: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier.height(coverHeight)) {
                DuskArtwork(Modifier.matchParentSize())
                Row(Modifier.fillMaxWidth().padding(horizontal = 21.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    StudioSignature(Modifier.size(31.dp, 26.dp))
                    Spacer(Modifier.width(9.dp))
                    Text("光匣 · LumenLUT", Modifier.weight(1f), color = ink, fontSize = 20.sp,
                        letterSpacing = (-.5).sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    if (onVideo != null) {
                        Row(Modifier.clip(RoundedCornerShape(10.dp))
                            .background(Color(0x5512161C))
                            .border(0.75.dp, StudioPalette.HairlineStrong, RoundedCornerShape(10.dp))
                            .clickable(enabled = enabled, role = Role.Button, onClick = onVideo)
                            .heightIn(min = 36.dp).padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("视频", color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                                fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onStudio)
                        .heightIn(min = 44.dp).padding(horizontal = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(if (state.photoName != null) "继续编辑" else "调色台",
                            color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(7.dp))
                        OpenArrow(ink, Modifier.size(15.dp))
                    }
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .semantics(mergeDescendants = true) { contentDescription = "选择照片" }
                    .clickable(enabled = enabled, role = Role.Button, onClick = onPhoto)
                    .padding(start = 23.dp, end = 23.dp, top = 18.dp, bottom = 22.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("导入照片", color = ink, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp)
                        Spacer(Modifier.height(5.dp))
                        Text("RAW  /  HEIC  /  JPEG  /  VIDEO", color = Color(0xFFC3C9D2), fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace, letterSpacing = 1.6.sp)
                    }
                    Box(Modifier.size(62.dp).background(if (enabled) StudioPalette.Copper
                        else StudioPalette.InkDisabled, CircleShape), contentAlignment = Alignment.Center) {
                        OpenArrow(StudioPalette.OnSapphire, Modifier.size(29.dp))
                    }
                }
            }
        }
        val library: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.padding(horizontal = 21.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(StudioPalette.Hairline))
                if (state.busy || state.retryLabel != null) {
                    HomeStatus(state, onCancel, onRetry)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("素材库", Modifier.weight(1f), color = ink, fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold)
                    Text("＋ 导入 LUT", Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = enabled, role = Role.Button, onClick = onLut)
                        .padding(vertical = 11.dp, horizontal = 4.dp),
                        color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                        fontWeight = FontWeight.Medium, fontSize = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CollectionTile(Modifier.weight(1f), true, photoCount, enabled) { onLibrary(AssetKind.PHOTO) }
                    CollectionTile(Modifier.weight(1f), false, luts.size, enabled) { onLibrary(AssetKind.LUT) }
                }
                if (luts.isNotEmpty()) {
                    val favorites = luts.filter { it.favorite }
                    Text(if (favorites.isEmpty()) "可用风格" else "收藏风格",
                        Modifier.padding(top = 7.dp), color = ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        favorites.ifEmpty { luts }.take(10).forEach { asset ->
                            FilmstripLutCard(asset.name, asset.name == state.lutName, asset.favorite, enabled) { onSelect(asset) }
                        }
                    }
                } else if (!state.busy && state.retryLabel == null) {
                    Text("支持 .cube 文件，导入后可在本地反复使用", color = StudioPalette.InkTertiary, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                cover(Modifier.weight(1f))
                library(Modifier.weight(1f).verticalScroll(rememberScrollState()))
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                cover(Modifier.fillMaxWidth())
                library(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun DuskArtwork(modifier: Modifier) {
    Box(modifier) {
        Image(painterResource(R.drawable.studio_dusk), null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.Center)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color(0x8C0B0E12), .27f to Color.Transparent, .56f to Color.Transparent,
            .86f to Color(0xA80B0E12), 1f to StudioPalette.BackgroundBase)))
    }
}

@Composable
private fun HomeStatus(state: EditorState, cancel: () -> Unit, retry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(state.status, Modifier.weight(1f), color = StudioPalette.InkSecondary, fontSize = 13.sp)
        Text(if (state.busy) "取消" else state.retryLabel.orEmpty(),
            Modifier.clickable(onClick = if (state.busy) cancel else retry).padding(vertical = 12.dp),
            color = StudioPalette.Copper, fontSize = 13.sp)
    }
}

@Composable
private fun CollectionTile(modifier: Modifier, photo: Boolean, count: Int, enabled: Boolean, open: () -> Unit) {
    val label = if (photo) "照片库" else "LUT 库"
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.heightIn(min = 129.dp).clip(shape)
        .background(Brush.linearGradient(listOf(if (photo) Color(0xFF223040) else Color(0xFF332632), Color(0xFF171A20))))
        .border(1.dp, StudioPalette.Hairline, shape)
        .semantics { contentDescription = if (photo) "已导入照片（$count）" else "已导入 LUT（$count）" }
        .clickable(enabled = enabled, role = Role.Button, onClick = open).padding(15.dp)) {
        if (photo) PhotoIcon(StudioPalette.InkPrimary, 20) else CubeLutIcon(StudioPalette.InkPrimary, 20)
        Box(Modifier.align(Alignment.TopEnd).padding(top = 1.dp, end = if (photo) 3.dp else 23.dp)) {
            if (photo) {
                Box(Modifier.rotate(-12f).size(43.dp, 51.dp).background(Color(0xFF8097AC), RoundedCornerShape(5.dp)))
                Image(painterResource(R.drawable.studio_dusk), null, Modifier.offset(6.dp, 5.dp).rotate(9f)
                    .size(43.dp, 51.dp).clip(RoundedCornerShape(5.dp))
                    .border(1.dp, Color(0x90FFFFFF), RoundedCornerShape(5.dp)), contentScale = ContentScale.Crop)
            } else {
                listOf(0xFF83BCCC, 0xFF8981BB, 0xFFFF7152, 0xFFFFC585).forEachIndexed { i, color ->
                    Box(Modifier.offset((i*8 - 9).dp, (i*2).dp).rotate(i*13f - 20f)
                        .size(22.dp, 49.dp).clip(RoundedCornerShape(4.dp)).background(
                            Brush.verticalGradient(listOf(Color(color), Color(color).copy(alpha = .40f)))))
                }
            }
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(top = 68.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, color = StudioPalette.InkPrimary, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            Text(count.toString().padStart(2, '0'), color = StudioPalette.InkSecondary, fontSize = 12.sp,
                fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
