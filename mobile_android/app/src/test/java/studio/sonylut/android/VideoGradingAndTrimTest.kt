package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class VideoGradingAndTrimTest {

    @Test
    fun allBrandLogSpacesRoundTripAccurately() {
        val spaces = listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9)
        val linearSamples = listOf(0.0f, 0.005f, 0.018f, 0.18f, 0.5f, 0.9f)
        for (space in spaces) {
            for (lin in linearSamples) {
                val enc = VideoColorReference.encodeChannel(lin, space)
                val dec = VideoColorReference.decodeChannel(enc, space)
                assertTrue(
                    "Space $space linear $lin -> enc=$enc -> dec=$dec (diff=${abs(dec - lin)})",
                    abs(dec - lin) < 1e-4f
                )
            }
        }
    }

    @Test
    fun neutralGradingIsExactIdentityAndShowOriginalBypassesAll() {
        val neutral = VideoGradingParams().effective()
        val colors = listOf(
            floatArrayOf(0f, 0f, 0f),
            floatArrayOf(0.18f, 0.18f, 0.18f),
            floatArrayOf(0.85f, 0.42f, 0.21f),
            floatArrayOf(1f, 1f, 1f)
        )
        for (c in colors) {
            val out = VideoColorReference.evalPixel(c, neutral, lut = null)
            assertArrayEquals(c, out, 1e-6f)
        }

        val heavy = VideoGradingParams(
            inputSpace = 1,
            strength = 1f,
            exposure = 1.5f,
            contrast = 1.35f,
            highlights = -0.6f,
            shadows = 0.6f,
            saturation = 1.6f,
            vibrance = 0.5f,
            temperature = 4200f,
            tint = 25f
        )
        val origEff = heavy.effective(showOriginal = true)
        val swapLut: (FloatArray) -> FloatArray = { rgb -> floatArrayOf(rgb[2], rgb[1], rgb[0]) }
        val sample = floatArrayOf(0.7f, 0.3f, 0.2f)
        val bypassOut = VideoColorReference.evalPixel(sample, origEff, lut = swapLut)
        assertArrayEquals(sample, bypassOut, 1e-6f)
    }

    @Test
    fun eyeHideRestoresNeutralValuePerParameter() {
        val base = VideoGradingParams(
            inputSpace = 0,
            strength = 0.8f,
            exposure = 1.2f,
            contrast = 1.3f,
            highlights = -0.5f,
            shadows = 0.5f,
            saturation = 1.5f,
            vibrance = 0.4f,
            temperature = 8000f,
            tint = -30f
        )
        val allKeys = setOf(
            VideoParamKeys.STRENGTH,
            VideoParamKeys.EXPOSURE,
            VideoParamKeys.CONTRAST,
            VideoParamKeys.HIGHLIGHTS,
            VideoParamKeys.SHADOWS,
            VideoParamKeys.SATURATION,
            VideoParamKeys.VIBRANCE,
            VideoParamKeys.TEMPERATURE,
            VideoParamKeys.TINT
        )
        val allHidden = base.copy(hiddenParams = allKeys).effective()
        assertEquals(0f, allHidden.strength, 1e-6f)
        assertEquals(0f, allHidden.exposure, 1e-6f)
        assertEquals(1f, allHidden.contrast, 1e-6f)
        assertEquals(0f, allHidden.highlights, 1e-6f)
        assertEquals(0f, allHidden.shadows, 1e-6f)
        assertEquals(1f, allHidden.saturation, 1e-6f)
        assertEquals(0f, allHidden.vibrance, 1e-6f)
        assertFalse(allHidden.applyWb)

        val px = floatArrayOf(0.55f, 0.40f, 0.28f)
        val swapLut: (FloatArray) -> FloatArray = { rgb -> floatArrayOf(rgb[2], rgb[1], rgb[0]) }
        assertArrayEquals(px, VideoColorReference.evalPixel(px, allHidden, swapLut), 1e-6f)
    }

    @Test
    fun exposureContrastHighlightsShadowsWbBehaveMonotonicallyAcrossLogSpaces() {
        val midGray = floatArrayOf(0.45f, 0.45f, 0.45f)
        for (space in ColorSpaces.VALID_INPUT_IDS) {
            val dark = VideoColorReference.evalPixel(
                midGray, VideoGradingParams(inputSpace = space, exposure = -1.0f).effective()
            )
            val neutral = VideoColorReference.evalPixel(
                midGray, VideoGradingParams(inputSpace = space, exposure = 0.0f).effective()
            )
            val bright = VideoColorReference.evalPixel(
                midGray, VideoGradingParams(inputSpace = space, exposure = 1.0f).effective()
            )
            assertTrue("Space $space exposure -1 < 0", dark[1] < neutral[1])
            assertTrue("Space $space exposure +1 > 0", bright[1] > neutral[1])
        }

        // Highlights reduce bright pixels; shadows lift dark pixels
        val hiPx = floatArrayOf(0.85f, 0.85f, 0.85f)
        val hiDown = VideoColorReference.evalPixel(hiPx, VideoGradingParams(highlights = -0.8f).effective())
        assertTrue(hiDown[0] < hiPx[0] - 0.03f)

        val shPx = floatArrayOf(0.16f, 0.16f, 0.16f)
        val shUp = VideoColorReference.evalPixel(shPx, VideoGradingParams(shadows = 0.8f).effective())
        assertTrue(shUp[0] > shPx[0] + 0.03f)

        // Contrast expands separation between shadow and highlight
        val cHi = VideoColorReference.evalPixel(floatArrayOf(0.75f, 0.75f, 0.75f), VideoGradingParams(contrast = 1.35f).effective())
        val cLo = VideoColorReference.evalPixel(floatArrayOf(0.25f, 0.25f, 0.25f), VideoGradingParams(contrast = 1.35f).effective())
        assertTrue(cHi[0] > 0.75f && cLo[0] < 0.25f)

        // Zero saturation produces neutral grayscale
        val satZero = VideoColorReference.evalPixel(floatArrayOf(0.8f, 0.3f, 0.2f), VideoGradingParams(saturation = 0f).effective())
        assertEquals(satZero[0], satZero[1], 1e-5f)
        assertEquals(satZero[1], satZero[2], 1e-5f)
    }

    @Test
    fun slimVideoShaderContainsRequiredUniformsAndExcludesPhotoBloat() {
        val frag = VideoGl.FRAGMENT
        val required = listOf(
            "uInputSpace", "uExposure", "uContrast", "uHighlights", "uShadows",
            "uSaturation", "uVibrance", "uApplyWb", "uWbMatrix", "uShowOriginal",
            "applyCube3D", "decodeSpace", "encodeSpace", "applyLocalHighlightsShadows", "adjustToneV2"
        )
        for (symbol in required) {
            assertTrue("Video shader missing $symbol", frag.contains(symbol))
        }
        val forbidden = listOf("uMaskGuideTex", "uGuidedTex", "uDetailTileTex", "applyFilmGrain")
        for (symbol in forbidden) {
            assertFalse("Video shader must not include photo-only $symbol", frag.contains(symbol))
        }
    }

    @Test
    fun trimRangeValidatesClampsAndComputesRebasedProgress() {
        val full = VideoTrimRange.full(10_000_000L)
        assertEquals(0L, full.startMs)
        assertEquals(10_000L, full.endMs)
        assertFalse(full.isTrimmed)

        val trimmed = VideoTrimRange.normalized(2_000L, 6_000L, 10_000_000L)
        assertTrue(trimmed.isTrimmed)
        assertEquals(2_000_000L, trimmed.startUs)
        assertEquals(6_000_000L, trimmed.endUs)
        assertEquals(4_000_000L, trimmed.trimmedDurationUs)
        assertEquals(0, trimmed.progress(0L))
        assertEquals(50, trimmed.progress(2_000_000L))
        assertEquals(99, trimmed.progress(4_000_000L))

        // Minimum span enforced when start/end collide
        val tight = VideoTrimRange.normalized(5_000L, 5_050L, 10_000_000L)
        assertTrue(tight.trimmedDurationMs >= VideoTrimRange.MIN_SPAN_MS)
    }
}
