package studio.sonylut.android

import org.junit.Test
import org.junit.Assert.*
import java.util.concurrent.CancellationException

class PendingImageTest {
    @Test fun failedWriteRollsBack() {
        var removed=false
        assertThrows(IllegalStateException::class.java) {
            publishPendingImage({1},{error("write failed")},{fail("published failed image")},{removed=true},{false})
        }
        assertTrue(removed)
    }
    @Test fun cancellationAfterWriteRollsBack() {
        var cancelled=false
        var removed=false
        assertThrows(CancellationException::class.java) {
            publishPendingImage({1},{cancelled=true},{fail("published cancelled image")},{removed=true},{cancelled})
        }
        assertTrue(removed)
    }
    @Test fun publishFailureAlsoRollsBack() {
        var removed=false
        assertThrows(IllegalStateException::class.java) {
            publishPendingImage({1},{},{error("publish failed")},{removed=true},{false})
        }
        assertTrue(removed)
    }
    @Test fun successfulWritePublishesOnce() {
        var writes=0
        var publishes=0
        assertEquals(1,publishPendingImage({1},{writes++},{publishes++},{fail("removed successful image")},{false}))
        assertEquals(1,writes)
        assertEquals(1,publishes)
    }
}
