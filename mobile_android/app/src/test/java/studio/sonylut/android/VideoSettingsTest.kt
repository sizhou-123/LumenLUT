package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test

class VideoSettingsTest {
    private val clip = VideoSettings(1920, 1080, 90, 2_500_000L, 30, 0, "audio/mp4a-latm")

    @Test fun portraitMetadataDoesNotSwapEncoderDimensions() {
        for (angle in listOf(90, 270)) {
            val rotated = clip.copy(rotation = angle)
            assertEquals(1080, rotated.displayWidth)
            assertEquals(1920, rotated.displayHeight)
            assertEquals(1920, rotated.width)
        }
        for (angle in listOf(0, 180)) {
            assertEquals(1920, clip.copy(rotation = angle).displayWidth)
            assertEquals(1080, clip.copy(rotation = angle).displayHeight)
        }
    }

    @Test fun audioCopyIsExplicit() {
        assertTrue(clip.canCopyAudio)
        assertFalse(clip.copy(audioMime = null).hasAudio)
        assertFalse(clip.copy(audioMime = null).canCopyAudio)
        assertTrue(clip.copy(audioMime = "audio/opus").hasAudio)
        assertFalse(clip.copy(audioMime = "audio/opus").canCopyAudio)
    }

    @Test fun progressWaitsForPublishing() {
        assertEquals(0, clip.progress(-1))
        assertEquals(50, clip.progress(1_250_000))
        assertEquals(99, clip.progress(2_500_000))
        assertEquals(99, clip.progress(3_000_000))
    }

    @Test fun bitrateAccountsForResolutionAndSource() {
        assertEquals(10_368_000, clip.bitrate)
        assertEquals(25_000_000, clip.copy(sourceBitrate = 25_000_000).bitrate)
        assertEquals(100_000_000, clip.copy(width = 7680, height = 4320, fps = 120).bitrate)
    }

    @Test fun timeUsesMilliseconds() {
        assertEquals("00:00", videoTime(-100))
        assertEquals("01:01", videoTime(61_999))
        assertEquals("60:00", videoTime(3_600_000))
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingDurationIsRejected() { clip.copy(durationUs = 0) }

    @Test(expected = IllegalArgumentException::class)
    fun badRotationIsRejected() { clip.copy(rotation = 45) }
}
