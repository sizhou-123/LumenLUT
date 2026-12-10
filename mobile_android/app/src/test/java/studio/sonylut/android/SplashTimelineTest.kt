package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test

class SplashTimelineTest {
    @Test fun timelineStartsAndEndsCleanlyWithinBounds() {
        val start = SplashTimeline.evaluate(0f)
        assertEquals(0f, start.ringSweep, 1e-4f)
        assertEquals(0f, start.titleAlpha, 1e-4f)
        assertEquals(1f, start.exitAlpha, 1e-4f)

        val mid = SplashTimeline.evaluate(0.55f)
        assertTrue(mid.ringSweep > 350f)
        assertTrue(mid.bladeOpen > 0.5f)
        assertTrue(mid.prismAlpha > 0.8f)
        assertTrue(mid.titleAlpha in 0.05f..0.95f)
        assertEquals(1f, mid.exitAlpha, 1e-4f)

        val wordmarkHold = SplashTimeline.evaluate(0.82f)
        assertEquals(1f, wordmarkHold.titleAlpha, 1e-4f)
        assertEquals(1f, wordmarkHold.exitAlpha, 1e-4f)

        val end = SplashTimeline.evaluate(1f)
        assertEquals(0f, end.exitAlpha, 1e-4f)
        assertEquals(1.06f, end.irisScale, 1e-4f)
    }

    @Test fun clampsOutOfRangeInputs() {
        val below = SplashTimeline.evaluate(-2f)
        val atZero = SplashTimeline.evaluate(0f)
        val above = SplashTimeline.evaluate(3f)
        val atOne = SplashTimeline.evaluate(1f)
        assertEquals(atZero, below)
        assertEquals(atOne, above)
    }
}
