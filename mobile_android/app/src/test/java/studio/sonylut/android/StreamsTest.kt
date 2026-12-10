package studio.sonylut.android

import java.io.ByteArrayInputStream
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class StreamsTest {
    @Test fun boundedReadDoesNotConsumeWholeStream() {
        val input = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4))
        assertArrayEquals(byteArrayOf(1, 2), input.readLimited(2))
        assertEquals(3, input.read())
    }
    @Test fun cancelledReadStopsBeforeReading() {
        val input = ByteArrayInputStream(byteArrayOf(1, 2))
        assertThrows(CancellationException::class.java) { input.readLimited(2) { true } }
        assertEquals(1, input.read())
    }
}
