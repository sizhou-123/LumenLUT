package studio.sonylut.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class MediaModesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun switchModesInOneActivityAndReturn() {
        val original = compose.activity
        compose.waitUntil(15000L) {
            compose.onAllNodes(hasTestTag("media_VIDEO") or hasText("调色台") or hasText("继续编辑"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodes(hasText("调色台")).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("调色台").performClick()
        } else if (compose.onAllNodes(hasText("继续编辑")).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("继续编辑").performClick()
        }
        val photo = compose.onNodeWithTag("media_PHOTO")
        val video = compose.onNodeWithTag("media_VIDEO")
        compose.waitUntil(15000L) {
            compose.onAllNodes(hasTestTag("media_VIDEO") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        photo.assertIsSelected()
        video.performClick()
        video.assertIsSelected()
        compose.onNodeWithText("选择视频").assertIsDisplayed()
        compose.waitUntil(15000L) {
            compose.onAllNodes(hasTestTag("media_PHOTO") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        photo.performClick()
        photo.assertIsSelected()
        compose.onNodeWithText("选择视频").assertDoesNotExist()
        org.junit.Assert.assertSame(original, compose.activity)
    }
}
