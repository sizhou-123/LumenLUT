package studio.sonylut.android

import org.junit.Assert.assertThrows
import org.junit.Test

class RenderParametersTest {
    @Test fun jpegRejectsLogLut() {
        for (space in InputSpace.entries.filter { it != InputSpace.SRGB }) {
            val parameters = RenderParameters(space, OutputSpace.SRGB)
            assertThrows(IllegalArgumentException::class.java) { parameters.validateFor(PhotoKind.JPEG) }
            parameters.validateFor(PhotoKind.RAW)
        }
    }
    @Test fun rejectsInvalidStrengthAndExposure() {
        for (strength in listOf(-0.1, 1.1, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) {
                RenderParameters(InputSpace.SRGB, OutputSpace.SRGB, strength)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            RenderParameters(InputSpace.SRGB, OutputSpace.SRGB, exposureEv = Double.NaN)
        }
    }
    @Test fun acceptsEndpoints() {
        for (strength in listOf(0.0, 0.5, 1.0)) {
            RenderParameters(InputSpace.SRGB, OutputSpace.REC709_GAMMA24, strength).validateFor(PhotoKind.JPEG)
        }
    }
}
