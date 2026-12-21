package studio.sonylut.android

import android.content.Intent
import android.media.MediaCodec
import android.net.Uri
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.util.Locale
import java.util.concurrent.CancellationException
import kotlin.math.roundToInt

internal data class Clip(val uri: Uri, val name: String, val spec: VideoSettings)

internal class VideoEditor(
    private val host: ComponentActivity,
    private val library: ImportLibrary,
    private val onLibraryChange: (List<SavedAsset>) -> Unit
) {
    private val worker get() = (host.application as StudioApplication).worker
    private val importer by lazy { SafImporter(host.contentResolver, host.cacheDir, File(host.cacheDir, "video-luts")) }
    private var clip by mutableStateOf<Clip?>(null)
    private var cube by mutableStateOf<VideoCube?>(null)
    private var luts by mutableStateOf<List<SavedAsset>>(emptyList())
    private var grading by mutableStateOf(VideoGradingParams())
    private var trim by mutableStateOf(VideoTrimRange.full(1_000_000L))
    private var selectedParamKey by mutableStateOf(VideoParamKeys.STRENGTH)
    private var audio by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var percent by mutableIntStateOf(-1)
    private var playing by mutableStateOf(false)
    private var notice by mutableStateOf("")
    private var exportFailed by mutableStateOf(false)
    private var saved by mutableStateOf<Uri?>(null)
    private var position by mutableLongStateOf(0L)
    private var previewFailed by mutableStateOf(false)
    @Volatile private var cancelled = false
    @Volatile private var disposed = false

    private val pickVideo = host.registerForActivityResult(OpenDocument()) { uri ->
        if (uri != null) load {
            val next = Clip(uri, importer.displayName(uri), host.inspectVideo(uri))
            onScreen {
                position = 0
                previewFailed = false
                original = false
                exportFailed = false
                trim = VideoTrimRange.full(next.spec.durationUs)
                grading = VideoGradingParams(inputSpace = cube?.asset?.input ?: 0)
                clip = next
                audio = next.spec.hasAudio
                playing = true
            }
        }
    }

    private val pickLut = host.registerForActivityResult(OpenDocument()) { uri ->
        if (uri != null) load {
            val name = importer.displayName(uri)
            val staged = importer.cube(uri, name) { disposed }
            val asset = try {
                library.add(staged, name, AssetKind.LUT, validate = { NativeCore.prepareLut(it.path) }) { disposed }
            } finally { staged.delete() }
            refresh(asset.id)
        }
    }

    private fun refresh(id: String?) {
        val list = library.entries(AssetKind.LUT)
        onScreen { luts = list; onLibraryChange(list) }
        val selected = list.firstOrNull { it.id == id } ?: list.firstOrNull()
        if (selected != null) {
            val lut = VideoCube(selected)
            onScreen {
                cube = lut
                original = false
                grading = grading.copy(
                    inputSpace = selected.input?.takeIf { it in ColorSpaces.VALID_INPUT_IDS } ?: grading.inputSpace,
                    hiddenParams = grading.hiddenParams - VideoParamKeys.STRENGTH
                )
            }
        }
    }

    private fun onScreen(action: () -> Unit) = host.runOnUiThread {
        if (!disposed && !host.isFinishing) action()
    }

    private fun load(block: () -> Unit) {
        busy = true
        notice = ""
        saved = null
        worker.execute {
            try { block() }
            catch (e: Exception) { onScreen { notice = e.message ?: "无法读取文件" } }
            finally { onScreen { busy = false } }
        }
    }

    fun enter(available: List<SavedAsset>, photoLutId: String?) {
        luts = available
        val previous = cube?.asset
        if (previous != null && previous in available) return
        val selected = available.firstOrNull { it.id == previous?.id }
            ?: available.firstOrNull { it.id == photoLutId } ?: available.firstOrNull()
        cube = null
        if (selected != null) load { refresh(selected.id) }
    }

    fun pause() { playing = false }
    fun dispose() { disposed = true }

    private fun export() {
        val input = clip ?: return
        val lut = cube
        val effGrading = grading.effective(showOriginal = false)
        val activeTrim = trim
        val keepAudio = audio && input.spec.hasAudio
        playing = false
        cancelled = false
        exportFailed = false
        percent = 0
        host.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        load {
            try {
                val uri = VideoExport(
                    context = host.applicationContext,
                    uri = input.uri,
                    spec = input.spec,
                    cube = lut,
                    grading = effGrading,
                    audio = keepAudio,
                    trim = activeTrim,
                    cancelled = { cancelled || disposed },
                    progress = { n -> onScreen { percent = n } }
                ).save()
                onScreen {
                    saved = uri
                    exportFailed = false
                    val trimTag = if (activeTrim.isTrimmed) " · 片段 ${videoTime(activeTrim.trimmedDurationMs)}" else ""
                    notice = "已保存到相册 · Movies/LumenLUT$trimTag"
                }
            } catch (_: CancellationException) {
                onScreen {
                    exportFailed = false
                    notice = "已取消导出"
                }
            } catch (_: MediaCodec.CodecException) {
                onScreen {
                    exportFailed = true
                    notice = "设备编解码失败，请尝试更低分辨率或帧率的视频"
                }
            } catch (e: Exception) {
                onScreen {
                    exportFailed = true
                    notice = e.message ?: "视频导出失败，请重试"
                }
            } finally {
                onScreen {
                    percent = -1
                    host.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
    }

    private fun toggleHidden(key: String) {
        val next = if (key in grading.hiddenParams) grading.hiddenParams - key else grading.hiddenParams + key
        grading = grading.copy(hiddenParams = next)
    }

    @Composable
    fun Editor(onPhotoMode: () -> Unit, onHome: (() -> Unit)? = null) {
        val exporting = percent >= 0
        var confirm by remember { mutableStateOf(false) }
        BackHandler {
            if (exporting) confirm = true else if (!busy) onPhotoMode()
        }
        DisposableEffect(Unit) {
            onDispose { pause(); preview = null }
        }
        LaunchedEffect(exporting) { if (!exporting) confirm = false }
        if (confirm && exporting) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("取消本次导出？") },
                text = { Text("会删除未完成的成片，原视频不受影响。") },
                confirmButton = {
                    TextButton(onClick = {
                        cancelled = true
                        confirm = false
                        notice = "正在取消…"
                    }) { Text("取消导出") }
                },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("继续导出") } }
            )
        }
        Column(Modifier.fillMaxSize().background(StudioPalette.BackgroundBase).systemBarsPadding()) {
            MediaModeHeader(
                current = MediaMode.VIDEO,
                busy = busy,
                fileName = clip?.name,
                detail = clip?.spec?.let {
                    val dur = if (trim.isTrimmed) "${videoTime(trim.trimmedDurationMs)} / ${videoTime(it.durationUs / 1000)}"
                    else videoTime(it.durationUs / 1000)
                    "${it.displayWidth}×${it.displayHeight} · $dur"
                },
                onSwitch = onPhotoMode,
                onReplace = ::openVideo,
                onHome = onHome
            )
            if (busy && !exporting) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (maxWidth > maxHeight && maxWidth >= 560.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Stage(Modifier.weight(1.28f).fillMaxHeight())
                        Controls(Modifier.weight(1f))
                    }
                } else {
                    Column {
                        Stage(Modifier.fillMaxWidth().height(this@BoxWithConstraints.maxHeight * 0.44f))
                        Controls(Modifier.weight(1f))
                    }
                }
            }
            if (notice.isNotBlank()) Row(
                Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    notice,
                    fontSize = 12.5.sp,
                    color = if (exportFailed) StudioPalette.StatusRose else StudioPalette.InkPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (exportFailed && !busy && clip != null && !previewFailed) {
                    TextButton(onClick = ::export) {
                        Text("重试", color = StudioPalette.Copper, fontWeight = FontWeight.SemiBold)
                    }
                }
                saved?.let { uri ->
                    TextButton(onClick = {
                        runCatching {
                            host.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }.onFailure { notice = "请到系统相册查看成片" }
                    }) { Text("查看") }
                }
            }
            if (exporting) {
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("正在导出  $percent%  ·  请保持前台", Modifier.weight(1f), fontSize = 13.sp, color = StudioPalette.InkPrimary)
                    TextButton(onClick = { confirm = true }) { Text("取消") }
                }
            } else {
                val canExport = !busy && clip != null && !previewFailed && (cube != null || grading.hasAnyAdjustment() || trim.isTrimmed)
                val btnLabel = when {
                    clip?.spec?.hasAudio == true && !audio -> "静音导出 MP4"
                    clip?.spec?.hasAudio == true && clip?.spec?.canCopyAudio == false && audio -> "导出 MP4（音轨转码 AAC）"
                    trim.isTrimmed -> "导出裁剪片段 MP4"
                    else -> "导出 MP4"
                }
                SapphireHeroButton(
                    onClick = ::export,
                    enabled = canExport,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        btnLabel,
                        color = if (canExport) StudioPalette.OnSapphire else StudioPalette.InkDisabled,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    private fun openVideo() = pickVideo.launch(arrayOf("video/*"))

    @Composable
    private fun Stage(modifier: Modifier) {
        val item = clip
        val effGrading = grading.effective(showOriginal = original)
        BoxWithConstraints(
            modifier.clip(RoundedCornerShape(16.dp)).background(StudioPalette.PhotoStageLoaded),
            contentAlignment = Alignment.Center
        ) {
            when {
                item == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("给视频调色与套用 LUT", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    Text("支持多品牌 Log、一级校色、起止裁剪与实时预览", fontSize = 12.5.sp, color = Color.LightGray)
                    Spacer(Modifier.height(16.dp))
                    SapphireHeroButton(onClick = { openVideo() }, enabled = !busy) {
                        Text("选择视频", color = if (!busy) StudioPalette.OnSapphire else StudioPalette.InkDisabled, fontWeight = FontWeight.SemiBold)
                    }
                }
                percent >= 0 -> Text("正在生成成片  $percent%", color = Color.White)
                previewFailed -> Text("预览失败，请更换视频", color = Color.White)
                else -> key(item) {
                    val aspect = item.spec.displayWidth.toFloat() / item.spec.displayHeight
                    AndroidView(
                        factory = { ctx ->
                            VideoPreview(ctx, item.uri, position, { position = it }, {
                                previewFailed = true
                                playing = false
                                notice = it
                            }).also { preview = it }
                        },
                        modifier = Modifier.aspectRatio(aspect),
                        update = { it.update(cube, effGrading, playing, audio, trim) }
                    )
                }
            }
        }
    }

    private var preview: VideoPreview? = null
    private var original by mutableStateOf(false)

    @Composable
    private fun Controls(modifier: Modifier) {
        var browsing by remember { mutableStateOf(false) }
        VideoGradingPanel(
            clip = clip,
            lutName = cube?.asset?.name,
            hasLuts = luts.isNotEmpty(),
            grading = grading,
            trim = trim,
            selectedParamKey = selectedParamKey,
            positionMs = position,
            playing = playing,
            audio = audio,
            original = original,
            busy = busy,
            previewFailed = previewFailed,
            onTogglePlay = { playing = !playing },
            onSeek = { ms ->
                position = ms
                preview?.seek(ms)
            },
            onTrimChange = { nextTrim ->
                trim = nextTrim
                if (position < nextTrim.startMs || position > nextTrim.endMs) {
                    val clamped = position.coerceIn(nextTrim.startMs, nextTrim.endMs)
                    position = clamped
                    preview?.seek(clamped)
                }
            },
            onBrowseLuts = { browsing = true },
            onImportLut = { pickLut.launch(arrayOf("*/*")) },
            onSelectParam = { selectedParamKey = it },
            onGradingChange = { next ->
                grading = next
                original = false
            },
            onToggleHidden = ::toggleHidden,
            onToggleOriginal = { original = !original },
            onResetGrading = {
                grading = VideoGradingParams(inputSpace = grading.inputSpace)
                original = false
            },
            onToggleAudio = { audio = it },
            modifier = modifier
        )
        if (browsing) AlertDialog(
            onDismissRequest = { browsing = false },
            title = { Text("选择 LUT") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(luts, key = { it.id }) { entry ->
                        Text(
                            entry.name,
                            Modifier.fillMaxWidth().clickable {
                                browsing = false
                                original = false
                                load { refresh(entry.id) }
                            }.padding(vertical = 14.dp),
                            color = if (cube?.asset?.id == entry.id) StudioPalette.Copper else StudioPalette.InkPrimary
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { browsing = false }) { Text("关闭") } }
        )
    }
}

@Composable
internal fun VideoGradingPanel(
    clip: Clip?,
    lutName: String?,
    hasLuts: Boolean,
    grading: VideoGradingParams,
    trim: VideoTrimRange,
    selectedParamKey: String,
    positionMs: Long,
    playing: Boolean,
    audio: Boolean,
    original: Boolean,
    busy: Boolean,
    previewFailed: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onTrimChange: (VideoTrimRange) -> Unit,
    onBrowseLuts: () -> Unit,
    onImportLut: () -> Unit,
    onSelectParam: (String) -> Unit,
    onGradingChange: (VideoGradingParams) -> Unit,
    onToggleHidden: (String) -> Unit,
    onToggleOriginal: () -> Unit,
    onResetGrading: () -> Unit,
    onToggleAudio: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val hidden = grading.hiddenParams
    val controlsEnabled = !busy && clip != null && !previewFailed

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        clip?.let { item ->
            var draggingPos by remember(item) { mutableStateOf<Float?>(null) }
            val startF = trim.startMs.toFloat()
            val endF = trim.endMs.toFloat().coerceAtLeast(startF + 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onTogglePlay,
                    enabled = controlsEnabled,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(if (playing) "暂停" else "播放", color = StudioPalette.Copper, fontWeight = FontWeight.SemiBold)
                }
                Slider(
                    value = (draggingPos ?: positionMs.toFloat()).coerceIn(startF, endF),
                    onValueChange = { draggingPos = it },
                    valueRange = startF..endF,
                    onValueChangeFinished = {
                        draggingPos?.let { onSeek(it.toLong()) }
                        draggingPos = null
                    },
                    enabled = controlsEnabled,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    videoTime(draggingPos?.toLong() ?: positionMs) + " / " + videoTime(trim.endMs),
                    Modifier.padding(start = 6.dp),
                    fontSize = 11.5.sp,
                    color = StudioPalette.InkSecondary
                )
            }

            // Video Trim Start/End Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = StudioPalette.RecessedTrackSubtle,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.75.dp, if (trim.isTrimmed) StudioPalette.CopperBorder else StudioPalette.Hairline)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "起止裁剪",
                            color = StudioPalette.InkPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${videoTime(trim.startMs)} → ${videoTime(trim.endMs)} · 片段 ${videoTime(trim.trimmedDurationMs)}",
                            color = if (trim.isTrimmed) StudioPalette.Copper else StudioPalette.InkSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (trim.isTrimmed) {
                            CompactActionChip(
                                label = "重置裁剪",
                                enabled = controlsEnabled,
                                emphasized = false,
                                onClick = { onTrimChange(VideoTrimRange.full(item.spec.durationUs)) }
                            )
                        }
                    }
                    val totalF = trim.durationMs.toFloat().coerceAtLeast(1f)
                    RangeSlider(
                        value = trim.startMs.toFloat()..trim.endMs.toFloat(),
                        onValueChange = { range ->
                            onTrimChange(
                                VideoTrimRange.normalized(
                                    range.start.roundToInt().toLong(),
                                    range.endInclusive.roundToInt().toLong(),
                                    item.spec.durationUs
                                )
                            )
                        },
                        valueRange = 0f..totalF,
                        enabled = controlsEnabled && trim.durationMs > VideoTrimRange.MIN_SPAN_MS,
                        modifier = Modifier.fillMaxWidth().height(28.dp)
                    )
                }
            }
        }

        // LUT Picker Row
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                lutName ?: "尚未选择 LUT（可仅调一级校色）",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = StudioPalette.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(enabled = !busy && hasLuts, onClick = onBrowseLuts) { Text("LUT 库", fontSize = 12.sp) }
            TextButton(enabled = !busy, onClick = onImportLut) { Text("导入 .cube", fontSize = 12.sp) }
        }

        // Multi-brand Log Input Space Strip
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "输入色彩空间（多品牌 Log / sRGB）",
                color = StudioPalette.InkTertiary,
                fontSize = 10.sp,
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
                    val isSelected = grading.inputSpace == spec.id
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .heightIn(min = 25.dp)
                            .clip(shape)
                            .background(if (isSelected) StudioPalette.Copper.copy(alpha = 0.18f) else StudioPalette.RecessedTrackSubtle)
                            .border(1.dp, if (isSelected) StudioPalette.Copper else StudioPalette.Hairline, shape)
                            .semantics { selected = isSelected }
                            .clickable(enabled = !busy, role = Role.RadioButton) {
                                onGradingChange(grading.copy(inputSpace = spec.id))
                            }
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = spec.shortLabel,
                            color = when {
                                busy -> StudioPalette.InkDisabled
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

        // Focused single-slider + horizontal param chips + per-option eye-hide
        val videoParams = listOf(
            GradingParamSpec(
                key = VideoParamKeys.STRENGTH,
                label = "LUT 强度",
                shortLabel = "强度",
                valueLabel = "${(grading.strength * 100).roundToInt()}%",
                value = grading.strength,
                range = 0f..1f,
                defaultValue = 1f,
                enabled = !busy && lutName != null,
                hidden = VideoParamKeys.STRENGTH in hidden,
                style = SliderStyle.STANDARD,
                onChange = { onGradingChange(grading.copy(strength = it, hiddenParams = hidden - VideoParamKeys.STRENGTH)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.STRENGTH) },
                icon = { tint -> StrengthIcon(color = tint, sizeDp = 12) }
            ),
            GradingParamSpec(
                key = VideoParamKeys.EXPOSURE,
                label = "曝光",
                shortLabel = "曝光",
                valueLabel = String.format(Locale.CHINA, "%+.2f EV", grading.exposure),
                compactValue = String.format(Locale.CHINA, "%+.1f", grading.exposure),
                value = grading.exposure,
                range = -2f..2f,
                defaultValue = 0f,
                enabled = controlsEnabled,
                hidden = VideoParamKeys.EXPOSURE in hidden,
                style = SliderStyle.STANDARD,
                onChange = { onGradingChange(grading.copy(exposure = it, hiddenParams = hidden - VideoParamKeys.EXPOSURE)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.EXPOSURE) },
                icon = { tint -> ExposureSunIcon(color = tint, sizeDp = 12) }
            ),
            GradingParamSpec(
                key = VideoParamKeys.CONTRAST,
                label = "对比度",
                shortLabel = "对比",
                valueLabel = "${(grading.contrast * 100).roundToInt()}%",
                value = grading.contrast,
                range = 0.5f..1.5f,
                defaultValue = 1f,
                enabled = controlsEnabled,
                hidden = VideoParamKeys.CONTRAST in hidden,
                style = SliderStyle.STANDARD,
                onChange = { onGradingChange(grading.copy(contrast = it, hiddenParams = hidden - VideoParamKeys.CONTRAST)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.CONTRAST) },
                icon = { tint -> ContrastDiscIcon(color = tint, sizeDp = 12) }
            ),
            GradingParamSpec(
                key = VideoParamKeys.HIGHLIGHTS,
                label = "高光",
                shortLabel = "高光",
                valueLabel = String.format(Locale.CHINA, "%+.0f", grading.highlights * 100f),
                value = grading.highlights,
                range = -1f..1f,
                defaultValue = 0f,
                enabled = controlsEnabled,
                hidden = VideoParamKeys.HIGHLIGHTS in hidden,
                style = SliderStyle.STANDARD,
                onChange = { onGradingChange(grading.copy(highlights = it, hiddenParams = hidden - VideoParamKeys.HIGHLIGHTS)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.HIGHLIGHTS) },
                icon = { tint -> HighlightsIcon(color = tint, sizeDp = 12) }
            ),
            GradingParamSpec(
                key = VideoParamKeys.SHADOWS,
                label = "阴影",
                shortLabel = "阴影",
                valueLabel = String.format(Locale.CHINA, "%+.0f", grading.shadows * 100f),
                value = grading.shadows,
                range = -1f..1f,
                defaultValue = 0f,
                enabled = controlsEnabled,
                hidden = VideoParamKeys.SHADOWS in hidden,
                style = SliderStyle.STANDARD,
                onChange = { onGradingChange(grading.copy(shadows = it, hiddenParams = hidden - VideoParamKeys.SHADOWS)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.SHADOWS) },
                icon = { tint -> ShadowsIcon(color = tint, sizeDp = 12) }
            ),
            GradingParamSpec(
                key = VideoParamKeys.SATURATION,
                label = "饱和度",
                shortLabel = "饱和",
                valueLabel = "${(grading.saturation * 100).roundToInt()}%",
                value = grading.saturation,
                range = 0f..2f,
                defaultValue = 1f,
                enabled = controlsEnabled,
                hidden = VideoParamKeys.SATURATION in hidden,
                style = SliderStyle.SATURATION,
                onChange = { onGradingChange(grading.copy(saturation = it, hiddenParams = hidden - VideoParamKeys.SATURATION)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.SATURATION) },
                icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 12) }
            ),
            GradingParamSpec(
                key = VideoParamKeys.VIBRANCE,
                label = "自然饱和度",
                shortLabel = "自然饱和",
                valueLabel = String.format(Locale.CHINA, "%+.0f", grading.vibrance * 100f),
                value = grading.vibrance,
                range = -1f..1f,
                defaultValue = 0f,
                enabled = controlsEnabled,
                hidden = VideoParamKeys.VIBRANCE in hidden,
                style = SliderStyle.SATURATION,
                onChange = { onGradingChange(grading.copy(vibrance = it, hiddenParams = hidden - VideoParamKeys.VIBRANCE)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.VIBRANCE) },
                icon = { tint -> SaturationPrismIcon(color = tint, sizeDp = 12) }
            ),
            GradingParamSpec(
                key = VideoParamKeys.TEMPERATURE,
                label = "色温",
                shortLabel = "色温",
                valueLabel = "${grading.temperature.roundToInt()} K",
                compactValue = "${grading.temperature.roundToInt()}K",
                value = grading.temperature,
                range = 2000f..10000f,
                defaultValue = 6500f,
                enabled = controlsEnabled,
                hidden = VideoParamKeys.TEMPERATURE in hidden,
                style = SliderStyle.TEMPERATURE,
                onChange = { onGradingChange(grading.copy(temperature = it, hiddenParams = hidden - VideoParamKeys.TEMPERATURE)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.TEMPERATURE) },
                icon = { tint -> TemperatureIcon(color = tint, sizeDp = 12) }
            ),
            GradingParamSpec(
                key = VideoParamKeys.TINT,
                label = "色调",
                shortLabel = "色调",
                valueLabel = String.format(Locale.CHINA, "%+.0f", grading.tint),
                value = grading.tint,
                range = -100f..100f,
                defaultValue = 0f,
                enabled = controlsEnabled,
                hidden = VideoParamKeys.TINT in hidden,
                style = SliderStyle.TINT,
                onChange = { onGradingChange(grading.copy(tint = it, hiddenParams = hidden - VideoParamKeys.TINT)) },
                onFinish = {},
                onToggleHidden = { onToggleHidden(VideoParamKeys.TINT) },
                icon = { tint -> TintDropletIcon(color = tint, sizeDp = 12) }
            )
        )

        FocusedGradingDeck(
            params = videoParams,
            selectedKey = selectedParamKey,
            onSelect = onSelectParam
        )

        // Compare / Reset / Hidden indicator row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactActionChip(
                label = if (original) "返回效果" else "看原片",
                enabled = controlsEnabled,
                emphasized = original,
                onClick = onToggleOriginal
            )
            CompactActionChip(
                label = "重置参数",
                enabled = controlsEnabled && grading.hasAnyAdjustment(),
                emphasized = false,
                onClick = onResetGrading
            )
            Spacer(Modifier.weight(1f))
            if (hidden.isNotEmpty()) {
                Text(
                    "已隐藏 ${hidden.size} 项（导出不生效）",
                    fontSize = 10.5.sp,
                    color = StudioPalette.StatusRose,
                    maxLines = 1
                )
            } else if (original) {
                Text("预览原片（导出仍用调色）", fontSize = 10.5.sp, color = StudioPalette.Copper, maxLines = 1)
            }
        }

        // Video Spec & Audio Switch
        if (clip != null) {
            val spec = clip.spec
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${spec.displayWidth} × ${spec.displayHeight} · ${spec.fps}fps · H.264",
                    Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = StudioPalette.InkSecondary
                )
                if (spec.hasAudio) {
                    Text(
                        if (spec.canCopyAudio) "保留原声" else "转码 AAC 保留原声",
                        fontSize = 12.sp,
                        color = StudioPalette.InkPrimary
                    )
                    Spacer(Modifier.width(4.dp))
                    Switch(checked = audio, enabled = !busy, onCheckedChange = onToggleAudio)
                } else {
                    Text("无音轨", fontSize = 12.sp, color = StudioPalette.InkTertiary)
                }
            }
            if (spec.hasAudio && !spec.canCopyAudio) {
                Text(
                    if (audio) "源音轨为 ${spec.audioMime}，导出时将自动转码为 AAC 保留声音"
                    else "源音轨为 ${spec.audioMime}，当前已选择静音导出",
                    fontSize = 11.5.sp,
                    color = StudioPalette.Copper
                )
            }
        } else {
            Text(
                "可使用照片调色里已导入的 3D LUT，或直接对 SDR / Log 视频进行一级校色与起止裁剪。",
                color = StudioPalette.InkSecondary,
                fontSize = 12.sp
            )
        }
    }
}
