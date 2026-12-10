package studio.sonylut.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.exifinterface.media.ExifInterface
import studio.sonylut.android.gpu.GpuPreviewController
import studio.sonylut.android.gpu.GpuPreviewLifecycle
import studio.sonylut.android.gpu.GpuPreviewSurface
import studio.sonylut.android.gpu.GpuUniformSnapshot
import java.io.File

class MainActivity : ComponentActivity() {
    private val executor by lazy { (application as StudioApplication).worker }
    private val gate = RequestGate()
    private val sourceInfoGate = RequestGate()
    private val tileGate = RequestGate()
    private val guidedGate = RequestGate()
    private val maskGate = RequestGate()
    private val fullscreenGate = RequestGate()
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { render(false) }
    private val saveSettings = Runnable { persistSession() }
    private val tileRefresh = Runnable { refreshDetailTile() }
    private val guidedRefresh = Runnable { refreshGpuGuidedIfNeeded() }
    @Volatile private var nativeJob = 0L
    private var photoName by mutableStateOf<String?>(null)
    private var lutName by mutableStateOf<String?>(null)
    private var previewCurrent by mutableStateOf(false)
    private var photo by mutableStateOf<File?>(null)
    private var lut by mutableStateOf<File?>(null)
    private var input by mutableStateOf<Int?>(null)
    private var output by mutableStateOf<Int?>(null)
    private var strength by mutableStateOf(1f)
    private var manualWb by mutableStateOf(false)
    private var temperature by mutableStateOf(5500f)
    private var tint by mutableStateOf(0f)
    private var contrast by mutableStateOf(1f)
    private var saturation by mutableStateOf(1f)
    private var pipelineVersion by mutableStateOf(2)
    private var vibrance by mutableStateOf(0f)
    private var colorDensity by mutableStateOf(0f)
    private var highlightRolloff by mutableStateOf(0.35f)
    private var gamutCompression by mutableStateOf(1f)
    private var highlights by mutableStateOf(0f)
    private var shadows by mutableStateOf(0f)
    private var memoryHsl by mutableStateOf(MemoryHslState())
    private var masks by mutableStateOf<List<MaskLayerState>>(emptyList())
    private var selectedMaskId by mutableStateOf<String?>(null)
    private var showMaskOverlay by mutableStateOf(false)
    private var analyzingScene by mutableStateOf(false)
    private var filmEffects by mutableStateOf(FilmEffectsState())
    private var ev by mutableStateOf(0f)
    private var status by mutableStateOf("先用 Creators’ App 导入，再在这里选择照片和 CUBE")
    private var busy by mutableStateOf(false)
    private var preview by mutableStateOf<Bitmap?>(null)
    private var originalPreview by mutableStateOf<Bitmap?>(null)
    private var originalPreviewFine = false
    private var retryLabel by mutableStateOf<String?>(null)
    private var retryAction: (() -> Unit)? = null
    private lateinit var work: File
    private lateinit var importer: SafImporter
    private lateinit var profile: File
    private lateinit var library: ImportLibrary
    private var savedPhotos by mutableStateOf<List<SavedAsset>>(emptyList())
    private var savedLuts by mutableStateOf<List<SavedAsset>>(emptyList())
    private var restored = false
    private val history=EditHistory()
    private var canUndo by mutableStateOf(false)
    private var canRedo by mutableStateOf(false)
    private lateinit var presetStore: PresetStore
    private var presets by mutableStateOf<List<PersonalPreset>>(emptyList())
    private var jpegQuality by mutableStateOf(95)
    private var sourceInfo by mutableStateOf<SourceFileInfo?>(null)
    private var lastExport by mutableStateOf<ExportReceipt?>(null)
    private var gpuFallback by mutableStateOf(false)
    private var gpuSurfaceReady by mutableStateOf(false)
    private var gpuBaseUploaded by mutableStateOf(false)
    private var gpuFrameDrawn by mutableStateOf(false)
    private var gpuPreviewActive by mutableStateOf(false)
    private var gpuTileLoaded by mutableStateOf(false)
    private var detailTile by mutableStateOf<DetailTileOverlay?>(null)
    private var loadedTileCrop: NormalizedCrop? = null
    private var loadedTileScale = 0f
    private var gpuAsShotWhite: DoubleArray = doubleArrayOf(0.9505, 1.0, 1.0890)
    private var gpuFullWidth = 0
    private var gpuFullHeight = 0
    private var gpuPreviewWidth = 0
    private var gpuPreviewHeight = 0
    private var gpuBaseKey: String? = null
    private var gpuLutKey: String? = null
    private var gpuGuidedKey: String? = null
    private var gpuMaskKey: String? = null
    private var fullscreenOpen = false
    private var showSplash by mutableStateOf(true)
    private var currentZoomBounds = PreviewBounds(0f, 0f, 0f, 0f)
    private var currentZoomTransform = PreviewTransform()
    private var savedMainZoomBounds = PreviewBounds(0f, 0f, 0f, 0f)
    private var savedMainZoomTransform = PreviewTransform()
    private var compareShowingOriginal = false
    private var compareSplitEnabled = false
    private var compareSplitFraction = 0.5f

    private val gpuController by lazy {
        GpuPreviewController(
            onReadyChanged = { ready ->
                runOnUiThread {
                    if (!isDestroyed) {
                        gpuSurfaceReady = ready
                        updateGpuActiveFlag()
                        syncGpuUniforms()
                        if (ready && shouldUseGpu() && !gpuBaseUploaded && !busy &&
                            photo != null && lut != null && input != null && output != null) {
                            schedulePreview(0)
                        }
                    }
                }
            },
            onFallbackToCpu = {
                runOnUiThread {
                    if (!isDestroyed && !gpuFallback) {
                        gpuFallback = true
                        gpuFrameDrawn = false
                        gpuPreviewActive = false
                        gpuTileLoaded = false
                        if (photo != null && lut != null && input != null && output != null) {
                            render(false)
                        }
                    }
                }
            },
            onFrameDrawn = { drawn ->
                runOnUiThread {
                    if (!isDestroyed) {
                        gpuFrameDrawn = drawn
                        updateGpuActiveFlag()
                    }
                }
            }
        )
    }

    private val choosePhoto = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) submit("导入照片") { token ->
            val selectedName = importer.displayName(uri)
            val selected = importer.photo(uri,selectedName) { !gate.isCurrent(token) }
            val saved = try { library.add(selected, selectedName, AssetKind.PHOTO) { !gate.isCurrent(token) } }
                finally { selected.delete() }
            val photos = library.entries(AssetKind.PHOTO)
            runOnUiThread {
                if (gate.isCurrent(token)) {
                    savedPhotos = photos
                    activate(saved)
                }
            }
        }
    }
    private val chooseLut = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) submit("导入 LUT") { token ->
            val selectedName = importer.displayName(uri)
            val selected = importer.cube(uri,selectedName) { !gate.isCurrent(token) }
            val saved = try { library.add(selected, selectedName, AssetKind.LUT,
                validate = { NativeCore.prepareLut(it.path) }) { !gate.isCurrent(token) } }
                finally { selected.delete() }
            val luts = library.entries(AssetKind.LUT)
            runOnUiThread {
                if (gate.isCurrent(token)) {
                    savedLuts = luts
                    activate(saved)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSplash = (savedInstanceState == null)
        work = File(cacheDir, "photo-work/${java.util.UUID.randomUUID()}")
        LocalFiles(work).clear()
        importer = SafImporter(contentResolver, work, File(work, "lut-import"))
        library = ImportLibrary(filesDir)
        presetStore = PresetStore(File(filesDir,"personal-presets"))
        profile = File(filesDir, "srgb.icc")
        if (!profile.exists()) assets.open("srgb.icc").use { source -> profile.outputStream().use { source.copyTo(it) } }
        setContent {
            LaunchedEffect(showSplash) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                if (showSplash) {
                    window.statusBarColor = android.graphics.Color.rgb(17, 18, 21)
                    window.navigationBarColor = android.graphics.Color.rgb(17, 18, 21)
                    controller.isAppearanceLightStatusBars = false
                    controller.isAppearanceLightNavigationBars = false
                } else {
                    window.statusBarColor = android.graphics.Color.rgb(249, 248, 245)
                    window.navigationBarColor = android.graphics.Color.rgb(248, 247, 244)
                    controller.isAppearanceLightStatusBars = true
                    controller.isAppearanceLightNavigationBars = true
                }
            }
            StudioTheme {
                Box(Modifier.fillMaxSize()) {
                    StudioEditor(
                    state = EditorState(
                        photoName = photoName, lutName = lutName, preview = preview,
                        originalPreview = originalPreview, input = input, output = output,
                        strength = strength, exposure = ev, raw = photo?.extension?.lowercase() == "arw",
                        manualWhiteBalance = manualWb, temperature = temperature, tint = tint,
                        busy = busy, status = status, previewCurrent = previewCurrent, retryLabel = retryLabel,
                        contrast = contrast, saturation = saturation,
                        pipelineVersion = pipelineVersion, vibrance = vibrance, colorDensity = colorDensity,
                        highlightRolloff = highlightRolloff, gamutCompression = gamutCompression,
                        highlights = highlights, shadows = shadows, memoryHsl = memoryHsl,
                        masks = masks, selectedMaskId = selectedMaskId,
                        showMaskOverlay = showMaskOverlay, analyzingScene = analyzingScene,
                        gpuPreviewActive = gpuPreviewActive,
                        detailTileActive = detailTile != null || gpuTileLoaded,
                        filmEffects = filmEffects,
                        jpegQuality = jpegQuality, sourceInfo = sourceInfo, lastExport = lastExport
                    ),
                    onPhoto = { choosePhoto.launch(arrayOf("*/*")) },
                    onLut = { chooseLut.launch(arrayOf("*/*")) },
                    onInput = { input = it; recordEdit(); invalidate(); persistSession(); render(false) },
                    onOutput = { output = it; recordEdit(); invalidate(); persistSession(); render(false) },
                    onStrength = { strength = it; parameterChanged("strength") },
                    onExposure = { ev = it; parameterChanged("exposure") },
                    onContrast = { contrast = it; parameterChanged("contrast") },
                    onSaturation = { saturation = it; parameterChanged("saturation") },
                    onQuickTone = { mode ->
                        contrast = mode.contrast; saturation = mode.saturation; parameterChanged()
                    },
                    onReset = {
                        applySessionSettings(SavedSession(input = input, output = output, jpegQuality = jpegQuality, pipelineVersion = pipelineVersion))
                        parameterChanged()
                    },
                    onManualWhiteBalance = { enabled ->
                        manualWb = enabled
                        if (enabled && photo?.extension?.lowercase() != "arw" && temperature == 5500f && tint == 0f) {
                            temperature = 6500f
                        }
                        if (pipelineVersion == 1 && photo?.extension?.lowercase() == "arw") {
                            gpuBaseUploaded = false
                            gpuFrameDrawn = false
                            gpuBaseKey = null
                            gpuController.clearBaseFrame()
                            clearTileState()
                            updateGpuActiveFlag()
                        }
                        parameterChanged("wb")
                    },
                    onTemperature = { temperature = it; parameterChanged("temperature") },
                    onTint = { tint = it; parameterChanged("tint") },
                    onPreview = { history.seal(); render(false) }, onSave = { render(true) },
                    onCancel = { invalidate(); status = "已取消，可以重新预览或保存" },
                    onRetry = { retryAction?.invoke() },
                    savedPhotos = savedPhotos, savedLuts = savedLuts,
                    photoId = photo?.name, lutId = lut?.name,
                    onSelectSaved = ::selectSaved, onRemoveSaved = ::removeSaved,
                    creativeTools = {
                        CreativeTools(busy,canUndo,canRedo,photo!=null&&lut!=null,presets,savedLuts,
                            onUndo={restoreEdit(false)},onRedo={restoreEdit(true)},
                            onSave={savePreset(it)},onApply={applyPreset(it)},onDelete={deletePreset(it)},
                            onSelect=::selectSaved,onUpdate=::updateLut,
                            onImportLut={chooseLut.launch(arrayOf("*/*"))},onRestoreBundled=::restoreBundledLuts)
                    },
                    onJpegQuality = { if (it in jpegQualityChoices) {
                        jpegQuality = it; recordEdit(); retryLabel = null; retryAction = null; persistSession()
                    } },
                    onPipelineVersion = { v ->
                        if (v in listOf(1, 2) && pipelineVersion != v) {
                            pipelineVersion = v
                            if (v == 1) {
                                showMaskOverlay = false
                                if (photo?.extension?.lowercase() != "arw") manualWb = false
                            }
                            gpuBaseUploaded = false
                            gpuFrameDrawn = false
                            gpuBaseKey = null
                            gpuGuidedKey = null
                            gpuController.clearBaseFrame()
                            clearTileState()
                            updateGpuActiveFlag()
                            recordEdit(); invalidate(); persistSession(); render(false)
                        }
                    },
                    onVibrance = { vibrance = it; parameterChanged("vibrance") },
                    onColorDensity = { colorDensity = it; parameterChanged("colorDensity") },
                    onHighlightRolloff = { highlightRolloff = it; parameterChanged("highlightRolloff") },
                    onGamutCompression = { gamutCompression = it; parameterChanged("gamutCompression") },
                    onHighlights = { highlights = it; parameterChanged("highlights") },
                    onShadows = { shadows = it; parameterChanged("shadows") },
                    onMemoryHsl = { next -> memoryHsl = next; parameterChanged("memoryHsl") },
                    onAnalyzeScene = ::analyzeSceneRegions,
                    onAddMask = ::addGeometricMask,
                    onSelectMask = { id ->
                        selectedMaskId = id
                        if (showMaskOverlay) {
                            if (isGpuLiveForCurrentAssets()) {
                                if (needAutoMasks() && gpuMaskKey != photo?.path) ensureGpuMasksUploaded()
                                syncGpuUniforms()
                                previewCurrent = true
                            } else {
                                render(false)
                            }
                        }
                    },
                    onUpdateMask = { updated, key, debounce -> updateMask(updated, key, debounce) },
                    onRemoveMask = ::removeMask,
                    onToggleMaskOverlay = { enabled ->
                        showMaskOverlay = enabled
                        if (isGpuLiveForCurrentAssets()) {
                            if (enabled && needAutoMasks() && gpuMaskKey != photo?.path) ensureGpuMasksUploaded()
                            syncGpuUniforms()
                            previewCurrent = true
                        } else if (photo != null && lut != null && input != null && output != null) {
                            render(false)
                        }
                    },
                    gpuPreviewSlot = if (!gpuFallback && !(pipelineVersion == 1 && photo?.extension?.lowercase() == "arw" && manualWb)) {
                        { mod -> GpuPreviewSurface(controller = gpuController, modifier = mod) }
                    } else null,
                    detailTile = detailTile,
                    onZoomViewportChanged = ::onZoomViewportChanged,
                    onPreviewCompareStateChanged = { orig, splitOn, frac ->
                        if (compareShowingOriginal != orig || compareSplitEnabled != splitOn || compareSplitFraction != frac) {
                            compareShowingOriginal = orig
                            compareSplitEnabled = splitOn
                            compareSplitFraction = frac
                            syncGpuUniforms()
                        }
                    },
                    onSliderFinish = ::onAdjustmentFinished,
                    onFullscreenChanged = ::onFullscreenChanged,
                    onFilmEffects = { next, key ->
                        filmEffects = next.sanitized()
                        if (key == null) history.seal()
                        parameterChanged(key ?: "filmDiscrete")
                        if (key == null) history.seal()
                    },
                    onResetFilmEffects = {
                        if (filmEffects != FilmEffectsState()) {
                            history.seal()
                            filmEffects = FilmEffectsState()
                            parameterChanged("filmReset")
                            history.seal()
                        }
                    }
                )
                if (showSplash) {
                    OpticalSplashOverlay(onFinished = { showSplash = false })
                }
                }
            }
        }
        restoreLibrary()
    }

    private fun restoreLibrary() = submit("恢复已导入文件") { token ->
        installBundledLuts(false) { !gate.isCurrent(token) }
        val photos = library.entries(AssetKind.PHOTO)
        val luts = library.entries(AssetKind.LUT)
        val session = library.loadSession()
        val storedPresets = presetStore.entries()
        runOnUiThread {
            if (gate.isCurrent(token)) {
                savedPhotos = photos; savedLuts = luts
                photos.find { it.id == session.photoId }?.let { photo = it.file; photoName = it.name }
                luts.find { it.id == session.lutId }?.let { lut = it.file; lutName = it.name }
                applySessionSettings(session)
                presets=storedPresets;history.reset(captureSession());updateHistoryFlags()
                inspectActivePhoto()
                restored = true
                status = if (photo != null || lut != null) "已恢复上次选择，可继续调色"
                    else "导入照片和 CUBE 后会自动保存，也可从已导入列表选择"
                if (photo != null && lut != null && input != null && output != null) schedulePreview(0)
            }
        }
    }

    private fun activate(asset: SavedAsset) {
        val previous = captureSession()
        val settings = previous.forSelection(asset)
        if (settings === previous) {
            status = if (asset.kind == AssetKind.PHOTO) "当前照片已选中" else "当前 LUT 已选中"
            if (!previewCurrent && photo != null && lut != null && input != null && output != null) schedulePreview(0)
            return
        }
        invalidate()
        if (asset.kind == AssetKind.PHOTO) {
            photo = asset.file; photoName = asset.name
            inspectActivePhoto()
            preview = null; originalPreview = null; originalPreviewFine = false
            resetGpuPhotoState()
            status = "照片已切换，调节参数已恢复默认"
        } else {
            lut = asset.file; lutName = asset.name
            gpuLutKey = null; gpuGuidedKey = null; clearTileState()
            status = if (settings.input == null || settings.output == null) "参数已重置，请按 LUT 作者说明选择输入和输出空间"
                else "LUT 已切换，调节参数已恢复默认"
        }
        applySessionSettings(settings)
        history.reset(captureSession());updateHistoryFlags()
        lastExport = null
        persistSession()
        if (photo != null && lut != null && input != null && output != null) schedulePreview(0)
    }

    private fun installBundledLuts(restoreMissing: Boolean, cancelled: () -> Boolean = { false }): Int {
        val lines = try {
            assets.open("bundled-luts/index.tsv").bufferedReader(Charsets.UTF_8).use { it.readLines() }
        } catch (_: java.io.FileNotFoundException) {
            return 0
        }
        var installedCount = 0
        lines.filter { it.isNotBlank() }.forEach { line ->
            if (cancelled()) throw java.util.concurrent.CancellationException("已取消")
            val parts = line.split('\t')
            require(parts.size == 3)
            try {
                assets.open("bundled-luts/${parts[0]}").use { _ -> }
                library.installBundledLut(parts[0], parts[1], parts[2], restoreMissing) {
                    assets.open("bundled-luts/${parts[0]}")
                }
                installedCount++
            } catch (_: java.io.FileNotFoundException) {
                // Public/open-source builds may omit bundled .cube assets; skip safely.
            }
        }
        return installedCount
    }

    private fun restoreBundledLuts() {
        handler.removeCallbacks(refresh)
        submit("恢复内置 LUT") { token ->
            val count = installBundledLuts(true) { !gate.isCurrent(token) }
            val list = library.entries(AssetKind.LUT)
            runOnUiThread {
                if (gate.isCurrent(token)) {
                    savedLuts = list
                    status = if (count > 0) {
                        "内置 LUT 已恢复，现有名称和分类已保留"
                    } else {
                        "当前版本未内置 LUT，请点击「导入新 LUT」选择本地 .cube 文件"
                    }
                    if (!previewCurrent) schedulePreview(0)
                }
            }
        }
    }

    private fun selectSaved(asset: SavedAsset) = submit("读取已导入文件") { token ->
        val current = library.entries(asset.kind).find { it.id == asset.id }
            ?: throw java.io.FileNotFoundException()
        runOnUiThread { if (gate.isCurrent(token)) activate(current) }
    }

    private fun removeSaved(asset: SavedAsset) = submit("移除已导入文件") { token ->
        if (!gate.isCurrent(token)) return@submit
        library.remove(asset)
        val photos = library.entries(AssetKind.PHOTO); val luts = library.entries(AssetKind.LUT)
        // A completed deletion must be reflected even if cancellation arrives just after it.
        runOnUiThread {
            if (!isDestroyed) {
                savedPhotos = photos; savedLuts = luts
                val active = if (asset.kind == AssetKind.PHOTO) photo?.name == asset.id else lut?.name == asset.id
                if (active) {
                    invalidate()
                    if (asset.kind == AssetKind.PHOTO) {
                        photo = null; photoName = null; manualWb = false
                        lastExport = null; inspectActivePhoto()
                        preview = null; originalPreview = null; originalPreviewFine = false
                        resetGpuPhotoState()
                    } else {
                        lut = null; lutName = null; input = null; output = null; preview = null
                        gpuLutKey = null; gpuGuidedKey = null; clearTileState()
                        updateGpuActiveFlag()
                    }
                    persistSession()
                }
                history.reset(captureSession());updateHistoryFlags()
                status = "已从 App 中移除，原文件不受影响"
            }
        }
    }

    private fun inspectActivePhoto() {
        val token = sourceInfoGate.next()
        sourceInfo = null
        val file = photo ?: return
        executor.execute {
            try {
                val info = inspectSourceFile(file) { !sourceInfoGate.isCurrent(token) }
                runOnUiThread { if (!isDestroyed && sourceInfoGate.isCurrent(token)) sourceInfo = info }
            } catch (_: java.util.concurrent.CancellationException) { }
        }
    }

    private fun updateHistoryFlags(){canUndo=history.canUndo;canRedo=history.canRedo}
    private fun recordEdit(key: String?=null){history.record(captureSession(),key);updateHistoryFlags()}
    private fun applyStyle(session: SavedSession): Boolean {
        val asset=session.lutId?.let{id->savedLuts.find{it.id==id&&it.file.isFile}}
        if(session.lutId!=null&&asset==null){status="此预设或记录的 LUT 已被移除，请重新导入后保存预设";return false}
        val prevLutPath = lut?.path
        val prevVersion = pipelineVersion
        invalidate();lut=asset?.file;lutName=asset?.name
        if (lut?.path != prevLutPath) gpuLutKey = null
        gpuGuidedKey = null; clearTileState()
        applySessionSettings(session);lastExport=null;persistSession()
        if (pipelineVersion != prevVersion) {
            gpuBaseUploaded = false
            gpuFrameDrawn = false
            gpuBaseKey = null
            gpuController.clearBaseFrame()
            updateGpuActiveFlag()
        }
        if (isGpuLiveForCurrentAssets()) {
            updateGpuActiveFlag()
            syncGpuUniforms()
            previewCurrent = true
            if (needGuided()) scheduleGuidedRefresh() else gpuController.clearGuidedField()
            if (needAutoMasks() && gpuMaskKey != photo?.path) ensureGpuMasksUploaded()
        } else {
            schedulePreview(0)
        }
        return true
    }
    private fun restoreEdit(redo: Boolean){
        val value=if(redo)history.redo() else history.undo()
        if(value!=null){
            if(applyStyle(value))status=if(redo)"已重做" else "已撤销"
            else {if(redo)history.undo() else history.redo()}
        }
        updateHistoryFlags()
    }
    private fun applyPreset(preset: PersonalPreset){
        if(photo==null){status="请先选择照片";return}
        if(applyStyle(preset.settings.copy(photoId=photo?.name))){recordEdit();status="已套用预设：${preset.name}"}
    }
    private fun savePreset(name: String){
        val value=captureSession()
        handler.removeCallbacks(refresh)
        submit("保存个人预设"){token->presetStore.save(name,value);val list=presetStore.entries()
            runOnUiThread{if(gate.isCurrent(token)){presets=list;status="个人预设已保存";if(!previewCurrent)schedulePreview(0)}}}
    }
    private fun deletePreset(preset: PersonalPreset){handler.removeCallbacks(refresh);submit("删除预设"){token->
        presetStore.remove(preset.id);val list=presetStore.entries()
        runOnUiThread{if(gate.isCurrent(token)){presets=list;status="预设已删除";if(!previewCurrent)schedulePreview(0)}}
    }}
    private fun updateLut(asset: SavedAsset,name: String,category: String,favorite: Boolean){handler.removeCallbacks(refresh);submit("整理 LUT"){token->
        library.updateLut(asset,name,category,favorite);val list=library.entries(AssetKind.LUT)
        runOnUiThread{if(gate.isCurrent(token)){savedLuts=list;if(lut?.name==asset.id)lutName=name.trim();status="LUT 信息已保存";if(!previewCurrent)schedulePreview(0)}}
    }}

    private fun captureSession() = SavedSession(
        photo?.name, lut?.name, input, output, strength, ev, manualWb,
        temperature, tint, jpegQuality, contrast, saturation, pipelineVersion, vibrance, colorDensity,
        highlightRolloff, gamutCompression, highlights, shadows, memoryHsl, masks, filmEffects
    )

    private fun applySessionSettings(session: SavedSession) {
        input = session.input.takeIf { lut != null }
        output = session.output.takeIf { lut != null }
        strength = session.strength; ev = session.exposure
        contrast = session.contrast; saturation = session.saturation
        pipelineVersion = session.pipelineVersion.coerceIn(1, 2)
        vibrance = session.vibrance; colorDensity = session.colorDensity
        highlightRolloff = session.highlightRolloff
        gamutCompression = session.gamutCompression
        highlights = session.highlights
        shadows = session.shadows
        memoryHsl = session.memoryHsl
        masks = session.masks.take(8)
        filmEffects = session.filmEffects.sanitized()
        if (masks.none { it.id == selectedMaskId }) {
            selectedMaskId = masks.firstOrNull()?.id
        }
        if (masks.isEmpty() || pipelineVersion != 2) showMaskOverlay = false
        manualWb = session.manualWhiteBalance && (photo?.extension?.lowercase() == "arw" || pipelineVersion == 2)
        temperature = session.temperature; tint = session.tint; jpegQuality = session.jpegQuality
    }

    private fun persistSession() {
        if (!restored) return
        handler.removeCallbacks(saveSettings)
        val session = captureSession()
        executor.execute {
            try { library.saveSession(session) }
            catch (error: Exception) { runOnUiThread {
                if (!isDestroyed) {
                    status = "保存调色设置失败：${editorFailure(error)}"
                    retryLabel = "重试保存设置"; retryAction = { persistSession() }
                }
            } }
        }
    }

    private fun analyzeSceneRegions() {
        val source = photo
        if (source == null) {
            status = "请先选择照片，再识别场景分区"
            return
        }
        val switchedToV2 = (pipelineVersion != 2)
        if (switchedToV2) {
            pipelineVersion = 2
            gpuBaseUploaded = false
            gpuFrameDrawn = false
            gpuBaseKey = null
            gpuGuidedKey = null
            gpuController.clearBaseFrame()
            clearTileState()
            updateGpuActiveFlag()
        }
        analyzingScene = true
        submit("识别场景区域") { token ->
            val job = NativeCore.createJob()
            nativeJob = job
            if (!gate.isCurrent(token)) NativeCore.cancelJob(job)
            try {
                val metadata = ExifInterface(source.path)
                val orientation = metadata.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                val raw = NativeCore.analyzeSceneMasks(job, source.path, orientation)
                val detected = parseDetectedRegions(raw)
                runOnUiThread {
                    analyzingScene = false
                    if (gate.isCurrent(token)) {
                        if (detected.isEmpty()) {
                            status = "未检出明显天空或人像区域，可手动添加线性/径向蒙版"
                            if (switchedToV2 && lut != null && input != null && output != null) render(false)
                            return@runOnUiThread
                        }
                        val existingByKind = masks.filter { it.kind.isAuto }.associateBy { it.kind }
                        val geometric = masks.filter { !it.kind.isAuto }
                        val autoLayers = detected.map { region ->
                            existingByKind[region.kind]?.copy(coverage = region.coverage)
                                ?: MaskLayerState(kind = region.kind, coverage = region.coverage)
                        }
                        val maxAuto = (8 - geometric.size).coerceAtLeast(0)
                        val keptAuto = autoLayers.take(maxAuto)
                        val truncated = keptAuto.size < autoLayers.size
                        val merged = keptAuto + geometric
                        masks = merged
                        if (merged.none { it.id == selectedMaskId }) {
                            selectedMaskId = merged.firstOrNull()?.id
                        }
                        recordEdit(); persistSession()
                        status = if (truncated) {
                            "已自动划分 ${keptAuto.size} 个区域（已达 8 层上限，保留已有几何蒙版）"
                        } else {
                            "已自动划分 ${keptAuto.size} 个区域：${keptAuto.joinToString("、") { it.name }}"
                        }
                        if (lut != null && input != null && output != null) {
                            if (switchedToV2) {
                                render(false)
                            } else if (isGpuLiveForCurrentAssets()) {
                                ensureGpuMasksUploaded()
                                syncGpuUniforms()
                                previewCurrent = true
                                if (needGuided()) scheduleGuidedRefresh()
                            } else if (showMaskOverlay) {
                                render(false)
                            }
                        }
                    }
                }
            } finally {
                NativeCore.releaseJob(job)
                runOnUiThread {
                    if (nativeJob == job) nativeJob = 0
                    analyzingScene = false
                }
            }
        }
    }

    private fun addGeometricMask(kind: MaskKind) {
        if (masks.size >= 8) {
            status = "最多支持 8 个局部蒙版，可先删除不需要的区域"
            return
        }
        val switchedToV2 = (pipelineVersion != 2)
        if (switchedToV2) {
            pipelineVersion = 2
            gpuBaseUploaded = false
            gpuFrameDrawn = false
            gpuBaseKey = null
            gpuGuidedKey = null
            gpuController.clearBaseFrame()
            clearTileState()
            updateGpuActiveFlag()
        }
        val count = masks.count { it.kind == kind } + 1
        val created = MaskLayerState(kind = kind, name = "${kind.title} $count")
        masks = masks + created
        selectedMaskId = created.id
        recordEdit(); persistSession()
        status = "已添加${created.name}，可调整局部曝光与色彩"
        if (photo != null && lut != null && input != null && output != null) {
            if (switchedToV2) {
                render(false)
            } else if (isGpuLiveForCurrentAssets()) {
                syncGpuUniforms()
                previewCurrent = true
            } else if (showMaskOverlay) {
                render(false)
            }
        }
    }

    private fun updateMask(updated: MaskLayerState, key: String?, debounce: Boolean) {
        val clean = updated.sanitized()
        masks = masks.map { if (it.id == clean.id) clean else it }
        if (debounce) {
            parameterChanged(key ?: "mask_${clean.id}")
        } else {
            recordEdit(); persistSession()
            if (isGpuLiveForCurrentAssets()) {
                syncGpuUniforms()
                previewCurrent = true
                if (needGuided()) scheduleGuidedRefresh() else gpuController.clearGuidedField()
                if (needAutoMasks() && gpuMaskKey != photo?.path) ensureGpuMasksUploaded()
            } else {
                invalidate(); render(false)
            }
        }
    }

    private fun removeMask(id: String) {
        masks = masks.filterNot { it.id == id }
        if (selectedMaskId == id) selectedMaskId = masks.firstOrNull()?.id
        if (masks.isEmpty()) showMaskOverlay = false
        recordEdit(); persistSession()
        if (isGpuLiveForCurrentAssets()) {
            syncGpuUniforms()
            previewCurrent = true
            if (needGuided()) scheduleGuidedRefresh() else gpuController.clearGuidedField()
        } else {
            invalidate(); render(false)
        }
    }

    private fun shouldUseGpu(): Boolean =
        !gpuFallback && !(pipelineVersion == 1 && photo?.extension?.lowercase() == "arw" && manualWb)

    private fun needGuided(): Boolean {
        if (pipelineVersion != 2) return false
        if (kotlin.math.abs(highlights) > 1e-5f || kotlin.math.abs(shadows) > 1e-5f) return true
        return masks.take(8).any { it.enabled && (kotlin.math.abs(it.highlights) > 1e-5f || kotlin.math.abs(it.shadows) > 1e-5f) }
    }

    private fun needAutoMasks(): Boolean {
        if (pipelineVersion != 2) return false
        val active = masks.take(8)
        val ovIdx = if (showMaskOverlay) active.indexOfFirst { it.id == selectedMaskId } else -1
        return active.withIndex().any { (idx, m) ->
            m.kind.isAuto && (m.enabled || idx == ovIdx)
        }
    }

    private fun clearTileState() {
        detailTile = null
        loadedTileCrop = null
        loadedTileScale = 0f
        gpuTileLoaded = false
        gpuController.clearDetailTile()
    }

    private fun resetGpuPhotoState() {
        handler.removeCallbacks(tileRefresh)
        handler.removeCallbacks(guidedRefresh)
        tileGate.cancel()
        guidedGate.cancel()
        maskGate.cancel()
        fullscreenGate.cancel()
        gpuBaseUploaded = false
        gpuFrameDrawn = false
        gpuPreviewActive = false
        gpuBaseKey = null
        gpuGuidedKey = null
        gpuMaskKey = null
        gpuFullWidth = 0
        gpuFullHeight = 0
        gpuPreviewWidth = 0
        gpuPreviewHeight = 0
        currentZoomTransform = PreviewTransform()
        currentZoomBounds = PreviewBounds(currentZoomBounds.width, currentZoomBounds.height, 0f, 0f)
        clearTileState()
        gpuController.clearBaseFrame()
        gpuController.clearGuidedField()
        gpuController.clearSceneMasks()
    }

    private fun updateGpuActiveFlag() {
        gpuPreviewActive = GpuPreviewLifecycle.isPreviewActive(
            shouldUseGpu = shouldUseGpu(),
            surfaceReady = gpuSurfaceReady,
            baseUploaded = gpuBaseUploaded,
            frameDrawn = gpuFrameDrawn
        )
    }

    private fun isGpuLiveForCurrentAssets(): Boolean = GpuPreviewLifecycle.isLiveForAssets(
        shouldUseGpu = shouldUseGpu(),
        surfaceReady = gpuSurfaceReady,
        baseUploaded = gpuBaseUploaded,
        currentLutPath = lut?.path,
        uploadedLutKey = gpuLutKey,
        currentBaseKey = photo?.path?.let { "$it|$pipelineVersion" },
        uploadedBaseKey = gpuBaseKey
    )

    private fun syncGpuUniforms() {
        val source = photo ?: return
        val isRaw = source.extension.lowercase() == "arw"
        if (!GpuPreviewLifecycle.shouldPushUniforms(shouldUseGpu(), true, isRaw, input, output)) return
        val sourceSpace = input ?: return
        val targetSpace = output ?: return
        gpuController.updateUniforms(
            GpuUniformSnapshot.build(
                inputSpace = sourceSpace,
                outputSpace = targetSpace,
                pipelineVersion = pipelineVersion,
                isRaw = isRaw,
                strength = strength,
                exposure = ev,
                contrast = contrast,
                saturation = saturation,
                vibrance = vibrance,
                colorDensity = colorDensity,
                highlightRolloff = highlightRolloff,
                gamutCompression = gamutCompression,
                highlights = highlights,
                shadows = shadows,
                manualWb = manualWb,
                temperature = temperature,
                tint = tint,
                asShotWhite = gpuAsShotWhite,
                memoryHsl = memoryHsl,
                masks = masks,
                selectedMaskId = selectedMaskId,
                showMaskOverlay = showMaskOverlay,
                showOriginal = compareShowingOriginal,
                splitEnabled = compareSplitEnabled,
                splitFraction = compareSplitFraction,
                zoomScale = currentZoomTransform.scale,
                zoomOffsetX = currentZoomTransform.x,
                zoomOffsetY = currentZoomTransform.y,
                viewWidth = currentZoomBounds.width,
                viewHeight = currentZoomBounds.height,
                imageWidth = if (currentZoomBounds.imageWidth > 0f) currentZoomBounds.imageWidth else gpuPreviewWidth.toFloat(),
                imageHeight = if (currentZoomBounds.imageHeight > 0f) currentZoomBounds.imageHeight else gpuPreviewHeight.toFloat(),
                filmEffects = filmEffects
            )
        )
    }

    private fun currentGuidedKey(): String? {
        val src = photo?.path ?: return null
        val cube = lut?.path ?: return null
        val wbActive = manualWb && (photo?.extension?.lowercase() == "arw" || pipelineVersion == 2)
        val k = if (wbActive) temperature else 0f
        val t = if (wbActive) tint else 0f
        return "$src|$cube|$input|$output|$strength|$ev|$k|$t|$pipelineVersion|$highlightRolloff|$gamutCompression"
    }

    private fun scheduleGuidedRefresh() {
        handler.removeCallbacks(guidedRefresh)
        handler.postDelayed(guidedRefresh, 80)
    }

    private fun refreshGpuGuidedIfNeeded() {
        if (!shouldUseGpu() || !gpuBaseUploaded) return
        if (!needGuided()) {
            gpuController.clearGuidedField()
            gpuGuidedKey = null
            return
        }
        val key = currentGuidedKey() ?: return
        if (key == gpuGuidedKey) return
        val source = photo ?: return
        val cube = lut ?: return
        val srcSpace = input ?: return
        val dstSpace = output ?: return
        val amount = strength.toDouble(); val expVal = ev.toDouble()
        val versionValue = pipelineVersion.coerceIn(1, 2)
        val wbActive = manualWb && (source.extension.lowercase() == "arw" || versionValue == 2)
        val kelvin = if (wbActive) temperature.toDouble() else 0.0
        val tintVal = if (wbActive) tint.toDouble() else 0.0
        val phaseB = packPhaseBParams(highlightRolloff, gamutCompression, highlights, shadows, memoryHsl)
        val token = guidedGate.next()
        executor.execute {
            val job = NativeCore.createJob()
            try {
                if (!guidedGate.isCurrent(token)) { NativeCore.cancelJob(job); return@execute }
                val orient = ExifInterface(source.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                val res = NativeCore.extractGpuGuidedField(
                    job, source.path, cube.path, srcSpace, dstSpace,
                    amount, expVal, 800, orient, kelvin, tintVal, versionValue, phaseB
                )
                if (!guidedGate.isCurrent(token)) return@execute
                val dims = res[0] as IntArray
                val bytes = res[1] as ByteArray
                gpuController.uploadGuidedField(dims[0], dims[1], bytes)
                runOnUiThread {
                    if (guidedGate.isCurrent(token)) {
                        gpuGuidedKey = key
                        syncGpuUniforms()
                    }
                }
            } catch (_: Exception) {
            } finally {
                NativeCore.releaseJob(job)
            }
        }
    }

    private fun ensureGpuMasksUploaded() {
        val source = photo ?: return
        if (gpuMaskKey == source.path) return
        val token = maskGate.next()
        val srcPath = source.path
        executor.execute {
            val job = NativeCore.createJob()
            try {
                if (!maskGate.isCurrent(token)) { NativeCore.cancelJob(job); return@execute }
                val orient = ExifInterface(srcPath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                val res = NativeCore.extractGpuSceneMasks(job, srcPath, orient)
                if (!maskGate.isCurrent(token)) return@execute
                val dims = res[0] as IntArray
                val lowCut = res[1] as FloatArray
                val highCut = res[2] as FloatArray
                val bytes = res[3] as ByteArray
                gpuController.uploadSceneMasks(dims[0], dims[1], lowCut, highCut, bytes)
                runOnUiThread {
                    if (maskGate.isCurrent(token)) {
                        gpuMaskKey = srcPath
                        syncGpuUniforms()
                    }
                }
            } catch (_: Exception) {
            } finally {
                NativeCore.releaseJob(job)
            }
        }
    }

    private fun onFullscreenChanged(open: Boolean) {
        if (open == fullscreenOpen) return
        fullscreenOpen = open
        handler.removeCallbacks(tileRefresh)
        tileGate.cancel()
        if (open) {
            savedMainZoomBounds = currentZoomBounds
            savedMainZoomTransform = currentZoomTransform
            clearTileState()
            refreshCpuSnapshotForFullscreen()
        } else {
            fullscreenGate.cancel()
            clearTileState()
            currentZoomBounds = savedMainZoomBounds
            currentZoomTransform = savedMainZoomTransform
            if (gpuPreviewActive) syncGpuUniforms()
        }
    }

    private fun refreshCpuSnapshotForFullscreen() {
        val source = photo ?: return
        val cube = lut ?: return
        val sourceSpace = input ?: return
        val targetSpace = output ?: return
        if (!gpuPreviewActive) return
        val token = fullscreenGate.next()
        val amount = strength.toDouble()
        val expVal = ev.toDouble()
        val versionValue = pipelineVersion.coerceIn(1, 2)
        val wbActive = manualWb && (source.extension.lowercase() == "arw" || versionValue == 2)
        val kelvin = if (wbActive) temperature.toDouble() else 0.0
        val tintVal = if (wbActive) tint.toDouble() else 0.0
        val contrastVal = contrast.toDouble()
        val satVal = saturation.toDouble()
        val vibVal = if (versionValue == 2) vibrance.toDouble() else 0.0
        val densVal = if (versionValue == 2) colorDensity.toDouble() else 0.0
        val phaseB = if (versionValue == 2) packPhaseBAndDParams(highlightRolloff, gamutCompression, highlights, shadows, memoryHsl, filmEffects) else null
        val activeMasks = if (versionValue == 2) masks.take(8) else emptyList()
        val maskArr = if (activeMasks.isNotEmpty()) packMaskLayers(activeMasks) else null
        val ovIdx = if (versionValue == 2 && showMaskOverlay) activeMasks.indexOfFirst { it.id == selectedMaskId } else -1
        val needOrig = !originalPreviewFine
        val srcPath = source.path
        val cubePath = cube.path
        executor.execute {
            val job = NativeCore.createJob()
            try {
                if (!fullscreenGate.isCurrent(token)) { NativeCore.cancelJob(job); return@execute }
                val orient = ExifInterface(srcPath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                val finePrev = NativeCore.renderPreview(
                    job, srcPath, cubePath, sourceSpace, targetSpace,
                    amount, expVal, 1600, orient, kelvin, tintVal, contrastVal, satVal,
                    false, versionValue, vibVal, densVal, phaseB, maskArr, ovIdx
                )
                val fineOrig = if (needOrig) NativeCore.renderPreview(
                    job, srcPath, cubePath, sourceSpace, targetSpace,
                    0.0, 0.0, 1600, orient, 0.0, 0.0, 1.0, 1.0, false, 1, 0.0, 0.0, null, null, -1
                ) else null
                if (!fullscreenGate.isCurrent(token)) {
                    finePrev.recycle()
                    fineOrig?.recycle()
                    return@execute
                }
                runOnUiThread {
                    if (fullscreenGate.isCurrent(token) && fullscreenOpen) {
                        preview = finePrev
                        gpuPreviewWidth = finePrev.width
                        gpuPreviewHeight = finePrev.height
                        if (fineOrig != null) {
                            originalPreview = fineOrig
                            originalPreviewFine = true
                        }
                    } else {
                        finePrev.recycle()
                        fineOrig?.recycle()
                    }
                }
            } catch (_: Exception) {
            } finally {
                NativeCore.releaseJob(job)
            }
        }
    }

    private fun onZoomViewportChanged(bounds: PreviewBounds, transform: PreviewTransform) {
        currentZoomBounds = bounds
        currentZoomTransform = transform
        if (!fullscreenOpen && shouldUseGpu() && (gpuSurfaceReady || gpuBaseUploaded)) {
            syncGpuUniforms()
        }
        if (transform.scale < 1.5f) {
            handler.removeCallbacks(tileRefresh)
            tileGate.cancel()
            clearTileState()
            return
        }
        val exactVisible = ViewportTileCalculator.calculateVisibleViewportExact(bounds, transform)
        val existingCrop = loadedTileCrop
        if (exactVisible != null && existingCrop != null && existingCrop.contains(exactVisible) &&
            transform.scale <= loadedTileScale * 1.35f) {
            return
        }
        val fullW = if (gpuFullWidth > 0) gpuFullWidth else (sourceInfo?.width ?: 0)
        val fullH = if (gpuFullHeight > 0) gpuFullHeight else (sourceInfo?.height ?: 0)
        val prevW = if (gpuPreviewWidth > 0) gpuPreviewWidth else (preview?.width ?: 0)
        val prevH = if (gpuPreviewHeight > 0) gpuPreviewHeight else (preview?.height ?: 0)
        val req = ViewportTileCalculator.calculateVisibleCrop(bounds, transform, fullW, fullH, prevW, prevH)
        if (req != null) {
            handler.removeCallbacks(tileRefresh)
            handler.postDelayed(tileRefresh, 220)
        }
    }

    private fun refreshDetailTile() {
        val source = photo ?: return
        val cube = lut ?: return
        val srcSpace = input ?: return
        val dstSpace = output ?: return
        val fullW = if (gpuFullWidth > 0) gpuFullWidth else (sourceInfo?.width ?: 0)
        val fullH = if (gpuFullHeight > 0) gpuFullHeight else (sourceInfo?.height ?: 0)
        val prevW = if (gpuPreviewWidth > 0) gpuPreviewWidth else (preview?.width ?: 0)
        val prevH = if (gpuPreviewHeight > 0) gpuPreviewHeight else (preview?.height ?: 0)
        val req = ViewportTileCalculator.calculateVisibleCrop(currentZoomBounds, currentZoomTransform, fullW, fullH, prevW, prevH) ?: return

        val token = tileGate.next()
        val captureScale = currentZoomTransform.scale
        val versionValue = pipelineVersion.coerceIn(1, 2)
        val useGpu = gpuPreviewActive && !fullscreenOpen
        val amount = strength.toDouble(); val expVal = ev.toDouble()
        val wbActive = manualWb && (source.extension.lowercase() == "arw" || versionValue == 2)
        val kelvin = if (wbActive) temperature.toDouble() else 0.0
        val tintVal = if (wbActive) tint.toDouble() else 0.0
        val contrastVal = contrast.toDouble(); val satVal = saturation.toDouble()
        val vibVal = if (versionValue == 2) vibrance.toDouble() else 0.0
        val densVal = if (versionValue == 2) colorDensity.toDouble() else 0.0
        val phaseB = if (versionValue == 2) packPhaseBAndDParams(highlightRolloff, gamutCompression, highlights, shadows, memoryHsl, filmEffects) else null
        val activeMasks = if (versionValue == 2) masks.take(8) else emptyList()
        val maskArr = if (activeMasks.isNotEmpty()) packMaskLayers(activeMasks) else null
        val ovIdx = if (versionValue == 2 && showMaskOverlay) activeMasks.indexOfFirst { it.id == selectedMaskId } else -1

        executor.execute {
            val job = NativeCore.createJob()
            try {
                if (!tileGate.isCurrent(token)) { NativeCore.cancelJob(job); return@execute }
                val orient = ExifInterface(source.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                if (useGpu) {
                    val res = NativeCore.extractGpuDetailTile(
                        job, source.path, orient, versionValue == 2,
                        req.crop.u0.toDouble(), req.crop.v0.toDouble(), req.crop.u1.toDouble(), req.crop.v1.toDouble(), req.maxTileEdge
                    )
                    if (!tileGate.isCurrent(token)) return@execute
                    val meta = res[0] as IntArray
                    val colorMeta = res[1] as DoubleArray
                    val bytes = res[2] as ByteArray
                    gpuController.uploadDetailTile(
                        meta[0], meta[1], meta[4] != 0,
                        colorMeta[4].toFloat(), colorMeta[5].toFloat(), colorMeta[6].toFloat(), colorMeta[7].toFloat(), bytes
                    )
                    val actualCrop = NormalizedCrop(
                        colorMeta[4].toFloat(), colorMeta[5].toFloat(),
                        colorMeta[6].toFloat(), colorMeta[7].toFloat()
                    )
                    runOnUiThread {
                        if (tileGate.isCurrent(token)) {
                            loadedTileCrop = actualCrop
                            loadedTileScale = captureScale
                            gpuTileLoaded = true
                            syncGpuUniforms()
                        }
                    }
                } else {
                    val bmp = NativeCore.renderPreviewTile(
                        job, source.path, cube.path, srcSpace, dstSpace,
                        amount, expVal, orient, kelvin, tintVal, contrastVal, satVal,
                        versionValue, vibVal, densVal, phaseB, maskArr, ovIdx,
                        req.crop.u0.toDouble(), req.crop.v0.toDouble(), req.crop.u1.toDouble(), req.crop.v1.toDouble(), req.maxTileEdge
                    )
                    if (!tileGate.isCurrent(token)) { bmp.recycle(); return@execute }
                    runOnUiThread {
                        if (tileGate.isCurrent(token)) {
                            detailTile = DetailTileOverlay(bmp, req.crop.u0, req.crop.v0, req.crop.u1, req.crop.v1)
                            loadedTileCrop = req.crop
                            loadedTileScale = captureScale
                            gpuTileLoaded = false
                        } else {
                            bmp.recycle()
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                NativeCore.releaseJob(job)
            }
        }
    }

    private fun schedulePreview(delayMillis: Long = 400) { handler.removeCallbacks(refresh); handler.postDelayed(refresh, delayMillis) }
    private fun parameterChanged(key: String? = null) {
        recordEdit(key)
        handler.removeCallbacks(saveSettings); handler.postDelayed(saveSettings, 300)
        if (isGpuLiveForCurrentAssets()) {
            syncGpuUniforms()
            previewCurrent = true
            status = "GPU 实时预览已同步"
            val affectsGuided = key == null || key in setOf(
                "exposure", "temperature", "tint", "wb", "strength",
                "highlightRolloff", "gamutCompression"
            )
            if (needGuided()) {
                if (affectsGuided || gpuGuidedKey != currentGuidedKey()) scheduleGuidedRefresh()
            } else {
                gpuController.clearGuidedField()
                gpuGuidedKey = null
            }
            if (needAutoMasks() && gpuMaskKey != photo?.path) {
                ensureGpuMasksUploaded()
            }
            return
        }
        clearTileState()
        invalidate(); status = "参数已修改，稍停片刻自动更新预览"
        schedulePreview()
    }

    private fun onAdjustmentFinished() {
        history.seal()
        if (isGpuLiveForCurrentAssets()) {
            syncGpuUniforms()
            if (needGuided()) {
                scheduleGuidedRefresh()
            } else {
                gpuController.clearGuidedField()
                gpuGuidedKey = null
            }
            return
        }
        render(false)
    }
    private fun cancelActive() {
        handler.removeCallbacks(refresh)
        busy = false; gate.cancel()
        if (nativeJob != 0L) NativeCore.cancelJob(nativeJob)
    }
    private fun invalidate() { previewCurrent = false; retryLabel = null; retryAction = null; cancelActive() }
    private fun submit(label: String, action: (Long) -> Unit) {
        cancelActive()
        val token = gate.next()
        busy = true; retryLabel = null; retryAction = null; status = "正在$label"
        executor.execute {
            try {
                if (gate.isCurrent(token)) action(token)
            } catch (error: Exception) {
                runOnUiThread {
                    if (gate.isCurrent(token)) {
                        status = "处理失败：${editorFailure(error)}"
                        retryLabel = "重试$label"
                        retryAction = { submit(label, action) }
                    }
                }
            } finally { runOnUiThread { if (gate.isCurrent(token)) busy = false } }
        }
    }

    private fun render(export: Boolean) {
        handler.removeCallbacks(refresh)
        val source = photo ?: return
        val cube = lut ?: return
        val sourceSpace = input
        val targetSpace = output
        if (sourceSpace !in listOf(0, 1) || targetSpace !in listOf(0, 2)) {
            status = "请先指定 LUT 的输入和输出空间"; return
        }
        if (source.extension.lowercase() != "arw" && sourceSpace != 0) {
            status = "此 LUT 仅适用于 RAW 显影链路，请选择 sRGB 输入"; return
        }
        // Both previews and exports capture exactly the same settings on the UI thread.
        val amount = strength.toDouble(); val exposure = ev.toDouble()
        val versionValue = pipelineVersion.coerceIn(1, 2)
        val wbActive = manualWb && (source.extension.lowercase() == "arw" || versionValue == 2)
        val kelvin = if (wbActive) temperature.toDouble() else 0.0
        val tintValue = if (wbActive) tint.toDouble() else 0.0
        val needsOriginal = !export && !originalPreviewFine
        val quality = if (export) jpegQuality else 95
        val contrastValue = contrast.toDouble(); val saturationValue = saturation.toDouble()
        val vibranceValue = if (versionValue == 2) vibrance.toDouble() else 0.0
        val densityValue = if (versionValue == 2) colorDensity.toDouble() else 0.0
        val phaseBArray = if (versionValue == 2) packPhaseBAndDParams(highlightRolloff, gamutCompression, highlights, shadows, memoryHsl, filmEffects) else null
        val activeMasks = if (versionValue == 2) masks.take(8) else emptyList()
        val maskArray = if (activeMasks.isNotEmpty()) packMaskLayers(activeMasks) else null
        val overlayIndex = if (!export && versionValue == 2 && showMaskOverlay) activeMasks.indexOfFirst { it.id == selectedMaskId } else -1
        val useGpuForPreview = !export && shouldUseGpu() && (preview == null || gpuSurfaceReady)
        val snapLutPath = gpuLutKey
        val snapBaseKey = gpuBaseKey
        val snapMaskPath = gpuMaskKey
        val snapNeedInitPreview = (preview == null)
        val snapWantMasks = needAutoMasks()
        val snapWantGuided = needGuided()
        submit(if (export) "保存全尺寸照片" else if (useGpuForPreview) "准备 GPU 实时预览" else "生成预览") { token ->
            val destination = File(work, "render-$token.jpg")
            val job = NativeCore.createJob()
            nativeJob = job
            if (!gate.isCurrent(token)) NativeCore.cancelJob(job)
            try {
                val metadata = ExifInterface(source.path)
                val orientation = metadata.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                if (!export) {
                    if (useGpuForPreview) {
                        if (snapLutPath != cube.path) {
                            val lutData = NativeCore.extractGpuLut(cube.path)
                            if (!gate.isCurrent(token)) return@submit
                            val sizeArr = lutData[0] as IntArray
                            val boundsArr = lutData[1] as FloatArray
                            val rgbaArr = lutData[2] as FloatArray
                            gpuController.uploadLut3D(sizeArr[0], boundsArr, rgbaArr)
                            val uploadedLutPath = cube.path
                            runOnUiThread {
                                if (gate.isCurrent(token)) gpuLutKey = uploadedLutPath
                            }
                        }
                        val desiredBaseKey = "${source.path}|$versionValue"
                        val edges = if (snapBaseKey != desiredBaseKey) listOf(800, 1600) else emptyList()
                        for (edge in edges) {
                            if (!gate.isCurrent(token)) return@submit
                            val frameData = NativeCore.extractGpuBaseFrame(job, source.path, edge, orientation, versionValue == 2, edge == 800)
                            if (!gate.isCurrent(token)) return@submit
                            val meta = frameData[0] as IntArray
                            val colorMeta = frameData[1] as DoubleArray
                            val bytes = frameData[2] as ByteArray
                            gpuController.uploadBaseFrame(meta[0], meta[1], meta[4] != 0, bytes)
                            val fallbackOrig = if (needsOriginal) NativeCore.renderPreview(
                                job, source.path, cube.path, sourceSpace!!, targetSpace!!,
                                0.0, 0.0, edge, orientation, 0.0, 0.0, 1.0, 1.0, edge == 800, 1, 0.0, 0.0, null, null, -1
                            ) else null
                            val fallbackPrev = if (snapNeedInitPreview) NativeCore.renderPreview(
                                job, source.path, cube.path, sourceSpace!!, targetSpace!!,
                                amount, exposure, edge, orientation, kelvin, tintValue, contrastValue, saturationValue,
                                edge == 800, versionValue, vibranceValue, densityValue, phaseBArray, maskArray, overlayIndex
                            ) else null
                            runOnUiThread {
                                if (gate.isCurrent(token)) {
                                    if (fallbackPrev != null) preview = fallbackPrev
                                    if (fallbackOrig != null) {
                                        originalPreview = fallbackOrig
                                        originalPreviewFine = edge == 1600
                                    }
                                    gpuPreviewWidth = meta[0]
                                    gpuPreviewHeight = meta[1]
                                    gpuFullWidth = meta[2]
                                    gpuFullHeight = meta[3]
                                    gpuAsShotWhite = doubleArrayOf(colorMeta[0], colorMeta[1], colorMeta[2])
                                    gpuBaseUploaded = true
                                    if (edge == 1600) gpuBaseKey = desiredBaseKey
                                    updateGpuActiveFlag()
                                    syncGpuUniforms()
                                    previewCurrent = edge == 1600
                                    status = if (edge == 800) "GPU 快速预览已就绪，正在细化底图" else "GPU 实时预览已就绪，拖动滑块零延迟跟手"
                                } else {
                                    fallbackPrev?.recycle()
                                    fallbackOrig?.recycle()
                                }
                            }
                        }
                        runOnUiThread {
                            if (gate.isCurrent(token)) {
                                if (edges.isEmpty()) {
                                    updateGpuActiveFlag()
                                    syncGpuUniforms()
                                    previewCurrent = true
                                    status = "GPU 实时预览已就绪，拖动滑块零延迟跟手"
                                }
                                if (snapWantMasks && snapMaskPath != source.path) {
                                    ensureGpuMasksUploaded()
                                }
                                if (snapWantGuided) {
                                    refreshGpuGuidedIfNeeded()
                                } else {
                                    gpuController.clearGuidedField()
                                    gpuGuidedKey = null
                                }
                            }
                        }
                        return@submit
                    }

                    // CPU fallback path: publish cheap 800px first, then refine to 1600px.
                    for (edge in listOf(800, 1600)) {
                        if (!gate.isCurrent(token)) return@submit
                        var original: Bitmap? = null
                        var bitmap: Bitmap? = null
                        try {
                            if (needsOriginal) original = NativeCore.renderPreview(job, source.path, cube.path,
                                sourceSpace!!, targetSpace!!, 0.0, 0.0, edge, orientation, 0.0, 0.0, 1.0, 1.0, edge == 800, 1, 0.0, 0.0, null, null, -1)
                            bitmap = NativeCore.renderPreview(job, source.path, cube.path,
                                sourceSpace!!, targetSpace!!, amount, exposure, edge, orientation, kelvin, tintValue,
                                contrastValue, saturationValue, edge == 800, versionValue, vibranceValue, densityValue, phaseBArray, maskArray, overlayIndex)
                            val readyBitmap = bitmap
                            val readyOriginal = original
                            bitmap = null; original = null
                            runOnUiThread {
                                if (gate.isCurrent(token)) {
                                    preview = readyBitmap
                                    gpuPreviewWidth = readyBitmap.width
                                    gpuPreviewHeight = readyBitmap.height
                                    if (readyOriginal != null) {
                                        originalPreview = readyOriginal
                                        originalPreviewFine = edge == 1600
                                    }
                                    previewCurrent = edge == 1600
                                    status = if (edge == 800) "快速预览已更新，正在细化画质" else "精细预览已更新，可长按画面查看原图"
                                    if (edge == 1600 && currentZoomTransform.scale >= 1.75f) {
                                        handler.removeCallbacks(tileRefresh)
                                        handler.postDelayed(tileRefresh, 60)
                                    }
                                } else { readyBitmap.recycle(); readyOriginal?.recycle() }
                            }
                        } finally { bitmap?.recycle(); original?.recycle() }
                    }
                    return@submit
                }
                runOnUiThread { if (gate.isCurrent(token)) status = if (export) "正在处理全分辨率照片，可取消" else "正在更新调色预览" }
                NativeCore.renderFile(job, source.path, cube.path, destination.path, profile.path,
                    sourceSpace!!, targetSpace!!, amount, exposure, if (export) 0 else 1600, orientation, kelvin, tintValue, quality, contrastValue, saturationValue, versionValue, vibranceValue, densityValue, phaseBArray, maskArray)
                if (!gate.isCurrent(token)) return@submit
                if (export) {
                    val result = ExifInterface(destination.path)
                    for (tag in listOf(ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME_ORIGINAL,
                        ExifInterface.TAG_DATETIME, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER,
                        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)) {
                        metadata.getAttribute(tag)?.let { result.setAttribute(tag, it) }
                    }
                    result.setAttribute(ExifInterface.TAG_ORIENTATION, "1")
                    result.setAttribute(ExifInterface.TAG_COLOR_SPACE, "1")
                    result.saveAttributes()
                    runOnUiThread { if (gate.isCurrent(token)) status = "正在写入系统相册，可取消" }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(destination.path, bounds)
                    check(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取成片尺寸，请重试" }
                    val receipt = ExportReceipt(bounds.outWidth, bounds.outHeight, destination.length(), quality)
                    AlbumWriter(contentResolver).save(destination) { !gate.isCurrent(token) }
                    runOnUiThread { if (gate.isCurrent(token)) {
                        lastExport = receipt; status = "已保存 ${receipt.summary}"
                    } }
                }
            } finally {
                NativeCore.releaseJob(job); destination.delete()
                runOnUiThread { if (nativeJob == job) nativeJob = 0 }
            }
        }
    }

    override fun onStop() {
        persistSession()
        super.onStop()
    }

    override fun onDestroy() {
        sourceInfoGate.cancel()
        tileGate.cancel()
        guidedGate.cancel()
        maskGate.cancel()
        fullscreenGate.cancel()
        handler.removeCallbacks(saveSettings)
        handler.removeCallbacks(tileRefresh)
        handler.removeCallbacks(guidedRefresh)
        invalidate()
        gpuController.release()
        executor.execute { LocalFiles(work).clear(); File(work, "lut-import").deleteRecursively(); work.delete() }
        super.onDestroy()
    }
}
