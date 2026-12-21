package studio.sonylut.android

import android.graphics.SurfaceTexture
import android.opengl.EGL14.*
import android.opengl.EGLExt
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import android.view.Surface
import studio.sonylut.android.gpu.GpuShaders
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class VideoCube(val asset: SavedAsset) {
    private val data = NativeCore.extractGpuLut(asset.file.path)
    val size = (data[0] as IntArray).first()
    val limits = data[1] as FloatArray
    val pixels = data[2] as FloatArray
    init {
        require(size >= 2 && pixels.size == size * size * size * 4 && limits.size == 6) {
            "需要有效的 3D CUBE 文件"
        }
    }
}

// Both MediaPlayer and MediaCodec render to the same OES pipeline, each on its own EGL thread.
internal class VideoGl : Closeable {
    private val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private var context = EGL_NO_CONTEXT
    private var window = EGL_NO_SURFACE
    private var program = 0
    private val textures = IntArray(2)
    private val matrix = FloatArray(16)
    private var hasFrame = false
    private var loaded: VideoCube? = null
    lateinit var input: SurfaceTexture
        private set
    lateinit var surface: Surface
        private set

    fun connect(target: Surface, recording: Boolean) {
        check(eglInitialize(display, null, 0, null, 0))
        val options = intArrayOf(EGL_RENDERABLE_TYPE, 0x40, EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8,
            if (recording) 0x3142 else EGL_NONE, EGL_TRUE, EGL_NONE)
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        check(eglChooseConfig(display, options, 0, configs, 0, 1, IntArray(1), 0) && configs[0] != null) {
            "此设备不支持 OpenGL ES 3 视频处理"
        }
        context = eglCreateContext(display, configs[0], EGL_NO_CONTEXT,
            intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE), 0)
        window = eglCreateWindowSurface(display, configs[0], target, intArrayOf(EGL_NONE), 0)
        check(window != EGL_NO_SURFACE && eglMakeCurrent(display, window, window, context)) {
            "无法初始化视频画面"
        }
        program = glCreateProgram()
        for ((kind, source) in listOf(GL_VERTEX_SHADER to VERTEX, GL_FRAGMENT_SHADER to FRAGMENT)) {
            val shader = glCreateShader(kind)
            glShaderSource(shader, source)
            glCompileShader(shader)
            val ok = IntArray(1)
            glGetShaderiv(shader, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] == GL_TRUE) { "视频着色器编译失败 " + glGetShaderInfoLog(shader) }
            glAttachShader(program, shader)
            glDeleteShader(shader)
        }
        glLinkProgram(program)
        val ok = IntArray(1)
        glGetProgramiv(program, GL_LINK_STATUS, ok, 0)
        check(ok[0] == GL_TRUE) { glGetProgramInfoLog(program) }
        glUseProgram(program)
        glGenTextures(2, textures, 0)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_EXTERNAL_OES, textures[0])
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        input = SurfaceTexture(textures[0])
        surface = Surface(input)
        glUniform1i(loc("videoFrame"), 0)
        glUniform1i(loc("uLutTex"), 1)
        glActiveTexture(GL_TEXTURE1)
        glBindTexture(GL_TEXTURE_3D, textures[1])
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA16F, 1, 1, 1, 0, GL_RGBA, GL_FLOAT, null)
        glActiveTexture(GL_TEXTURE0)
    }

    private fun loc(name: String) = glGetUniformLocation(program, name)

    fun draw(
        width: Int,
        height: Int,
        cube: VideoCube?,
        grading: EffectiveVideoGrading,
        fresh: Boolean,
        ptsUs: Long? = null
    ) {
        if (fresh) {
            input.updateTexImage()
            input.getTransformMatrix(matrix)
            hasFrame = true
        }
        if (!hasFrame || width < 1 || height < 1) return
        if (cube != null && loaded !== cube) {
            val size = cube.size
            val buffer = ByteBuffer.allocateDirect(cube.pixels.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            buffer.put(cube.pixels).rewind()
            glActiveTexture(GL_TEXTURE1)
            glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA16F, size, size, size, 0, GL_RGBA, GL_FLOAT, buffer)
            glActiveTexture(GL_TEXTURE0)
            glUniform1i(loc("uLutSize"), size)
            glUniform3fv(loc("uLutMin"), 1, cube.limits, 0)
            glUniform3fv(loc("uLutMax"), 1, cube.limits, 3)
            loaded = cube
        }
        glViewport(0, 0, width, height)
        glUniformMatrix4fv(loc("transform"), 1, false, matrix, 0)
        glUniform1i(loc("uShowOriginal"), if (grading.showOriginal) 1 else 0)
        glUniform1i(loc("uInputSpace"), grading.inputSpace)
        glUniform1i(loc("uHasLut"), if (cube == null || grading.strength <= 0f) 0 else 1)
        glUniform1f(loc("amount"), grading.strength.coerceIn(0f, 1f))
        glUniform1f(loc("uExposure"), grading.exposure.coerceIn(-4f, 4f))
        glUniform1f(loc("uContrast"), grading.contrast.coerceIn(0.5f, 1.5f))
        glUniform1f(loc("uHighlights"), grading.highlights.coerceIn(-1f, 1f))
        glUniform1f(loc("uShadows"), grading.shadows.coerceIn(-1f, 1f))
        glUniform1f(loc("uSaturation"), grading.saturation.coerceIn(0f, 2f))
        glUniform1f(loc("uVibrance"), grading.vibrance.coerceIn(-1f, 1f))
        glUniform1i(loc("uApplyWb"), if (grading.applyWb) 1 else 0)
        glUniformMatrix3fv(loc("uWbMatrix"), 1, false, grading.wbMatrix, 0)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        check(glGetError() == GL_NO_ERROR) { "显卡无法处理该视频或 LUT" }
        if (ptsUs != null) check(EGLExt.eglPresentationTimeANDROID(display, window, ptsUs * 1000L))
        check(eglSwapBuffers(display, window)) { "视频画面写入失败" }
    }

    override fun close() {
        if (::surface.isInitialized) surface.release()
        if (::input.isInitialized) input.release()
        if (display != EGL_NO_DISPLAY) {
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
            if (window != EGL_NO_SURFACE) eglDestroySurface(display, window)
            if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
            eglReleaseThread()
            eglTerminate(display)
        }
    }

    companion object {
        private const val VERTEX = """#version 300 es
uniform mat4 transform;
out vec2 uv;
void main() {
    vec2 xy = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    gl_Position = vec4(xy * 2.0 - 1.0, 0., 1.);
    uv = (transform * vec4(xy, 0., 1.)).xy;
}
"""
        internal const val FRAGMENT = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
precision highp int;
uniform highp samplerExternalOES videoFrame;
uniform highp sampler3D uLutTex;
uniform int uLutSize, uHasLut;
uniform vec3 uLutMin, uLutMax;
uniform float amount;
uniform int uShowOriginal;
uniform int uInputSpace;
uniform float uExposure;
uniform float uContrast;
uniform float uHighlights;
uniform float uShadows;
uniform float uSaturation;
uniform float uVibrance;
uniform int uApplyWb;
uniform mat3 uWbMatrix;
in vec2 uv;
out vec4 color;
""" + GpuShaders.VIDEO_COLOR_GLSL + """
void main() {
    vec3 base = texture(videoFrame, uv).rgb;
    if (uShowOriginal != 0) {
        color = vec4(base, 1.0);
        return;
    }
    vec3 work = base;
    bool preGrade = (uApplyWb != 0) || (abs(uExposure) > 1e-6);
    if (preGrade) {
        vec3 xyz = decodeSpace(base, uInputSpace);
        if (uApplyWb != 0) xyz = uWbMatrix * xyz;
        if (abs(uExposure) > 1e-6) xyz *= exp2(clamp(uExposure, -4.0, 4.0));
        if (uInputSpace != 0) {
            xyz = compressGamutLinear(xyz, uInputSpace, 0.5);
            work = encodeSpace(xyz, uInputSpace);
        } else {
            vec3 lin = xyzToSrgbLinear(xyz);
            if (uExposure > 0.0) {
                lin = applyHighlightRolloff(lin, clamp(uExposure * 0.22, 0.0, 0.40));
            }
            work = vec3(linearToSrgbScalar(lin.r), linearToSrgbScalar(lin.g), linearToSrgbScalar(lin.b));
        }
    }
    vec3 clampedWork = clamp(work, 0.0, 1.0);
    vec3 graded = clampedWork;
    if (uHasLut != 0 && amount > 1e-6) {
        vec3 lutOut = clamp(applyCube3D(clampedWork), 0.0, 1.0);
        graded = mix(clampedWork, lutOut, clamp(amount, 0.0, 1.0));
    }
    if (abs(uHighlights) > 1e-6 || abs(uShadows) > 1e-6) {
        float baseLuma = clamp(0.2126 * graded.r + 0.7152 * graded.g + 0.0722 * graded.b, 0.0, 1.0);
        graded = applyLocalHighlightsShadows(graded, baseLuma, uHighlights, uShadows);
    }
    if (abs(uContrast - 1.0) > 1e-6 || abs(uSaturation - 1.0) > 1e-6 || abs(uVibrance) > 1e-6) {
        graded = adjustToneV2(graded, uContrast, uSaturation, uVibrance, 0.0);
    }
    color = vec4(clamp(graded, 0.0, 1.0), 1.0);
}
"""
    }
}
