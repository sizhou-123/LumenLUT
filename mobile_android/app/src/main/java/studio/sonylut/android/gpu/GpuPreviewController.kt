package studio.sonylut.android.gpu

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.view.TextureView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Dedicated EGL14 / OpenGL ES 3.0 preview renderer running on a background GL thread.
 * Merges rapid uniform updates for 60fps scrubbing and falls back cleanly to CPU on any GL failure.
 */
internal class GpuPreviewController(
    private val onReadyChanged: (Boolean) -> Unit,
    private val onFallbackToCpu: (String) -> Unit,
    private val onFrameDrawn: (Boolean) -> Unit = {}
) : TextureView.SurfaceTextureListener {

    private companion object {
        const val EGL_OPENGL_ES3_BIT_KHR = 0x0040
        const val MSG_SURFACE_AVAILABLE = 1
        const val MSG_SURFACE_SIZE = 2
        const val MSG_SURFACE_DESTROY = 3
        const val MSG_RENDER = 4
        const val MSG_UPLOAD_BASE = 5
        const val MSG_UPLOAD_TILE = 6
        const val MSG_CLEAR_TILE = 7
        const val MSG_UPLOAD_LUT = 8
        const val MSG_UPLOAD_GUIDED = 9
        const val MSG_CLEAR_GUIDED = 10
        const val MSG_UPLOAD_MASKS = 11
        const val MSG_CLEAR_MASKS = 12
        const val MSG_RELEASE = 13
        const val MSG_CLEAR_BASE = 14
    }

    private class BasePayload(val width: Int, val height: Int, val isRaw: Boolean, val bytes: ByteArray)
    private class TilePayload(
        val width: Int, val height: Int, val isRaw: Boolean,
        val u0: Float, val v0: Float, val u1: Float, val v1: Float,
        val bytes: ByteArray
    )
    private class LutPayload(val size: Int, val bounds: FloatArray, val rgba: FloatArray)
    private class GuidedPayload(val width: Int, val height: Int, val bytes: ByteArray)
    private class MaskPayload(
        val width: Int, val height: Int,
        val lowCut: FloatArray, val highCut: FloatArray,
        val bytes: ByteArray
    )

    private val thread = HandlerThread("SonyLutGpuRender").apply { start() }
    private val handler: Handler = object : Handler(thread.looper) {
        override fun handleMessage(msg: Message) {
            handleGlMessage(msg)
        }
    }

    @Volatile private var latestSnapshot: GpuUniformSnapshot? = null
    @Volatile private var released = false
    @Volatile private var failed = false

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglConfig: EGLConfig? = null
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var surfaceWidth = 0
    private var surfaceHeight = 0

    private var program = 0
    private var vao = 0
    private var vbo = 0

    private var texBase = 0
    private var texDetailTile = 0
    private var texLut = 0
    private var texGuided = 0
    private var texMaskGuide = 0
    private var texDiffusion = 0
    private var texHalation = 0

    private var hasBase = false
    private var baseIsRaw = false
    private var baseWidth = 0
    private var baseHeight = 0
    private var hasDetailTile = false
    private val detailRect = floatArrayOf(0f, 0f, 1f, 1f)
    private var hasLut = false
    private var lutSize = 0
    private val lutMin = floatArrayOf(0f, 0f, 0f)
    private val lutMax = floatArrayOf(1f, 1f, 1f)
    private var hasGuided = false
    private var hasMaskGuide = false
    private val maskLowCut = FloatArray(6)
    private val maskHighCut = FloatArray(6)

    private var baseVersion = 0L
    private var lutVersion = 0L
    private var guidedVersion = 0L
    private var maskVersion = 0L

    // Pending payloads when background decode completes before TextureView/EGL attaches.
    private var pendingBase: BasePayload? = null
    private var pendingTile: TilePayload? = null
    private var pendingLut: LutPayload? = null
    private var pendingGuided: GuidedPayload? = null
    private var pendingMasks: MaskPayload? = null
    private var lastReportedFrameDrawn = false
    private var uploadScratch: ByteBuffer? = null

    private class ColorUniformLocs(prog: Int) {
        val baseTex = GLES30.glGetUniformLocation(prog, "uBaseTex")
        val detailTileTex = GLES30.glGetUniformLocation(prog, "uDetailTileTex")
        val lutTex = GLES30.glGetUniformLocation(prog, "uLutTex")
        val guidedTex = GLES30.glGetUniformLocation(prog, "uGuidedTex")
        val maskGuideTex = GLES30.glGetUniformLocation(prog, "uMaskGuideTex")
        val hasBase = GLES30.glGetUniformLocation(prog, "uHasBase")
        val isRaw = GLES30.glGetUniformLocation(prog, "uIsRaw")
        val hasDetailTile = GLES30.glGetUniformLocation(prog, "uHasDetailTile")
        val detailTileRect = GLES30.glGetUniformLocation(prog, "uDetailTileRect")
        val baseTexelSize = GLES30.glGetUniformLocation(prog, "uBaseTexelSize")
        val baseDownsample2x2 = GLES30.glGetUniformLocation(prog, "uBaseDownsample2x2")
        val hasLut = GLES30.glGetUniformLocation(prog, "uHasLut")
        val lutSize = GLES30.glGetUniformLocation(prog, "uLutSize")
        val lutMin = GLES30.glGetUniformLocation(prog, "uLutMin")
        val lutMax = GLES30.glGetUniformLocation(prog, "uLutMax")
        val hasGuided = GLES30.glGetUniformLocation(prog, "uHasGuided")
        val hasMaskGuide = GLES30.glGetUniformLocation(prog, "uHasMaskGuide")
        val maskLowCut = GLES30.glGetUniformLocation(prog, "uMaskLowCut")
        val maskHighCut = GLES30.glGetUniformLocation(prog, "uMaskHighCut")
        val inputSpace = GLES30.glGetUniformLocation(prog, "uInputSpace")
        val outputSpace = GLES30.glGetUniformLocation(prog, "uOutputSpace")
        val pipelineVersion = GLES30.glGetUniformLocation(prog, "uPipelineVersion")
        val strength = GLES30.glGetUniformLocation(prog, "uStrength")
        val exposure = GLES30.glGetUniformLocation(prog, "uExposure")
        val contrast = GLES30.glGetUniformLocation(prog, "uContrast")
        val saturation = GLES30.glGetUniformLocation(prog, "uSaturation")
        val vibrance = GLES30.glGetUniformLocation(prog, "uVibrance")
        val colorDensity = GLES30.glGetUniformLocation(prog, "uColorDensity")
        val highlightRolloff = GLES30.glGetUniformLocation(prog, "uHighlightRolloff")
        val gamutCompression = GLES30.glGetUniformLocation(prog, "uGamutCompression")
        val highlights = GLES30.glGetUniformLocation(prog, "uHighlights")
        val shadows = GLES30.glGetUniformLocation(prog, "uShadows")
        val applyWb = GLES30.glGetUniformLocation(prog, "uApplyWb")
        val wbMatrix = GLES30.glGetUniformLocation(prog, "uWbMatrix")
        val hslNeutral = GLES30.glGetUniformLocation(prog, "uHslNeutral")
        val hslSkin = GLES30.glGetUniformLocation(prog, "uHslSkin")
        val hslSky = GLES30.glGetUniformLocation(prog, "uHslSky")
        val hslFoliage = GLES30.glGetUniformLocation(prog, "uHslFoliage")
        val maskCount = GLES30.glGetUniformLocation(prog, "uMaskCount")
        val overlayMaskIndex = GLES30.glGetUniformLocation(prog, "uOverlayMaskIndex")
        val maskMeta = IntArray(8) { i -> GLES30.glGetUniformLocation(prog, "uMaskMeta[$i]") }
        val maskGeo = IntArray(8) { i -> GLES30.glGetUniformLocation(prog, "uMaskGeo[$i]") }
        val maskToneA = IntArray(8) { i -> GLES30.glGetUniformLocation(prog, "uMaskToneA[$i]") }
        val maskToneB = IntArray(8) { i -> GLES30.glGetUniformLocation(prog, "uMaskToneB[$i]") }
        val maskWb = IntArray(8) { i -> GLES30.glGetUniformLocation(prog, "uMaskWb[$i]") }
    }

    private var mainColorLocs: ColorUniformLocs? = null
    private var locShowOriginal = -1
    private var locSplitEnabled = -1
    private var locSplitFraction = -1
    private var locViewportMap = -1
    private var locDiffusionTex = -1
    private var locHalationTex = -1
    private var locHasDiffusion = -1
    private var locHasHalation = -1
    private var locMainGlowHdrEncode = -1
    private var locDiffusionType = -1
    private var locDiffusionStrength = -1
    private var locHalationStrength = -1
    private var locGrainAmount = -1
    private var locGrainSize = -1
    private var locGrainRoughness = -1
    private var locGrainColor = -1
    private var locImageAspect = -1

    // Offscreen glow pyramid GL resources (lazy-initialized on demand)
    private var glowInitAttempted = false
    private var glowSupported = false
    private var glowUseHalfFloat = false
    private var progGraded = 0
    private var gradedColorLocs: ColorUniformLocs? = null
    private var locGradedHdrEncode = -1
    private var progExtract = 0
    private var locExtractSrc = -1
    private var locExtractHdrEncode = -1
    private var locExtractKind = -1
    private var locExtractDiffType = -1
    private var locExtractDiffThresh = -1
    private var progDown = 0
    private var locDownSrc = -1
    private var locDownTexelSize = -1
    private var locDownHdrEncode = -1
    private var progUp = 0
    private var locUpCurr = -1
    private var locUpLow = -1
    private var locUpLowTexelSize = -1
    private var locUpSpread = -1
    private var locUpCurrTint = -1
    private var locUpLowTint = -1
    private var locUpHdrEncode = -1

    private var glowW = 0
    private var glowH = 0
    private var texGradedSmall = 0
    private var fboGradedSmall = 0
    private val pyrW = IntArray(5)
    private val pyrH = IntArray(5)
    private val pyrTex = IntArray(5)
    private val pyrFbo = IntArray(5)
    private val accTex = IntArray(4)
    private val accFbo = IntArray(4)
    private var fboDiffusion = 0
    private var fboHalation = 0
    private var lastGradedSmallKey: GpuGradedSmallKey? = null
    private var lastGlowKey: GpuGlowKey? = null
    private var glowNeedsErrorCheck = false
    private var mainNeedsGlowErrorCheck = false

    private fun invalidateGlowCache() {
        lastGradedSmallKey = null
        lastGlowKey = null
    }

    fun updateUniforms(snapshot: GpuUniformSnapshot) {
        if (released || failed) return
        latestSnapshot = snapshot
        if (!handler.hasMessages(MSG_RENDER)) {
            handler.sendEmptyMessage(MSG_RENDER)
        }
    }

    fun uploadBaseFrame(width: Int, height: Int, isRaw: Boolean, bytes: ByteArray) {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_BASE)
        handler.obtainMessage(MSG_UPLOAD_BASE, BasePayload(width, height, isRaw, bytes)).sendToTarget()
    }

    fun uploadDetailTile(
        width: Int, height: Int, isRaw: Boolean,
        u0: Float, v0: Float, u1: Float, v1: Float, bytes: ByteArray
    ) {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_TILE)
        handler.obtainMessage(MSG_UPLOAD_TILE, TilePayload(width, height, isRaw, u0, v0, u1, v1, bytes)).sendToTarget()
    }

    fun clearDetailTile() {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_TILE)
        handler.sendEmptyMessage(MSG_CLEAR_TILE)
    }

    fun uploadLut3D(size: Int, bounds: FloatArray, rgba: FloatArray) {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_LUT)
        handler.obtainMessage(MSG_UPLOAD_LUT, LutPayload(size, bounds, rgba)).sendToTarget()
    }

    fun uploadGuidedField(width: Int, height: Int, bytes: ByteArray) {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_GUIDED)
        handler.obtainMessage(MSG_UPLOAD_GUIDED, GuidedPayload(width, height, bytes)).sendToTarget()
    }

    fun clearGuidedField() {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_GUIDED)
        handler.sendEmptyMessage(MSG_CLEAR_GUIDED)
    }

    fun uploadSceneMasks(width: Int, height: Int, lowCut: FloatArray, highCut: FloatArray, bytes: ByteArray) {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_MASKS)
        handler.obtainMessage(MSG_UPLOAD_MASKS, MaskPayload(width, height, lowCut, highCut, bytes)).sendToTarget()
    }

    fun clearSceneMasks() {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_MASKS)
        handler.sendEmptyMessage(MSG_CLEAR_MASKS)
    }

    fun clearBaseFrame() {
        if (released || failed) return
        handler.removeMessages(MSG_UPLOAD_BASE)
        handler.sendEmptyMessage(MSG_CLEAR_BASE)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (released || failed) return
        handler.obtainMessage(MSG_SURFACE_AVAILABLE, width, height, surface).sendToTarget()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        if (released || failed) return
        handler.obtainMessage(MSG_SURFACE_SIZE, width, height).sendToTarget()
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        if (!released) {
            val latch = CountDownLatch(1)
            handler.obtainMessage(MSG_SURFACE_DESTROY, latch).sendToTarget()
            try { latch.await(300, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) {}
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    fun release() {
        if (released) return
        released = true
        val latch = CountDownLatch(1)
        handler.obtainMessage(MSG_RELEASE, latch).sendToTarget()
        try { latch.await(500, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) {}
        thread.quitSafely()
    }

    private fun handleGlMessage(msg: Message) {
        when (msg.what) {
            MSG_SURFACE_AVAILABLE -> {
                val surface = msg.obj as SurfaceTexture
                surfaceWidth = msg.arg1.coerceAtLeast(1)
                surfaceHeight = msg.arg2.coerceAtLeast(1)
                if (initGlAndSurface(surface)) {
                    replayPendingUploads()
                    onReadyChanged(true)
                    drawFrame()
                }
            }
            MSG_SURFACE_SIZE -> {
                surfaceWidth = msg.arg1.coerceAtLeast(1)
                surfaceHeight = msg.arg2.coerceAtLeast(1)
                drawFrame()
            }
            MSG_SURFACE_DESTROY -> {
                destroyWindowSurface()
                reportFrameDrawn(false)
                onReadyChanged(false)
                (msg.obj as? CountDownLatch)?.countDown()
            }
            MSG_RENDER -> drawFrame()
            MSG_UPLOAD_BASE -> {
                val p = msg.obj as BasePayload
                if (ensureGlReady()) {
                    pendingBase = null
                    if (uploadTex2D(texBase, p.width, p.height, p.isRaw, p.bytes)) {
                        hasBase = true
                        baseIsRaw = p.isRaw
                        baseWidth = p.width
                        baseHeight = p.height
                        baseVersion++
                        invalidateGlowCache()
                        drawFrame()
                    }
                } else {
                    pendingBase = p
                }
            }
            MSG_CLEAR_BASE -> {
                pendingBase = null
                hasBase = false
                baseWidth = 0
                baseHeight = 0
                baseVersion++
                invalidateGlowCache()
                reportFrameDrawn(false)
            }
            MSG_UPLOAD_TILE -> {
                val p = msg.obj as TilePayload
                if (ensureGlReady()) {
                    pendingTile = null
                    if (uploadTex2D(texDetailTile, p.width, p.height, p.isRaw, p.bytes)) {
                        hasDetailTile = true
                        detailRect[0] = p.u0; detailRect[1] = p.v0
                        detailRect[2] = p.u1; detailRect[3] = p.v1
                        drawFrame()
                    }
                } else {
                    pendingTile = p
                }
            }
            MSG_CLEAR_TILE -> {
                pendingTile = null
                if (hasDetailTile) {
                    hasDetailTile = false
                    if (ensureGlReady() && texDetailTile != 0) {
                        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texDetailTile)
                        val zeroBuf = ensureScratch(4)
                        zeroBuf.put(byteArrayOf(0, 0, 0, 0)).flip()
                        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, zeroBuf)
                        drawFrame()
                    }
                }
            }
            MSG_UPLOAD_LUT -> {
                val p = msg.obj as LutPayload
                if (ensureGlReady()) {
                    pendingLut = null
                    if (uploadTex3D(p)) {
                        hasLut = true
                        lutVersion++
                        invalidateGlowCache()
                        drawFrame()
                    }
                } else {
                    pendingLut = p
                }
            }
            MSG_UPLOAD_GUIDED -> {
                val p = msg.obj as GuidedPayload
                if (ensureGlReady()) {
                    pendingGuided = null
                    if (uploadTex2D(texGuided, p.width, p.height, true, p.bytes)) {
                        hasGuided = true
                        guidedVersion++
                        invalidateGlowCache()
                        drawFrame()
                    }
                } else {
                    pendingGuided = p
                }
            }
            MSG_CLEAR_GUIDED -> {
                pendingGuided = null
                if (hasGuided) {
                    hasGuided = false
                    guidedVersion++
                    invalidateGlowCache()
                    if (ensureGlReady()) drawFrame()
                }
            }
            MSG_UPLOAD_MASKS -> {
                val p = msg.obj as MaskPayload
                if (ensureGlReady()) {
                    pendingMasks = null
                    if (uploadTex2DArray(p)) {
                        hasMaskGuide = true
                        maskVersion++
                        invalidateGlowCache()
                        drawFrame()
                    }
                } else {
                    pendingMasks = p
                }
            }
            MSG_CLEAR_MASKS -> {
                pendingMasks = null
                if (hasMaskGuide) {
                    hasMaskGuide = false
                    maskVersion++
                    invalidateGlowCache()
                    if (ensureGlReady()) drawFrame()
                }
            }
            MSG_RELEASE -> {
                pendingBase = null
                pendingTile = null
                pendingLut = null
                pendingGuided = null
                pendingMasks = null
                reportFrameDrawn(false)
                destroyAllGl()
                (msg.obj as? CountDownLatch)?.countDown()
            }
        }
    }

    private fun replayPendingUploads() {
        if (!ensureGlReady()) return
        pendingLut?.let { p ->
            pendingLut = null
            if (uploadTex3D(p)) {
                hasLut = true
                lutVersion++
                invalidateGlowCache()
            }
        }
        pendingBase?.let { p ->
            pendingBase = null
            if (uploadTex2D(texBase, p.width, p.height, p.isRaw, p.bytes)) {
                hasBase = true
                baseIsRaw = p.isRaw
                baseWidth = p.width
                baseHeight = p.height
                baseVersion++
                invalidateGlowCache()
            }
        }
        pendingTile?.let { p ->
            pendingTile = null
            if (uploadTex2D(texDetailTile, p.width, p.height, p.isRaw, p.bytes)) {
                hasDetailTile = true
                detailRect[0] = p.u0; detailRect[1] = p.v0
                detailRect[2] = p.u1; detailRect[3] = p.v1
            }
        }
        pendingGuided?.let { p ->
            pendingGuided = null
            if (uploadTex2D(texGuided, p.width, p.height, true, p.bytes)) {
                hasGuided = true
                guidedVersion++
                invalidateGlowCache()
            }
        }
        pendingMasks?.let { p ->
            pendingMasks = null
            if (uploadTex2DArray(p)) {
                hasMaskGuide = true
                maskVersion++
                invalidateGlowCache()
            }
        }
    }

    private fun reportFrameDrawn(drawn: Boolean) {
        if (lastReportedFrameDrawn != drawn) {
            lastReportedFrameDrawn = drawn
            onFrameDrawn(drawn)
        }
    }

    private fun ensureScratch(byteCount: Int): ByteBuffer {
        val size = byteCount.coerceAtLeast(16)
        val cur = uploadScratch
        if (cur != null && cur.capacity() >= size) {
            cur.clear()
            return cur
        }
        return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).also {
            uploadScratch = it
        }
    }

    private fun ensureGlReady(): Boolean =
        !failed && eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT && eglSurface != EGL14.EGL_NO_SURFACE && program != 0

    private fun initGlAndSurface(surface: SurfaceTexture): Boolean {
        if (failed) return false
        try {
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
                eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
                    triggerFallback("无法初始化 EGL 显示")
                    return false
                }
                val vers = IntArray(2)
                if (!EGL14.eglInitialize(eglDisplay, vers, 0, vers, 1)) {
                    triggerFallback("EGL 初始化失败")
                    return false
                }
                val attribList = intArrayOf(
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_NONE
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val numConfigs = IntArray(1)
                if (!EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] <= 0) {
                    triggerFallback("设备不支持 OpenGL ES 3.0")
                    return false
                }
                eglConfig = configs[0]
                val ctxAttrib = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
                eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttrib, 0)
                if (eglContext == EGL14.EGL_NO_CONTEXT) {
                    triggerFallback("无法创建 OpenGL ES 3.0 上下文")
                    return false
                }
            }

            destroyWindowSurface()
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, intArrayOf(EGL14.EGL_NONE), 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                triggerFallback("无法绑定 GPU 渲染表面")
                return false
            }

            if (program == 0) {
                val max3d = IntArray(1)
                GLES30.glGetIntegerv(GLES30.GL_MAX_3D_TEXTURE_SIZE, max3d, 0)
                if (max3d[0] < 129) {
                    triggerFallback("GPU 3D 纹理尺寸上限不足 (${max3d[0]})")
                    return false
                }
                if (!buildProgramAndBuffers()) return false
            }
            return true
        } catch (t: Throwable) {
            triggerFallback("GPU 初始化异常：${t.message.orEmpty()}")
            return false
        }
    }

    private fun buildProgramAndBuffers(): Boolean {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, GpuShaders.VERTEX_SHADER)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, GpuShaders.FRAGMENT_SHADER)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            return false
        }
        val prog = linkProgram(vs, fs)
        if (prog == 0) return false
        program = prog
        cacheUniformLocations(prog)

        val quad = floatArrayOf(
            -1f,  1f, 0f, 0f,
             1f,  1f, 1f, 0f,
            -1f, -1f, 0f, 1f,
             1f, -1f, 1f, 1f
        )
        val vaos = IntArray(1)
        val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        vao = vaos[0]
        vbo = vbos[0]

        val fb: FloatBuffer = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quad)
            position(0)
        }
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glBindVertexArray(0)

        val texIds = IntArray(7)
        GLES30.glGenTextures(7, texIds, 0)
        texBase = texIds[0]
        texDetailTile = texIds[1]
        texLut = texIds[2]
        texGuided = texIds[3]
        texMaskGuide = texIds[4]
        texDiffusion = texIds[5]
        texHalation = texIds[6]

        for (tid in listOf(texBase, texDetailTile, texGuided, texDiffusion, texHalation)) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tid)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        }
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        val zero16 = ensureScratch(16).apply {
            put(ByteArray(16))
            flip()
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texBase)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, zero16)
        zero16.position(0).limit(4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texDetailTile)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, zero16)
        zero16.position(0).limit(4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texDiffusion)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, zero16)
        zero16.position(0).limit(4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texHalation)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, zero16)
        zero16.position(0).limit(8)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGuided)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, zero16)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, texLut)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        zero16.position(0).limit(16)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA32F, 1, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, zero16)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, texMaskGuide)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        zero16.position(0).limit(8)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_2D_ARRAY, 0, GLES30.GL_RGBA16F, 1, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, zero16)

        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) {
            triggerFallback("GPU 缓冲区建立错误 (0x${err.toString(16)})")
            return false
        }
        return true
    }

    private fun linkProgram(vs: Int, fs: Int, triggerFallbackOnErr: Boolean = true): Int {
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            GLES30.glDeleteProgram(prog)
            if (triggerFallbackOnErr) {
                triggerFallback("GPU Shader 链接失败: $log")
            }
            return 0
        }
        return prog
    }

    private fun buildProgramFromSources(
        vsSrc: String,
        fsSrc: String,
        triggerFallbackOnErr: Boolean = true
    ): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc, triggerFallbackOnErr)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc, triggerFallbackOnErr)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            return 0
        }
        return linkProgram(vs, fs, triggerFallbackOnErr)
    }

    private fun compileShader(type: Int, source: String, triggerFallbackOnErr: Boolean = true): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            if (triggerFallbackOnErr) {
                triggerFallback("GPU Shader 编译失败: $log")
            }
            return 0
        }
        return shader
    }

    private fun cacheUniformLocations(p: Int) {
        mainColorLocs = ColorUniformLocs(p)
        locShowOriginal = GLES30.glGetUniformLocation(p, "uShowOriginal")
        locSplitEnabled = GLES30.glGetUniformLocation(p, "uSplitEnabled")
        locSplitFraction = GLES30.glGetUniformLocation(p, "uSplitFraction")
        locViewportMap = GLES30.glGetUniformLocation(p, "uViewportMap")
        locDiffusionTex = GLES30.glGetUniformLocation(p, "uDiffusionTex")
        locHalationTex = GLES30.glGetUniformLocation(p, "uHalationTex")
        locHasDiffusion = GLES30.glGetUniformLocation(p, "uHasDiffusion")
        locHasHalation = GLES30.glGetUniformLocation(p, "uHasHalation")
        locMainGlowHdrEncode = GLES30.glGetUniformLocation(p, "uGlowHdrEncode")
        locDiffusionType = GLES30.glGetUniformLocation(p, "uDiffusionType")
        locDiffusionStrength = GLES30.glGetUniformLocation(p, "uDiffusionStrength")
        locHalationStrength = GLES30.glGetUniformLocation(p, "uHalationStrength")
        locGrainAmount = GLES30.glGetUniformLocation(p, "uGrainAmount")
        locGrainSize = GLES30.glGetUniformLocation(p, "uGrainSize")
        locGrainRoughness = GLES30.glGetUniformLocation(p, "uGrainRoughness")
        locGrainColor = GLES30.glGetUniformLocation(p, "uGrainColor")
        locImageAspect = GLES30.glGetUniformLocation(p, "uImageAspect")
    }

    private fun bindColorUniforms(
        locs: ColorUniformLocs,
        snap: GpuUniformSnapshot,
        allowDetail: Boolean,
        allowOverlay: Boolean,
        allowBaseBox2x2: Boolean = false
    ) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texBase)
        GLES30.glUniform1i(locs.baseTex, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texDetailTile)
        GLES30.glUniform1i(locs.detailTileTex, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, texLut)
        GLES30.glUniform1i(locs.lutTex, 2)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGuided)
        GLES30.glUniform1i(locs.guidedTex, 3)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, texMaskGuide)
        GLES30.glUniform1i(locs.maskGuideTex, 4)

        GLES30.glUniform1i(locs.hasBase, if (hasBase) 1 else 0)
        GLES30.glUniform1i(locs.isRaw, if (baseIsRaw) 1 else 0)
        GLES30.glUniform2f(locs.baseTexelSize, 1f / maxOf(1, baseWidth), 1f / maxOf(1, baseHeight))
        GLES30.glUniform1i(
            locs.baseDownsample2x2,
            if (allowBaseBox2x2 && glowW > 0 && glowH > 0 && baseWidth > 0 && baseHeight > 0 &&
                (baseWidth > glowW * 1.5f || baseHeight > glowH * 1.5f)
            ) 1 else 0
        )
        GLES30.glUniform1i(locs.hasDetailTile, if (allowDetail && hasDetailTile) 1 else 0)
        GLES30.glUniform4fv(locs.detailTileRect, 1, detailRect, 0)
        GLES30.glUniform1i(locs.hasLut, if (hasLut) 1 else 0)
        GLES30.glUniform1i(locs.lutSize, lutSize)
        GLES30.glUniform3fv(locs.lutMin, 1, lutMin, 0)
        GLES30.glUniform3fv(locs.lutMax, 1, lutMax, 0)
        GLES30.glUniform1i(locs.hasGuided, if (hasGuided) 1 else 0)
        GLES30.glUniform1i(locs.hasMaskGuide, if (hasMaskGuide) 1 else 0)
        GLES30.glUniform1fv(locs.maskLowCut, 6, maskLowCut, 0)
        GLES30.glUniform1fv(locs.maskHighCut, 6, maskHighCut, 0)

        GLES30.glUniform1i(locs.inputSpace, snap.inputSpace)
        GLES30.glUniform1i(locs.outputSpace, snap.outputSpace)
        GLES30.glUniform1i(locs.pipelineVersion, snap.pipelineVersion)
        GLES30.glUniform1f(locs.strength, snap.strength)
        GLES30.glUniform1f(locs.exposure, snap.exposure)
        GLES30.glUniform1f(locs.contrast, snap.contrast)
        GLES30.glUniform1f(locs.saturation, snap.saturation)
        GLES30.glUniform1f(locs.vibrance, snap.vibrance)
        GLES30.glUniform1f(locs.colorDensity, snap.colorDensity)
        GLES30.glUniform1f(locs.highlightRolloff, snap.highlightRolloff)
        GLES30.glUniform1f(locs.gamutCompression, snap.gamutCompression)
        GLES30.glUniform1f(locs.highlights, snap.highlights)
        GLES30.glUniform1f(locs.shadows, snap.shadows)

        val applyWb = snap.pipelineVersion == 2 && snap.manualWb && snap.temperature != 0f
        GLES30.glUniform1i(locs.applyWb, if (applyWb) 1 else 0)
        GLES30.glUniformMatrix3fv(locs.wbMatrix, 1, false, snap.wbMatrix, 0)

        GLES30.glUniform1i(locs.hslNeutral, if (snap.hslNeutral) 1 else 0)
        GLES30.glUniform3fv(locs.hslSkin, 1, snap.hslSkin, 0)
        GLES30.glUniform3fv(locs.hslSky, 1, snap.hslSky, 0)
        GLES30.glUniform3fv(locs.hslFoliage, 1, snap.hslFoliage, 0)

        val maskCount = min(8, snap.masks.size)
        GLES30.glUniform1i(locs.maskCount, maskCount)
        GLES30.glUniform1i(locs.overlayMaskIndex, if (allowOverlay) snap.overlayMaskIndex else -1)
        for (i in 0 until maskCount) {
            val m = snap.masks[i]
            GLES30.glUniform4f(locs.maskMeta[i], m.kind.toFloat(), if (m.enabled) 1f else 0f, if (m.inverted) 1f else 0f, m.opacity)
            GLES30.glUniform4f(locs.maskGeo[i], m.x0, m.y0, m.x1, m.y1)
            GLES30.glUniform4f(locs.maskToneA[i], m.feather, m.exposure, m.contrast, m.saturation)
            GLES30.glUniform4f(locs.maskToneB[i], m.highlights, m.shadows, if (m.hasWb) 1f else 0f, 0f)
            GLES30.glUniformMatrix3fv(locs.maskWb[i], 1, false, m.wbMatrix, 0)
        }
    }

    private fun testFboCompleteness(halfFloat: Boolean): Boolean {
        val tex = IntArray(1)
        val fbo = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        if (halfFloat) {
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, 4, 4, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
        } else {
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 4, 4, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[0], 0)
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        val err = GLES30.glGetError()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glDeleteFramebuffers(1, fbo, 0)
        GLES30.glDeleteTextures(1, tex, 0)
        return status == GLES30.GL_FRAMEBUFFER_COMPLETE && err == GLES30.GL_NO_ERROR
    }

    private fun ensureGlowPrograms(): Boolean {
        if (glowInitAttempted) return glowSupported
        glowInitAttempted = true
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {}

        glowUseHalfFloat = testFboCompleteness(true)
        if (!glowUseHalfFloat && !testFboCompleteness(false)) {
            glowSupported = false
            return false
        }

        progGraded = buildProgramFromSources(GpuShaders.OFFSCREEN_VERTEX_SHADER, GpuShaders.GLOW_GRADED_FRAGMENT_SHADER, false)
        progExtract = buildProgramFromSources(GpuShaders.OFFSCREEN_VERTEX_SHADER, GpuShaders.GLOW_EXTRACT_FRAGMENT_SHADER, false)
        progDown = buildProgramFromSources(GpuShaders.OFFSCREEN_VERTEX_SHADER, GpuShaders.PYRAMID_DOWNSAMPLE_FRAGMENT_SHADER, false)
        progUp = buildProgramFromSources(GpuShaders.OFFSCREEN_VERTEX_SHADER, GpuShaders.PYRAMID_UPSAMPLE_FRAGMENT_SHADER, false)
        if (progGraded == 0 || progExtract == 0 || progDown == 0 || progUp == 0) {
            if (progGraded != 0) GLES30.glDeleteProgram(progGraded)
            if (progExtract != 0) GLES30.glDeleteProgram(progExtract)
            if (progDown != 0) GLES30.glDeleteProgram(progDown)
            if (progUp != 0) GLES30.glDeleteProgram(progUp)
            progGraded = 0; progExtract = 0; progDown = 0; progUp = 0
            glowSupported = false
            return false
        }

        gradedColorLocs = ColorUniformLocs(progGraded)
        locGradedHdrEncode = GLES30.glGetUniformLocation(progGraded, "uGlowHdrEncode")

        locExtractSrc = GLES30.glGetUniformLocation(progExtract, "uSrcTex")
        locExtractHdrEncode = GLES30.glGetUniformLocation(progExtract, "uGlowHdrEncode")
        locExtractKind = GLES30.glGetUniformLocation(progExtract, "uExtractKind")
        locExtractDiffType = GLES30.glGetUniformLocation(progExtract, "uDiffusionType")
        locExtractDiffThresh = GLES30.glGetUniformLocation(progExtract, "uDiffusionThresh")

        locDownSrc = GLES30.glGetUniformLocation(progDown, "uSrcTex")
        locDownTexelSize = GLES30.glGetUniformLocation(progDown, "uTexelSize")
        locDownHdrEncode = GLES30.glGetUniformLocation(progDown, "uGlowHdrEncode")

        locUpCurr = GLES30.glGetUniformLocation(progUp, "uCurrTex")
        locUpLow = GLES30.glGetUniformLocation(progUp, "uLowTex")
        locUpLowTexelSize = GLES30.glGetUniformLocation(progUp, "uLowTexelSize")
        locUpSpread = GLES30.glGetUniformLocation(progUp, "uSpreadStride")
        locUpCurrTint = GLES30.glGetUniformLocation(progUp, "uCurrTint")
        locUpLowTint = GLES30.glGetUniformLocation(progUp, "uLowTint")
        locUpHdrEncode = GLES30.glGetUniformLocation(progUp, "uGlowHdrEncode")

        glowSupported = true
        return true
    }

    private fun allocGlowStorage(texId: Int, w: Int, h: Int) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        if (glowUseHalfFloat) {
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, w, h, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
        } else {
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        }
    }

    private fun ensureGlowTargets(targetW: Int, targetH: Int): Boolean {
        if (glowW == targetW && glowH == targetH && fboGradedSmall != 0) return true
        destroyGlowTargetBuffers()
        glowW = targetW
        glowH = targetH
        glowNeedsErrorCheck = true

        val t = IntArray(1)
        val f = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        GLES30.glGenFramebuffers(1, f, 0)
        texGradedSmall = t[0]
        fboGradedSmall = f[0]
        allocGlowStorage(texGradedSmall, targetW, targetH)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboGradedSmall)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texGradedSmall, 0)
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            destroyGlowTargetBuffers()
            return false
        }

        GLES30.glGenTextures(5, pyrTex, 0)
        GLES30.glGenFramebuffers(5, pyrFbo, 0)
        var cw = targetW
        var ch = targetH
        for (lvl in 0 until 5) {
            pyrW[lvl] = cw
            pyrH[lvl] = ch
            allocGlowStorage(pyrTex[lvl], cw, ch)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pyrFbo[lvl])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, pyrTex[lvl], 0)
            if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                destroyGlowTargetBuffers()
                return false
            }
            cw = maxOf(1, (cw + 1) / 2)
            ch = maxOf(1, (ch + 1) / 2)
        }

        for (lvl in 1..3) {
            GLES30.glGenTextures(1, t, 0)
            GLES30.glGenFramebuffers(1, f, 0)
            accTex[lvl] = t[0]
            accFbo[lvl] = f[0]
            allocGlowStorage(accTex[lvl], pyrW[lvl], pyrH[lvl])
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, accFbo[lvl])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, accTex[lvl], 0)
            if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                destroyGlowTargetBuffers()
                return false
            }
        }

        allocGlowStorage(texDiffusion, targetW, targetH)
        GLES30.glGenFramebuffers(1, f, 0)
        fboDiffusion = f[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboDiffusion)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texDiffusion, 0)
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            destroyGlowTargetBuffers()
            return false
        }

        allocGlowStorage(texHalation, targetW, targetH)
        GLES30.glGenFramebuffers(1, f, 0)
        fboHalation = f[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboHalation)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texHalation, 0)
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        val err = GLES30.glGetError()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE || err != GLES30.GL_NO_ERROR) {
            destroyGlowTargetBuffers()
            return false
        }
        return true
    }

    private fun runPyramidForEffect(
        extractKind: Int,
        snap: GpuUniformSnapshot,
        levels: Int,
        spreadStride: Float,
        tintR: FloatArray,
        tintG: FloatArray,
        tintB: FloatArray,
        finalFbo: Int,
        hdrFlag: Int
    ) {
        GLES30.glUseProgram(progExtract)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pyrFbo[0])
        GLES30.glViewport(0, 0, pyrW[0], pyrH[0])
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGradedSmall)
        GLES30.glUniform1i(locExtractSrc, 0)
        GLES30.glUniform1i(locExtractHdrEncode, hdrFlag)
        GLES30.glUniform1i(locExtractKind, extractKind)
        GLES30.glUniform1i(locExtractDiffType, snap.diffusionType)
        GLES30.glUniform1f(locExtractDiffThresh, snap.diffusionThreshold)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glUseProgram(progDown)
        for (lvl in 1 until levels) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pyrFbo[lvl])
            GLES30.glViewport(0, 0, pyrW[lvl], pyrH[lvl])
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, pyrTex[lvl - 1])
            GLES30.glUniform1i(locDownSrc, 0)
            GLES30.glUniform2f(locDownTexelSize, 1f / pyrW[lvl - 1].toFloat(), 1f / pyrH[lvl - 1].toFloat())
            GLES30.glUniform1i(locDownHdrEncode, hdrFlag)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        GLES30.glUseProgram(progUp)
        val top = levels - 1
        for (lvl in (top - 1) downTo 0) {
            val dstFbo = if (lvl == 0) finalFbo else accFbo[lvl]
            val lowTex = if (lvl == top - 1) pyrTex[top] else accTex[lvl + 1]
            val lowW = pyrW[lvl + 1]
            val lowH = pyrH[lvl + 1]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dstFbo)
            GLES30.glViewport(0, 0, pyrW[lvl], pyrH[lvl])
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, pyrTex[lvl])
            GLES30.glUniform1i(locUpCurr, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lowTex)
            GLES30.glUniform1i(locUpLow, 1)
            GLES30.glUniform2f(locUpLowTexelSize, 1f / lowW.toFloat(), 1f / lowH.toFloat())
            GLES30.glUniform1f(locUpSpread, spreadStride)
            GLES30.glUniform3f(locUpCurrTint, tintR[lvl], tintG[lvl], tintB[lvl])
            if (lvl == top - 1) {
                GLES30.glUniform3f(locUpLowTint, tintR[top], tintG[top], tintB[top])
            } else {
                GLES30.glUniform3f(locUpLowTint, 1f, 1f, 1f)
            }
            GLES30.glUniform1i(locUpHdrEncode, hdrFlag)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
    }

    private fun renderGlowPyramid(snap: GpuUniformSnapshot, gKey: GpuGlowKey): Boolean {
        if (!ensureGlowPrograms()) return false
        val srcW = if (baseWidth > 0) baseWidth else 512
        val srcH = if (baseHeight > 0) baseHeight else 512
        val maxDim = maxOf(srcW, srcH)
        val scale = if (maxDim > 512) 512f / maxDim.toFloat() else 1f
        val gw = maxOf(8, Math.round(srcW * scale))
        val gh = maxOf(8, Math.round(srcH * scale))
        if (!ensureGlowTargets(gw, gh)) return false

        val hdrFlag = if (glowUseHalfFloat) 0 else 1
        val locs = gradedColorLocs ?: return false
        val prevKey = lastGlowKey
        val needGraded = gKey.gradedKey != lastGradedSmallKey
        val needDiff = snap.hasDiffusion() && (
            prevKey == null ||
                !prevKey.hasDiffusion ||
                prevKey.gradedKey != gKey.gradedKey ||
                prevKey.diffusionType != gKey.diffusionType ||
                prevKey.diffusionRadius != gKey.diffusionRadius ||
                prevKey.diffusionThreshold != gKey.diffusionThreshold ||
                prevKey.diffusionWarmth != gKey.diffusionWarmth
            )
        val needHal = snap.hasHalation() && (
            prevKey == null ||
                !prevKey.hasHalation ||
                prevKey.gradedKey != gKey.gradedKey ||
                prevKey.halationRadius != gKey.halationRadius
            )

        if (glowNeedsErrorCheck) {
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {}
        }

        GLES30.glBindVertexArray(vao)
        try {
            if (needGraded) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboGradedSmall)
                GLES30.glViewport(0, 0, gw, gh)
                GLES30.glUseProgram(progGraded)
                bindColorUniforms(locs, snap, allowDetail = false, allowOverlay = false, allowBaseBox2x2 = true)
                GLES30.glUniform1i(locGradedHdrEncode, hdrFlag)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                lastGradedSmallKey = gKey.gradedKey
            }

            if (needDiff) {
                val t = ((snap.diffusionRadius - 0.2f) / 1.3f).coerceIn(0f, 1f)
                val w = FloatArray(5)
                if (snap.diffusionType == 2) {
                    val tight = floatArrayOf(0.14f, 0.26f, 0.28f, 0.20f, 0.12f)
                    val wide = floatArrayOf(0.04f, 0.12f, 0.24f, 0.30f, 0.30f)
                    for (i in 0..4) w[i] = tight[i] + (wide[i] - tight[i]) * t
                } else {
                    val tight = floatArrayOf(0.22f, 0.32f, 0.26f, 0.14f, 0.06f)
                    val wide = floatArrayOf(0.06f, 0.18f, 0.30f, 0.26f, 0.20f)
                    for (i in 0..4) w[i] = tight[i] + (wide[i] - tight[i]) * t
                }
                val isWarm = snap.diffusionType == 3
                val warmR = if (isWarm) 1f + 0.14f * snap.diffusionWarmth else 1f
                val warmG = if (isWarm) 1f - 0.06f * snap.diffusionWarmth else 1f
                val warmB = if (isWarm) 1f - 0.30f * snap.diffusionWarmth else 1f
                val tr = FloatArray(5) { lvl -> w[lvl] * (if (lvl >= 2) warmR else 1f + (warmR - 1f) * 0.4f) }
                val tg = FloatArray(5) { lvl -> w[lvl] * (if (lvl >= 2) warmG else 1f + (warmG - 1f) * 0.4f) }
                val tb = FloatArray(5) { lvl -> w[lvl] * (if (lvl >= 2) warmB else 1f + (warmB - 1f) * 0.4f) }
                val spread = 1f + 0.45f * (snap.diffusionRadius - 0.75f)
                runPyramidForEffect(0, snap, 5, spread, tr, tg, tb, fboDiffusion, hdrFlag)
            }

            if (needHal) {
                val ht = ((snap.halationRadius - 0.2f) / 1.3f).coerceIn(0f, 1f)
                val hSpread = 1f + 0.45f * (snap.halationRadius - 0.65f)
                val wLvl = floatArrayOf(0.12f * (1f - 0.4f * ht), 0.48f, 0.35f + 0.12f * ht, 0.15f + 0.20f * ht)
                val colR = floatArrayOf(1.00f, 1.00f, 0.94f, 0.82f)
                val colG = floatArrayOf(0.34f, 0.24f, 0.10f, 0.04f)
                val colB = floatArrayOf(0.07f, 0.04f, 0.015f, 0.005f)
                val tr = FloatArray(4) { lvl -> wLvl[lvl] * colR[lvl] }
                val tg = FloatArray(4) { lvl -> wLvl[lvl] * colG[lvl] }
                val tb = FloatArray(4) { lvl -> wLvl[lvl] * colB[lvl] }
                runPyramidForEffect(1, snap, 4, hSpread, tr, tg, tb, fboHalation, hdrFlag)
            }
        } finally {
            GLES30.glBindVertexArray(0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        }
        if (glowNeedsErrorCheck) {
            glowNeedsErrorCheck = false
            if (GLES30.glGetError() != GLES30.GL_NO_ERROR) {
                destroyGlowTargetBuffers()
                return false
            }
        }
        mainNeedsGlowErrorCheck = true
        return true
    }

    private fun destroyGlowTargetBuffers() {
        val fbos = buildList {
            if (fboGradedSmall != 0) add(fboGradedSmall)
            if (fboDiffusion != 0) add(fboDiffusion)
            if (fboHalation != 0) add(fboHalation)
            pyrFbo.filter { it != 0 }.forEach { add(it) }
            accFbo.filter { it != 0 }.forEach { add(it) }
        }.toIntArray()
        if (fbos.isNotEmpty()) GLES30.glDeleteFramebuffers(fbos.size, fbos, 0)

        val texs = buildList {
            if (texGradedSmall != 0) add(texGradedSmall)
            pyrTex.filter { it != 0 }.forEach { add(it) }
            accTex.filter { it != 0 }.forEach { add(it) }
        }.toIntArray()
        if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)

        fboGradedSmall = 0; texGradedSmall = 0
        fboDiffusion = 0; fboHalation = 0
        pyrFbo.fill(0); pyrTex.fill(0)
        accFbo.fill(0); accTex.fill(0)
        glowW = 0; glowH = 0
        invalidateGlowCache()
    }

    private fun uploadTex2D(texId: Int, width: Int, height: Int, isHalfFloat: Boolean, bytes: ByteArray): Boolean {
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        val buf = ensureScratch(bytes.size)
        buf.put(bytes)
        buf.flip()
        if (isHalfFloat) {
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, width, height, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, buf)
        } else {
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        }
        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) {
            triggerFallback("GPU 纹理上传失败 (0x${err.toString(16)})")
            return false
        }
        return true
    }

    private fun uploadTex3D(p: LutPayload): Boolean {
        lutSize = p.size
        if (p.bounds.size >= 6) {
            lutMin[0] = p.bounds[0]; lutMin[1] = p.bounds[1]; lutMin[2] = p.bounds[2]
            lutMax[0] = p.bounds[3]; lutMax[1] = p.bounds[4]; lutMax[2] = p.bounds[5]
        }
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, texLut)
        val fb: FloatBuffer = ensureScratch(p.rgba.size * 4).asFloatBuffer().apply {
            put(p.rgba)
            flip()
        }
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA32F,
            p.size, p.size, p.size, 0,
            GLES30.GL_RGBA, GLES30.GL_FLOAT, fb
        )
        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) {
            triggerFallback("GPU 3D LUT 上传失败 (0x${err.toString(16)})")
            return false
        }
        return true
    }

    private fun uploadTex2DArray(p: MaskPayload): Boolean {
        System.arraycopy(p.lowCut, 0, maskLowCut, 0, min(6, p.lowCut.size))
        System.arraycopy(p.highCut, 0, maskHighCut, 0, min(6, p.highCut.size))
        val layerBytes = p.width * p.height * 8
        val depth = if (layerBytes > 0 && p.bytes.size >= layerBytes * 12) 12 else 6
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, texMaskGuide)
        val buf = ensureScratch(p.bytes.size)
        buf.put(p.bytes)
        buf.flip()
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_2D_ARRAY, 0, GLES30.GL_RGBA16F,
            p.width, p.height, depth, 0,
            GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, buf
        )
        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) {
            triggerFallback("GPU 蒙版引导场上传失败 (0x${err.toString(16)})")
            return false
        }
        return true
    }

    private fun drawFrame() {
        if (!ensureGlReady()) return
        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return

        val snap = latestSnapshot
        if (snap == null || !GpuPreviewLifecycle.canDrawFrame(true, hasBase, hasLut, snap.strength)) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            return
        }

        val wantsGlow = snap.hasGlowPass()
        if (wantsGlow) {
            val gKey = snap.glowCacheKey(baseVersion, lutVersion, guidedVersion, maskVersion)
            if (gKey != lastGlowKey) {
                if (!renderGlowPyramid(snap, gKey)) {
                    triggerFallback("GPU 柔光金字塔初始化失败，已自动切换至 CPU 预览")
                    return
                }
                lastGlowKey = gKey
            }
        }

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        val locs = mainColorLocs ?: return
        GLES30.glUseProgram(program)
        bindColorUniforms(locs, snap, allowDetail = true, allowOverlay = true)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE5)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texDiffusion)
        GLES30.glUniform1i(locDiffusionTex, 5)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE6)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texHalation)
        GLES30.glUniform1i(locHalationTex, 6)

        GLES30.glUniform1i(locHasDiffusion, if (snap.hasDiffusion()) 1 else 0)
        GLES30.glUniform1i(locHasHalation, if (snap.hasHalation()) 1 else 0)
        GLES30.glUniform1i(locMainGlowHdrEncode, if (glowSupported && !glowUseHalfFloat) 1 else 0)
        GLES30.glUniform1i(locDiffusionType, snap.diffusionType)
        GLES30.glUniform1f(locDiffusionStrength, snap.diffusionStrength)
        GLES30.glUniform1f(locHalationStrength, snap.halationStrength)

        GLES30.glUniform1f(locGrainAmount, if (snap.pipelineVersion == 2) snap.grainAmount else 0f)
        GLES30.glUniform1f(locGrainSize, snap.grainSize)
        GLES30.glUniform1f(locGrainRoughness, snap.grainRoughness)
        GLES30.glUniform1f(locGrainColor, snap.grainColor)

        GLES30.glUniform1i(locShowOriginal, if (snap.showOriginal) 1 else 0)
        GLES30.glUniform1i(locSplitEnabled, if (snap.splitEnabled) 1 else 0)
        GLES30.glUniform1f(locSplitFraction, snap.splitFraction)

        val vw = if (snap.viewWidth > 0f) snap.viewWidth else surfaceWidth.toFloat()
        val vh = if (snap.viewHeight > 0f) snap.viewHeight else surfaceHeight.toFloat()
        val iw = when {
            snap.imageWidth > 0f -> snap.imageWidth
            baseWidth > 0 -> baseWidth.toFloat()
            else -> vw
        }
        val ih = when {
            snap.imageHeight > 0f -> snap.imageHeight
            baseHeight > 0 -> baseHeight.toFloat()
            else -> vh
        }
        GLES30.glUniform1f(locImageAspect, iw / maxOf(1f, ih))
        val fit = min(vw / iw, vh / ih)
        val halfW = (iw * fit * snap.zoomScale * 0.5f) / vw
        val halfH = (ih * fit * snap.zoomScale * 0.5f) / vh
        val shiftX = snap.zoomOffsetX / vw
        val shiftY = snap.zoomOffsetY / vh
        GLES30.glUniform4f(locViewportMap, halfW, halfH, shiftX, shiftY)

        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)

        if (!lastReportedFrameDrawn || mainNeedsGlowErrorCheck) {
            val drawErr = GLES30.glGetError()
            if (drawErr != GLES30.GL_NO_ERROR) {
                triggerFallback("GPU 帧绘制失败 (0x${drawErr.toString(16)})")
                return
            }
            mainNeedsGlowErrorCheck = false
        }

        val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        if (!swapped) {
            if (EGL14.eglGetError() == EGL14.EGL_CONTEXT_LOST) {
                triggerFallback("GPU 上下文丢失，已自动切换至 CPU 预览")
            }
            return
        }
        reportFrameDrawn(true)
    }

    private fun triggerFallback(reason: String) {
        if (failed) return
        failed = true
        reportFrameDrawn(false)
        destroyAllGl()
        onReadyChanged(false)
        onFallbackToCpu(reason)
    }

    private fun destroyWindowSurface() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(eglDisplay, eglSurface)
            eglSurface = EGL14.EGL_NO_SURFACE
        }
    }

    private fun destroyAllGl() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT) {
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            }
            destroyGlowTargetBuffers()
            val texs = intArrayOf(texBase, texDetailTile, texLut, texGuided, texMaskGuide, texDiffusion, texHalation).filter { it != 0 }.toIntArray()
            if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)
            texBase = 0; texDetailTile = 0; texLut = 0; texGuided = 0; texMaskGuide = 0; texDiffusion = 0; texHalation = 0
            if (vbo != 0) { GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0); vbo = 0 }
            if (vao != 0) { GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0); vao = 0 }
            for (p in intArrayOf(program, progGraded, progExtract, progDown, progUp)) {
                if (p != 0) GLES30.glDeleteProgram(p)
            }
            program = 0; progGraded = 0; progExtract = 0; progDown = 0; progUp = 0
            mainColorLocs = null; gradedColorLocs = null
            glowInitAttempted = false; glowSupported = false
            destroyWindowSurface()
            EGL14.eglDestroyContext(eglDisplay, eglContext)
            eglContext = EGL14.EGL_NO_CONTEXT
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
        hasBase = false; baseWidth = 0; baseHeight = 0
        hasDetailTile = false; hasLut = false; hasGuided = false; hasMaskGuide = false
        uploadScratch = null
    }
}
