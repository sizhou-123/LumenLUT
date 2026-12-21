package studio.sonylut.android

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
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
    private var hiddenParams by mutableStateOf<Set<String>>(emptySet())
    private var ev by mutableStateOf(0f)
    private var status by mutableStateOf("选择任意手机或相机照片，以及 .cube LUT 开始调色")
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
    private var openEditorSignal by mutableStateOf(0)
    private var openHomeSignal by mutableStateOf(0)
    private var pendingIncomingPhotoUri: Uri? = null
    private var mode by mutableStateOf(MediaMode.PHOTO)
    private lateinit var videoEditor: VideoEditor
    private var batchExportState by mutableStateOf(BatchExportState())
    @Volatile private var batchCancelled = false
    @Volatile private var batchNativeJob = 0L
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
        if (uri != null) importPhotoFromUri(uri, openEditorOnComplete = false)
    }

    private fun extractIncomingPhotoUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        }
    }

    private fun importPhotoFromUri(uri: Uri, openEditorOnComplete: Boolean) {
        submit("导入照片") { token ->
            val selectedName = importer.displayName(uri)
            val selected = importer.photo(uri, selectedName) { !gate.isCurrent(token) }
            val saved = try {
                library.add(selected, selectedName, AssetKind.PHOTO) { !gate.isCurrent(token) }
            } finally {
                selected.delete()
            }
            val photos = library.entries(AssetKind.PHOTO)
            runOnUiThread {
                if (gate.isCurrent(token)) {
                    savedPhotos = photos
                    activate(saved)
                    if (openEditorOnComplete) openEditorSignal++
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val uri = extractIncomingPhotoUri(intent) ?: return
        showSplash = false
        if (mode == MediaMode.VIDEO) {
            videoEditor.pause()
            mode = MediaMode.PHOTO
        }
        if (restored) {
            importPhotoFromUri(uri, openEditorOnComplete = true)
        } else {
            pendingIncomingPhotoUri = uri
        }
    }

    private fun switchToVideo() {
        if (busy || mode == MediaMode.VIDEO) return
        handler.removeCallbacks(refresh)
        persistSession()
        videoEditor.enter(savedLuts, lut?.name)
        mode = MediaMode.VIDEO
    }

    private fun switchToPhoto(toHome: Boolean = false) {
        videoEditor.pause()
        mode = MediaMode.PHOTO
        if (toHome) {
            openHomeSignal++
        } else {
            openEditorSignal++
            if (!previewCurrent && !busy && photo != null && lut != null && input != null && output != null)
                schedulePreview(0)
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

    private val chooseLutsBatch = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importLutsBatch(uris)
    }

    private val exportPresetsLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) exportPresetsToUri(uri)
    }

    private val importPresetsLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPresetsFromUri(uri)
    }

    private fun importLutsBatch(uris: List<Uri>) {
        submit("批量导入 LUT") { token ->
            var imported = 0
            var failed = 0
            var lastSaved: SavedAsset? = null
            for (uri in uris) {
                if (!gate.isCurrent(token)) break
                val displayName = importer.displayName(uri)
                if (displayName.endsWith(".zip", ignoreCase = true)) {
                    val stream = contentResolver.openInputStream(uri)
                    if (stream == null) { failed++; continue }
                    val extracted = try {
                        stream.use { LutBatchExtractor.extractCubesFromZip(it, File(work, "lut-zip")) { !gate.isCurrent(token) } }
                    } catch (_: Exception) {
                        failed++; continue
                    }
                    for (item in extracted) {
                        if (!gate.isCurrent(token)) { item.stagedFile.delete(); continue }
                        try {
                            lastSaved = library.add(item.stagedFile, item.displayName, AssetKind.LUT,
                                validate = { NativeCore.prepareLut(it.path) }) { !gate.isCurrent(token) }
                            imported++
                        } catch (_: Exception) {
                            failed++
                        } finally {
                            item.stagedFile.delete()
                        }
                    }
                } else {
                    var staged: File? = null
                    try {
                        staged = importer.cube(uri, displayName) { !gate.isCurrent(token) }
                        lastSaved = library.add(staged, displayName, AssetKind.LUT,
                            validate = { NativeCore.prepareLut(it.path) }) { !gate.isCurrent(token) }
                        imported++
                    } catch (_: Exception) {
                        failed++
                    } finally {
                        staged?.delete()
                    }
                }
            }
            val luts = library.entries(AssetKind.LUT)
            runOnUiThread {
                if (gate.isCurrent(token)) {
                    savedLuts = luts
                    if (lut == null && lastSaved != null) activate(lastSaved)
                    status = buildString {
                        append("批量导入完成：成功 $imported 个 LUT")
                        if (failed > 0) append("，跳过/失败 $failed 个")
                    }
                }
            }
        }
    }

    private fun exportPresetsToUri(uri: Uri) {
        val currentPresets = presets
        val lutNames = savedLuts.associate { it.id to it.name }
        submit("导出预设备份") { token ->
            val json = PresetBackupCodec.encode(currentPresets, lutNames)
            val stream = contentResolver.openOutputStream(uri) ?: error("无法写入预设备份文件")
            stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            runOnUiThread {
                if (gate.isCurrent(token)) {
                    status = "已导出 ${currentPresets.size} 套个人预设到 JSON 备份"
                }
            }
        }
    }

    private fun importPresetsFromUri(uri: Uri) {
        val availableLuts = savedLuts
        submit("导入预设备份") { token ->
            val stream = contentResolver.openInputStream(uri) ?: error("无法读取预设文件")
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            require(text.length <= 2 * 1024 * 1024) { "预设备份文件过大" }
            val payload = PresetBackupCodec.decode(text)
            var count = 0
            for (item in payload.presets) {
                if (!gate.isCurrent(token)) break
                val resolvedLutId = PresetBackupCodec.resolveLutId(item, availableLuts)
                presetStore.save(item.name, item.settings.copy(lutId = resolvedLutId))
                count++
            }
            val list = presetStore.entries()
            runOnUiThread {
                if (gate.isCurrent(token)) {
                    presets = list
                    status = "已导入 $count 套个人预设（schema v${payload.schemaVersion}）"
                }
            }
        }
    }

    private fun startBatchExport(targets: List<SavedAsset>) {
        if (batchExportState.running || targets.isEmpty()) return
        val cube = lut ?: run { status = "请先选择 LUT"; return }
        val sourceSpace = input ?: run { status = "请先指定 LUT 输入空间"; return }
        val targetSpace = output ?: run { status = "请先指定 LUT 输出空间"; return }
        val eff = effectiveParams()
        val amount = eff.strength.toDouble()
        val exposure = eff.exposure.toDouble()
        val versionValue = pipelineVersion.coerceIn(1, 2)
        val quality = jpegQuality
        val contrastValue = eff.contrast.toDouble()
        val saturationValue = eff.saturation.toDouble()
        val vibranceValue = if (versionValue == 2) eff.vibrance.toDouble() else 0.0
        val densityValue = if (versionValue == 2) eff.colorDensity.toDouble() else 0.0
        val phaseBArray = if (versionValue == 2) packPhaseBAndDParams(
            eff.highlightRolloff, eff.gamutCompression, eff.highlights, eff.shadows, eff.memoryHsl, eff.filmEffects
        ) else null
        val activeMasks = if (versionValue == 2) eff.masks.take(8) else emptyList()
        val maskArray = if (activeMasks.isNotEmpty()) packMaskLayers(activeMasks) else null

        batchCancelled = false
        batchExportState = BatchExportState(
            running = true,
            total = targets.size,
            completed = 0,
            succeeded = 0,
            currentName = targets.first().name
        )
        executor.execute {
            var completed = 0
            var succeeded = 0
            val failures = mutableListOf<BatchPhotoFailure>()
            val writer = AlbumWriter(contentResolver)
            for (asset in targets) {
                if (batchCancelled || isDestroyed) break
                runOnUiThread {
                    if (!isDestroyed) {
                        batchExportState = batchExportState.copy(
                            completed = completed,
                            succeeded = succeeded,
                            currentName = asset.name,
                            failures = failures.toList()
                        )
                    }
                }
                val invalidReason = BatchExportPlanner.validateAsset(asset, sourceSpace, targetSpace)
                if (invalidReason != null) {
                    failures.add(BatchPhotoFailure(asset.name, invalidReason))
                    completed++
                    continue
                }
                val destination = File(work, "batch-${java.util.UUID.randomUUID()}.jpg")
                val job = NativeCore.createJob()
                batchNativeJob = job
                try {
                    if (batchCancelled) NativeCore.cancelJob(job)
                    val isRaw = PhotoFormats.isRawFile(asset.file)
                    val wbActive = eff.manualWhiteBalance && (isRaw || versionValue == 2)
                    val kelvin = if (wbActive) eff.temperature.toDouble() else 0.0
                    val tintValue = if (wbActive) eff.tint.toDouble() else 0.0
                    val metadata = runCatching { ExifInterface(asset.file.path) }.getOrNull()
                    val orientation = metadata?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)?.coerceIn(1, 8) ?: 1
                    NativeCore.renderFile(
                        job, asset.file.path, cube.path, destination.path, profile.path,
                        sourceSpace, targetSpace, amount, exposure, 0, orientation,
                        kelvin, tintValue, quality, contrastValue, saturationValue,
                        versionValue, vibranceValue, densityValue, phaseBArray, maskArray
                    )
                    if (batchCancelled) throw java.util.concurrent.CancellationException("已取消批量导出")
                    val result = ExifInterface(destination.path)
                    for (tag in listOf(
                        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME_ORIGINAL,
                        ExifInterface.TAG_DATETIME, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER,
                        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY
                    )) {
                        metadata?.getAttribute(tag)?.let { result.setAttribute(tag, it) }
                    }
                    result.setAttribute(ExifInterface.TAG_ORIENTATION, "1")
                    result.setAttribute(ExifInterface.TAG_COLOR_SPACE, "1")
                    result.saveAttributes()
                    writer.save(destination) { batchCancelled || isDestroyed }
                    succeeded++
                } catch (_: java.util.concurrent.CancellationException) {
                    break
                } catch (e: Exception) {
                    failures.add(BatchPhotoFailure(asset.name, editorFailure(e)))
                } finally {
                    NativeCore.releaseJob(job)
                    if (batchNativeJob == job) batchNativeJob = 0L
                    destination.delete()
                }
                completed++
            }
            val wasCancelled = batchCancelled
            runOnUiThread {
                if (!isDestroyed) {
                    batchExportState = BatchExportState(
                        running = false,
                        total = targets.size,
                        completed = completed,
                        succeeded = succeeded,
                        currentName = null,
                        failures = failures.toList(),
                        cancelled = wasCancelled,
                        finished = true
                    )
                    status = if (wasCancelled) {
                        "批量导出已取消（已完成 $succeeded 张）"
                    } else if (failures.isEmpty()) {
                        "批量导出完成：共保存 $succeeded 张至 Pictures/LumenLUT"
                    } else {
                        "批量导出完成：成功 $succeeded 张，失败 ${failures.size} 张"
                    }
                }
            }
        }
    }

    private fun cancelBatchExport() {
        batchCancelled = true
        if (batchNativeJob != 0L) NativeCore.cancelJob(batchNativeJob)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialIncoming = if (savedInstanceState == null) extractIncomingPhotoUri(intent) else null
        pendingIncomingPhotoUri = initialIncoming
        showSplash = (savedInstanceState == null && initialIncoming == null)
        work = File(cacheDir, "photo-work/${java.util.UUID.randomUUID()}")
        LocalFiles(work).clear()
        importer = SafImporter(contentResolver, work, File(work, "lut-import"))
        library = ImportLibrary(filesDir)
        videoEditor = VideoEditor(this, library) { savedLuts = it }
        presetStore = PresetStore(File(filesDir,"personal-presets"))
        profile = File(filesDir, "srgb.icc")
        if (!profile.exists()) assets.open("srgb.icc").use { source -> profile.outputStream().use { source.copyTo(it) } }
        setContent {
            LaunchedEffect(showSplash) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                val bars = if (showSplash) android.graphics.Color.rgb(17, 18, 21)
                    else android.graphics.Color.rgb(11, 14, 18)
                window.statusBarColor = bars
                window.navigationBarColor = bars
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
            StudioTheme {
                Box(Modifier.fillMaxSize()) {
                    if (mode == MediaMode.VIDEO) {
                        videoEditor.Editor(
                            onPhotoMode = { switchToPhoto(toHome = false) },
                            onHome = { switchToPhoto(toHome = true) }
                        )
                    } else StudioEditor(
                    startOnHome = true,
                    openEditorSignal = openEditorSignal,
                    openHomeSignal = openHomeSignal,
                    state = EditorState(
                        photoName = photoName, lutName = lutName, preview = preview,
                        originalPreview = originalPreview, input = input, output = output,
                        strength = strength, exposure = ev, raw = PhotoFormats.isRawFile(photo),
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
                        hiddenParams = hiddenParams,
                        jpegQuality = jpegQuality, sourceInfo = sourceInfo, lastExport = lastExport
                    ),
                    onVideo = ::switchToVideo,
                    onPhoto = { choosePhoto.launch(arrayOf("*/*")) },
                    onLut = { chooseLut.launch(arrayOf("*/*")) },
                    onInput = { input = it; recordEdit(); invalidate(); persistSession(); render(false) },
                    onOutput = { output = it; recordEdit(); invalidate(); persistSession(); render(false) },
                    onStrength = { strength = it; if (ParamKeys.STRENGTH in hiddenParams) hiddenParams = hiddenParams - ParamKeys.STRENGTH; parameterChanged("strength") },
                    onExposure = { ev = it; if (ParamKeys.EXPOSURE in hiddenParams) hiddenParams = hiddenParams - ParamKeys.EXPOSURE; parameterChanged("exposure") },
                    onContrast = { contrast = it; if (ParamKeys.CONTRAST in hiddenParams) hiddenParams = hiddenParams - ParamKeys.CONTRAST; parameterChanged("contrast") },
                    onSaturation = { saturation = it; if (ParamKeys.SATURATION in hiddenParams) hiddenParams = hiddenParams - ParamKeys.SATURATION; parameterChanged("saturation") },
                    onQuickTone = { mode ->
                        contrast = mode.contrast; saturation = mode.saturation
                        if (ParamKeys.CONTRAST in hiddenParams || ParamKeys.SATURATION in hiddenParams) {
                            hiddenParams = hiddenParams - ParamKeys.CONTRAST - ParamKeys.SATURATION
                        }
                        parameterChanged()
                    },
                    onReset = {
                        applySessionSettings(SavedSession(input = input, output = output, jpegQuality = jpegQuality, pipelineVersion = pipelineVersion))
                        parameterChanged()
                    },
                    onManualWhiteBalance = { enabled ->
                        manualWb = enabled
                        if (enabled && !PhotoFormats.isRawFile(photo) && temperature == 5500f && tint == 0f) {
                            temperature = 6500f
                        }
                        if (pipelineVersion == 1 && PhotoFormats.isRawFile(photo)) {
                            gpuBaseUploaded = false
                            gpuFrameDrawn = false
                            gpuBaseKey = null
                            gpuController.clearBaseFrame()
                            clearTileState()
                            updateGpuActiveFlag()
                        }
                        parameterChanged("wb")
                    },
                    onTemperature = { temperature = it; if (ParamKeys.WB_TEMPERATURE in hiddenParams) hiddenParams = hiddenParams - ParamKeys.WB_TEMPERATURE; parameterChanged("temperature") },
                    onTint = { tint = it; if (ParamKeys.WB_TINT in hiddenParams) hiddenParams = hiddenParams - ParamKeys.WB_TINT; parameterChanged("tint") },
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
                            onImportLut={chooseLut.launch(arrayOf("*/*"))},onRestoreBundled=::restoreBundledLuts,
                            onBatchImportLuts={chooseLutsBatch.launch(arrayOf("*/*"))},
                            onExportPresets={exportPresetsLauncher.launch("LumenLUT-presets-${System.currentTimeMillis()}.json")},
                            onImportPresets={importPresetsLauncher.launch(arrayOf("application/json", "*/*"))})
                    },
                    onJpegQuality = { if (it in jpegQualityChoices) {
                        jpegQuality = it; recordEdit(); retryLabel = null; retryAction = null; persistSession()
                    } },
                    onPipelineVersion = { v ->
                        if (v in listOf(1, 2) && pipelineVersion != v) {
                            pipelineVersion = v
                            if (v == 1) {
                                showMaskOverlay = false
                                if (!PhotoFormats.isRawFile(photo)) manualWb = false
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
                    onVibrance = { vibrance = it; if (ParamKeys.VIBRANCE in hiddenParams) hiddenParams = hiddenParams - ParamKeys.VIBRANCE; parameterChanged("vibrance") },
                    onColorDensity = { colorDensity = it; if (ParamKeys.COLOR_DENSITY in hiddenParams) hiddenParams = hiddenParams - ParamKeys.COLOR_DENSITY; parameterChanged("colorDensity") },
                    onHighlightRolloff = { highlightRolloff = it; if (ParamKeys.HIGHLIGHT_ROLLOFF in hiddenParams) hiddenParams = hiddenParams - ParamKeys.HIGHLIGHT_ROLLOFF; parameterChanged("highlightRolloff") },
                    onGamutCompression = { gamutCompression = it; if (ParamKeys.GAMUT_COMPRESSION in hiddenParams) hiddenParams = hiddenParams - ParamKeys.GAMUT_COMPRESSION; parameterChanged("gamutCompression") },
                    onHighlights = { highlights = it; if (ParamKeys.HIGHLIGHTS in hiddenParams) hiddenParams = hiddenParams - ParamKeys.HIGHLIGHTS; parameterChanged("highlights") },
                    onShadows = { shadows = it; if (ParamKeys.SHADOWS in hiddenParams) hiddenParams = hiddenParams - ParamKeys.SHADOWS; parameterChanged("shadows") },
                    onMemoryHsl = { next ->
                        hiddenParams = unhideChangedHsl(hiddenParams, memoryHsl, next)
                        memoryHsl = next
                        parameterChanged("memoryHsl")
                    },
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
                    gpuPreviewSlot = if (!gpuFallback && !(pipelineVersion == 1 && PhotoFormats.isRawFile(photo) && effectiveParams().manualWhiteBalance)) {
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
                        val cleanNext = next.sanitized()
                        hiddenParams = unhideChangedFilm(hiddenParams, filmEffects, cleanNext)
                        filmEffects = cleanNext
                        if (key == null) history.seal()
                        parameterChanged(key ?: "filmDiscrete")
                        if (key == null) history.seal()
                    },
                    onResetFilmEffects = {
                        val hasFilmHidden = hiddenParams.any { ParamKeys.isFilmKey(it) }
                        if (filmEffects != FilmEffectsState() || hasFilmHidden) {
                            history.seal()
                            filmEffects = FilmEffectsState()
                            if (hasFilmHidden) hiddenParams = hiddenParams.filterNot { ParamKeys.isFilmKey(it) }.toSet()
                            parameterChanged("filmReset")
                            history.seal()
                        }
                    },
                    onToggleParamHidden = ::toggleParamHidden,
                    batchExportState = batchExportState,
                    onStartBatchExport = ::startBatchExport,
                    onCancelBatchExport = ::cancelBatchExport,
                    onResetBatchExport = { if (!batchExportState.running) batchExportState = BatchExportState() }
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
                val incoming = pendingIncomingPhotoUri
                if (incoming != null) {
                    pendingIncomingPhotoUri = null
                    importPhotoFromUri(incoming, openEditorOnComplete = true)
                } else {
                    status = if (photo != null || lut != null) "已恢复上次选择，可继续调色"
                        else "导入照片和 CUBE 后会自动保存，也可从已导入列表选择"
                    if (photo != null && lut != null && input != null && output != null) schedulePreview(0)
                }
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
        val value=captureSession().toEffectiveSession(PhotoFormats.isRawFile(photo))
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
        highlightRolloff, gamutCompression, highlights, shadows, memoryHsl, masks, filmEffects, hiddenParams
    )

    private fun effectiveParams(): EffectiveGradingParams =
        resolveEffectiveParams(captureSession(), PhotoFormats.isRawFile(photo))

    private fun toggleParamHidden(key: String) {
        val isRaw = PhotoFormats.isRawFile(photo)
        val wasRawV1Wb = pipelineVersion == 1 && isRaw && effectiveParams().manualWhiteBalance
        history.seal()
        hiddenParams = if (key in hiddenParams) hiddenParams - key else hiddenParams + key
        val nowRawV1Wb = pipelineVersion == 1 && isRaw && effectiveParams().manualWhiteBalance
        if (wasRawV1Wb != nowRawV1Wb) {
            gpuBaseUploaded = false
            gpuFrameDrawn = false
            gpuBaseKey = null
            gpuController.clearBaseFrame()
            clearTileState()
            updateGpuActiveFlag()
        }
        parameterChanged(null)
        history.seal()
    }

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
        hiddenParams = session.hiddenParams
        if (masks.none { it.id == selectedMaskId }) {
            selectedMaskId = masks.firstOrNull()?.id
        }
        if (masks.isEmpty() || pipelineVersion != 2) showMaskOverlay = false
        manualWb = session.manualWhiteBalance && (PhotoFormats.isRawFile(photo) || pipelineVersion == 2)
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
                val metadata = runCatching { ExifInterface(source.path) }.getOrNull()
                val orientation = metadata?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)?.coerceIn(1, 8) ?: 1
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
        val oldMask = masks.firstOrNull { it.id == clean.id }
        if (oldMask != null) {
            hiddenParams = if (!debounce && key == "mask_reset") {
                hiddenParams - ParamKeys.maskGradingKeys(clean.id)
            } else {
                unhideChangedMask(hiddenParams, oldMask, clean)
            }
        }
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
        hiddenParams = ParamKeys.pruneHiddenForMask(hiddenParams, id)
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
        !gpuFallback && !(pipelineVersion == 1 && PhotoFormats.isRawFile(photo) && effectiveParams().manualWhiteBalance)

    private fun needGuided(): Boolean {
        if (pipelineVersion != 2) return false
        val eff = effectiveParams()
        if (kotlin.math.abs(eff.highlights) > 1e-5f || kotlin.math.abs(eff.shadows) > 1e-5f) return true
        return eff.masks.take(8).any { it.enabled && (kotlin.math.abs(it.highlights) > 1e-5f || kotlin.math.abs(it.shadows) > 1e-5f) }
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
        val isRaw = PhotoFormats.isRawFile(source)
        if (!GpuPreviewLifecycle.shouldPushUniforms(shouldUseGpu(), true, isRaw, input, output)) return
        val sourceSpace = input ?: return
        val targetSpace = output ?: return
        val eff = effectiveParams()
        gpuController.updateUniforms(
            GpuUniformSnapshot.build(
                inputSpace = sourceSpace,
                outputSpace = targetSpace,
                pipelineVersion = pipelineVersion,
                isRaw = isRaw,
                strength = eff.strength,
                exposure = eff.exposure,
                contrast = eff.contrast,
                saturation = eff.saturation,
                vibrance = eff.vibrance,
                colorDensity = eff.colorDensity,
                highlightRolloff = eff.highlightRolloff,
                gamutCompression = eff.gamutCompression,
                highlights = eff.highlights,
                shadows = eff.shadows,
                manualWb = eff.manualWhiteBalance,
                temperature = eff.temperature,
                tint = eff.tint,
                asShotWhite = gpuAsShotWhite,
                memoryHsl = eff.memoryHsl,
                masks = eff.masks,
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
                filmEffects = eff.filmEffects
            )
        )
    }

    private fun currentGuidedKey(): String? {
        val src = photo?.path ?: return null
        val cube = lut?.path ?: return null
        val eff = effectiveParams()
        val wbActive = eff.manualWhiteBalance && (PhotoFormats.isRawFile(photo) || pipelineVersion == 2)
        val k = if (wbActive) eff.temperature else 0f
        val t = if (wbActive) eff.tint else 0f
        return "$src|$cube|$input|$output|${eff.strength}|${eff.exposure}|$k|$t|$pipelineVersion|${eff.highlightRolloff}|${eff.gamutCompression}"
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
        val eff = effectiveParams()
        val amount = eff.strength.toDouble(); val expVal = eff.exposure.toDouble()
        val versionValue = pipelineVersion.coerceIn(1, 2)
        val wbActive = eff.manualWhiteBalance && (PhotoFormats.isRawFile(source) || versionValue == 2)
        val kelvin = if (wbActive) eff.temperature.toDouble() else 0.0
        val tintVal = if (wbActive) eff.tint.toDouble() else 0.0
        val phaseB = packPhaseBParams(eff.highlightRolloff, eff.gamutCompression, eff.highlights, eff.shadows, eff.memoryHsl)
        val token = guidedGate.next()
        executor.execute {
            val job = NativeCore.createJob()
            try {
                if (!guidedGate.isCurrent(token)) { NativeCore.cancelJob(job); return@execute }
                val orient = runCatching {
                    ExifInterface(source.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                }.getOrDefault(1)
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
                val orient = runCatching {
                    ExifInterface(srcPath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                }.getOrDefault(1)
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
        val eff = effectiveParams()
        val amount = eff.strength.toDouble()
        val expVal = eff.exposure.toDouble()
        val versionValue = pipelineVersion.coerceIn(1, 2)
        val wbActive = eff.manualWhiteBalance && (PhotoFormats.isRawFile(source) || versionValue == 2)
        val kelvin = if (wbActive) eff.temperature.toDouble() else 0.0
        val tintVal = if (wbActive) eff.tint.toDouble() else 0.0
        val contrastVal = eff.contrast.toDouble()
        val satVal = eff.saturation.toDouble()
        val vibVal = if (versionValue == 2) eff.vibrance.toDouble() else 0.0
        val densVal = if (versionValue == 2) eff.colorDensity.toDouble() else 0.0
        val phaseB = if (versionValue == 2) packPhaseBAndDParams(eff.highlightRolloff, eff.gamutCompression, eff.highlights, eff.shadows, eff.memoryHsl, eff.filmEffects) else null
        val activeMasks = if (versionValue == 2) eff.masks.take(8) else emptyList()
        val maskArr = if (activeMasks.isNotEmpty()) packMaskLayers(activeMasks) else null
        val ovIdx = if (versionValue == 2 && showMaskOverlay) activeMasks.indexOfFirst { it.id == selectedMaskId } else -1
        val needOrig = !originalPreviewFine
        val srcPath = source.path
        val cubePath = cube.path
        executor.execute {
            val job = NativeCore.createJob()
            try {
                if (!fullscreenGate.isCurrent(token)) { NativeCore.cancelJob(job); return@execute }
                val orient = runCatching {
                    ExifInterface(srcPath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                }.getOrDefault(1)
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
        val eff = effectiveParams()
        val amount = eff.strength.toDouble(); val expVal = eff.exposure.toDouble()
        val wbActive = eff.manualWhiteBalance && (PhotoFormats.isRawFile(source) || versionValue == 2)
        val kelvin = if (wbActive) eff.temperature.toDouble() else 0.0
        val tintVal = if (wbActive) eff.tint.toDouble() else 0.0
        val contrastVal = eff.contrast.toDouble(); val satVal = eff.saturation.toDouble()
        val vibVal = if (versionValue == 2) eff.vibrance.toDouble() else 0.0
        val densVal = if (versionValue == 2) eff.colorDensity.toDouble() else 0.0
        val phaseB = if (versionValue == 2) packPhaseBAndDParams(eff.highlightRolloff, eff.gamutCompression, eff.highlights, eff.shadows, eff.memoryHsl, eff.filmEffects) else null
        val activeMasks = if (versionValue == 2) eff.masks.take(8) else emptyList()
        val maskArr = if (activeMasks.isNotEmpty()) packMaskLayers(activeMasks) else null
        val ovIdx = if (versionValue == 2 && showMaskOverlay) activeMasks.indexOfFirst { it.id == selectedMaskId } else -1

        executor.execute {
            val job = NativeCore.createJob()
            try {
                if (!tileGate.isCurrent(token)) { NativeCore.cancelJob(job); return@execute }
                val orient = runCatching {
                    ExifInterface(source.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1).coerceIn(1, 8)
                }.getOrDefault(1)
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
        if (sourceSpace !in ColorSpaces.VALID_INPUT_IDS || targetSpace !in ColorSpaces.VALID_OUTPUT_IDS) {
            status = "请先指定 LUT 的输入和输出空间"; return
        }
        if (!PhotoFormats.isRawFile(source) && sourceSpace != 0) {
            status = "此 Log LUT 仅适用于 RAW 显影链路；普通照片请选择 sRGB 输入"; return
        }
        // Both previews and exports capture exactly the same effective settings on the UI thread.
        val eff = effectiveParams()
        val amount = eff.strength.toDouble(); val exposure = eff.exposure.toDouble()
        val versionValue = pipelineVersion.coerceIn(1, 2)
        val wbActive = eff.manualWhiteBalance && (PhotoFormats.isRawFile(source) || versionValue == 2)
        val kelvin = if (wbActive) eff.temperature.toDouble() else 0.0
        val tintValue = if (wbActive) eff.tint.toDouble() else 0.0
        val needsOriginal = !export && !originalPreviewFine
        val quality = if (export) jpegQuality else 95
        val contrastValue = eff.contrast.toDouble(); val saturationValue = eff.saturation.toDouble()
        val vibranceValue = if (versionValue == 2) eff.vibrance.toDouble() else 0.0
        val densityValue = if (versionValue == 2) eff.colorDensity.toDouble() else 0.0
        val phaseBArray = if (versionValue == 2) packPhaseBAndDParams(eff.highlightRolloff, eff.gamutCompression, eff.highlights, eff.shadows, eff.memoryHsl, eff.filmEffects) else null
        val activeMasks = if (versionValue == 2) eff.masks.take(8) else emptyList()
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
                val metadata = runCatching { ExifInterface(source.path) }.getOrNull()
                val orientation = metadata?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)?.coerceIn(1, 8) ?: 1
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
                        metadata?.getAttribute(tag)?.let { result.setAttribute(tag, it) }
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

    override fun onPause() {
        videoEditor.pause()
        super.onPause()
    }

    override fun onStop() {
        persistSession()
        super.onStop()
    }

    override fun onDestroy() {
        cancelBatchExport()
        videoEditor.dispose()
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
