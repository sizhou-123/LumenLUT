package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test
import studio.sonylut.android.gpu.ColorMath
import studio.sonylut.android.gpu.GpuPreviewLifecycle
import studio.sonylut.android.gpu.GpuShaders
import studio.sonylut.android.gpu.GpuUniformSnapshot
import kotlin.math.abs

class PhaseCGpuAndTileTest {

    private fun applyColMajorMat3(m: FloatArray, v: DoubleArray): DoubleArray = doubleArrayOf(
        m[0] * v[0] + m[3] * v[1] + m[6] * v[2],
        m[1] * v[0] + m[4] * v[1] + m[7] * v[2],
        m[2] * v[0] + m[5] * v[1] + m[8] * v[2]
    )

    @Test fun bradfordMatrixMatchesIdentityAndDirectionalShifts() {
        val id = ColorMath.bradfordAdaptation(ColorMath.jpegRefWhite, ColorMath.jpegRefWhite)
        assertArrayEquals(ColorMath.identityMatrix3, id, 1e-6f)

        val warm = ColorMath.bradfordAdaptation(ColorMath.whitePointForTemperature(8000.0, 0.0), ColorMath.d65White)
        val cool = ColorMath.bradfordAdaptation(ColorMath.whitePointForTemperature(3000.0, 0.0), ColorMath.d65White)
        val warmOut = applyColMajorMat3(warm, ColorMath.d65White)
        val coolOut = applyColMajorMat3(cool, ColorMath.d65White)
        assertTrue(warmOut[0] > warmOut[2])
        assertTrue(coolOut[2] > coolOut[0])

        val wp3999 = ColorMath.whitePointForTemperature(3999.5, 50.0)
        val wp4000 = ColorMath.whitePointForTemperature(4000.0, 50.0)
        val wp4001 = ColorMath.whitePointForTemperature(4000.5, 50.0)
        for (i in 0 until 3) {
            assertTrue(abs(wp4000[i] - wp3999[i]) < 0.01)
            assertTrue(abs(wp4001[i] - wp4000[i]) < 0.01)
        }
    }

    @Test fun viewportTileCalculatorTriggersOnlyWhenZoomedOnHighRes() {
        val bounds = PreviewBounds(1000f, 800f, 1600f, 1066f)
        // Unzoomed -> null
        assertNull(
            ViewportTileCalculator.calculateVisibleCrop(
                bounds, PreviewTransform(1.0f, 0f, 0f),
                fullWidth = 7040, fullHeight = 4688, previewWidth = 1600, previewHeight = 1066
            )
        )
        // Zoomed >= 1.75x but source is not higher-res than preview -> null
        assertNull(
            ViewportTileCalculator.calculateVisibleCrop(
                bounds, PreviewTransform(3.0f, 0f, 0f),
                fullWidth = 1600, fullHeight = 1066, previewWidth = 1600, previewHeight = 1066
            )
        )
        // Zoomed 4x on 33MP photo -> centered bounded crop
        val centered = ViewportTileCalculator.calculateVisibleCrop(
            bounds, PreviewTransform(4.0f, 0f, 0f),
            fullWidth = 7040, fullHeight = 4688, previewWidth = 1600, previewHeight = 1066
        )
        assertNotNull(centered)
        assertTrue(centered!!.crop.u0 in 0.25f..0.45f)
        assertTrue(centered.crop.u1 in 0.55f..0.75f)
        assertTrue(centered.crop.v0 in 0.25f..0.45f)
        assertTrue(centered.crop.v1 in 0.55f..0.75f)
        assertTrue(centered.maxTileEdge <= 1200)

        // Panned to top-left corner -> crop moves near (0, 0)
        val panned = ViewportTileCalculator.calculateVisibleCrop(
            bounds, PreviewTransform(4.0f, 0f, 0f).adjusted(bounds, panX = 2000f, panY = 2000f),
            fullWidth = 7040, fullHeight = 4688, previewWidth = 1600, previewHeight = 1066
        )
        assertNotNull(panned)
        assertEquals(0f, panned!!.crop.u0, 1e-4f)
        assertEquals(0f, panned.crop.v0, 1e-4f)
        assertTrue(panned.crop.u1 < centered.crop.u1)

        // Exact visible viewport should fit cleanly inside the 15%-padded tile crop
        val exact = ViewportTileCalculator.calculateVisibleViewportExact(bounds, PreviewTransform(4.0f, 0f, 0f))
        assertNotNull(exact)
        assertTrue(centered.crop.contains(exact!!))
        assertFalse(exact.contains(centered.crop))
    }

    @Test fun gpuShadersComplyWithGlslEs300Constraints() {
        val vs = GpuShaders.VERTEX_SHADER
        val fs = GpuShaders.FRAGMENT_SHADER
        assertTrue(vs.startsWith("#version 300 es"))
        assertTrue(fs.startsWith("#version 300 es"))
        assertFalse("GLSL ES 3.00 has no cbrt()", fs.contains("cbrt("))
        assertFalse("GLSL ES 3.00 has no log10()", fs.contains("log10("))
        for (uniform in listOf("uBaseTex", "uDetailTileTex", "uLutTex", "uGuidedTex", "uMaskGuideTex", "uViewportMap")) {
            assertTrue("Missing uniform $uniform", fs.contains(uniform))
        }
    }

    @Test fun gpuUniformSnapshotSanitizesBoundsAndMasks() {
        val masks = (1..10).map { MaskLayerState(kind = MaskKind.AUTO_SKY, id = "m$it", exposure = 99f) }
        val v2Snap = GpuUniformSnapshot.build(
            inputSpace = 1, outputSpace = 2, pipelineVersion = 2, isRaw = true,
            strength = 2.0f, exposure = -1f, contrast = 2f, saturation = -1f,
            vibrance = 3f, colorDensity = -2f, highlightRolloff = 0.5f, gamutCompression = 1f,
            highlights = -0.5f, shadows = 0.6f, manualWb = true, temperature = 6000f, tint = 10f,
            asShotWhite = ColorMath.d65White, memoryHsl = MemoryHslState(),
            masks = masks, selectedMaskId = "m2", showMaskOverlay = true,
            showOriginal = false, splitEnabled = true, splitFraction = 0.45f,
            zoomScale = 3.5f, zoomOffsetX = 20f, zoomOffsetY = -10f,
            viewWidth = 1080f, viewHeight = 900f, imageWidth = 1600f, imageHeight = 1066f
        )
        assertEquals(1f, v2Snap.strength, 0f)
        assertEquals(1.5f, v2Snap.contrast, 0f)
        assertEquals(0f, v2Snap.saturation, 0f)
        assertEquals(1f, v2Snap.vibrance, 0f)
        assertEquals(0f, v2Snap.colorDensity, 0f)
        assertEquals(8, v2Snap.masks.size)
        assertEquals(4f, v2Snap.masks[0].exposure, 0f)
        assertEquals(1, v2Snap.overlayMaskIndex)

        val v1Snap = GpuUniformSnapshot.build(
            inputSpace = 0, outputSpace = 0, pipelineVersion = 1, isRaw = false,
            strength = 1f, exposure = 0f, contrast = 1f, saturation = 1f,
            vibrance = 0.5f, colorDensity = 0.5f, highlightRolloff = 0.5f, gamutCompression = 1f,
            highlights = -0.5f, shadows = 0.5f, manualWb = true, temperature = 7000f, tint = 0f,
            asShotWhite = ColorMath.jpegRefWhite, memoryHsl = MemoryHslState(),
            masks = masks, selectedMaskId = "m1", showMaskOverlay = true,
            showOriginal = false, splitEnabled = false, splitFraction = 0.5f,
            zoomScale = 1f, zoomOffsetX = 0f, zoomOffsetY = 0f,
            viewWidth = 1080f, viewHeight = 900f, imageWidth = 1600f, imageHeight = 1066f
        )
        assertEquals(0, v1Snap.masks.size)
        assertEquals(-1, v1Snap.overlayMaskIndex)
        assertFalse(v1Snap.manualWb)
    }

    @Test fun gpuUniformPushDoesNotDeadlockBeforeFirstFrame() {
        // Before first frame is drawn, gpuPreviewActive is false, yet uniforms MUST be allowed to push.
        assertFalse(GpuPreviewLifecycle.isPreviewActive(shouldUseGpu = true, surfaceReady = true, baseUploaded = true, frameDrawn = false))
        assertTrue(GpuPreviewLifecycle.shouldPushUniforms(shouldUseGpu = true, hasPhoto = true, isRaw = true, inputSpace = 1, outputSpace = 2))

        // Simulate all 6 permutations of (surfaceAvailable, baseUploaded, uniformsPushed).
        val events = listOf("surface", "base", "uniforms")
        val permutations = listOf(
            listOf(0, 1, 2), listOf(0, 2, 1),
            listOf(1, 0, 2), listOf(1, 2, 0),
            listOf(2, 0, 1), listOf(2, 1, 0)
        )
        for (order in permutations) {
            var surfaceReady = false
            var baseUploaded = false
            var hasLut = false
            var hasSnapshot = false
            var frameDrawn = false

            for (step in order) {
                when (events[step]) {
                    "surface" -> surfaceReady = true
                    "base" -> {
                        baseUploaded = true
                        hasLut = true
                    }
                    "uniforms" -> {
                        if (GpuPreviewLifecycle.shouldPushUniforms(true, hasPhoto = true, isRaw = false, inputSpace = 0, outputSpace = 0)) {
                            hasSnapshot = true
                        }
                    }
                }
                if (surfaceReady && GpuPreviewLifecycle.canDrawFrame(hasSnapshot, baseUploaded, hasLut, strength = 1f)) {
                    frameDrawn = true
                }
            }
            assertTrue("Order $order failed to draw first GPU frame", frameDrawn)
            assertTrue(
                "Order $order failed to activate GPU preview",
                GpuPreviewLifecycle.isPreviewActive(true, surfaceReady, baseUploaded, frameDrawn)
            )
        }
    }

    @Test fun gpuLifecycleGuardsInvalidSpaceAndFallback() {
        assertFalse(GpuPreviewLifecycle.shouldPushUniforms(shouldUseGpu = false, hasPhoto = true, isRaw = true, inputSpace = 1, outputSpace = 2))
        assertFalse(GpuPreviewLifecycle.shouldPushUniforms(shouldUseGpu = true, hasPhoto = false, isRaw = true, inputSpace = 1, outputSpace = 2))
        assertFalse(GpuPreviewLifecycle.shouldPushUniforms(shouldUseGpu = true, hasPhoto = true, isRaw = false, inputSpace = 1, outputSpace = 0))
        assertFalse(GpuPreviewLifecycle.shouldPushUniforms(shouldUseGpu = true, hasPhoto = true, isRaw = true, inputSpace = null, outputSpace = 0))
        assertFalse(GpuPreviewLifecycle.shouldPushUniforms(shouldUseGpu = true, hasPhoto = true, isRaw = true, inputSpace = 0, outputSpace = 1))

        assertTrue(GpuPreviewLifecycle.canDrawFrame(hasSnapshot = true, hasBase = true, hasLut = false, strength = 0f))
        assertFalse(GpuPreviewLifecycle.canDrawFrame(hasSnapshot = true, hasBase = true, hasLut = false, strength = 0.5f))

        assertTrue(
            GpuPreviewLifecycle.isLiveForAssets(
                shouldUseGpu = true, surfaceReady = true, baseUploaded = true,
                currentLutPath = "/lut/a.cube", uploadedLutKey = "/lut/a.cube",
                currentBaseKey = "/photo/p.arw|2", uploadedBaseKey = "/photo/p.arw|2"
            )
        )
        assertFalse(
            GpuPreviewLifecycle.isLiveForAssets(
                shouldUseGpu = true, surfaceReady = true, baseUploaded = true,
                currentLutPath = "/lut/b.cube", uploadedLutKey = "/lut/a.cube",
                currentBaseKey = "/photo/p.arw|2", uploadedBaseKey = "/photo/p.arw|2"
            )
        )
        assertFalse(
            GpuPreviewLifecycle.isLiveForAssets(
                shouldUseGpu = true, surfaceReady = false, baseUploaded = true,
                currentLutPath = "/lut/a.cube", uploadedLutKey = "/lut/a.cube",
                currentBaseKey = "/photo/p.arw|2", uploadedBaseKey = "/photo/p.arw|2"
            )
        )
    }
}
