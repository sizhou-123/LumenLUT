package studio.sonylut.android

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView

internal class VideoPreview(
    context: Context,
    private val uri: Uri,
    private val initialMs: Long,
    private val position: (Long) -> Unit,
    private val onError: (String) -> Unit
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var session: Session? = null
    private var playing = false
    private var audible = false
    private var grading = EffectiveVideoGrading()
    private var trim = VideoTrimRange(0L, Long.MAX_VALUE / 1000L, Long.MAX_VALUE / 1000L)
    private var lut: VideoCube? = null
    private var resumeAt = initialMs

    init { surfaceTextureListener = this }

    fun update(
        cube: VideoCube?,
        nextGrading: EffectiveVideoGrading,
        play: Boolean,
        sound: Boolean,
        nextTrim: VideoTrimRange
    ) {
        if (grading == nextGrading && lut === cube && playing == play && audible == sound && trim == nextTrim) return
        lut = cube
        grading = nextGrading
        playing = play
        audible = sound
        trim = nextTrim
        session?.applyEdit(cube, nextGrading, play, sound, nextTrim)
    }

    fun seek(ms: Long) {
        val clamped = ms.coerceIn(trim.startMs, trim.endMs)
        resumeAt = clamped
        session?.seek(clamped)
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
        val next = Session(texture, w, h)
        session = next
        next.open(resumeAt.coerceIn(trim.startMs, trim.endMs))
        next.applyEdit(lut, grading, playing, audible, trim)
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) {
        session?.resize(w, h)
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        val old = session ?: return true
        session = null
        old.close()
        return false // Release the texture after the EGL window, on its rendering thread.
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    private inner class Session(val texture: SurfaceTexture, var w: Int, var h: Int) {
        val thread = HandlerThread("Video preview").apply { start() }
        val handler = Handler(thread.looper)
        private var gl: VideoGl? = null
        private var player: MediaPlayer? = null
        private var target: Surface? = null
        private var prepared = false
        private var failed = false
        private var wantsPlay = false
        private var volume = 0f
        private var current: VideoCube? = null
        private var currentGrading = EffectiveVideoGrading()
        private var currentTrim = trim
        private var pendingMs = 0L
        @Volatile private var closed = false

        private fun guard(action: () -> Unit) {
            if (failed || closed) return
            try { action() } catch (e: Exception) {
                fail(e.message ?: "视频预览失败")
            }
        }

        private fun fail(message: String) {
            if (failed || closed) return
            failed = true
            release()
            post { if (session === this) onError(message) }
        }

        private fun release() {
            player?.release()
            player = null
            gl?.close()
            gl = null
            target?.release()
            target = null
        }

        fun open(start: Long) {
            handler.post {
                guard {
                    pendingMs = start
                    val window = Surface(texture)
                    target = window
                    val renderer = VideoGl()
                    gl = renderer
                    renderer.connect(window, false)
                    renderer.input.setOnFrameAvailableListener({
                        guard { renderer.draw(w, h, current, currentGrading, true) }
                    }, handler)
                    val media = MediaPlayer()
                    player = media
                    media.setSurface(renderer.surface)
                    media.setOnErrorListener { _, _, _ ->
                        fail("设备无法播放此视频，请尝试 H.264 编码的 SDR 视频")
                        true
                    }
                    media.setOnPreparedListener {
                        guard {
                            prepared = true
                            media.isLooping = true
                            val clamped = pendingMs.coerceIn(currentTrim.startMs, currentTrim.endMs)
                            media.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
                            syncPlayback()
                            tick()
                        }
                    }
                    media.setDataSource(context, uri)
                    media.prepareAsync()
                }
            }
        }

        private fun syncPlayback() {
            val media = player ?: return
            if (!prepared) return
            media.setVolume(volume, volume)
            if (wantsPlay && !media.isPlaying) media.start()
            else if (!wantsPlay && media.isPlaying) media.pause()
        }

        private fun tick(): Unit = guard {
            val media = player ?: return@guard
            var ms = media.currentPosition.toLong()
            if (prepared && currentTrim.isTrimmed && wantsPlay && ms >= currentTrim.endMs) {
                media.seekTo(currentTrim.startMs, MediaPlayer.SEEK_CLOSEST)
                ms = currentTrim.startMs
            } else if (prepared && ms < currentTrim.startMs) {
                media.seekTo(currentTrim.startMs, MediaPlayer.SEEK_CLOSEST)
                ms = currentTrim.startMs
            }
            val reportMs = ms.coerceIn(currentTrim.startMs, currentTrim.endMs)
            post {
                if (session === this) {
                    resumeAt = reportMs
                    position(reportMs)
                }
            }
            handler.postDelayed({ tick() }, 120L)
        }

        fun applyEdit(
            cube: VideoCube?,
            nextGrading: EffectiveVideoGrading,
            play: Boolean,
            sound: Boolean,
            nextTrim: VideoTrimRange
        ) {
            handler.post {
                guard {
                    val trimChanged = currentTrim != nextTrim
                    current = cube
                    currentGrading = nextGrading
                    currentTrim = nextTrim
                    wantsPlay = play
                    volume = if (sound) 1f else 0f
                    if (trimChanged && prepared) {
                        val pos = player?.currentPosition?.toLong() ?: nextTrim.startMs
                        if (pos < nextTrim.startMs || pos > nextTrim.endMs) {
                            val clamped = pos.coerceIn(nextTrim.startMs, nextTrim.endMs)
                            pendingMs = clamped
                            player?.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
                        }
                    }
                    syncPlayback()
                    gl?.draw(w, h, current, currentGrading, false)
                }
            }
        }

        fun seek(ms: Long) {
            handler.post {
                guard {
                    pendingMs = ms.coerceIn(currentTrim.startMs, currentTrim.endMs)
                    if (prepared) player?.seekTo(pendingMs, MediaPlayer.SEEK_CLOSEST)
                }
            }
        }

        fun resize(width: Int, height: Int) {
            handler.post {
                guard {
                    w = width
                    h = height
                    gl?.draw(w, h, current, currentGrading, false)
                }
            }
        }

        fun close() {
            closed = true
            handler.post {
                release()
                texture.release()
                thread.quitSafely()
            }
        }
    }
}
