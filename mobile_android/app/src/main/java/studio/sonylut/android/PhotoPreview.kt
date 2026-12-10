package studio.sonylut.android

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.min
import kotlin.math.roundToInt

data class DetailTileOverlay(
    val bitmap: Bitmap,
    val u0: Float,
    val v0: Float,
    val u1: Float,
    val v1: Float
)

@Stable
internal class PhotoZoomState(initialScale: Float = 1f) {
    var scale by mutableFloatStateOf(initialScale.coerceIn(1f, 8f))
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    private var bounds = PreviewBounds(0f, 0f, 0f, 0f)
    var onTransformChanged: ((PreviewBounds, PreviewTransform) -> Unit)? = null

    val currentBounds: PreviewBounds get() = bounds
    fun currentTransform(): PreviewTransform = PreviewTransform(scale, offset.x, offset.y)

    fun updateSize(width: Int, height: Int, imageWidth: Int, imageHeight: Int) {
        val next = PreviewBounds(width.toFloat(), height.toFloat(), imageWidth.toFloat(), imageHeight.toFloat())
        if (next == bounds) return
        bounds = next
        apply(PreviewTransform(scale, offset.x, offset.y).adjusted(bounds))
    }

    fun setImageSize(width: Int, height: Int) = updateSize(bounds.width.toInt(), bounds.height.toInt(), width, height)
    fun zoomBy(factor: Float) = transform(Offset(bounds.width / 2, bounds.height / 2), Offset.Zero, factor)
    fun reset() = apply(PreviewTransform())
    fun doubleTap(position: Offset) {
        if (scale > 1f) reset() else transform(position, Offset.Zero, 2f)
    }
    fun transform(centroid: Offset, pan: Offset, factor: Float) {
        apply(PreviewTransform(scale, offset.x, offset.y).adjusted(
            bounds, factor, pan.x, pan.y, centroid.x, centroid.y
        ))
    }
    private fun apply(value: PreviewTransform) {
        scale = value.scale
        offset = Offset(value.x, value.y)
        onTransformChanged?.invoke(bounds, value)
    }
}

@Composable
internal fun ZoomablePhoto(
    bitmap: Bitmap,
    showingOriginal: Boolean,
    canCompare: Boolean,
    zoom: PhotoZoomState,
    onHoldOriginal: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    originalBitmap: Bitmap? = null,
    split: Boolean = false,
    gpuSurfaceSlot: (@Composable (Modifier) -> Unit)? = null,
    gpuReady: Boolean = false,
    detailTile: DetailTileOverlay? = null,
    onSplitFractionChanged: ((Float) -> Unit)? = null,
    onZoomChanged: ((PreviewBounds, PreviewTransform) -> Unit)? = null
) {
    var fraction by remember(zoom) { mutableFloatStateOf(.5f) }
    var viewWidth by remember { mutableIntStateOf(1) }
    var viewHeight by remember { mutableIntStateOf(1) }
    val original = remember(originalBitmap) { originalBitmap?.asImageBitmap() }
    // Wrap the existing bitmap once. Pan/zoom only changes the GPU layer below.
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val tileImage = remember(detailTile?.bitmap) { detailTile?.bitmap?.asImageBitmap() }
    val latestHold by rememberUpdatedState(onHoldOriginal)
    val latestOnZoom by rememberUpdatedState(onZoomChanged)
    val latestOnSplit by rememberUpdatedState(onSplitFractionChanged)
    SideEffect {
        zoom.setImageSize(bitmap.width, bitmap.height)
        zoom.onTransformChanged = { b, t -> latestOnZoom?.invoke(b, t) }
        latestOnSplit?.invoke(fraction)
    }

    val gestureModifier = Modifier
        .fillMaxSize()
        .onSizeChanged {
            viewWidth = it.width.coerceAtLeast(1)
            viewHeight = it.height.coerceAtLeast(1)
            zoom.updateSize(it.width, it.height, bitmap.width, bitmap.height)
        }
        .pointerInput(zoom) {
            detectTransformGestures { centroid, pan, factor, _ -> zoom.transform(centroid, pan, factor) }
        }
        .pointerInput(zoom, canCompare) {
            detectTapGestures(
                onDoubleTap = { zoom.doubleTap(it) },
                onLongPress = if (canCompare) ({ latestHold(true) }) else null,
                onPress = {
                    try { tryAwaitRelease() } finally { latestHold(false) }
                }
            )
        }

    val stageSemantics = Modifier.semantics {
        contentDescription = if (showingOriginal) "原图预览" else "照片调色预览"
    }

    Box(modifier.clipToBounds().onSizeChanged {
        viewWidth = it.width.coerceAtLeast(1)
        viewHeight = it.height.coerceAtLeast(1)
    }) {
        if (!gpuReady || gpuSurfaceSlot == null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    }
            )
            if (tileImage != null && detailTile != null && !showingOriginal && zoom.scale >= 1.5f) {
                val vw = viewWidth.toFloat()
                val vh = viewHeight.toFloat()
                val iw = bitmap.width.toFloat().coerceAtLeast(1f)
                val ih = bitmap.height.toFloat().coerceAtLeast(1f)
                val fit = min(vw / iw, vh / ih)
                val fitW = iw * fit
                val fitH = ih * fit
                val imgLeft = (vw - fitW) * 0.5f
                val imgTop = (vh - fitH) * 0.5f
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom.scale
                            scaleY = zoom.scale
                            translationX = zoom.offset.x
                            translationY = zoom.offset.y
                        }
                ) {
                    val dstX = (imgLeft + detailTile.u0 * fitW).roundToInt()
                    val dstY = (imgTop + detailTile.v0 * fitH).roundToInt()
                    val dstW = ((detailTile.u1 - detailTile.u0) * fitW).roundToInt().coerceAtLeast(1)
                    val dstH = ((detailTile.v1 - detailTile.v0) * fitH).roundToInt().coerceAtLeast(1)
                    drawImage(
                        image = tileImage,
                        dstOffset = IntOffset(dstX, dstY),
                        dstSize = IntSize(dstW, dstH)
                    )
                }
            }
        }

        if (gpuSurfaceSlot != null) {
            gpuSurfaceSlot(Modifier.fillMaxSize())
        }

        if (canCompare && split && !showingOriginal && (!gpuReady || gpuSurfaceSlot == null) && original != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipRect(right = size.width * fraction) {
                            this@drawWithContent.drawContent()
                        }
                    }
            ) {
                Image(
                    bitmap = original,
                    contentDescription = "滑动对比原图",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom.scale
                            scaleY = zoom.scale
                            translationX = zoom.offset.x
                            translationY = zoom.offset.y
                        }
                )
            }
        }

        // Single unobstructed gesture & semantics surface spanning the entire photo stage
        Box(modifier = gestureModifier.then(stageSemantics))

        if (canCompare && split && !showingOriginal && (original != null || (gpuReady && gpuSurfaceSlot != null))) {

            // Whisper-thin precision split line with soft optical contrast backing
            Canvas(Modifier.fillMaxSize()) {
                val x = size.width * fraction
                drawLine(
                    color = Color(0x36000000),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 2.6.dp.toPx()
                )
                drawLine(
                    color = Color.White,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1.35.dp.toPx()
                )
            }

            // Frosted circular glass loupe handle
            Box(
                modifier = Modifier
                    .offset { IntOffset((viewWidth * fraction).roundToInt() - 22.dp.roundToPx(), 0) }
                    .width(44.dp)
                    .fillMaxHeight()
                    .pointerInput(zoom) {
                        detectHorizontalDragGestures { change, amount ->
                            change.consume()
                            fraction = (fraction + amount / viewWidth).coerceIn(.05f, .95f)
                            latestOnSplit?.invoke(fraction)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .shadow(6.dp, CircleShape, ambientColor = Color(0x38000000), spotColor = Color(0x44000000))
                        .clip(CircleShape)
                        .background(StudioPalette.GlassOverlay)
                        .border(0.95.dp, StudioPalette.OverlayBorderBrush, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    SplitHandleIcon(color = StudioPalette.InkPrimary, sizeDp = 14)
                }
            }

            // Subtle corner orientation labels while split mode is active
            FrostedOverlayPill(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 8.dp, top = 8.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "原图",
                    color = StudioPalette.GlassOverlayDarkText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            FrostedOverlayPill(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 8.dp, top = 42.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "调色",
                    color = StudioPalette.GlassOverlayDarkText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
internal fun PhotoPreviewControls(
    zoom: PhotoZoomState,
    onFullscreen: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    darkSurface: Boolean = false
) {
    val bgColor = if (darkSurface) StudioPalette.FullscreenChromeBg else StudioPalette.RecessedTrackSubtle
    val borderColor = if (darkSurface) StudioPalette.FullscreenChromeBorder else StudioPalette.Hairline
    val fgColor = if (darkSurface) StudioPalette.FullscreenInk else StudioPalette.InkPrimary
    val disabledColor = if (darkSurface) StudioPalette.FullscreenInkMuted.copy(alpha = 0.45f) else StudioPalette.InkDisabled
    val dividerColor = if (darkSurface) StudioPalette.FullscreenChromeBorder else StudioPalette.HairlineStrong

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(if (darkSurface) 32.dp else 28.dp)
                .clip(CircleShape)
                .background(bgColor)
                .border(0.85.dp, borderColor, CircleShape)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            PreviewCapsuleAction("−", "缩小照片", enabled = zoom.scale > 1f, isSymbol = true, activeColor = fgColor, disabledColor = disabledColor) {
                zoom.zoomBy(1f / 1.25f)
            }
            Text(
                text = "${(zoom.scale * 100).roundToInt()}%",
                color = fgColor,
                style = TextStyle(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    textAlign = TextAlign.Center
                ),
                maxLines = 1,
                modifier = Modifier
                    .widthIn(min = 34.dp)
                    .testTag("preview_zoom_scale")
            )
            PreviewCapsuleAction("+", "放大照片", enabled = zoom.scale < 8f, isSymbol = true, activeColor = fgColor, disabledColor = disabledColor) {
                zoom.zoomBy(1.25f)
            }
            CapsuleDivider(dividerColor)
            PreviewCapsuleAction("适应", "适应窗口", activeColor = fgColor, disabledColor = disabledColor) { zoom.reset() }
            if (onFullscreen != null) {
                CapsuleDivider(dividerColor)
                PreviewCapsuleAction("全屏", "全屏预览", activeColor = fgColor, disabledColor = disabledColor, onClick = onFullscreen)
            }
        }
    }
}

@Composable
private fun CapsuleDivider(color: Color = StudioPalette.HairlineStrong) {
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .width(0.8.dp)
            .height(11.dp)
            .background(color)
    )
}

@Composable
private fun PreviewCapsuleAction(
    label: String,
    description: String,
    enabled: Boolean = true,
    isSymbol: Boolean = false,
    activeColor: Color = StudioPalette.GlassOverlayDarkText,
    disabledColor: Color = StudioPalette.InkDisabled,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .sizeIn(minWidth = if (isSymbol) 26.dp else 32.dp, minHeight = 26.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = if (isSymbol) 3.dp else 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) activeColor else disabledColor,
            fontSize = if (isSymbol) 15.sp else 11.sp,
            fontWeight = if (isSymbol) FontWeight.Normal else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
internal fun FullscreenPhotoPreview(
    bitmap: Bitmap,
    name: String,
    showingOriginal: Boolean,
    canCompare: Boolean,
    previewStale: Boolean,
    onHoldOriginal: (Boolean) -> Unit,
    onToggleOriginal: () -> Unit,
    onClose: () -> Unit,
    originalBitmap: Bitmap? = null,
    detailTile: DetailTileOverlay? = null,
    onZoomChanged: ((PreviewBounds, PreviewTransform) -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
        }
        FullscreenPreviewContent(
            bitmap = bitmap,
            name = name,
            showingOriginal = showingOriginal,
            canCompare = canCompare,
            previewStale = previewStale,
            onHoldOriginal = onHoldOriginal,
            onToggleOriginal = onToggleOriginal,
            onClose = onClose,
            originalBitmap = originalBitmap,
            detailTile = detailTile,
            onZoomChanged = onZoomChanged
        )
    }
}

@Composable
internal fun FullscreenPreviewContent(
    bitmap: Bitmap,
    name: String,
    showingOriginal: Boolean = false,
    canCompare: Boolean = false,
    previewStale: Boolean = false,
    onHoldOriginal: (Boolean) -> Unit = {},
    onToggleOriginal: () -> Unit = {},
    onClose: () -> Unit = {},
    zoom: PhotoZoomState = remember(name) { PhotoZoomState() },
    originalBitmap: Bitmap? = null,
    detailTile: DetailTileOverlay? = null,
    onZoomChanged: ((PreviewBounds, PreviewTransform) -> Unit)? = null
) {
    var split by remember(name) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.FullscreenStage)
            .systemBarsPadding()
            .testTag("fullscreen_preview")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = StudioPalette.FullscreenInk,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (previewStale) {
                    Text(
                        text = "预览待更新",
                        color = StudioPalette.StatusAmber,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            if (canCompare) {
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(StudioPalette.FullscreenChromeBg)
                        .border(0.85.dp, StudioPalette.FullscreenChromeBorder, CircleShape)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (showingOriginal) StudioPalette.Copper else Color.Transparent)
                            .clickable(onClick = onToggleOriginal)
                            .semantics { contentDescription = "切换原图对比" }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (showingOriginal) "调色" else "原图",
                            color = StudioPalette.FullscreenInk,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    CapsuleDivider(StudioPalette.FullscreenChromeBorder)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (split) StudioPalette.Copper.copy(alpha = 0.25f) else Color.Transparent)
                            .clickable { split = !split }
                            .semantics { contentDescription = "滑动对比" }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        SplitCompareIcon(
                            color = if (split) StudioPalette.CopperSoft else StudioPalette.FullscreenInkMuted,
                            sizeDp = 13
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(StudioPalette.FullscreenChromeBg)
                    .border(0.85.dp, StudioPalette.FullscreenChromeBorder, CircleShape)
                    .clickable(onClick = onClose)
                    .semantics { contentDescription = "退出全屏" }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "退出全屏",
                    color = StudioPalette.FullscreenInk,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        ZoomablePhoto(
            bitmap = bitmap,
            showingOriginal = showingOriginal,
            canCompare = canCompare,
            zoom = zoom,
            onHoldOriginal = onHoldOriginal,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            originalBitmap = originalBitmap,
            split = split,
            detailTile = detailTile,
            onZoomChanged = onZoomChanged
        )

        PhotoPreviewControls(
            zoom = zoom,
            darkSurface = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}
