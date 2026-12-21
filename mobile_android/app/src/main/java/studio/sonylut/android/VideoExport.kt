package studio.sonylut.android

import android.content.ContentValues
import android.content.Context
import android.media.*
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

private inline fun <T> Context.extract(uri: Uri, block: (MediaExtractor) -> T): T {
    val source = MediaExtractor()
    try {
        source.setDataSource(this, uri, null)
        return block(source)
    } finally {
        source.release()
    }
}

private inline fun <T> extractFile(file: File, block: (MediaExtractor) -> T): T {
    val source = MediaExtractor()
    try {
        source.setDataSource(file.path)
        return block(source)
    } finally {
        source.release()
    }
}

private fun MediaExtractor.track(kind: String) = (0 until trackCount).firstOrNull {
    getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("$kind/") == true
}

internal fun Context.inspectVideo(uri: Uri) = extract(uri) { source ->
    val f = source.getTrackFormat(source.track("video") ?: error("没有找到可用的视频轨道"))
    val transfer = f.getInteger(MediaFormat.KEY_COLOR_TRANSFER, 0)
    require(transfer != MediaFormat.COLOR_TRANSFER_HLG && transfer != MediaFormat.COLOR_TRANSFER_ST2084 &&
        !f.containsKey(MediaFormat.KEY_HDR_STATIC_INFO) &&
        f.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION) {
        "目前支持 SDR 视频，请先将 HDR 或杜比视界视频转换为 SDR"
    }
    VideoSettings(
        f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT),
        f.getInteger(MediaFormat.KEY_ROTATION, 0), f.getLong(MediaFormat.KEY_DURATION, 0L),
        f.getNumber(MediaFormat.KEY_FRAME_RATE, 30).toInt()?.takeIf { it > 0 } ?: 30,
        f.getInteger(MediaFormat.KEY_BIT_RATE, 0),
        source.track("audio")?.let { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
    )
}

internal class VideoExport(
    private val context: Context,
    private val uri: Uri,
    private val spec: VideoSettings,
    private val cube: VideoCube?,
    private val grading: EffectiveVideoGrading,
    private val audio: Boolean,
    private val trim: VideoTrimRange = VideoTrimRange.full(spec.durationUs),
    private val cancelled: () -> Boolean,
    private val progress: (Int) -> Unit
) {
    constructor(
        context: Context,
        uri: Uri,
        spec: VideoSettings,
        cube: VideoCube,
        strength: Float,
        audio: Boolean,
        cancelled: () -> Boolean,
        progress: (Int) -> Unit
    ) : this(
        context = context,
        uri = uri,
        spec = spec,
        cube = cube,
        grading = EffectiveVideoGrading(strength = strength),
        audio = audio,
        trim = VideoTrimRange.full(spec.durationUs),
        cancelled = cancelled,
        progress = progress
    )

    private fun checkpoint() {
        if (cancelled()) throw CancellationException("已取消导出")
    }

    fun save(): Uri {
        val wantAudio = audio && spec.hasAudio
        var transcodedAudioFile: File? = null
        if (wantAudio && !spec.canCopyAudio) {
            transcodedAudioFile = transcodeAudioToAacTemp(
                context = context,
                uri = uri,
                trimStartUs = trim.startUs,
                trimEndUs = trim.endUs,
                sourceMime = spec.audioMime ?: "unknown",
                cancelled = cancelled
            )
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "LumenLUT_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/LumenLUT")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        checkpoint()
        val target = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: run {
                transcodedAudioFile?.delete()
                error("无法新建视频，请检查存储空间")
            }
        try {
            checkNotNull(resolver.openFileDescriptor(target, "rw")).use { file ->
                val mux = MediaMuxer(file.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    mux.setOrientationHint(spec.rotation)
                    context.extract(uri) { video ->
                        when {
                            !wantAudio -> encode(video, null, false, mux)
                            transcodedAudioFile != null -> extractFile(transcodedAudioFile) { sound ->
                                encode(video, sound, true, mux)
                            }
                            else -> context.extract(uri) { sound ->
                                encode(video, sound, false, mux)
                            }
                        }
                    }
                    mux.stop()
                } finally {
                    mux.release()
                }
            }
            checkpoint()
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            check(resolver.update(target, values, null, null) == 1) { "相册保存失败" }
            return target
        } catch (e: Throwable) {
            runCatching { resolver.delete(target, null, null) }
            throw e
        } finally {
            transcodedAudioFile?.delete()
        }
    }

    private fun encode(
        video: MediaExtractor,
        sound: MediaExtractor?,
        soundAlreadyTrimmedAndRebased: Boolean,
        mux: MediaMuxer
    ) {
        val track = video.track("video") ?: error("视频不可用")
        video.selectTrack(track)
        val format = video.getTrackFormat(track)
        if (trim.startUs > 0L) {
            video.seekTo(trim.startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        }
        // Preserve the original orientation flag exactly once, without rotating decoder output.
        format.setInteger(MediaFormat.KEY_ROTATION, 0)
        format.setInteger(MediaFormat.KEY_ALLOW_FRAME_DROP, 0)
        val output = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, spec.width, spec.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, spec.bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, spec.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            encoder.configure(output, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val target = encoder.createInputSurface()
            try {
                VideoGl().use { renderer ->
                    renderer.connect(target, true)
                    val frames = Semaphore(0)
                    val callbacks = HandlerThread("Video frame callbacks").apply { start() }
                    try {
                        renderer.input.setOnFrameAvailableListener({ frames.release() }, Handler(callbacks.looper))
                        encoder.start()
                        val decoder = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
                        try {
                            decoder.configure(format, renderer.surface, null, 0)
                            decoder.start()
                            pump(video, sound, soundAlreadyTrimmedAndRebased, mux, encoder, decoder, renderer, frames)
                        } finally {
                            decoder.release()
                        }
                    } finally {
                        callbacks.quitSafely()
                    }
                }
            } finally {
                target.release()
            }
        } finally {
            encoder.release()
        }
    }

    private fun pump(
        video: MediaExtractor,
        sound: MediaExtractor?,
        soundAlreadyTrimmedAndRebased: Boolean,
        mux: MediaMuxer,
        encoder: MediaCodec,
        decoder: MediaCodec,
        renderer: VideoGl,
        frames: Semaphore
    ) {
        val trimStartUs = trim.startUs
        val trimEndUs = trim.endUs
        val soundTrack = sound?.let {
            val index = it.track("audio") ?: error("原音轨不可用")
            it.selectTrack(index)
            if (!soundAlreadyTrimmedAndRebased && trimStartUs > 0L) {
                it.seekTo(trimStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }
            mux.addTrack(it.getTrackFormat(index))
        }
        val audioBuffer = ByteBuffer.allocateDirect(256 * 1024)
        val sample = MediaCodec.BufferInfo()
        var lastAudioPtsUs = -1L

        fun copyAudio(untilRebasedUs: Long) {
            if (sound == null || soundTrack == null) return
            while (sound.sampleTrackIndex >= 0) {
                checkpoint()
                val rawTime = sound.sampleTime
                if (rawTime < 0L) {
                    sound.advance()
                    continue
                }
                val rebasedTime = if (soundAlreadyTrimmedAndRebased) {
                    rawTime
                } else {
                    if (rawTime < trimStartUs) {
                        sound.advance()
                        continue
                    }
                    if (rawTime > trimEndUs) break
                    rawTime - trimStartUs
                }
                if (rebasedTime > untilRebasedUs) break
                audioBuffer.clear()
                val bytes = sound.readSampleData(audioBuffer, 0)
                if (bytes < 0) break
                val safePts = if (rebasedTime <= lastAudioPtsUs) lastAudioPtsUs + 1L else rebasedTime
                lastAudioPtsUs = safePts
                sample.set(0, bytes, safePts, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                mux.writeSampleData(soundTrack, audioBuffer, sample)
                sound.advance()
            }
        }

        var track = -1
        var queuedEnd = false
        var decodedEnd = false
        var submitted = 0
        var written = 0
        var lastProgress = -1
        var firstVideoPtsUs = -1L
        var lastSubmittedPtsUs = -1L
        var lastWrittenPtsUs = -1L
        var active = SystemClock.elapsedRealtime()
        val encoded = MediaCodec.BufferInfo()
        val decoded = MediaCodec.BufferInfo()

        while (true) {
            checkpoint()
            check(SystemClock.elapsedRealtime() - active < 30000) { "编解码超时，请尝试较低分辨率的视频" }
            val outIndex = encoder.dequeueOutputBuffer(encoded, if (decodedEnd) 10000L else 0L)
            if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = mux.addTrack(encoder.outputFormat)
                mux.start()
                continue
            }
            if (outIndex >= 0) {
                try {
                    if (encoded.size > 0 && encoded.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        check(track >= 0)
                        if (encoded.presentationTimeUs <= lastWrittenPtsUs) {
                            encoded.presentationTimeUs = lastWrittenPtsUs + 1L
                        }
                        lastWrittenPtsUs = encoded.presentationTimeUs
                        copyAudio(encoded.presentationTimeUs)
                        mux.writeSampleData(track, checkNotNull(encoder.getOutputBuffer(outIndex)), encoded)
                        written++
                        active = SystemClock.elapsedRealtime()
                        val percent = trim.progress(encoded.presentationTimeUs)
                        if (percent > lastProgress) { lastProgress = percent; progress(percent) }
                    }
                } finally {
                    encoder.releaseOutputBuffer(outIndex, false)
                }
                if (encoded.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                continue
            }
            if (decodedEnd) continue
            if (!queuedEnd) {
                val index = decoder.dequeueInputBuffer(2000L)
                if (index >= 0) {
                    val buffer = checkNotNull(decoder.getInputBuffer(index))
                    val rawSampleTime = video.sampleTime
                    val bytes = if (trim.isTrimmed && rawSampleTime > trimEndUs + 1_000_000L) -1
                    else video.readSampleData(buffer, 0)
                    queuedEnd = bytes < 0
                    if (queuedEnd) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        decoder.queueInputBuffer(index, 0, bytes, rawSampleTime, 0)
                        video.advance()
                    }
                }
            }
            val index = decoder.dequeueOutputBuffer(decoded, 3000L)
            if (index >= 0) {
                val ptsUs = decoded.presentationTimeUs
                val pastTrimEnd = decoded.size > 0 && ptsUs > trimEndUs
                val beforeTrimStart = decoded.size > 0 && ptsUs < trimStartUs
                val render = decoded.size > 0 && ptsUs >= 0L && !beforeTrimStart && !pastTrimEnd
                decoder.releaseOutputBuffer(index, render)
                if (render) {
                    val start = SystemClock.elapsedRealtime()
                    while (!frames.tryAcquire(100L, TimeUnit.MILLISECONDS)) {
                        checkpoint()
                        check(SystemClock.elapsedRealtime() - start < 10000) { "等待视频画面超时" }
                    }
                    if (firstVideoPtsUs < 0L) firstVideoPtsUs = ptsUs
                    var rebasedPts = (ptsUs - firstVideoPtsUs).coerceAtLeast(0L)
                    if (rebasedPts <= lastSubmittedPtsUs) rebasedPts = lastSubmittedPtsUs + 1L
                    lastSubmittedPtsUs = rebasedPts
                    renderer.draw(spec.width, spec.height, cube, grading, true, rebasedPts)
                    submitted++
                    active = SystemClock.elapsedRealtime()
                }
                if (pastTrimEnd || (decoded.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0)) {
                    decodedEnd = true
                    encoder.signalEndOfInputStream()
                }
            }
        }
        check(written > 0) { "未能导出有效画面" }
        check(written == submitted) { "设备未能编码全部画面，请尝试降低视频分辨率" }
        copyAudio(trim.trimmedDurationUs)
    }

    companion object {
        /**
         * Transcodes non-AAC source audio within [trimStartUs, trimEndUs] into a temporary AAC M4A file
         * so non-AAC clips never silently lose audio during MP4 export.
         */
        private fun transcodeAudioToAacTemp(
            context: Context,
            uri: Uri,
            trimStartUs: Long,
            trimEndUs: Long,
            sourceMime: String,
            cancelled: () -> Boolean
        ): File {
            val tempFile = File(context.cacheDir, "audio-aac-${UUID.randomUUID()}.m4a")
            fun checkCancel() {
                if (cancelled()) throw CancellationException("已取消导出")
            }
            try {
                context.extract(uri) { extractor ->
                    val audioIdx = extractor.track("audio") ?: error("原音轨不可用")
                    extractor.selectTrack(audioIdx)
                    val inFormat = extractor.getTrackFormat(audioIdx)
                    val mime = inFormat.getString(MediaFormat.KEY_MIME) ?: sourceMime
                    val sampleRate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE, 48000).coerceIn(8000, 96000)
                    val channelCount = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT, 2).coerceIn(1, 2)
                    if (trimStartUs > 0L) {
                        extractor.seekTo(trimStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    }
                    val decoder = try {
                        MediaCodec.createDecoderByType(mime)
                    } catch (_: Exception) {
                        error("设备不支持解码该音轨（$mime），请切换为静音导出")
                    }
                    val encoder = try {
                        MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                    } catch (_: Exception) {
                        decoder.release()
                        error("设备不支持 AAC 音轨转码，请切换为静音导出")
                    }
                    val muxer = MediaMuxer(tempFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    var muxStarted = false
                    var outTrack = -1
                    try {
                        decoder.configure(inFormat, null, null, 0)
                        val outFormat = MediaFormat.createAudioFormat(
                            MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount
                        ).apply {
                            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                            setInteger(MediaFormat.KEY_BIT_RATE, if (channelCount == 1) 96_000 else 192_000)
                            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                        }
                        encoder.configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        decoder.start()
                        encoder.start()

                        val decInfo = MediaCodec.BufferInfo()
                        val encInfo = MediaCodec.BufferInfo()
                        var inDone = false
                        var decDone = false
                        var encDone = false
                        var firstPcmPtsUs = -1L
                        var lastEncPtsUs = -1L
                        var active = SystemClock.elapsedRealtime()

                        while (!encDone) {
                            checkCancel()
                            check(SystemClock.elapsedRealtime() - active < 30000) { "音轨转码超时，请尝试静音导出" }
                            if (!inDone) {
                                val inIdx = decoder.dequeueInputBuffer(2000L)
                                if (inIdx >= 0) {
                                    val buf = checkNotNull(decoder.getInputBuffer(inIdx))
                                    val pts = extractor.sampleTime
                                    val size = if (pts > trimEndUs + 500_000L) -1 else extractor.readSampleData(buf, 0)
                                    if (size < 0) {
                                        decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                        inDone = true
                                    } else {
                                        decoder.queueInputBuffer(inIdx, 0, size, pts.coerceAtLeast(0L), 0)
                                        extractor.advance()
                                    }
                                }
                            }
                            if (!decDone) {
                                val decOutIdx = decoder.dequeueOutputBuffer(decInfo, 2000L)
                                if (decOutIdx >= 0) {
                                    val isEos = decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                                    val pts = decInfo.presentationTimeUs
                                    val keep = decInfo.size > 0 && pts >= trimStartUs && pts <= trimEndUs
                                    if (keep) {
                                        val pcm = checkNotNull(decoder.getOutputBuffer(decOutIdx))
                                        pcm.position(decInfo.offset)
                                        pcm.limit(decInfo.offset + decInfo.size)
                                        if (firstPcmPtsUs < 0L) firstPcmPtsUs = pts
                                        val baseRebased = (pts - firstPcmPtsUs).coerceAtLeast(0L)
                                        var remaining = decInfo.size
                                        var offsetBytes = 0
                                        val bytesPerSec = sampleRate * channelCount * 2L
                                        while (remaining > 0) {
                                            checkCancel()
                                            val encInIdx = encoder.dequeueInputBuffer(5000L)
                                            if (encInIdx >= 0) {
                                                val encBuf = checkNotNull(encoder.getInputBuffer(encInIdx))
                                                val chunk = minOf(remaining, encBuf.capacity())
                                                encBuf.clear()
                                                val slice = pcm.duplicate()
                                                slice.position(decInfo.offset + offsetBytes)
                                                slice.limit(decInfo.offset + offsetBytes + chunk)
                                                encBuf.put(slice)
                                                val chunkPts = baseRebased + (offsetBytes * 1_000_000L) / bytesPerSec
                                                encoder.queueInputBuffer(encInIdx, 0, chunk, chunkPts, 0)
                                                offsetBytes += chunk
                                                remaining -= chunk
                                                active = SystemClock.elapsedRealtime()
                                            }
                                            // Drain encoder opportunistically to prevent deadlock
                                            while (true) {
                                                val eIdx = encoder.dequeueOutputBuffer(encInfo, 0L)
                                                if (eIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                                    outTrack = muxer.addTrack(encoder.outputFormat)
                                                    muxer.start()
                                                    muxStarted = true
                                                } else if (eIdx >= 0) {
                                                    try {
                                                        if (encInfo.size > 0 && encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && muxStarted) {
                                                            if (encInfo.presentationTimeUs <= lastEncPtsUs) {
                                                                encInfo.presentationTimeUs = lastEncPtsUs + 1L
                                                            }
                                                            lastEncPtsUs = encInfo.presentationTimeUs
                                                            muxer.writeSampleData(outTrack, checkNotNull(encoder.getOutputBuffer(eIdx)), encInfo)
                                                        }
                                                    } finally {
                                                        encoder.releaseOutputBuffer(eIdx, false)
                                                    }
                                                } else break
                                            }
                                        }
                                    }
                                    decoder.releaseOutputBuffer(decOutIdx, false)
                                    if (isEos || (decInfo.size > 0 && pts > trimEndUs)) {
                                        decDone = true
                                        var queuedEos = false
                                        while (!queuedEos) {
                                            checkCancel()
                                            val encInIdx = encoder.dequeueInputBuffer(5000L)
                                            if (encInIdx >= 0) {
                                                encoder.queueInputBuffer(encInIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                                queuedEos = true
                                            }
                                        }
                                    }
                                }
                            }
                            val eIdx = encoder.dequeueOutputBuffer(encInfo, 3000L)
                            if (eIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                outTrack = muxer.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxStarted = true
                            } else if (eIdx >= 0) {
                                try {
                                    if (encInfo.size > 0 && encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && muxStarted) {
                                        if (encInfo.presentationTimeUs <= lastEncPtsUs) {
                                            encInfo.presentationTimeUs = lastEncPtsUs + 1L
                                        }
                                        lastEncPtsUs = encInfo.presentationTimeUs
                                        muxer.writeSampleData(outTrack, checkNotNull(encoder.getOutputBuffer(eIdx)), encInfo)
                                        active = SystemClock.elapsedRealtime()
                                    }
                                    if (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                        encDone = true
                                    }
                                } finally {
                                    encoder.releaseOutputBuffer(eIdx, false)
                                }
                            }
                        }
                        if (muxStarted) muxer.stop()
                        check(muxStarted && lastEncPtsUs >= 0L) { "音轨转码未产生有效音频，请尝试静音导出" }
                    } finally {
                        runCatching { decoder.stop() }
                        decoder.release()
                        runCatching { encoder.stop() }
                        encoder.release()
                        muxer.release()
                    }
                }
                return tempFile
            } catch (e: Throwable) {
                tempFile.delete()
                throw e
            }
        }
    }
}
