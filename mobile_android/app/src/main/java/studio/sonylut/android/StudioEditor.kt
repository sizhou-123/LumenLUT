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
import androidx.compose.foundation.layout.systemBarsPadding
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
import androidx.compose.material3.darkColorScheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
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
        colorScheme = darkColorScheme(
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
    val filmEffects: FilmEffectsState = FilmEffectsState(),
    val hiddenParams: Set<String> = emptySet()
) {
    val canRender: Boolean
        get() = photoName != null && lutName != null &&
            input in ColorSpaces.VALID_INPUT_IDS &&
            output in ColorSpaces.VALID_OUTPUT_IDS &&
            (raw || input == 0)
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
    onResetFilmEffects: () -> Unit = {},
    startOnHome: Boolean = false,
    openEditorSignal: Int = 0,
    openHomeSignal: Int = 0,
    onVideo: () -> Unit = {},
    onToggleParamHidden: (String) -> Unit = {},
    batchExportState: BatchExportState = BatchExportState(),
    onStartBatchExport: (List<SavedAsset>) -> Unit = {},
    onCancelBatchExport: () -> Unit = {},
    onResetBatchExport: () -> Unit = {},
    initialScopeMode: ScopeMode = ScopeMode.OFF
) {
    val previewStale = state.preview != null && !state.previewCurrent
    val selectionKey = (photoId ?: state.photoName) to (lutId ?: state.lutName)
    var showBatchDialog by remember { mutableStateOf(false) }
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
    var activeTab by rememberSaveable { mutableStateOf(tabs.getOrElse(initialTabIndex) { InspectorTab.COLOR }) }
    if (activeTab !in tabs) activeTab = InspectorTab.COLOR
    var openedLibrary by remember { mutableStateOf<AssetKind?>(null) }
    val useLutLibrary = onSelectSaved != null && (savedLuts.isNotEmpty() || state.lutName != null)
    val onPickLut: () -> Unit = {
        if (useLutLibrary) openedLibrary = AssetKind.LUT else onLut()
    }

    val workbench: @Composable (Modifier, Boolean) -> Unit = { modifier, isLandscape ->
        val sheetShape = if (isLandscape) RoundedCornerShape(16.dp)
        else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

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
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    when (tab) {
                        InspectorTab.COLOR -> {
                            LutFilmstripSection(
                                state = state,
                                savedLuts = savedLuts,
                                lutId = lutId,
                                hasSavedLuts = onSelectSaved != null && savedLuts.isNotEmpty(),
                                onSelectLut = onSelectSaved,
                                onPickLut = onPickLut,
                                photoCount = savedPhotos.size,
                                onOpenPhotos = if (onSelectSaved != null) { { openedLibrary = AssetKind.PHOTO } } else null
                            )
                            SignalFlowSpaceStrip(
                                state = state,
                                onInput = onInput,
                                onOutput = onOutput,
                                onPipelineVersion = onPipelineVersion
                            )
                            AdjustmentsDeck(
                                state = state,
                                onStrength = onStrength,
                                onExposure = onExposure,
                                onPreview = onSliderFinish,
                                onToggleParamHidden = onToggleParamHidden
                            )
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
                                onMemoryHsl = onMemoryHsl,
                                onToggleParamHidden = onToggleParamHidden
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
                                onPipelineVersion = onPipelineVersion,
                                onToggleParamHidden = onToggleParamHidden
                            )
                        }
                        InspectorTab.FILM -> {
                            FilmEffectsPanel(
                                state = state,
                                onFilmEffects = onFilmEffects,
                                onResetFilmEffects = onResetFilmEffects,
                                onPreview = onSliderFinish,
                                onPipelineVersion = onPipelineVersion,
                                onToggleParamHidden = onToggleParamHidden
                            )
                        }
                        InspectorTab.WB -> {
                            if (showWbTab) {
                                RawWhiteBalanceCard(
                                    state = state,
                                    onManualWhiteBalance = onManualWhiteBalance,
                                    onTemperature = onTemperature,
                                    onTint = onTint,
                                    onPreview = onSliderFinish,
                                    onToggleParamHidden = onToggleParamHidden
                                )
                            }
                        }
                        InspectorTab.EXPORT -> ExportOptionsCard(
                            state = state,
                            onQuality = onJpegQuality,
                            savedPhotoCount = savedPhotos.size,
                            batchExportRunning = batchExportState.running,
                            onOpenBatchExport = if (savedPhotos.isNotEmpty()) {
                                {
                                    onResetBatchExport()
                                    showBatchDialog = true
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }

    var home by rememberSaveable { mutableStateOf(startOnHome) }
    LaunchedEffect(openEditorSignal) {
        if (openEditorSignal > 0) home = false
    }
    LaunchedEffect(openHomeSignal) {
        if (openHomeSignal > 0) home = true
    }
    val selectAsset: (SavedAsset) -> Unit = {
        home = false
        onSelectSaved?.invoke(it)
    }
    if (onSelectSaved != null) {
        ImportedLibraryPanel(
            photos = savedPhotos, luts = savedLuts, photoId = photoId, lutId = lutId,
            busy = state.busy, onSelect = selectAsset, onRemove = onRemoveSaved,
            onPhoto = { home = false; onPhoto() }, onLut = { home = false; onLut() },
            opened = openedLibrary, onOpenedChange = { openedLibrary = it }, showShelf = false
        )
        if (home) {
            StudioHome(
                state, savedPhotos.size, savedLuts,
                onPhoto = { home = false; onPhoto() }, onLut = { home = false; onLut() },
                onStudio = { home = false }, onLibrary = { openedLibrary = it },
                onSelect = selectAsset, onCancel = onCancel, onRetry = onRetry,
                onVideo = onVideo
            )
            return
        }
        BackHandler(enabled = !state.busy && openedLibrary == null) { home = true }
    }

    val preview: @Composable (Modifier, Boolean) -> Unit = { modifier, compact ->
        PreviewSection(
            state, previewStale, onPhoto, onPickLut, onPreview,
            modifier = modifier, compact = compact,
            selectionKey = selectionKey, gpuPreviewSlot = gpuPreviewSlot,
            detailTile = detailTile, onZoomViewportChanged = onZoomViewportChanged,
            onPreviewCompareStateChanged = onPreviewCompareStateChanged,
            onFullscreenChanged = onFullscreenChanged,
            initialScopeMode = initialScopeMode
        )
    }

    if (showBatchDialog || batchExportState.running) {
        BatchExportDialog(
            photos = savedPhotos,
            activePhotoId = photoId,
            lutName = state.lutName,
            inputSpace = state.input,
            outputSpace = state.output,
            jpegQuality = state.jpegQuality,
            state = batchExportState,
            onStart = onStartBatchExport,
            onCancel = onCancelBatchExport,
            onDismiss = {
                showBatchDialog = false
                onResetBatchExport()
            }
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.BackgroundBrush)
    ) {
        val sideBySide = maxWidth >= 640.dp && maxWidth > maxHeight && state.preview != null
        val imageWidth = minOf(maxWidth * 0.62f, maxWidth - 306.dp)
        val shortScreen = maxHeight < 240.dp
        Row(Modifier.fillMaxSize()) {
            if (sideBySide) {
                preview(
                    Modifier.width(imageWidth).fillMaxHeight().systemBarsPadding().padding(6.dp),
                    shortScreen
                )
            }
            Scaffold(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                containerColor = Color.Transparent,
                bottomBar = {
                    StudioBottomBar(
                        state = state, previewStale = previewStale, onPreview = onPreview,
                        onSave = onSave, onCancel = onCancel, onRetry = onRetry
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .padding(padding)
                        .statusBarsPadding()
                        .fillMaxSize()
                ) {
                    val photoFormat = if (state.raw) "RAW" else "JPEG"
                    val dimensions = state.sourceInfo?.let { info ->
                        if (info.width != null && info.height != null) " · ${info.width}×${info.height}" else ""
                    }.orEmpty()
                    MediaModeHeader(
                        current = MediaMode.PHOTO,
                        busy = state.busy,
                        fileName = state.photoName,
                        detail = photoFormat + dimensions,
                        onSwitch = onVideo,
                        onReplace = onPhoto,
                        onHome = if (onSelectSaved != null) { { home = true } } else null,
                        onOpenPhotos = if (onSelectSaved != null) { { openedLibrary = AssetKind.PHOTO } } else null
                    )
                    if (sideBySide) {
                        workbench(Modifier.weight(1f).fillMaxWidth().padding(end = 6.dp), true)
                    } else {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val photo = state.preview
                            if (photo == null && maxWidth >= 640.dp && maxWidth > maxHeight) {
                                val compactPreview = maxHeight < 240.dp
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    preview(Modifier.weight(1.12f).fillMaxHeight(), compactPreview)
                                    workbench(Modifier.weight(1f).fillMaxHeight(), true)
                                }
                            } else {
                                val side = if (photo == null) 10.dp else 2.dp
                                val previewHeight = if (photo == null) {
                                    minOf(maxWidth * 0.92f, maxHeight * 0.52f, 430.dp).coerceAtLeast(100.dp)
                                } else {
                                    val width = (maxWidth - side * 2 - 2.dp).coerceAtLeast(1.dp)
                                    val fit = width * (photo.height.toFloat() / photo.width.coerceAtLeast(1)) + 34.dp
                                    val controls = minOf(254.dp, maxHeight * 0.46f)
                                    minOf(fit, maxHeight * 0.68f, maxHeight - controls)
                                        .coerceAtLeast(minOf(132.dp, maxHeight * 0.48f))
                                }
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    preview(
                                        Modifier.fillMaxWidth().padding(horizontal = side).height(previewHeight),
                                        previewHeight < 215.dp
                                    )
                                    workbench(Modifier.weight(1f).fillMaxWidth(), false)
                                }
                            }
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
private fun PreviewSection(
    state: EditorState,
    previewStale: Boolean,
    onPhoto: () -> Unit,
    onPickLut: () -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    selectionKey: Any? = state.photoName,
    gpuPreviewSlot: (@Composable (Modifier) -> Unit)? = null,
    detailTile: DetailTileOverlay? = null,
    onZoomViewportChanged: (PreviewBounds, PreviewTransform) -> Unit = { _, _ -> },
    onPreviewCompareStateChanged: (showingOriginal: Boolean, splitEnabled: Boolean, splitFraction: Float) -> Unit = { _, _, _ -> },
    onFullscreenChanged: (Boolean) -> Unit = {},
    initialScopeMode: ScopeMode = ScopeMode.OFF
) {
    var heldOriginal by remember(selectionKey, state.preview, state.originalPreview) { mutableStateOf(false) }
    var pinnedOriginal by remember(selectionKey, state.preview, state.originalPreview) { mutableStateOf(false) }
    var split by remember(selectionKey) { mutableStateOf(false) }
    var splitFraction by remember(selectionKey) { mutableStateOf(0.5f) }
    var fullscreen by remember(selectionKey) { mutableStateOf(false) }
    var scopeMode by rememberSaveable(selectionKey) { mutableStateOf(initialScopeMode) }
    val zoom = remember(selectionKey) { PhotoZoomState() }
    val canCompare = (state.preview != null && state.originalPreview != null) || state.gpuPreviewActive
    val showingOriginal = canCompare && (heldOriginal || pinnedOriginal)
    val activeScopeBitmap = if (showingOriginal && state.originalPreview != null) state.originalPreview else state.preview
    val scopeData by produceState<ImageScopeData?>(
        initialValue = if (scopeMode != ScopeMode.OFF && activeScopeBitmap != null) {
            ImageScopeCalculator.computeFromBitmap(activeScopeBitmap)
        } else null,
        scopeMode,
        activeScopeBitmap
    ) {
        value = if (scopeMode == ScopeMode.OFF || activeScopeBitmap == null) {
            null
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                ImageScopeCalculator.computeFromBitmap(activeScopeBitmap)
            }
        }
    }
    androidx.compose.runtime.SideEffect {
        onPreviewCompareStateChanged(showingOriginal, split, splitFraction)
    }

    if (state.preview != null) {
        val frameShape = RoundedCornerShape(10.dp)
        Column(
            modifier = modifier.testTag("photo_preview"),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // Pure unobstructed zero-chroma dark photo stage (no permanent corner/bottom pills over pixels)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(frameShape)
                    .background(StudioPalette.PhotoStageLoaded)
                    .padding(1.dp),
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
                if (scopeMode != ScopeMode.OFF && scopeData != null) {
                    ImageScopeOverlay(
                        mode = scopeMode,
                        data = scopeData,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                    )
                }
            }

            // Slim preview utility bar anchored below the image (zero overlap with photo)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioPalette.GlassCardStrong)
                    .border(0.75.dp, StudioPalette.Hairline, RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (canCompare) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 24.dp)
                            .clip(CircleShape)
                            .background(StudioPalette.RecessedTrackSubtle)
                            .border(0.75.dp, StudioPalette.Hairline, CircleShape)
                            .padding(horizontal = 2.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (showingOriginal) StudioPalette.CopperTint else Color.Transparent)
                                .clickable { pinnedOriginal = !pinnedOriginal }
                                .padding(horizontal = 7.dp, vertical = 2.dp),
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

                Row(
                    modifier = Modifier
                        .heightIn(min = 24.dp)
                        .clip(CircleShape)
                        .background(if (scopeMode != ScopeMode.OFF) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                        .border(
                            0.75.dp,
                            if (scopeMode != ScopeMode.OFF) StudioPalette.Copper else StudioPalette.Hairline,
                            CircleShape
                        )
                        .clickable { scopeMode = scopeMode.next() }
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = scopeMode.chipLabel,
                        color = if (scopeMode != ScopeMode.OFF) StudioPalette.Copper else StudioPalette.InkSecondary,
                        fontSize = 10.sp,
                        fontWeight = if (scopeMode != ScopeMode.OFF) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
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
        Box(modifier.testTag("photo_preview").background(StudioPalette.PhotoStage),
            contentAlignment = Alignment.Center) {
            if (state.photoName == null) DuskArtwork(Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Color(0x66060A12)))
            Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!compact) {
                    Text(state.photoName ?: "选择照片开始调色", color = Color.White,
                        fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                SapphireHeroButton(onClick = when {
                    state.photoName == null -> onPhoto
                    state.canRender -> onPreview
                    else -> onPickLut
                },
                    enabled = !state.busy) {
                    Text(when {
                        state.busy -> "处理中…"
                        state.photoName == null -> "选择照片"
                        state.lutName == null -> "选择 LUT"
                        state.canRender -> "生成预览"
                        else -> "更换风格"
                    }, color = if (state.busy) StudioPalette.InkDisabled else StudioPalette.OnSapphire,
                        fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
                .padding(horizontal = 4.dp, vertical = 1.dp),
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
                        .clip(RoundedCornerShape(10.dp))
                        .selectable(selected = selected, role = Role.Tab) { onSelect(tab) }
                        .padding(top = 3.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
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
    onPickLut: () -> Unit,
    photoCount: Int = 0,
    onOpenPhotos: (() -> Unit)? = null
) {
    val orderedLuts = remember(savedLuts) {
        savedLuts.sortedWith(compareByDescending<SavedAsset> { it.favorite }.thenBy { it.name })
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (orderedLuts.isNotEmpty() && onSelectLut != null) {
                orderedLuts.forEach { asset ->
                    val selected = asset.id == lutId || (lutId == null && asset.name == state.lutName)
                    CompactLutPill(
                        name = asset.name,
                        selected = selected,
                        favorite = asset.favorite,
                        enabled = !state.busy,
                        onClick = { onSelectLut(asset) }
                    )
                }
            } else if (state.lutName != null) {
                CompactLutPill(
                    name = state.lutName,
                    selected = true,
                    favorite = false,
                    enabled = !state.busy,
                    onClick = onPickLut
                )
            } else {
                Text(
                    text = "尚未选择 LUT",
                    color = StudioPalette.InkTertiary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
        if (onOpenPhotos != null && photoCount > 0) {
            Row(
                modifier = Modifier
                    .heightIn(min = 26.dp)
                    .clip(CircleShape)
                    .background(StudioPalette.RecessedTrackSubtle)
                    .border(0.75.dp, StudioPalette.Hairline, CircleShape)
                    .clickable(enabled = !state.busy, onClick = onOpenPhotos)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PhotoIcon(color = StudioPalette.InkSecondary, sizeDp = 11)
                Text(
                    text = "照片库 $photoCount",
                    color = StudioPalette.InkSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
        Box(
            modifier = Modifier
                .heightIn(min = 26.dp)
                .clip(CircleShape)
                .background(StudioPalette.CopperTint)
                .border(0.75.dp, StudioPalette.CopperBorder, CircleShape)
                .clickable(enabled = !state.busy, onClick = onPickLut)
                .padding(horizontal = 9.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when {
                    state.lutName != null -> "更换 LUT"
                    hasSavedLuts -> "选择 LUT"
                    else -> "导入 CUBE"
                },
                color = if (state.busy) StudioPalette.InkDisabled else StudioPalette.Copper,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactLutPill(
    name: String,
    selected: Boolean,
    favorite: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = remember(name) { lutFilmGradient(name) }
    val shape = CircleShape
    Row(
        modifier = Modifier
            .heightIn(min = 26.dp)
            .clip(shape)
            .background(if (selected) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
            .border(
                width = if (selected) 1.25.dp else 0.75.dp,
                color = if (selected) StudioPalette.Copper else StudioPalette.Hairline,
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = 5.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(colors))
                .border(0.6.dp, Color.White.copy(alpha = 0.7f), CircleShape)
        )
        Text(
            text = name.removeSuffix(".cube").removeSuffix(".CUBE"),
            color = if (selected) StudioPalette.Copper else StudioPalette.InkPrimary,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (favorite) {
            StarVectorIcon(filled = true, color = StudioPalette.StarGold, sizeDp = 9)
        }
    }
}

@Composable
internal fun FilmstripLutCard(
    name: String, selected: Boolean, favorite: Boolean, enabled: Boolean, onClick: () -> Unit
) {
    val colors = remember(name) { lutFilmGradient(name) }
    val shape = RoundedCornerShape(9.dp)
    Column(Modifier.width(96.dp).clip(shape).selectable(selected, enabled, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth().height(52.dp).clip(shape)
            .border(if (selected) 2.dp else 1.dp,
                if (selected) StudioPalette.Copper else StudioPalette.Hairline, shape)) {
            Canvas(Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                drawRect(Brush.linearGradient(colors))
                for (i in 0..8) {
                    val x = width * i / 8
                    drawLine(Color.Black.copy(alpha = .06f + .025f*i),
                        Offset(x - height*.35f, height), Offset(x + height*.35f, 0f), width*.091f)
                }
            }
            if (favorite) Box(Modifier.align(Alignment.TopEnd).padding(4.dp)
                .size(17.dp).background(Color(0xB4000000), CircleShape), contentAlignment = Alignment.Center) {
                StarVectorIcon(filled = true, color = StudioPalette.StarGold, sizeDp = 11)
            }
            if (selected) Box(Modifier.align(Alignment.BottomStart).padding(5.dp)
                .size(17.dp).background(StudioPalette.Copper, CircleShape), contentAlignment = Alignment.Center) {
                CheckIcon(StudioPalette.OnSapphire)
            }
        }
        Text(name.substringBeforeLast(".cube").substringBeforeLast(".CUBE"),
            color = if (selected) StudioPalette.Copper else StudioPalette.InkPrimary,
            fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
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
private fun SignalFlowSpaceStrip(
    state: EditorState,
    onInput: (Int) -> Unit,
    onOutput: (Int) -> Unit,
    onPipelineVersion: (Int) -> Unit = {}
) {
    val enabled = state.lutName != null && !state.busy
    val ready = state.input in ColorSpaces.VALID_INPUT_IDS &&
        state.output in ColorSpaces.VALID_OUTPUT_IDS &&
        (state.photoName == null || state.raw || state.input == 0)
    var expanded by rememberSaveable(state.photoName, state.lutName) { mutableStateOf(!ready) }
    val showExpanded = expanded || !ready || state.lutName == null
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (ready && state.lutName != null) {
                val inputName = ColorSpaces.inputShortLabel(state.input)
                val outputName = ColorSpaces.outputShortLabel(state.output)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(StudioPalette.RecessedTrackSubtle)
                        .border(0.75.dp, StudioPalette.Hairline, RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = if (expanded) "收起色彩空间" else "修改色彩空间") { expanded = !expanded }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("色彩空间", color = StudioPalette.InkTertiary, fontSize = 10.sp, maxLines = 1)
                    Text(
                        "$inputName → $outputName",
                        modifier = Modifier.weight(1f),
                        color = StudioPalette.InkPrimary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(if (showExpanded) "▴" else "▾", color = StudioPalette.Copper, fontSize = 11.sp)
                }
            } else {
                Text(
                    text = "色彩空间",
                    modifier = Modifier.weight(1f),
                    color = StudioPalette.InkSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 24.dp)
                    .clip(CircleShape)
                    .background(StudioPalette.RecessedTrack)
                    .border(0.75.dp, StudioPalette.Hairline, CircleShape)
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(1 to "v1", 2 to "v2").forEach { (ver, label) ->
                    val selected = state.pipelineVersion == ver
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) StudioPalette.ActivePillWhite else Color.Transparent)
                            .clickable(enabled = !state.busy) { onPipelineVersion(ver) }
                            .padding(horizontal = 9.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = when {
                                state.busy -> StudioPalette.InkDisabled
                                selected -> StudioPalette.Copper
                                else -> StudioPalette.InkSecondary
                            },
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }
        if (showExpanded) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "输入空间（相机 / 手机 Log 与 sRGB）",
                    color = StudioPalette.InkTertiary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ColorSpaces.INPUT_SPACES.forEach { spec ->
                        val isSelected = state.input == spec.id
                        val chipLabel = when (spec.id) {
                            0 -> "sRGB"
                            1 -> "Sony S-Log3"
                            3 -> "Canon Log 2"
                            4 -> "Canon Log 3"
                            5 -> "Nikon N-Log"
                            6 -> "Fuji F-Log"
                            7 -> "Fuji F-Log2"
                            8 -> "Lumix V-Log"
                            9 -> "Apple Log"
                            else -> spec.shortLabel
                        }
                        val shape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .heightIn(min = 26.dp)
                                .clip(shape)
                                .background(
                                    if (isSelected) StudioPalette.Copper.copy(alpha = 0.18f)
                                    else StudioPalette.RecessedTrackSubtle
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) StudioPalette.Copper else StudioPalette.Hairline,
                                    shape = shape
                                )
                                .semantics { selected = isSelected }
                                .clickable(
                                    enabled = enabled,
                                    role = Role.RadioButton,
                                    onClick = { onInput(spec.id) }
                                )
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = chipLabel,
                                color = when {
                                    !enabled -> StudioPalette.InkDisabled
                                    isSelected -> StudioPalette.InkPrimary
                                    else -> StudioPalette.InkSecondary
                                },
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "输出空间",
                    color = StudioPalette.InkTertiary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium
                )
                SegmentedPorcelainControl(
                    options = listOf(0 to "sRGB", 2 to "Rec.709 / Gamma 2.4"),
                    selected = state.output,
                    enabled = enabled,
                    onSelect = onOutput,
                    modifier = Modifier.fillMaxWidth(),
                    pillHeight = 26.dp,
                    fontSizeSp = 9.5f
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

        if (state.photoName != null && !state.raw && ColorSpaces.isLogInput(state.input)) {
            InlineBanner(
                text = "此 Log LUT 仅适用于 RAW 显影链路；普通照片请选择 sRGB 输入",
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
    onToggleParamHidden: (String) -> Unit = {}
) {
    val sliderEnabled = state.canRender && !state.busy
    var selectedKey by remember { mutableStateOf(ParamKeys.STRENGTH) }
    val hidden = state.hiddenParams
    val params = listOf(
        GradingParamSpec(
            key = ParamKeys.STRENGTH,
            label = "LUT 强度",
            shortLabel = "强度",
            valueLabel = "${(state.strength * 100).toInt()}%",
            compactValue = "${(state.strength * 100).toInt()}%",
            value = state.strength,
            range = 0f..1f,
            defaultValue = 1f,
            enabled = sliderEnabled,
            hidden = ParamKeys.STRENGTH in hidden,
            style = SliderStyle.STANDARD,
            onChange = onStrength,
            onFinish = onPreview,
            onToggleHidden = { onToggleParamHidden(ParamKeys.STRENGTH) },
            icon = { tint -> StrengthIcon(color = tint, sizeDp = 12) }
        ),
        GradingParamSpec(
            key = ParamKeys.EXPOSURE,
            label = "曝光",
            shortLabel = "曝光",
            valueLabel = String.format(Locale.CHINA, "%+.1f EV", state.exposure),
            compactValue = String.format(Locale.CHINA, "%+.1f", state.exposure),
            value = state.exposure,
            range = -4f..4f,
            defaultValue = 0f,
            enabled = sliderEnabled,
            hidden = ParamKeys.EXPOSURE in hidden,
            style = SliderStyle.EXPOSURE,
            onChange = onExposure,
            onFinish = onPreview,
            onToggleHidden = { onToggleParamHidden(ParamKeys.EXPOSURE) },
            icon = { tint -> ExposureSunIcon(color = tint, sizeDp = 12) }
        )
    )
    FocusedGradingDeck(
        params = params,
        selectedKey = selectedKey,
        onSelect = { selectedKey = it }
    )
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
    onMemoryHsl: (MemoryHslState) -> Unit = {},
    onToggleParamHidden: (String) -> Unit = {},
    initialSubMode: Int = 0
) {
    val enabled = state.canRender && !state.busy
    val v2Enabled = enabled && state.pipelineVersion == 2
    val hidden = state.hiddenParams
    var subMode by remember { mutableStateOf(initialSubMode.coerceIn(0, 1)) }
    var selectedBasicKey by remember { mutableStateOf(ParamKeys.CONTRAST) }
    var selectedBand by remember { mutableStateOf(0) }
    var selectedHslChannel by remember { mutableStateOf(0) }
    val activeQuickTone = QuickTone.entries.firstOrNull { mode ->
        abs(state.contrast - mode.contrast) < 0.01f && abs(state.saturation - mode.saturation) < 0.01f
    }

    val bands = listOf(
        Triple(0, "肤色橙", Color(0xFFE08C58)),
        Triple(1, "天空蓝", Color(0xFF4A83C8)),
        Triple(2, "植物绿", Color(0xFF4A9E62))
    )
    val currentBand = when (selectedBand) {
        0 -> state.memoryHsl.skin
        1 -> state.memoryHsl.sky
        else -> state.memoryHsl.foliage
    }
    fun updateBand(next: HslBandState) {
        onMemoryHsl(
            when (selectedBand) {
                0 -> state.memoryHsl.copy(skin = next)
                1 -> state.memoryHsl.copy(sky = next)
                else -> state.memoryHsl.copy(foliage = next)
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPalette.WorkbenchBg),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 30.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(StudioPalette.RecessedTrack)
                    .border(0.75.dp, StudioPalette.Hairline, CircleShape)
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0 to "基础", 1 to "记忆色").forEach { (idx, title) ->
                    val sel = subMode == idx
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (sel) StudioPalette.ActivePillWhite else Color.Transparent)
                            .clickable { subMode = idx }
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = if (sel) StudioPalette.Copper else StudioPalette.InkSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (subMode == 0) {
                    QuickTone.entries.forEach { mode ->
                        val selected = mode == activeQuickTone
                        val swatch = when (mode) {
                            QuickTone.NATURAL -> listOf(Color(0xFF7B90A6), Color(0xFFD5C4A7))
                            QuickTone.SOFT -> listOf(Color(0xFFBDB3A7), Color(0xFFE7DCD0))
                            QuickTone.VIVID -> listOf(Color(0xFF3E7CB1), Color(0xFFE07D54))
                            QuickTone.MONO -> listOf(Color(0xFF282A30), Color(0xFFC8C7C3))
                        }
                        Row(
                            modifier = Modifier
                                .height(26.dp)
                                .clip(CircleShape)
                                .background(if (selected) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                                .border(
                                    width = if (selected) 1.2.dp else 0.75.dp,
                                    color = if (selected) StudioPalette.Copper else StudioPalette.Hairline,
                                    shape = CircleShape
                                )
                                .clickable(enabled = enabled) { onQuickTone(mode) }
                                .padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(swatch))
                            )
                            Text(
                                text = mode.title,
                                color = when {
                                    !enabled -> StudioPalette.InkDisabled
                                    selected -> StudioPalette.Copper
                                    else -> StudioPalette.InkPrimary
                                },
                                fontSize = 10.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                } else {
                    bands.forEach { (idx, title, swatch) ->
                        val isSel = selectedBand == idx
                        val bandState = when (idx) {
                            0 -> state.memoryHsl.skin
                            1 -> state.memoryHsl.sky
                            else -> state.memoryHsl.foliage
                        }
                        Row(
                            modifier = Modifier
                                .height(26.dp)
                                .clip(CircleShape)
                                .background(if (isSel) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                                .border(
                                    width = if (isSel) 1.2.dp else 0.75.dp,
                                    color = if (isSel) StudioPalette.Copper else StudioPalette.Hairline,
                                    shape = CircleShape
                                )
                                .clickable { selectedBand = idx }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                            )
                            Text(
                                text = title,
                                color = if (isSel) StudioPalette.Copper else StudioPalette.InkPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                            if (!bandState.isNeutral()) {
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(StudioPalette.Copper)
                                )
                            }
                        }
                    }
                }
            }

            if (subMode == 0) {
                CompactActionChip(
                    label = "重置",
                    enabled = enabled,
                    color = if (enabled) StudioPalette.InkPrimary else StudioPalette.InkDisabled,
                    leading = { ResetIcon(color = if (enabled) StudioPalette.InkSecondary else StudioPalette.InkDisabled) },
                    onClick = onReset
                )
            } else {
                val bandHiddenKeys = ParamKeys.hslKeysForBand(selectedBand).filter { it in hidden }
                val canResetBand = v2Enabled && (!currentBand.isNeutral() || bandHiddenKeys.isNotEmpty())
                CompactActionChip(
                    label = "重置此色",
                    enabled = canResetBand,
                    color = if (canResetBand) StudioPalette.Copper else StudioPalette.InkDisabled,
                    onClick = {
                        bandHiddenKeys.forEach { onToggleParamHidden(it) }
                        if (!currentBand.isNeutral()) {
                            updateBand(HslBandState())
                        }
                        onPreview()
                    }
                )
            }
        }

        if (subMode == 0) {
            val basicParams = listOf(
                GradingParamSpec(
                    key = ParamKeys.CONTRAST,
                    label = "对比度",
                    valueLabel = "${(state.contrast * 100).toInt()}%",
                    value = state.contrast,
                    range = 0.5f..1.5f,
                    defaultValue = 1f,
                    enabled = enabled,
                    hidden = ParamKeys.CONTRAST in hidden,
                    style = SliderStyle.STANDARD,
                    onChange = onContrast,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.CONTRAST) },
                    icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 12) }
                ),
                GradingParamSpec(
                    key = ParamKeys.SATURATION,
                    label = "饱和度",
                    valueLabel = "${(state.saturation * 100).toInt()}%",
                    value = state.saturation,
                    range = 0f..2f,
                    defaultValue = 1f,
                    enabled = enabled,
                    hidden = ParamKeys.SATURATION in hidden,
                    style = SliderStyle.SATURATION,
                    onChange = onSaturation,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.SATURATION) },
                    icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 12) }
                ),
                GradingParamSpec(
                    key = ParamKeys.VIBRANCE,
                    label = "自然饱和度",
                    shortLabel = "自然饱和",
                    valueLabel = String.format(Locale.CHINA, "%+.0f%%", state.vibrance * 100f),
                    value = state.vibrance,
                    range = -1f..1f,
                    defaultValue = 0f,
                    enabled = v2Enabled,
                    hidden = ParamKeys.VIBRANCE in hidden,
                    style = SliderStyle.SATURATION,
                    onChange = onVibrance,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.VIBRANCE) },
                    icon = { tint -> VibranceSparkIcon(color = tint, sizeDp = 12) }
                ),
                GradingParamSpec(
                    key = ParamKeys.COLOR_DENSITY,
                    label = "色彩密度",
                    shortLabel = "密度",
                    valueLabel = "${(state.colorDensity * 100).toInt()}%",
                    value = state.colorDensity,
                    range = 0f..1f,
                    defaultValue = 0f,
                    enabled = v2Enabled,
                    hidden = ParamKeys.COLOR_DENSITY in hidden,
                    style = SliderStyle.STANDARD,
                    onChange = onColorDensity,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.COLOR_DENSITY) },
                    icon = { tint -> ColorDensityIcon(color = tint, sizeDp = 12) }
                ),
                GradingParamSpec(
                    key = ParamKeys.HIGHLIGHTS,
                    label = "高光",
                    valueLabel = String.format(Locale.CHINA, "%+.0f%%", state.highlights * 100f),
                    value = state.highlights,
                    range = -1f..1f,
                    defaultValue = 0f,
                    enabled = v2Enabled,
                    hidden = ParamKeys.HIGHLIGHTS in hidden,
                    style = SliderStyle.STANDARD,
                    onChange = onHighlights,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.HIGHLIGHTS) },
                    icon = { tint -> HighlightsIcon(color = tint, sizeDp = 12) }
                ),
                GradingParamSpec(
                    key = ParamKeys.SHADOWS,
                    label = "阴影",
                    valueLabel = String.format(Locale.CHINA, "%+.0f%%", state.shadows * 100f),
                    value = state.shadows,
                    range = -1f..1f,
                    defaultValue = 0f,
                    enabled = v2Enabled,
                    hidden = ParamKeys.SHADOWS in hidden,
                    style = SliderStyle.STANDARD,
                    onChange = onShadows,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.SHADOWS) },
                    icon = { tint -> ShadowsIcon(color = tint, sizeDp = 12) }
                ),
                GradingParamSpec(
                    key = ParamKeys.HIGHLIGHT_ROLLOFF,
                    label = "高光柔降",
                    shortLabel = "柔降",
                    valueLabel = "${(state.highlightRolloff * 100).toInt()}%",
                    value = state.highlightRolloff,
                    range = 0f..1f,
                    defaultValue = 0.35f,
                    enabled = v2Enabled,
                    hidden = ParamKeys.HIGHLIGHT_ROLLOFF in hidden,
                    style = SliderStyle.STANDARD,
                    onChange = onHighlightRolloff,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.HIGHLIGHT_ROLLOFF) },
                    icon = { tint -> HighlightsIcon(color = tint, sizeDp = 12) }
                ),
                GradingParamSpec(
                    key = ParamKeys.GAMUT_COMPRESSION,
                    label = "色域保护",
                    shortLabel = "色域",
                    valueLabel = "${(state.gamutCompression * 100).toInt()}%",
                    value = state.gamutCompression,
                    range = 0f..1f,
                    defaultValue = 1f,
                    enabled = v2Enabled,
                    hidden = ParamKeys.GAMUT_COMPRESSION in hidden,
                    style = SliderStyle.SATURATION,
                    onChange = onGamutCompression,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.GAMUT_COMPRESSION) },
                    icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 12) }
                )
            )
            FocusedGradingDeck(
                params = basicParams,
                selectedKey = selectedBasicKey,
                onSelect = { selectedBasicKey = it }
            )
        } else {
            val hueKey = when (selectedBand) { 0 -> ParamKeys.HSL_SKIN_HUE; 1 -> ParamKeys.HSL_SKY_HUE; else -> ParamKeys.HSL_FOLIAGE_HUE }
            val satKey = when (selectedBand) { 0 -> ParamKeys.HSL_SKIN_SAT; 1 -> ParamKeys.HSL_SKY_SAT; else -> ParamKeys.HSL_FOLIAGE_SAT }
            val lumKey = when (selectedBand) { 0 -> ParamKeys.HSL_SKIN_LUM; 1 -> ParamKeys.HSL_SKY_LUM; else -> ParamKeys.HSL_FOLIAGE_LUM }
            val hslParams = listOf(
                GradingParamSpec(
                    key = hueKey,
                    label = "色相",
                    valueLabel = String.format(Locale.CHINA, "%+.0f°", currentBand.hue * 25f),
                    value = currentBand.hue,
                    range = -1f..1f,
                    defaultValue = 0f,
                    enabled = v2Enabled,
                    hidden = hueKey in hidden,
                    style = SliderStyle.STANDARD,
                    onChange = { updateBand(currentBand.copy(hue = it)) },
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(hueKey) }
                ),
                GradingParamSpec(
                    key = satKey,
                    label = "饱和度",
                    valueLabel = String.format(Locale.CHINA, "%+.0f%%", currentBand.saturation * 100f),
                    value = currentBand.saturation,
                    range = -1f..1f,
                    defaultValue = 0f,
                    enabled = v2Enabled,
                    hidden = satKey in hidden,
                    style = SliderStyle.SATURATION,
                    onChange = { updateBand(currentBand.copy(saturation = it)) },
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(satKey) }
                ),
                GradingParamSpec(
                    key = lumKey,
                    label = "明度",
                    valueLabel = String.format(Locale.CHINA, "%+.0f%%", currentBand.luminance * 100f),
                    value = currentBand.luminance,
                    range = -1f..1f,
                    defaultValue = 0f,
                    enabled = v2Enabled,
                    hidden = lumKey in hidden,
                    style = SliderStyle.STANDARD,
                    onChange = { updateBand(currentBand.copy(luminance = it)) },
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(lumKey) }
                )
            )
            val activeHslKey = hslParams.getOrNull(selectedHslChannel)?.key ?: hueKey
            FocusedGradingDeck(
                params = hslParams,
                selectedKey = activeHslKey,
                onSelect = { key ->
                    val idx = hslParams.indexOfFirst { it.key == key }
                    if (idx >= 0) selectedHslChannel = idx
                }
            )
        }

        if (state.pipelineVersion != 2) {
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
                        text = "v1 经典模式下仅对比度/饱和度可用，切至 v2 开启全部色调与记忆色。",
                        modifier = Modifier.weight(1f),
                        color = StudioPalette.InkSecondary,
                        fontSize = 10.sp,
                        lineHeight = 13.5.sp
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
    }
}

@Composable
internal fun RawWhiteBalanceCard(
    state: EditorState,
    onManualWhiteBalance: (Boolean) -> Unit,
    onTemperature: (Float) -> Unit,
    onTint: (Float) -> Unit,
    onPreview: () -> Unit,
    onToggleParamHidden: (String) -> Unit = {}
) {
    val controlsEnabled = state.canRender && !state.busy
    var selectedKey by remember { mutableStateOf(ParamKeys.WB_TEMPERATURE) }
    val hidden = state.hiddenParams

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPalette.WorkbenchBg),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (state.manualWhiteBalance) StudioPalette.CopperTint else StudioPalette.RecessedTrackSubtle)
                    .border(0.75.dp, if (state.manualWhiteBalance) StudioPalette.CopperBorder else StudioPalette.Hairline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                TemperatureIcon(
                    color = if (state.manualWhiteBalance) StudioPalette.Copper else StudioPalette.InkSecondary,
                    sizeDp = 12
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (state.raw) "RAW 白平衡" else "白平衡",
                    color = StudioPalette.InkPrimary,
                    fontSize = 13.sp,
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
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier.size(width = 40.dp, height = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Switch(
                    checked = state.manualWhiteBalance,
                    onCheckedChange = onManualWhiteBalance,
                    enabled = controlsEnabled,
                    modifier = Modifier.graphicsLayer { scaleX = 0.78f; scaleY = 0.78f },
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
        }

        if (state.manualWhiteBalance) {
            val wbParams = listOf(
                GradingParamSpec(
                    key = ParamKeys.WB_TEMPERATURE,
                    label = "色温",
                    valueLabel = "${state.temperature.toInt()} K",
                    compactValue = "${state.temperature.toInt()}K",
                    value = state.temperature,
                    range = 2000f..10000f,
                    defaultValue = if (state.raw) 5500f else 6500f,
                    enabled = controlsEnabled,
                    hidden = ParamKeys.WB_TEMPERATURE in hidden,
                    style = SliderStyle.TEMPERATURE,
                    onChange = onTemperature,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.WB_TEMPERATURE) },
                    icon = { tint -> TemperatureIcon(color = tint, sizeDp = 12) }
                ),
                GradingParamSpec(
                    key = ParamKeys.WB_TINT,
                    label = "色调",
                    valueLabel = String.format(Locale.CHINA, "%+.0f", state.tint),
                    value = state.tint,
                    range = -100f..100f,
                    defaultValue = 0f,
                    enabled = controlsEnabled,
                    hidden = ParamKeys.WB_TINT in hidden,
                    style = SliderStyle.TINT,
                    onChange = onTint,
                    onFinish = onPreview,
                    onToggleHidden = { onToggleParamHidden(ParamKeys.WB_TINT) },
                    icon = { tint -> TintDropletIcon(color = tint, sizeDp = 12) }
                )
            )
            FocusedGradingDeck(
                params = wbParams,
                selectedKey = selectedKey,
                onSelect = { selectedKey = it }
            )
        }
    }
}

@Composable
internal fun ExportOptionsCard(
    state: EditorState,
    onQuality: (Int) -> Unit,
    savedPhotoCount: Int = 0,
    batchExportRunning: Boolean = false,
    onOpenBatchExport: (() -> Unit)? = null
) {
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

        if (onOpenBatchExport != null && savedPhotoCount > 0) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.RecessedTrackSubtle,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.75.dp, StudioPalette.CopperBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "批量套用与批量导出",
                            color = StudioPalette.InkPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "把当前 LUT 与调色参数一键应用到照片库中多张照片（共 $savedPhotoCount 张）",
                            color = StudioPalette.InkSecondary,
                            fontSize = 10.5.sp,
                            lineHeight = 14.5.sp
                        )
                    }
                    PorcelainPillButton(
                        onClick = onOpenBatchExport,
                        enabled = !state.busy && state.lutName != null && state.input != null && state.output != null,
                        emphasized = true,
                        modifier = Modifier.heightIn(min = 32.dp),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (batchExportRunning) "查看进度" else "批量导出",
                            color = if (!state.busy && state.lutName != null) StudioPalette.Copper else StudioPalette.InkDisabled,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Text(
            text = "成片保存到系统相册 Pictures/LumenLUT；已导入 LUT 继续保存在 App 文件库。",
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
    icon: (@Composable (Color) -> Unit)? = null,
    hidden: Boolean = false,
    onToggleHidden: (() -> Unit)? = null,
    compact: Boolean = false
) {
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-5f)
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    val defaultFraction = defaultValue?.let { ((it - range.start) / span).coerceIn(0f, 1f) }
    val modified = defaultValue != null && abs(value - defaultValue) > span * 0.005f
    val visualActive = enabled && !hidden

    val latestOnChange by rememberUpdatedState(onChange)
    val latestOnFinish by rememberUpdatedState(onFinish)

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                icon(
                    when {
                        !enabled -> StudioPalette.InkDisabled
                        hidden -> StudioPalette.InkTertiary
                        else -> StudioPalette.InkSecondary
                    }
                )
            }
            Text(
                text = label,
                color = when {
                    !enabled -> StudioPalette.InkDisabled
                    hidden -> StudioPalette.InkTertiary
                    else -> StudioPalette.InkPrimary
                },
                fontSize = if (compact) 12.sp else 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (hidden) TextDecoration.LineThrough else TextDecoration.None
            )
            if (onToggleHidden != null) {
                ParameterEyeToggleButton(
                    label = label,
                    hidden = hidden,
                    enabled = enabled,
                    compact = false,
                    onClick = onToggleHidden
                )
            }
            if (hidden) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(StudioPalette.StatusRoseBg)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "已隐藏",
                        color = StudioPalette.StatusRose,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.weight(1f))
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
                color = when {
                    hidden -> StudioPalette.RecessedTrackSubtle
                    modified && enabled -> StudioPalette.CopperTint
                    else -> StudioPalette.RecessedTrackSubtle
                },
                shape = CircleShape,
                border = BorderStroke(
                    width = 0.75.dp,
                    color = when {
                        hidden -> StudioPalette.StatusRose.copy(alpha = 0.35f)
                        modified && enabled -> StudioPalette.CopperBorder
                        else -> StudioPalette.Hairline
                    }
                )
            ) {
                Text(
                    text = valueLabel,
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = if (compact) 1.5.dp else 2.dp)
                        .alpha(if (hidden) 0.7f else 1f),
                    color = when {
                        !enabled -> StudioPalette.InkDisabled
                        hidden -> StudioPalette.InkTertiary
                        modified -> StudioPalette.Copper
                        else -> StudioPalette.InkSecondary
                    },
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                        textDecoration = if (hidden) TextDecoration.LineThrough else TextDecoration.None
                    )
                )
            }
        }

        val padPx = with(LocalDensity.current) { 8.dp.toPx() }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (compact) 28.dp else 40.dp)
                .alpha(if (hidden) 0.58f else 1f)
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
                    .height(if (compact) 21.dp else 28.dp)
            ) {
                val paddleW = 8.dp.toPx()
                val paddleH = if (compact) 18.dp.toPx() else 21.dp.toPx()
                val padX = 8.dp.toPx()
                val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                val centerY = size.height / 2f
                val thumbX = padX + usableW * fraction

                val tickCount = 48
                val baseTickHalf = if (compact) 2.8.dp.toPx() else 3.6.dp.toPx()
                val majorTickHalf = if (compact) 4.8.dp.toPx() else 6.dp.toPx()
                val fillStart = if (defaultFraction != null) padX + usableW * defaultFraction else padX
                val activeLeft = minOf(fillStart, thumbX)
                val activeRight = maxOf(fillStart, thumbX)

                for (i in 0..tickCount) {
                    val t = i / tickCount.toFloat()
                    val x = padX + usableW * t
                    val isEnd = i == 0 || i == tickCount
                    val isMajor = i % 6 == 0
                    val inActive = visualActive && x >= activeLeft - 1f && x <= activeRight + 1f
                    val tickHalf = if (isEnd || isMajor) majorTickHalf else baseTickHalf
                    val tickColor = when {
                        !visualActive -> Color(0xFF343A42)
                        inActive && (style == SliderStyle.STANDARD || style == SliderStyle.EXPOSURE) ->
                            StudioPalette.Copper.copy(alpha = 0.55f)
                        isEnd || isMajor -> Color(0xFF828893)
                        else -> Color(0xFF4F5864)
                    }
                    drawLine(
                        color = tickColor,
                        start = Offset(x, centerY - tickHalf),
                        end = Offset(x, centerY + tickHalf),
                        strokeWidth = if (isEnd || isMajor) 1.15.dp.toPx() else 0.85.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                val trackH = 2.dp.toPx()
                when (style) {
                    SliderStyle.TEMPERATURE -> {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = if (visualActive) listOf(Color(0xFF69A4F2), Color(0xFFE6E2DA), Color(0xFFF09B4B))
                                else listOf(Color(0xFF343A42), Color(0xFF343A42)),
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
                                colors = if (visualActive) listOf(Color(0xFF54C293), Color(0xFFE6E2DA), Color(0xFFDC6CA6))
                                else listOf(Color(0xFF343A42), Color(0xFF343A42)),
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
                                colors = if (visualActive) listOf(Color(0xFF9498A3), Color(0xFFE2DFD8), Color(0xFFF5EBDC))
                                else listOf(Color(0xFF313741), Color(0xFF313741)),
                                startX = padX,
                                endX = padX + usableW
                            ),
                            topLeft = Offset(padX, centerY - trackH / 2f),
                            size = Size(usableW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                        if (activeRight - activeLeft > 0.5f) {
                            drawRoundRect(
                                color = if (visualActive) StudioPalette.Copper else StudioPalette.InkDisabled,
                                topLeft = Offset(activeLeft, centerY - trackH / 2f),
                                size = Size(activeRight - activeLeft, trackH),
                                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                            )
                        }
                    }
                    SliderStyle.SATURATION -> {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = if (visualActive) listOf(Color(0xFF414852), Color(0xFF68717B), Color(0xFFB67452))
                                else listOf(Color(0xFF313741), Color(0xFF313741)),
                                startX = padX,
                                endX = padX + usableW
                            ),
                            topLeft = Offset(padX, centerY - trackH / 2f),
                            size = Size(usableW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                        if (activeRight - activeLeft > 0.5f) {
                            drawRoundRect(
                                color = if (visualActive) StudioPalette.Copper else StudioPalette.InkDisabled,
                                topLeft = Offset(activeLeft, centerY - trackH / 2f),
                                size = Size(activeRight - activeLeft, trackH),
                                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                            )
                        }
                    }
                    SliderStyle.STANDARD -> {
                        drawRoundRect(
                            color = if (visualActive) Color(0xFF353C46) else Color(0xFF313741),
                            topLeft = Offset(padX, centerY - trackH / 2f),
                            size = Size(usableW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                        if (activeRight - activeLeft > 0.5f) {
                            drawRoundRect(
                                color = if (visualActive) StudioPalette.Copper else StudioPalette.InkDisabled,
                                topLeft = Offset(activeLeft, centerY - trackH / 2f),
                                size = Size(activeRight - activeLeft, trackH),
                                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                            )
                        }
                    }
                }

                if (defaultFraction != null) {
                    val detentX = padX + usableW * defaultFraction
                    drawLine(
                        color = if (visualActive) StudioPalette.InkSecondary else StudioPalette.InkDisabled,
                        start = Offset(detentX, centerY - 6.5.dp.toPx()),
                        end = Offset(detentX, centerY + 6.5.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                val paddleCorner = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx())
                drawRoundRect(
                    color = Color(0x24121418),
                    topLeft = Offset(thumbX - paddleW / 2f, centerY - paddleH / 2f + 1.5.dp.toPx()),
                    size = Size(paddleW, paddleH),
                    cornerRadius = paddleCorner
                )
                drawRoundRect(
                    color = if (visualActive) Color.White else Color(0xFF4A5159),
                    topLeft = Offset(thumbX - paddleW / 2f, centerY - paddleH / 2f),
                    size = Size(paddleW, paddleH),
                    cornerRadius = paddleCorner
                )
                drawRoundRect(
                    color = when {
                        !visualActive -> Color(0xFF505863)
                        modified -> StudioPalette.Copper.copy(alpha = 0.85f)
                        else -> Color(0xFFDDE2E8)
                    },
                    topLeft = Offset(thumbX - paddleW / 2f, centerY - paddleH / 2f),
                    size = Size(paddleW, paddleH),
                    cornerRadius = paddleCorner,
                    style = Stroke(width = 1.1.dp.toPx())
                )
                drawLine(
                    color = when {
                        !visualActive -> StudioPalette.InkDisabled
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
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                            .heightIn(min = 36.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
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

                    val canSave = state.canRender && !state.busy
                    val heroInk = if (canSave) StudioPalette.OnSapphire else StudioPalette.InkDisabled
                    SapphireHeroButton(
                        onClick = onSave,
                        enabled = canSave,
                        modifier = Modifier
                            .weight(1.32f)
                            .heightIn(min = 36.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        ExportIcon(color = heroInk)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "保存全尺寸",
                            color = heroInk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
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
internal fun CheckIcon(color: Color) {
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
