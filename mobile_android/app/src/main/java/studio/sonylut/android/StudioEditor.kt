package studio.sonylut.android

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

private enum class InspectorTab(val title: String) {
    COLOR("色彩"),
    TONE("色调"),
    LOCAL("局部"),
    FILM("氛围"),
    WB("白平衡"),
    EXPORT("导出")
}

internal enum class SliderStyle {
    STANDARD,
    EXPOSURE,
    TEMPERATURE,
    TINT,
    SATURATION
}

@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = StudioPalette.Copper,
            onPrimary = StudioPalette.OnSapphire,
            secondary = StudioPalette.Copper,
            onSecondary = StudioPalette.OnSapphire,
            primaryContainer = StudioPalette.CopperTint,
            onPrimaryContainer = StudioPalette.InkPrimary,
            secondaryContainer = StudioPalette.RecessedTrackSubtle,
            onSecondaryContainer = StudioPalette.InkPrimary,
            background = StudioPalette.BackgroundBase,
            onBackground = StudioPalette.InkPrimary,
            surface = StudioPalette.GlassCard,
            onSurface = StudioPalette.InkPrimary,
            surfaceVariant = StudioPalette.RecessedTrackSubtle,
            onSurfaceVariant = StudioPalette.InkSecondary,
            outline = StudioPalette.HairlineStrong,
            error = StudioPalette.StatusRose,
            onError = Color.White
        ),
        content = content
    )
}

data class EditorState(
    val photoName: String? = null,
    val lutName: String? = null,
    val preview: Bitmap? = null,
    val originalPreview: Bitmap? = null,
    val input: Int? = null,
    val output: Int? = null,
    val strength: Float = 1f,
    val exposure: Float = 0f,
    val raw: Boolean = false,
    val manualWhiteBalance: Boolean = false,
    val temperature: Float = 5500f,
    val tint: Float = 0f,
    val busy: Boolean = false,
    val status: String = "选择照片与 LUT，开始调色",
    val previewCurrent: Boolean = false,
    val retryLabel: String? = null,
    val jpegQuality: Int = 95,
    val sourceInfo: SourceFileInfo? = null,
    val lastExport: ExportReceipt? = null,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val pipelineVersion: Int = 2,
    val vibrance: Float = 0f,
    val colorDensity: Float = 0f,
    val highlightRolloff: Float = 0.35f,
    val gamutCompression: Float = 1f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val memoryHsl: MemoryHslState = MemoryHslState(),
    val masks: List<MaskLayerState> = emptyList(),
    val selectedMaskId: String? = null,
    val showMaskOverlay: Boolean = false,
    val analyzingScene: Boolean = false,
    val gpuPreviewActive: Boolean = false,
    val detailTileActive: Boolean = false,
    val filmEffects: FilmEffectsState = FilmEffectsState()
) {
    val canRender: Boolean
        get() = photoName != null && lutName != null && input in listOf(0, 1) && output in listOf(0, 2) && (raw || input == 0)
}

@Composable
fun StudioEditor(
    state: EditorState,
    onPhoto: () -> Unit,
    onLut: () -> Unit,
    onInput: (Int) -> Unit,
    onOutput: (Int) -> Unit,
    onStrength: (Float) -> Unit,
    onExposure: (Float) -> Unit,
    onManualWhiteBalance: (Boolean) -> Unit,
    onTemperature: (Float) -> Unit,
    onTint: (Float) -> Unit,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit = {},
    savedPhotos: List<SavedAsset> = emptyList(),
    savedLuts: List<SavedAsset> = emptyList(),
    photoId: String? = null,
    lutId: String? = null,
    onSelectSaved: ((SavedAsset) -> Unit)? = null,
    onRemoveSaved: (SavedAsset) -> Unit = {},
    onJpegQuality: (Int) -> Unit = {},
    onContrast: (Float) -> Unit = {},
    onSaturation: (Float) -> Unit = {},
    onQuickTone: (QuickTone) -> Unit = {},
    onReset: () -> Unit = {},
    creativeTools: (@Composable () -> Unit)? = null,
    onPipelineVersion: (Int) -> Unit = {},
    onVibrance: (Float) -> Unit = {},
    onColorDensity: (Float) -> Unit = {},
    onHighlightRolloff: (Float) -> Unit = {},
    onGamutCompression: (Float) -> Unit = {},
    onHighlights: (Float) -> Unit = {},
    onShadows: (Float) -> Unit = {},
    onMemoryHsl: (MemoryHslState) -> Unit = {},
    onAnalyzeScene: () -> Unit = {},
    onAddMask: (MaskKind) -> Unit = {},
    onSelectMask: (String) -> Unit = {},
    onUpdateMask: (MaskLayerState, String?, Boolean) -> Unit = { _, _, _ -> },
    onRemoveMask: (String) -> Unit = {},
    onToggleMaskOverlay: (Boolean) -> Unit = {},
    gpuPreviewSlot: (@Composable (Modifier) -> Unit)? = null,
    detailTile: DetailTileOverlay? = null,
    onZoomViewportChanged: (PreviewBounds, PreviewTransform) -> Unit = { _, _ -> },
    onPreviewCompareStateChanged: (showingOriginal: Boolean, splitEnabled: Boolean, splitFraction: Float) -> Unit = { _, _, _ -> },
    initialTabIndex: Int = 0,
    onSliderFinish: () -> Unit = onPreview,
    onFullscreenChanged: (Boolean) -> Unit = {},
    onFilmEffects: (FilmEffectsState, String?) -> Unit = { _, _ -> },
    onResetFilmEffects: () -> Unit = {}
) {
    val previewStale = state.preview != null && !state.previewCurrent
    val selectionKey = (photoId ?: state.photoName) to (lutId ?: state.lutName)
    val showWbTab = state.raw || state.pipelineVersion == 2
    val tabs = remember(showWbTab) {
        if (showWbTab) listOf(
            InspectorTab.COLOR, InspectorTab.TONE, InspectorTab.LOCAL,
            InspectorTab.FILM, InspectorTab.WB, InspectorTab.EXPORT
        )
        else listOf(
            InspectorTab.COLOR, InspectorTab.TONE, InspectorTab.LOCAL,
            InspectorTab.FILM, InspectorTab.EXPORT
        )
    }
    var activeTab by remember { mutableStateOf(tabs.getOrElse(initialTabIndex) { InspectorTab.COLOR }) }
    if (activeTab !in tabs) activeTab = InspectorTab.COLOR
    var openedLibrary by remember { mutableStateOf<AssetKind?>(null) }
    val useLutLibrary = onSelectSaved != null && (savedLuts.isNotEmpty() || state.lutName != null)
    val onPickLut: () -> Unit = {
        if (useLutLibrary) openedLibrary = AssetKind.LUT else onLut()
    }

    val workbench: @Composable (Modifier, Boolean) -> Unit = { modifier, isLandscape ->
        val sheetShape = if (isLandscape) RoundedCornerShape(24.dp)
        else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

        WorkbenchSheet(modifier = modifier, shape = sheetShape) {
            if (creativeTools != null) {
                creativeTools()
                WorkbenchHairline()
            }

            StudioModeBar(tabs, activeTab) { activeTab = it }

            // Only the controls scroll inside the unified workbench; photo & mode bar stay anchored.
            AnimatedContent(
                targetState = activeTab,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 28 })
                        .togetherWith(fadeOut(tween(120)))
                },
                label = "workbenchTabContent"
            ) { tab ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("adjustment_scroll")
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (onSelectSaved != null) {
                        ImportedLibraryPanel(
                            photos = savedPhotos,
                            luts = savedLuts,
                            photoId = photoId,
                            lutId = lutId,
                            busy = state.busy,
                            onSelect = onSelectSaved,
                            onRemove = onRemoveSaved,
                            onPhoto = onPhoto,
                            onLut = onLut,
                            opened = openedLibrary,
                            onOpenedChange = { openedLibrary = it }
                        )
                    }

                    when (tab) {
                        InspectorTab.COLOR -> {
                            LutFilmstripSection(
                                state = state,
                                savedLuts = savedLuts,
                                lutId = lutId,
                                hasSavedLuts = onSelectSaved != null && savedLuts.isNotEmpty(),
                                onSelectLut = onSelectSaved,
                                onPickLut = onPickLut
                            )
                            SignalFlowSpaceStrip(
                                state = state,
                                onInput = onInput,
                                onOutput = onOutput
                            )
                            WorkbenchHairline()
                            AdjustmentsDeck(state, onStrength, onExposure, onSliderFinish, onPipelineVersion)
                        }
                        InspectorTab.TONE -> {
                            ToneOptionsCard(
                                state = state,
                                onContrast = onContrast,
                                onSaturation = onSaturation,
                                onQuickTone = onQuickTone,
                                onReset = onReset,
                                onPreview = onSliderFinish,
                                onVibrance = onVibrance,
                                onColorDensity = onColorDensity,
                                onPipelineVersion = onPipelineVersion,
                                onHighlightRolloff = onHighlightRolloff,
                                onGamutCompression = onGamutCompression,
                                onHighlights = onHighlights,
                                onShadows = onShadows,
                                onMemoryHsl = onMemoryHsl
                            )
                        }
                        InspectorTab.LOCAL -> {
                            LocalMaskWorkbenchCard(
                                state = state,
                                onAnalyzeScene = onAnalyzeScene,
                                onAddMask = onAddMask,
                                onSelectMask = onSelectMask,
                                onUpdateMask = onUpdateMask,
                                onRemoveMask = onRemoveMask,
                                onToggleMaskOverlay = onToggleMaskOverlay,
                                onPreview = onSliderFinish,
                                onPipelineVersion = onPipelineVersion
                            )
                        }
                        InspectorTab.FILM -> {
                            FilmEffectsPanel(
                                state = state,
                                onFilmEffects = onFilmEffects,
                                onResetFilmEffects = onResetFilmEffects,
                                onPreview = onSliderFinish,
                                onPipelineVersion = onPipelineVersion
                            )
                        }
                        InspectorTab.WB -> {
                            if (showWbTab) {
                                RawWhiteBalanceCard(
                                    state, onManualWhiteBalance, onTemperature, onTint, onSliderFinish
                                )
                            }
                        }
                        InspectorTab.EXPORT -> ExportOptionsCard(state, onJpegQuality)
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.BackgroundBrush)
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                StudioBottomBar(
                    state = state,
                    previewStale = previewStale,
                    onPreview = onPreview,
                    onSave = onSave,
                    onCancel = onCancel,
                    onRetry = onRetry
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .statusBarsPadding()
                    .fillMaxSize()
            ) {
                StudioTopBar(
                    state = state,
                    onPhoto = onPhoto,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )

                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    if (maxWidth >= 640.dp && maxWidth > maxHeight) {
                        val compactPreview = maxHeight < 240.dp
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            PreviewSection(
                                state, previewStale, onPhoto,
                                modifier = Modifier.weight(1.12f).fillMaxHeight(),
                                compact = compactPreview, selectionKey = selectionKey,
                                gpuPreviewSlot = gpuPreviewSlot,
                                detailTile = detailTile,
                                onZoomViewportChanged = onZoomViewportChanged,
                                onPreviewCompareStateChanged = onPreviewCompareStateChanged,
                                onFullscreenChanged = onFullscreenChanged
                            )
                            workbench(Modifier.weight(1f).fillMaxHeight(), true)
                        }
                    } else {
                        val previewHeight = minOf(maxWidth * 0.78f, maxHeight * 0.45f, 380.dp)
                            .coerceAtLeast(100.dp)
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PreviewSection(
                                state, previewStale, onPhoto,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(previewHeight),
                                compact = previewHeight < 215.dp, selectionKey = selectionKey,
                                gpuPreviewSlot = gpuPreviewSlot,
                                detailTile = detailTile,
                                onZoomViewportChanged = onZoomViewportChanged,
                                onPreviewCompareStateChanged = onPreviewCompareStateChanged,
                                onFullscreenChanged = onFullscreenChanged
                            )
                            workbench(Modifier.weight(1f).fillMaxWidth(), false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkbenchHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.75.dp)
            .background(StudioPalette.Hairline)
    )
}

@Composable
private fun StudioTopBar(
    state: EditorState,
    onPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasPhoto = state.photoName != null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        AlphaApertureMark(sizeDp = 25)
        if (!hasPhoto) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "LUT Studio",
                    color = StudioPalette.InkPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(StudioPalette.CopperTint)
                        .border(0.7.dp, StudioPalette.CopperBorder, RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "α",
                        color = StudioPalette.Copper,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = state.photoName.orEmpty(),
                        modifier = Modifier.weight(1f, fill = false),
                        color = StudioPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FormatBadge(isRaw = state.raw)
                    state.sourceInfo?.let { info ->
                        if (info.width != null && info.height != null) {
                            Text(
                                text = "${info.width}×${info.height}",
                                color = StudioPalette.InkTertiary,
                                fontSize = 10.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
            PorcelainPillButton(
                onClick = onPhoto,
                enabled = !state.busy,
                modifier = Modifier.heightIn(min = 33.dp),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
            ) {
                PhotoIcon(color = if (state.busy) StudioPalette.InkDisabled else StudioPalette.InkSecondary, sizeDp = 13)
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "换照片",
                    color = if (state.busy) StudioPalette.InkDisabled else StudioPalette.InkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun PreviewSection(
    state: EditorState,
    previewStale: Boolean,
    onPhoto: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    selectionKey: Any? = state.photoName,
    gpuPreviewSlot: (@Composable (Modifier) -> Unit)? = null,
    detailTile: DetailTileOverlay? = null,
    onZoomViewportChanged: (PreviewBounds, PreviewTransform) -> Unit = { _, _ -> },
    onPreviewCompareStateChanged: (showingOriginal: Boolean, splitEnabled: Boolean, splitFraction: Float) -> Unit = { _, _, _ -> },
    onFullscreenChanged: (Boolean) -> Unit = {}
) {
    var heldOriginal by remember(selectionKey, state.preview, state.originalPreview) { mutableStateOf(false) }
    var pinnedOriginal by remember(selectionKey, state.preview, state.originalPreview) { mutableStateOf(false) }
    var split by remember(selectionKey) { mutableStateOf(false) }
    var splitFraction by remember(selectionKey) { mutableStateOf(0.5f) }
    var fullscreen by remember(selectionKey) { mutableStateOf(false) }
    val zoom = remember(selectionKey) { PhotoZoomState() }
    val canCompare = (state.preview != null && state.originalPreview != null) || state.gpuPreviewActive
    val showingOriginal = canCompare && (heldOriginal || pinnedOriginal)
    androidx.compose.runtime.SideEffect {
        onPreviewCompareStateChanged(showingOriginal, split, splitFraction)
    }

    if (state.preview != null) {
        val frameShape = RoundedCornerShape(12.dp)
        Column(
            modifier = modifier.testTag("photo_preview"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Pure unobstructed zero-chroma dark photo stage (no permanent corner/bottom pills over pixels)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(frameShape)
                    .background(StudioPalette.PhotoStageLoaded)
                    .padding(2.dp),
                contentAlignment = Alignment.Center
            ) {
                ZoomablePhoto(
                    bitmap = if (showingOriginal && state.originalPreview != null) state.originalPreview else state.preview,
                    showingOriginal = showingOriginal,
                    canCompare = canCompare,
                    zoom = zoom,
                    onHoldOriginal = { heldOriginal = it },
                    modifier = Modifier.fillMaxSize(),
                    originalBitmap = state.originalPreview,
                    split = split,
                    gpuSurfaceSlot = gpuPreviewSlot,
                    gpuReady = state.gpuPreviewActive,
                    detailTile = detailTile,
                    onSplitFractionChanged = { f ->
                        if (splitFraction != f) {
                            splitFraction = f
                            onPreviewCompareStateChanged(showingOriginal, split, f)
                        }
                    },
                    onZoomChanged = onZoomViewportChanged
                )
            }

            // Slim preview utility bar anchored below the image (zero overlap with photo)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioPalette.GlassCardStrong)
                    .border(0.75.dp, StudioPalette.Hairline, RoundedCornerShape(12.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (canCompare) {
                    Row(
                        modifier = Modifier
                            .height(28.dp)
                            .clip(CircleShape)
                            .background(StudioPalette.RecessedTrackSubtle)
                            .border(0.75.dp, StudioPalette.Hairline, CircleShape)
                            .padding(horizontal = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (showingOriginal) StudioPalette.ObsidianBottom else Color.Transparent)
                                .clickable { pinnedOriginal = !pinnedOriginal }
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CompareIcon(color = if (showingOriginal) Color.White else StudioPalette.InkPrimary)
                            Text(
                                text = if (showingOriginal) "原图" else "对比",
                                color = if (showingOriginal) Color.White else StudioPalette.InkPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .width(0.8.dp)
                                .height(11.dp)
                                .background(StudioPalette.HairlineStrong)
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (split) StudioPalette.CopperTint else Color.Transparent)
                                .clickable { split = !split }
                                .semantics { contentDescription = "滑动对比" }
                                .padding(horizontal = 6.dp, vertical = 3.5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SplitCompareIcon(
                                color = if (split) StudioPalette.Copper else StudioPalette.InkPrimary,
                                sizeDp = 12
                            )
                        }
                    }
                }

                if (previewStale) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(StudioPalette.CopperTint)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(StudioPalette.Copper)
                        )
                        Text(
                            text = "待更新",
                            color = StudioPalette.Copper,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                } else if (state.gpuPreviewActive) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(StudioPalette.StatusEmeraldBg)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(StudioPalette.StatusEmerald)
                        )
                        Text(
                            text = "GPU",
                            color = StudioPalette.StatusEmerald,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                Spacer(Modifier.weight(1f, fill = true))

                PhotoPreviewControls(
                    zoom = zoom,
                    onFullscreen = {
                        fullscreen = true
                        onFullscreenChanged(true)
                    }
                )
            }
        }
    } else {
        val stageShape = RoundedCornerShape(20.dp)
        Box(
            modifier = modifier
                .testTag("photo_preview")
                .shadow(
                    elevation = 8.dp,
                    shape = stageShape,
                    ambientColor = StudioPalette.ShadowAmbient,
                    spotColor = StudioPalette.ShadowSpot
                )
                .clip(stageShape)
                .background(StudioPalette.PhotoStage)
                .border(1.dp, StudioPalette.GlassBorderBrush, stageShape),
            contentAlignment = Alignment.Center
        ) {
            // Sunlit Prism Gallery Light-Table Backdrop
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Warm copper-apricot & glacier-blue optical caustic scatter
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xD8FFFFFF), Color(0x44FFFFFF), Color.Transparent),
                        center = Offset(size.width * 0.50f, size.height * 0.42f),
                        radius = size.maxDimension * 0.80f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x2CD9632B), Color(0x0CD9632B), Color.Transparent),
                        center = Offset(size.width * 0.24f, size.height * 0.26f),
                        radius = size.minDimension * 0.55f
                    ),
                    radius = size.minDimension * 0.55f,
                    center = Offset(size.width * 0.24f, size.height * 0.26f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x264672A8), Color(0x0A4672A8), Color.Transparent),
                        center = Offset(size.width * 0.78f, size.height * 0.72f),
                        radius = size.minDimension * 0.55f
                    ),
                    radius = size.minDimension * 0.55f,
                    center = Offset(size.width * 0.78f, size.height * 0.72f)
                )

                // Viewfinder corners
                val inset = 15.dp.toPx()
                val corner = 12.dp.toPx()
                val stroke = 1.2.dp.toPx()
                val bracket = StudioPalette.InkTertiary.copy(alpha = 0.36f)
                drawLine(bracket, Offset(inset, inset), Offset(inset + corner, inset), stroke, StrokeCap.Round)
                drawLine(bracket, Offset(inset, inset), Offset(inset, inset + corner), stroke, StrokeCap.Round)
                drawLine(bracket, Offset(size.width - inset - corner, inset), Offset(size.width - inset, inset), stroke, StrokeCap.Round)
                drawLine(bracket, Offset(size.width - inset, inset), Offset(size.width - inset, inset + corner), stroke, StrokeCap.Round)
                drawLine(bracket, Offset(inset, size.height - inset), Offset(inset + corner, size.height - inset), stroke, StrokeCap.Round)
                drawLine(bracket, Offset(inset, size.height - inset - corner), Offset(inset, size.height - inset), stroke, StrokeCap.Round)
                drawLine(bracket, Offset(size.width - inset - corner, size.height - inset), Offset(size.width - inset, size.height - inset), stroke, StrokeCap.Round)
                drawLine(bracket, Offset(size.width - inset, size.height - inset - corner), Offset(size.width - inset, size.height - inset), stroke, StrokeCap.Round)
            }

            if (!compact && state.photoName == null) {
                Text(
                    text = "α · S-LOG3",
                    color = StudioPalette.InkTertiary.copy(alpha = 0.72f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.9.sp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 24.dp, top = 16.dp)
                )
                Text(
                    text = "3D CUBE",
                    color = StudioPalette.InkTertiary.copy(alpha = 0.72f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.9.sp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 24.dp, top = 16.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 8.dp else 14.dp)
            ) {
                if (!compact) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .shadow(6.dp, CircleShape, ambientColor = StudioPalette.ShadowAmbient, spotColor = StudioPalette.ShadowSpot)
                            .clip(CircleShape)
                            .background(StudioPalette.GlassCardStrong)
                            .border(1.dp, StudioPalette.GlassBorderBrush, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.photoName == null) {
                            AlphaApertureMark(sizeDp = 28)
                        } else {
                            CubeLutIcon(color = StudioPalette.Copper, sizeDp = 21)
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                }
                Text(
                    text = if (state.photoName == null) "让色彩，成为风格" else "照片已就绪",
                    color = StudioPalette.InkPrimary,
                    fontSize = if (compact) 15.5.sp else 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (state.photoName == null) {
                        if (compact) "支持 Sony ARW 与 JPEG" else "支持 Sony ARW 与 JPEG 原片调色"
                    } else {
                        "在下方滑选胶片风格并匹配色彩空间"
                    },
                    color = StudioPalette.InkSecondary,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center
                )
                if (state.photoName == null) {
                    Spacer(Modifier.height(if (compact) 8.dp else 13.dp))
                    SapphireHeroButton(
                        onClick = onPhoto,
                        enabled = !state.busy,
                        modifier = Modifier.heightIn(min = if (compact) 36.dp else 40.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (state.busy) StudioPalette.InkDisabled else StudioPalette.CopperSoft)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "选择照片",
                            color = if (state.busy) StudioPalette.InkDisabled else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    if (fullscreen && state.preview != null) {
        FullscreenPhotoPreview(
            bitmap = if (showingOriginal && state.originalPreview != null) state.originalPreview else state.preview,
            name = state.photoName ?: "照片预览",
            showingOriginal = showingOriginal,
            canCompare = canCompare,
            previewStale = previewStale,
            onHoldOriginal = { heldOriginal = it },
            onToggleOriginal = { pinnedOriginal = !pinnedOriginal },
            onClose = {
                fullscreen = false
                heldOriginal = false
                onFullscreenChanged(false)
            },
            originalBitmap = state.originalPreview,
            detailTile = detailTile,
            onZoomChanged = onZoomViewportChanged
        )
    }
}

@Composable
private fun StudioModeBar(
    tabs: List<InspectorTab>,
    activeTab: InspectorTab,
    onSelect: (InspectorTab) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = tab == activeTab
                val ink by animateColorAsState(
                    targetValue = if (selected) StudioPalette.Copper else StudioPalette.InkSecondary,
                    animationSpec = tween(160),
                    label = "modeTabInk"
                )
                val tabWeight = if (tab == InspectorTab.WB) 1.22f else 1f
                Column(
                    modifier = Modifier
                        .weight(tabWeight)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(tab) }
                        .padding(top = 6.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        when (tab) {
                            InspectorTab.COLOR -> TabColorIcon(ink, 11)
                            InspectorTab.TONE -> TabToneIcon(ink, 11)
                            InspectorTab.LOCAL -> TabMaskIcon(ink, 11)
                            InspectorTab.FILM -> TabFilmIcon(ink, 11)
                            InspectorTab.WB -> TabWbIcon(ink, 11)
                            InspectorTab.EXPORT -> TabExportIcon(ink, 11)
                        }
                        Text(
                            text = tab.title,
                            color = ink,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(if (selected) 20.dp else 0.dp)
                            .height(2.2.dp)
                            .clip(CircleShape)
                            .background(if (selected) StudioPalette.Copper else Color.Transparent)
                    )
                }
            }
        }
        WorkbenchHairline()
    }
}

@Composable
private fun LutFilmstripSection(
    state: EditorState,
    savedLuts: List<SavedAsset>,
    lutId: String?,
    hasSavedLuts: Boolean,
    onSelectLut: ((SavedAsset) -> Unit)?,
    onPickLut: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "色彩风格",
                color = StudioPalette.InkPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (state.lutName != null) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(CircleShape)
                        .background(StudioPalette.CopperTint)
                        .border(0.7.dp, StudioPalette.CopperBorder, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = state.lutName,
                        color = StudioPalette.Copper,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (state.lutName != null) Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(StudioPalette.RecessedTrackSubtle)
                    .border(0.75.dp, StudioPalette.Hairline, CircleShape)
                    .clickable(enabled = !state.busy, onClick = onPickLut)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = when {
                        state.lutName != null -> "更换 LUT"
                        hasSavedLuts -> "选择 LUT"
                        else -> "导入 CUBE"
                    },
                    color = if (state.busy) StudioPalette.InkDisabled else StudioPalette.Copper,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Horizontal 35mm Filmstrip LUT Cards
        val orderedLuts = remember(savedLuts) {
            savedLuts.sortedWith(compareByDescending<SavedAsset> { it.favorite }.thenBy { it.name })
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (orderedLuts.isNotEmpty() && onSelectLut != null) {
                orderedLuts.forEach { asset ->
                    val selected = asset.id == lutId || (lutId == null && asset.name == state.lutName)
                    FilmstripLutCard(
                        name = asset.name,
                        selected = selected,
                        favorite = asset.favorite,
                        enabled = !state.busy,
                        onClick = { onSelectLut(asset) }
                    )
                }
                AddLutFilmCard(
                    label = "更多 LUT",
                    enabled = !state.busy,
                    onClick = onPickLut
                )
            } else if (state.lutName != null) {
                FilmstripLutCard(
                    name = state.lutName,
                    selected = true,
                    favorite = false,
                    enabled = !state.busy,
                    onClick = onPickLut
                )
                AddLutFilmCard(
                    label = "更换 LUT",
                    enabled = !state.busy,
                    onClick = onPickLut
                )
            } else {
                AddLutFilmCard(
                    label = "导入 .cube",
                    enabled = !state.busy,
                    highlighted = true,
                    onClick = onPickLut
                )
                listOf("胶片暖调", "青橙电影", "日系柔和").forEach { ghost ->
                    GhostLutCard(ghost, enabled = !state.busy, onClick = onPickLut)
                }
            }
        }
    }
}

@Composable
private fun FilmstripLutCard(
    name: String,
    selected: Boolean,
    favorite: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val gradientColors = remember(name) { lutFilmGradient(name) }
    val shape = RoundedCornerShape(13.dp)
    Column(
        modifier = Modifier
            .width(78.dp)
            .clip(shape)
            .background(if (selected) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
            .border(
                width = if (selected) 1.4.dp else 0.75.dp,
                color = if (selected) StudioPalette.Copper else StudioPalette.Hairline,
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Brush.linearGradient(gradientColors))
        ) {
            if (favorite) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(Color(0xA6FFFFFF)),
                    contentAlignment = Alignment.Center
                ) {
                    StarVectorIcon(filled = true, color = StudioPalette.StarGold, sizeDp = 9)
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
        Text(
            text = name.removeSuffix(".cube").removeSuffix(".CUBE"),
            color = if (selected) StudioPalette.Copper else StudioPalette.InkPrimary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun AddLutFilmCard(
    label: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(13.dp)
    Column(
        modifier = Modifier
            .width(80.dp)
            .height(54.dp)
            .clip(shape)
            .background(if (highlighted) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
            .border(
                width = 0.85.dp,
                color = if (highlighted) StudioPalette.CopperBorder else StudioPalette.HairlineStrong,
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CubeLutIcon(color = if (highlighted) StudioPalette.Copper else StudioPalette.InkSecondary, sizeDp = 15)
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = if (highlighted) StudioPalette.Copper else StudioPalette.InkSecondary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun GhostLutCard(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = remember(label) { lutFilmGradient(label).map { it.copy(alpha = 0.35f) } }
    val shape = RoundedCornerShape(13.dp)
    Column(
        modifier = Modifier
            .width(74.dp)
            .clip(shape)
            .background(StudioPalette.RecessedTrackSubtle.copy(alpha = 0.65f))
            .border(0.75.dp, StudioPalette.Hairline, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Brush.linearGradient(colors))
        )
        Text(
            text = label,
            color = StudioPalette.InkTertiary,
            fontSize = 10.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SignalFlowSpaceStrip(
    state: EditorState,
    onInput: (Int) -> Unit,
    onOutput: (Int) -> Unit
) {
    val enabled = state.lutName != null && !state.busy
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "输入空间",
                    color = StudioPalette.InkTertiary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
                SegmentedPorcelainControl(
                    options = listOf(0 to "sRGB", 1 to "S-Log3 / S-Gamut3.Cine"),
                    selected = state.input,
                    enabled = enabled,
                    onSelect = onInput,
                    modifier = Modifier.fillMaxWidth(),
                    pillHeight = 29.dp,
                    fontSizeSp = 9.8f
                )
            }
            Text(
                text = "→",
                color = StudioPalette.InkTertiary,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 13.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "输出空间",
                    color = StudioPalette.InkTertiary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
                SegmentedPorcelainControl(
                    options = listOf(0 to "sRGB", 2 to "Rec.709 / Gamma 2.4"),
                    selected = state.output,
                    enabled = enabled,
                    onSelect = onOutput,
                    modifier = Modifier.fillMaxWidth(),
                    pillHeight = 29.dp,
                    fontSizeSp = 9.8f
                )
            }
        }

        if (state.lutName != null && (state.input == null || state.output == null)) {
            InlineBanner(
                text = "按 LUT 作者说明选择输入与输出空间",
                backgroundColor = StudioPalette.RecessedTrackSubtle,
                textColor = StudioPalette.InkSecondary
            )
        }

        if (state.photoName != null && !state.raw && state.input == 1) {
            InlineBanner(
                text = "此 LUT 仅适用于 RAW 显影链路；JPEG 请选择 sRGB 输入",
                backgroundColor = StudioPalette.StatusRoseBg,
                textColor = StudioPalette.StatusRose
            )
        }
    }
}

@Composable
private fun AdjustmentsDeck(
    state: EditorState,
    onStrength: (Float) -> Unit,
    onExposure: (Float) -> Unit,
    onPreview: () -> Unit,
    onPipelineVersion: (Int) -> Unit = {}
) {
    val sliderEnabled = state.canRender && !state.busy

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OpticalDialSlider(
            label = "LUT 强度",
            valueLabel = "${(state.strength * 100).toInt()}%",
            value = state.strength,
            range = 0f..1f,
            enabled = sliderEnabled,
            onChange = onStrength,
            onFinish = onPreview,
            defaultValue = 1f,
            style = SliderStyle.STANDARD,
            icon = { tint -> StrengthIcon(color = tint, sizeDp = 13) }
        )

        OpticalDialSlider(
            label = "曝光",
            valueLabel = String.format(Locale.CHINA, "%+.1f EV", state.exposure),
            value = state.exposure,
            range = -4f..4f,
            enabled = sliderEnabled,
            onChange = onExposure,
            onFinish = onPreview,
            defaultValue = 0f,
            style = SliderStyle.EXPOSURE,
            icon = { tint -> ExposureSunIcon(color = tint, sizeDp = 13) }
        )

        WorkbenchHairline()

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "处理版本",
                color = StudioPalette.InkSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            SegmentedPorcelainControl(
                options = listOf(1 to "v1 经典", 2 to "v2 进阶"),
                selected = state.pipelineVersion,
                enabled = !state.busy,
                onSelect = onPipelineVersion,
                modifier = Modifier.fillMaxWidth(),
                pillHeight = 32.dp,
                fontSizeSp = 11.5f
            )
        }
    }
}

@Composable
internal fun ToneOptionsCard(
    state: EditorState,
    onContrast: (Float) -> Unit,
    onSaturation: (Float) -> Unit,
    onQuickTone: (QuickTone) -> Unit,
    onReset: () -> Unit,
    onPreview: () -> Unit,
    onVibrance: (Float) -> Unit = {},
    onColorDensity: (Float) -> Unit = {},
    onPipelineVersion: (Int) -> Unit = {},
    onHighlightRolloff: (Float) -> Unit = {},
    onGamutCompression: (Float) -> Unit = {},
    onHighlights: (Float) -> Unit = {},
    onShadows: (Float) -> Unit = {},
    onMemoryHsl: (MemoryHslState) -> Unit = {}
) {
    val enabled = state.canRender && !state.busy
    val v2Enabled = enabled && state.pipelineVersion == 2
    val activeQuickTone = QuickTone.entries.firstOrNull { mode ->
        abs(state.contrast - mode.contrast) < 0.01f && abs(state.saturation - mode.saturation) < 0.01f
    }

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
            Text(
                text = "色调微调",
                modifier = Modifier.weight(1f),
                color = StudioPalette.InkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            PorcelainPillButton(
                onClick = onReset,
                enabled = enabled,
                modifier = Modifier.heightIn(min = 31.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                ResetIcon(color = if (enabled) StudioPalette.InkSecondary else StudioPalette.InkDisabled)
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "重置参数",
                    color = if (enabled) StudioPalette.InkPrimary else StudioPalette.InkDisabled,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 4 Visual Tone Art Cards (replaces old segmented pills)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickTone.entries.forEach { mode ->
                val selected = mode == activeQuickTone
                val cardGradient = when (mode) {
                    QuickTone.NATURAL -> listOf(Color(0xFF7B90A6), Color(0xFFD5C4A7))
                    QuickTone.SOFT -> listOf(Color(0xFFBDB3A7), Color(0xFFE7DCD0))
                    QuickTone.VIVID -> listOf(Color(0xFF3E7CB1), Color(0xFFE07D54))
                    QuickTone.MONO -> listOf(Color(0xFF282A30), Color(0xFFC8C7C3))
                }
                val shape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(if (selected) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                        .border(
                            width = if (selected) 1.35.dp else 0.75.dp,
                            color = if (selected) StudioPalette.Copper else StudioPalette.Hairline,
                            shape = shape
                        )
                        .clickable(enabled = enabled) { onQuickTone(mode) }
                        .padding(5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Brush.linearGradient(cardGradient))
                    )
                    Text(
                        text = mode.title,
                        color = when {
                            !enabled -> StudioPalette.InkDisabled
                            selected -> StudioPalette.Copper
                            else -> StudioPalette.InkPrimary
                        },
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        WorkbenchHairline()

        OpticalDialSlider(
            label = "对比度",
            valueLabel = "${(state.contrast * 100).toInt()}%",
            value = state.contrast,
            range = 0.5f..1.5f,
            enabled = enabled,
            onChange = onContrast,
            onFinish = onPreview,
            defaultValue = 1f,
            style = SliderStyle.STANDARD,
            icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 13) }
        )

        OpticalDialSlider(
            label = "饱和度",
            valueLabel = "${(state.saturation * 100).toInt()}%",
            value = state.saturation,
            range = 0f..2f,
            enabled = enabled,
            onChange = onSaturation,
            onFinish = onPreview,
            defaultValue = 1f,
            style = SliderStyle.SATURATION,
            icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 13) }
        )

        OpticalDialSlider(
            label = "自然饱和度",
            valueLabel = String.format(Locale.CHINA, "%+.0f%%", state.vibrance * 100f),
            value = state.vibrance,
            range = -1f..1f,
            enabled = v2Enabled,
            onChange = onVibrance,
            onFinish = onPreview,
            defaultValue = 0f,
            style = SliderStyle.SATURATION,
            icon = { tint -> VibranceSparkIcon(color = tint, sizeDp = 13) }
        )

        OpticalDialSlider(
            label = "色彩密度",
            valueLabel = "${(state.colorDensity * 100).toInt()}%",
            value = state.colorDensity,
            range = 0f..1f,
            enabled = v2Enabled,
            onChange = onColorDensity,
            onFinish = onPreview,
            defaultValue = 0f,
            style = SliderStyle.STANDARD,
            icon = { tint -> ColorDensityIcon(color = tint, sizeDp = 13) }
        )

        WorkbenchHairline()

        Text(
            text = "宽容度与光影",
            color = StudioPalette.InkPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )

        OpticalDialSlider(
            label = "高光",
            valueLabel = String.format(Locale.CHINA, "%+.0f%%", state.highlights * 100f),
            value = state.highlights,
            range = -1f..1f,
            enabled = v2Enabled,
            onChange = onHighlights,
            onFinish = onPreview,
            defaultValue = 0f,
            style = SliderStyle.STANDARD,
            icon = { tint -> HighlightsIcon(color = tint, sizeDp = 13) }
        )

        OpticalDialSlider(
            label = "阴影",
            valueLabel = String.format(Locale.CHINA, "%+.0f%%", state.shadows * 100f),
            value = state.shadows,
            range = -1f..1f,
            enabled = v2Enabled,
            onChange = onShadows,
            onFinish = onPreview,
            defaultValue = 0f,
            style = SliderStyle.STANDARD,
            icon = { tint -> ShadowsIcon(color = tint, sizeDp = 13) }
        )

        OpticalDialSlider(
            label = "高光柔降",
            valueLabel = "${(state.highlightRolloff * 100).toInt()}%",
            value = state.highlightRolloff,
            range = 0f..1f,
            enabled = v2Enabled,
            onChange = onHighlightRolloff,
            onFinish = onPreview,
            defaultValue = 0.35f,
            style = SliderStyle.STANDARD,
            icon = { tint -> HighlightsIcon(color = tint, sizeDp = 13) }
        )

        OpticalDialSlider(
            label = "色域保护",
            valueLabel = "${(state.gamutCompression * 100).toInt()}%",
            value = state.gamutCompression,
            range = 0f..1f,
            enabled = v2Enabled,
            onChange = onGamutCompression,
            onFinish = onPreview,
            defaultValue = 1f,
            style = SliderStyle.SATURATION,
            icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 13) }
        )

        WorkbenchHairline()

        MemoryHslSection(
            hsl = state.memoryHsl,
            enabled = v2Enabled,
            onChange = onMemoryHsl,
            onFinish = onPreview
        )

        if (state.pipelineVersion != 2) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.RecessedTrackSubtle,
                shape = RoundedCornerShape(11.dp),
                border = BorderStroke(0.75.dp, StudioPalette.Hairline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "当前为 v1 经典引擎；切换 v2 进阶可启用 S 曲线与自然饱和度/色彩密度。",
                        modifier = Modifier.weight(1f),
                        color = StudioPalette.InkSecondary,
                        fontSize = 10.5.sp,
                        lineHeight = 14.5.sp
                    )
                    PorcelainPillButton(
                        onClick = { onPipelineVersion(2) },
                        enabled = !state.busy,
                        emphasized = true,
                        modifier = Modifier.heightIn(min = 28.dp),
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "切至 v2",
                            color = if (!state.busy) StudioPalette.Copper else StudioPalette.InkDisabled,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Text(
            text = "v2 进阶采用胶片 S 曲线与 OKLab 色彩（自然饱和度保护肤色、色彩密度增强胶片厚重感）；重置保留文件、色彩空间、处理版本与导出质量。",
            color = StudioPalette.InkTertiary,
            fontSize = 10.5.sp,
            lineHeight = 15.sp
        )
    }
}

@Composable
internal fun RawWhiteBalanceCard(
    state: EditorState,
    onManualWhiteBalance: (Boolean) -> Unit,
    onTemperature: (Float) -> Unit,
    onTint: (Float) -> Unit,
    onPreview: () -> Unit
) {
    val controlsEnabled = state.canRender && !state.busy

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPalette.WorkbenchBg),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (state.manualWhiteBalance) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                    .border(0.75.dp, if (state.manualWhiteBalance) StudioPalette.CopperBorder else StudioPalette.Hairline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                TemperatureIcon(
                    color = if (state.manualWhiteBalance) StudioPalette.Copper else StudioPalette.InkSecondary,
                    sizeDp = 13
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (state.raw) "RAW 白平衡" else "白平衡",
                    color = StudioPalette.InkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when {
                        state.manualWhiteBalance && state.pipelineVersion == 2 -> "手动色温与色调（线性 Bradford）"
                        state.manualWhiteBalance -> "手动色温与色调"
                        state.raw -> "使用相机拍摄设置"
                        else -> "保持原片白平衡"
                    },
                    color = StudioPalette.InkSecondary,
                    fontSize = 11.5.sp
                )
            }
            Switch(
                checked = state.manualWhiteBalance,
                onCheckedChange = onManualWhiteBalance,
                enabled = controlsEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = StudioPalette.Copper,
                    checkedBorderColor = StudioPalette.Copper,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = StudioPalette.RecessedTrack,
                    uncheckedBorderColor = StudioPalette.HairlineStrong,
                    disabledCheckedThumbColor = StudioPalette.BackgroundBase,
                    disabledCheckedTrackColor = StudioPalette.InkDisabled,
                    disabledUncheckedThumbColor = StudioPalette.BackgroundBase,
                    disabledUncheckedTrackColor = StudioPalette.RecessedTrackSubtle,
                    disabledUncheckedBorderColor = StudioPalette.Hairline
                )
            )
        }

        if (state.manualWhiteBalance) {
            WorkbenchHairline()
            OpticalDialSlider(
                label = "色温",
                valueLabel = "${state.temperature.toInt()} K",
                value = state.temperature,
                range = 2000f..10000f,
                enabled = controlsEnabled,
                onChange = onTemperature,
                onFinish = onPreview,
                defaultValue = if (state.raw) 5500f else 6500f,
                style = SliderStyle.TEMPERATURE,
                icon = { tint -> TemperatureIcon(color = tint, sizeDp = 13) }
            )
            OpticalDialSlider(
                label = "色调",
                valueLabel = String.format(Locale.CHINA, "%+.0f", state.tint),
                value = state.tint,
                range = -100f..100f,
                enabled = controlsEnabled,
                onChange = onTint,
                onFinish = onPreview,
                defaultValue = 0f,
                style = SliderStyle.TINT,
                icon = { tint -> TintDropletIcon(color = tint, sizeDp = 13) }
            )
        }
    }
}

@Composable
internal fun ExportOptionsCard(state: EditorState, onQuality: (Int) -> Unit) {
    val qualityOptions = listOf(95 to "标准 · 95", 98 to "精细 · 98", 100 to "最高 · 100")
    val enabled = !state.busy

    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "照片导出",
                modifier = Modifier.weight(1f),
                color = StudioPalette.InkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "JPEG 质量",
                color = StudioPalette.InkTertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }

        // 3-Column Print Specification Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            qualityOptions.forEach { (q, title) ->
                val selected = state.jpegQuality == q
                val shape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(if (selected) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                        .border(
                            width = if (selected) 1.35.dp else 0.75.dp,
                            color = if (selected) StudioPalette.Copper else StudioPalette.Hairline,
                            shape = shape
                        )
                        .clickable(enabled = enabled) { onQuality(q) }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "$q",
                        color = when {
                            !enabled -> StudioPalette.InkDisabled
                            selected -> StudioPalette.Copper
                            else -> StudioPalette.InkPrimary
                        },
                        style = TextStyle(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        )
                    )
                    Text(
                        text = title,
                        color = if (selected) StudioPalette.Copper else StudioPalette.InkSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        Text(
            text = "保留完整像素尺寸。JPEG 仍为有损格式，100 也不代表无损；文件大小不等于画质。",
            color = StudioPalette.InkSecondary,
            fontSize = 11.sp,
            lineHeight = 15.5.sp
        )

        state.sourceInfo?.let { info ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.RecessedTrackSubtle,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.75.dp, StudioPalette.Hairline)
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("原文件", color = StudioPalette.InkSecondary, fontSize = 11.5.sp)
                        Text(
                            text = formatFileSize(info.totalBytes),
                            color = StudioPalette.InkPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                    if (info.primaryJpegBytes != null && info.appendedBytes > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("图像主体 / 附加数据", color = StudioPalette.InkSecondary, fontSize = 11.5.sp)
                            Text(
                                text = "${formatFileSize(info.primaryJpegBytes)} / ${formatFileSize(info.appendedBytes)}",
                                color = StudioPalette.InkPrimary,
                                fontSize = 11.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Text(
                            text = if (info.xiaomiEditData)
                                "检测到小米相册编辑附加数据。导出成片不携带这部分；已导入照片仍保留完整原文件。"
                            else
                                "原文件含附加数据，导出成片不携带这部分；已导入照片仍保留完整原文件。",
                            color = StudioPalette.InkTertiary,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }

        state.lastExport?.let {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.StatusEmeraldBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.85.dp, StudioPalette.StatusEmeraldBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CheckIcon(color = StudioPalette.StatusEmerald)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "最近一次保存",
                            color = StudioPalette.StatusEmerald,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = it.summary,
                            color = StudioPalette.InkPrimary,
                            fontSize = 11.5.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }

        Text(
            text = "成片保存到系统相册 Pictures/SonyLUTStudio；已导入 LUT 继续保存在 App 文件库。",
            color = StudioPalette.InkTertiary,
            fontSize = 10.5.sp,
            lineHeight = 15.sp
        )
    }
}

@Composable
private fun InlineBanner(
    text: String,
    backgroundColor: Color,
    textColor: Color
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = backgroundColor,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = textColor,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
    }
}

@Composable
private fun MemoryHslSection(
    hsl: MemoryHslState,
    enabled: Boolean,
    onChange: (MemoryHslState) -> Unit,
    onFinish: () -> Unit
) {
    var selectedBand by remember { mutableStateOf(0) }
    val bands = listOf(
        Triple(0, "肤色橙", Color(0xFFE08C58)),
        Triple(1, "天空蓝", Color(0xFF4A83C8)),
        Triple(2, "植物绿", Color(0xFF4A9E62))
    )
    val current = when (selectedBand) {
        0 -> hsl.skin
        1 -> hsl.sky
        else -> hsl.foliage
    }
    fun updateCurrent(next: HslBandState) {
        onChange(
            when (selectedBand) {
                0 -> hsl.copy(skin = next)
                1 -> hsl.copy(sky = next)
                else -> hsl.copy(foliage = next)
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "记忆色 HSL",
                modifier = Modifier.weight(1f),
                color = StudioPalette.InkPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (!current.isNeutral()) {
                PorcelainPillButton(
                    onClick = {
                        updateCurrent(HslBandState())
                        onFinish()
                    },
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 26.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("重置此色", color = StudioPalette.Copper, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            bands.forEach { (idx, title, swatch) ->
                val isSel = selectedBand == idx
                val bandState = when (idx) {
                    0 -> hsl.skin
                    1 -> hsl.sky
                    else -> hsl.foliage
                }
                val shape = RoundedCornerShape(12.dp)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(if (isSel) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                        .border(
                            width = if (isSel) 1.25.dp else 0.75.dp,
                            color = if (isSel) StudioPalette.Copper else StudioPalette.Hairline,
                            shape = shape
                        )
                        .clickable { selectedBand = idx }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(swatch)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = title,
                        color = if (isSel) StudioPalette.Copper else StudioPalette.InkPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                    if (!bandState.isNeutral()) {
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(StudioPalette.Copper)
                        )
                    }
                }
            }
        }

        OpticalDialSlider(
            label = "色相",
            valueLabel = String.format(Locale.CHINA, "%+.0f°", current.hue * 25f),
            value = current.hue,
            range = -1f..1f,
            enabled = enabled,
            onChange = { updateCurrent(current.copy(hue = it)) },
            onFinish = onFinish,
            defaultValue = 0f,
            style = SliderStyle.STANDARD
        )
        OpticalDialSlider(
            label = "饱和度",
            valueLabel = String.format(Locale.CHINA, "%+.0f%%", current.saturation * 100f),
            value = current.saturation,
            range = -1f..1f,
            enabled = enabled,
            onChange = { updateCurrent(current.copy(saturation = it)) },
            onFinish = onFinish,
            defaultValue = 0f,
            style = SliderStyle.SATURATION
        )
        OpticalDialSlider(
            label = "明度",
            valueLabel = String.format(Locale.CHINA, "%+.0f%%", current.luminance * 100f),
            value = current.luminance,
            range = -1f..1f,
            enabled = enabled,
            onChange = { updateCurrent(current.copy(luminance = it)) },
            onFinish = onFinish,
            defaultValue = 0f,
            style = SliderStyle.STANDARD
        )
    }
}

/**
 * Vertical-Paddle Hasselblad / Apple Photos Optical Dial Slider
 *
 * Replaces generic round ball knobs with a precision architectural tick ruler,
 * recessed spectrum rail, and a vertical frosted-porcelain paddle with copper needle hairline.
 */
@Composable
internal fun OpticalDialSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    defaultValue: Float? = null,
    style: SliderStyle = SliderStyle.STANDARD,
    icon: (@Composable (Color) -> Unit)? = null
) {
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-5f)
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    val defaultFraction = defaultValue?.let { ((it - range.start) / span).coerceIn(0f, 1f) }
    val modified = defaultValue != null && abs(value - defaultValue) > span * 0.005f

    val latestOnChange by rememberUpdatedState(onChange)
    val latestOnFinish by rememberUpdatedState(onFinish)

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                icon(if (enabled) StudioPalette.InkSecondary else StudioPalette.InkDisabled)
            }
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                color = if (enabled) StudioPalette.InkPrimary else StudioPalette.InkDisabled,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .then(
                        if (defaultValue != null && modified && enabled) {
                            Modifier.clickable {
                                latestOnChange(defaultValue)
                                latestOnFinish()
                            }
                        } else Modifier
                    ),
                color = if (modified && enabled) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle,
                shape = CircleShape,
                border = BorderStroke(
                    width = 0.75.dp,
                    color = if (modified && enabled) StudioPalette.CopperBorder else StudioPalette.Hairline
                )
            ) {
                Text(
                    text = valueLabel,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    color = when {
                        !enabled -> StudioPalette.InkDisabled
                        modified -> StudioPalette.Copper
                        else -> StudioPalette.InkSecondary
                    },
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }

        val padPx = with(LocalDensity.current) { 8.dp.toPx() }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .semantics { contentDescription = label }
                .pointerInput(enabled, range, defaultValue) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val usable = (size.width.toFloat() - padPx * 2f).coerceAtLeast(1f)
                        val f = ((offset.x - padPx) / usable).coerceIn(0f, 1f)
                        val snapped = if (defaultFraction != null && abs(f - defaultFraction) < 0.012f) defaultValue!! else range.start + f * span
                        latestOnChange(snapped)
                        latestOnFinish()
                    }
                }
                .pointerInput(enabled, range, defaultValue) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val usable = (size.width.toFloat() - padPx * 2f).coerceAtLeast(1f)
                            val f = ((change.position.x - padPx) / usable).coerceIn(0f, 1f)
                            val snapped = if (defaultFraction != null && abs(f - defaultFraction) < 0.012f) defaultValue!! else range.start + f * span
                            latestOnChange(snapped)
                        },
                        onDragEnd = { latestOnFinish() },
                        onDragCancel = { latestOnFinish() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
            ) {
                val paddleW = 12.dp.toPx()
                val paddleH = 21.dp.toPx()
                val padX = paddleW / 2f + 2.dp.toPx()
                val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                val centerY = size.height / 2f
                val thumbX = padX + usableW * fraction

                // 1) Precision 36-step architectural optical scale ticks
                val tickCount = 36
                val baseTickHalf = 2.6.dp.toPx()
                val majorTickHalf = 4.6.dp.toPx()
                val fillStart = if (defaultFraction != null) padX + usableW * defaultFraction else padX
                val activeLeft = minOf(fillStart, thumbX)
                val activeRight = maxOf(fillStart, thumbX)

                for (i in 0..tickCount) {
                    val t = i / tickCount.toFloat()
                    val x = padX + usableW * t
                    val isEnd = i == 0 || i == tickCount
                    val isMajor = i % 9 == 0
                    val inActive = enabled && x >= activeLeft - 1f && x <= activeRight + 1f
                    val tickHalf = if (isEnd || isMajor) majorTickHalf else baseTickHalf
                    val tickColor = when {
                        !enabled -> Color(0xFFDAD7CF)
                        inActive && (style == SliderStyle.STANDARD || style == SliderStyle.EXPOSURE) ->
                            StudioPalette.Copper.copy(alpha = 0.55f)
                        isEnd || isMajor -> Color(0xFFB0ACA2)
                        else -> Color(0xFFCFCCC4)
                    }
                    drawLine(
                        color = tickColor,
                        start = Offset(x, centerY - tickHalf),
                        end = Offset(x, centerY + tickHalf),
                        strokeWidth = if (isEnd || isMajor) 1.15.dp.toPx() else 0.85.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // 2) Optical spectrum-aware recessed rail
                val trackH = 3.2.dp.toPx()
                when (style) {
                    SliderStyle.TEMPERATURE -> {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = if (enabled) listOf(Color(0xFF69A4F2), Color(0xFFE6E2DA), Color(0xFFF09B4B))
                                else listOf(Color(0xFFDAD7CF), Color(0xFFDAD7CF)),
                                startX = padX,
                                endX = padX + usableW
                            ),
                            topLeft = Offset(padX, centerY - trackH / 2f),
                            size = Size(usableW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                    }
                    SliderStyle.TINT -> {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = if (enabled) listOf(Color(0xFF54C293), Color(0xFFE6E2DA), Color(0xFFDC6CA6))
                                else listOf(Color(0xFFDAD7CF), Color(0xFFDAD7CF)),
                                startX = padX,
                                endX = padX + usableW
                            ),
                            topLeft = Offset(padX, centerY - trackH / 2f),
                            size = Size(usableW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                    }
                    SliderStyle.EXPOSURE -> {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = if (enabled) listOf(Color(0xFF9498A3), Color(0xFFE2DFD8), Color(0xFFF5EBDC))
                                else listOf(Color(0xFFE5E2DA), Color(0xFFE5E2DA)),
                                startX = padX,
                                endX = padX + usableW
                            ),
                            topLeft = Offset(padX, centerY - trackH / 2f),
                            size = Size(usableW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                        if (activeRight - activeLeft > 0.5f) {
                            drawRoundRect(
                                color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                                topLeft = Offset(activeLeft, centerY - trackH / 2f),
                                size = Size(activeRight - activeLeft, trackH),
                                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                            )
                        }
                    }
                    SliderStyle.SATURATION -> {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = if (enabled) listOf(Color(0xFFCBC8C0), Color(0xFFE0DDD5), Color(0xFFEAB396))
                                else listOf(Color(0xFFE5E2DA), Color(0xFFE5E2DA)),
                                startX = padX,
                                endX = padX + usableW
                            ),
                            topLeft = Offset(padX, centerY - trackH / 2f),
                            size = Size(usableW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                        if (activeRight - activeLeft > 0.5f) {
                            drawRoundRect(
                                color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                                topLeft = Offset(activeLeft, centerY - trackH / 2f),
                                size = Size(activeRight - activeLeft, trackH),
                                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                            )
                        }
                    }
                    SliderStyle.STANDARD -> {
                        drawRoundRect(
                            color = if (enabled) Color(0xFFDFDCD4) else Color(0xFFE5E2DA),
                            topLeft = Offset(padX, centerY - trackH / 2f),
                            size = Size(usableW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                        if (activeRight - activeLeft > 0.5f) {
                            drawRoundRect(
                                color = if (enabled) StudioPalette.Copper else StudioPalette.InkDisabled,
                                topLeft = Offset(activeLeft, centerY - trackH / 2f),
                                size = Size(activeRight - activeLeft, trackH),
                                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                            )
                        }
                    }
                }

                // 3) Center neutral reference notch
                if (defaultFraction != null) {
                    val detentX = padX + usableW * defaultFraction
                    drawLine(
                        color = if (enabled) StudioPalette.InkSecondary else StudioPalette.InkDisabled,
                        start = Offset(detentX, centerY - 6.5.dp.toPx()),
                        end = Offset(detentX, centerY + 6.5.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // 4) Tactile Vertical Frosted-Porcelain Optical Paddle with Copper Needle
                val paddleCorner = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx())
                drawRoundRect(
                    color = Color(0x24121418),
                    topLeft = Offset(thumbX - paddleW / 2f, centerY - paddleH / 2f + 1.5.dp.toPx()),
                    size = Size(paddleW, paddleH),
                    cornerRadius = paddleCorner
                )
                drawRoundRect(
                    color = if (enabled) Color.White else Color(0xFFF3F1EC),
                    topLeft = Offset(thumbX - paddleW / 2f, centerY - paddleH / 2f),
                    size = Size(paddleW, paddleH),
                    cornerRadius = paddleCorner
                )
                drawRoundRect(
                    color = when {
                        !enabled -> Color(0xFFD2CFC7)
                        modified -> StudioPalette.Copper.copy(alpha = 0.85f)
                        else -> Color(0xFFC2BEB4)
                    },
                    topLeft = Offset(thumbX - paddleW / 2f, centerY - paddleH / 2f),
                    size = Size(paddleW, paddleH),
                    cornerRadius = paddleCorner,
                    style = Stroke(width = 1.1.dp.toPx())
                )
                // Central optical alignment needle inside the paddle
                drawLine(
                    color = when {
                        !enabled -> StudioPalette.InkDisabled
                        modified -> StudioPalette.Copper
                        else -> StudioPalette.InkSecondary
                    },
                    start = Offset(thumbX, centerY - paddleH * 0.27f),
                    end = Offset(thumbX, centerY + paddleH * 0.27f),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun StudioBottomBar(
    state: EditorState,
    previewStale: Boolean,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    val dotColor = remember(state.status, state.busy, previewStale) {
        statusDotColor(state.status, state.busy, previewStale)
    }
    val highlightPreview = previewStale && state.canRender && !state.busy

    Surface(
        color = StudioPalette.BottomDockBg,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            if (state.busy) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = StudioPalette.Copper,
                    trackColor = StudioPalette.RecessedTrack
                )
            } else {
                WorkbenchHairline()
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(dotColor.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.5.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                    Text(
                        text = state.status,
                        modifier = Modifier.weight(1f),
                        color = StudioPalette.InkSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!state.busy && state.retryLabel != null) {
                        TextButton(
                            onClick = onRetry,
                            modifier = Modifier.heightIn(min = 30.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = state.retryLabel,
                                color = StudioPalette.Copper,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (state.busy) {
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.heightIn(min = 30.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "取消",
                                color = StudioPalette.StatusRose,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PorcelainPillButton(
                        onClick = onPreview,
                        enabled = state.canRender && !state.busy,
                        emphasized = highlightPreview,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        RefreshIcon(
                            color = when {
                                !state.canRender || state.busy -> StudioPalette.InkDisabled
                                highlightPreview -> StudioPalette.Copper
                                else -> StudioPalette.InkPrimary
                            }
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "更新预览",
                            color = when {
                                !state.canRender || state.busy -> StudioPalette.InkDisabled
                                highlightPreview -> StudioPalette.Copper
                                else -> StudioPalette.InkPrimary
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    SapphireHeroButton(
                        onClick = onSave,
                        enabled = state.canRender && !state.busy,
                        modifier = Modifier
                            .weight(1.32f)
                            .heightIn(min = 42.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (state.canRender && !state.busy) StudioPalette.CopperSoft else StudioPalette.InkDisabled)
                        )
                        Spacer(Modifier.width(7.dp))
                        ExportIcon(
                            color = if (state.canRender && !state.busy) Color.White else StudioPalette.InkDisabled
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "保存全尺寸",
                            color = if (state.canRender && !state.busy) Color.White else StudioPalette.InkDisabled,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun statusDotColor(status: String, busy: Boolean, previewStale: Boolean): Color {
    return when {
        status.contains("失败") || status.contains("错误") || status.contains("无法") -> StudioPalette.StatusRose
        busy -> StudioPalette.Copper
        previewStale -> StudioPalette.StatusAmber
        status.contains("已保存") || status.contains("已更新") || status.contains("成功") -> StudioPalette.StatusEmerald
        else -> StudioPalette.InkTertiary
    }
}

@Composable
private fun FormatBadge(isRaw: Boolean) {
    val label = if (isRaw) "RAW" else "JPEG"
    val badgeShape = RoundedCornerShape(5.dp)
    Box(
        modifier = Modifier
            .clip(badgeShape)
            .background(if (isRaw) StudioPalette.RawBadgeBg else StudioPalette.RecessedTrackSubtle)
            .border(0.75.dp, if (isRaw) StudioPalette.RawBadgeBorder else StudioPalette.Hairline, badgeShape)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isRaw) StudioPalette.RawBadgeInk else StudioPalette.InkSecondary,
            fontSize = 9.5.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp
        )
    }
}

// --- Custom Minimal Vector Icons (zero external icon-pack dependency) ---

@Composable
internal fun PhotoIcon(color: Color, sizeDp: Int = 15) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = (sizeDp * 0.095f).coerceAtLeast(1.3f).dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.1f, h * 0.16f),
            size = Size(w * 0.8f, h * 0.68f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = Stroke(width = stroke)
        )
        drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.33f, h * 0.38f))
        val path = Path().apply {
            moveTo(w * 0.16f, h * 0.74f)
            lineTo(w * 0.42f, h * 0.50f)
            lineTo(w * 0.58f, h * 0.64f)
            lineTo(w * 0.70f, h * 0.52f)
            lineTo(w * 0.84f, h * 0.74f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
internal fun CubeLutIcon(color: Color, sizeDp: Int = 15) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = (sizeDp * 0.095f).coerceAtLeast(1.3f).dp.toPx()
        val hex = Path().apply {
            moveTo(w * 0.5f, h * 0.08f)
            lineTo(w * 0.88f, h * 0.28f)
            lineTo(w * 0.88f, h * 0.72f)
            lineTo(w * 0.5f, h * 0.92f)
            lineTo(w * 0.12f, h * 0.72f)
            lineTo(w * 0.12f, h * 0.28f)
            close()
        }
        drawPath(hex, color = color, style = Stroke(width = stroke, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.12f, h * 0.28f), Offset(w * 0.5f, h * 0.5f), stroke)
        drawLine(color, Offset(w * 0.88f, h * 0.28f), Offset(w * 0.5f, h * 0.5f), stroke)
        drawLine(color, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.5f, h * 0.92f), stroke)
    }
}

@Composable
private fun CompareIcon(color: Color) {
    Canvas(modifier = Modifier.size(12.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.3.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.1f, h * 0.16f),
            size = Size(w * 0.8f, h * 0.68f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = Stroke(width = stroke)
        )
        drawLine(color, Offset(w * 0.5f, h * 0.06f), Offset(w * 0.5f, h * 0.94f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun ResetIcon(color: Color) {
    Canvas(modifier = Modifier.size(13.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.35.dp.toPx()
        drawArc(
            color = color,
            startAngle = -60f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.14f),
            size = Size(w * 0.72f, h * 0.72f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        val arrow = Path().apply {
            moveTo(w * 0.18f, h * 0.16f)
            lineTo(w * 0.16f, h * 0.40f)
            lineTo(w * 0.40f, h * 0.36f)
        }
        drawPath(arrow, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun RefreshIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.45.dp.toPx()
        drawArc(
            color = color,
            startAngle = 25f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.14f),
            size = Size(w * 0.72f, h * 0.72f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        val arrow = Path().apply {
            moveTo(w * 0.66f, h * 0.10f)
            lineTo(w * 0.86f, h * 0.22f)
            lineTo(w * 0.68f, h * 0.34f)
        }
        drawPath(arrow, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun ExportIcon(color: Color, sizeDp: Int = 14) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.45.dp.toPx()
        drawLine(color, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.66f), stroke, StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.28f, h * 0.46f)
            lineTo(w * 0.50f, h * 0.68f)
            lineTo(w * 0.72f, h * 0.46f)
        }
        drawPath(arrow, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val tray = Path().apply {
            moveTo(w * 0.16f, h * 0.68f)
            lineTo(w * 0.16f, h * 0.86f)
            lineTo(w * 0.84f, h * 0.86f)
            lineTo(w * 0.84f, h * 0.68f)
        }
        drawPath(tray, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun CheckIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.74f)
            lineTo(w * 0.84f, h * 0.26f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
