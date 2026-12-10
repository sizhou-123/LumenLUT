package studio.sonylut.android

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Compiled in M3; execution on the user's device belongs to M4. */
class EditorInteractionTest {
    @get:Rule val compose = createComposeRule()
    private fun editor(state: EditorState, retry: () -> Unit = {}, cancel: () -> Unit = {}) {
        compose.setContent {
            StudioTheme {
                StudioEditor(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, cancel, retry)
            }
        }
    }
    @Test fun originalComparisonCanBePinnedAndReleased() {
        val adjusted = Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888)
        val original = Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888)
        editor(EditorState(photoName="a.jpg", lutName="a.cube", input=0, output=0,
            preview=adjusted, originalPreview=original, previewCurrent=true))
        compose.onNodeWithText("对比").performClick()
        compose.onNodeWithContentDescription("原图预览").assertExists()
        compose.onNodeWithText("原图").performClick()
        compose.onNodeWithContentDescription("照片调色预览").assertExists()
        compose.onNodeWithContentDescription("照片调色预览").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithContentDescription("原图预览").assertExists()
        compose.onNodeWithContentDescription("原图预览").performTouchInput { up() }
        compose.onNodeWithContentDescription("照片调色预览").assertExists()
    }
    @Test fun photoStaysVisibleWhileScrollingAndSwitchingControls() {
        val bitmap = Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888)
        editor(EditorState(photoName="a.jpg", lutName="a.cube", input=0, output=0,
            preview=bitmap, originalPreview=bitmap, previewCurrent=true))
        val initialBounds = compose.onNodeWithTag("photo_preview").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("adjustment_scroll").performScrollToNode(hasText("曝光"))
        compose.onNodeWithText("曝光").assertIsDisplayed()
        compose.onNodeWithContentDescription("照片调色预览").assertIsDisplayed()
        assertEquals(initialBounds, compose.onNodeWithTag("photo_preview").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText("色调").performClick()
        compose.onNodeWithText("饱和度").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("照片调色预览").assertIsDisplayed()
        assertEquals(initialBounds, compose.onNodeWithTag("photo_preview").fetchSemanticsNode().boundsInRoot)
    }
    @Test fun changingPhotoOrLutResetsZoomEvenWithTheSameDisplayName() {
        val bitmap = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888)
        val photoId = androidx.compose.runtime.mutableStateOf("first.jpg")
        val lutId = androidx.compose.runtime.mutableStateOf("first.cube")
        compose.setContent { StudioTheme {
            StudioEditor(
                state=EditorState(photoName="同名照片.JPG",lutName="同名风格.cube",input=0,output=0,
                    preview=bitmap,originalPreview=bitmap,previewCurrent=true),
                onPhoto={},onLut={},onInput={},onOutput={},onStrength={},onExposure={},
                onManualWhiteBalance={},onTemperature={},onTint={},onPreview={},onSave={},onCancel={},
                photoId=photoId.value,lutId=lutId.value
            )
        } }
        compose.onNodeWithContentDescription("放大照片").performClick()
        compose.onNodeWithTag("preview_zoom_scale").assertTextEquals("125%")
        compose.runOnIdle { photoId.value="second.jpg" }
        compose.onNodeWithTag("preview_zoom_scale").assertTextEquals("100%")
        compose.onNodeWithContentDescription("放大照片").performClick()
        compose.runOnIdle { lutId.value="second.cube" }
        compose.onNodeWithTag("preview_zoom_scale").assertTextEquals("100%")
    }

    @Test fun fullscreenAndZoomReuseThePreviewWithoutRequestingARender() {
        val bitmap = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888)
        var renders = 0
        compose.setContent { StudioTheme {
            StudioEditor(
                state = EditorState(photoName="a.jpg", lutName="a.cube", input=0, output=0,
                    preview=bitmap, originalPreview=bitmap, previewCurrent=true),
                onPhoto={}, onLut={}, onInput={}, onOutput={}, onStrength={}, onExposure={},
                onManualWhiteBalance={}, onTemperature={}, onTint={},
                onPreview={ renders++ }, onSave={}, onCancel={}
            )
        } }
        compose.onNodeWithContentDescription("放大照片").performClick()
        compose.onNodeWithTag("preview_zoom_scale").assertTextEquals("125%")
        compose.onNodeWithContentDescription("适应窗口").performClick()
        compose.onNodeWithTag("preview_zoom_scale").assertTextEquals("100%")
        compose.onNodeWithContentDescription("全屏预览").performClick()
        compose.onNodeWithTag("fullscreen_preview").assertIsDisplayed()
        val inFullscreen = hasAnyAncestor(hasTestTag("fullscreen_preview"))
        compose.onNode(hasContentDescription("放大照片") and inFullscreen).performClick()
        compose.onNode(hasTestTag("preview_zoom_scale") and inFullscreen).assertTextEquals("125%")
        compose.onNodeWithContentDescription("退出全屏").performClick()
        compose.onNodeWithTag("fullscreen_preview").assertDoesNotExist()
        compose.onNodeWithTag("preview_zoom_scale").assertTextEquals("100%")
        compose.runOnIdle { assertEquals(0, renders) }
    }
    @Test fun explicitSpacesAndJpegLogRestrictionDisableSave() {
        editor(EditorState(photoName="a.jpg", lutName="a.cube", input=1, output=2))
        compose.onNodeWithText("保存全尺寸").assertIsNotEnabled()
        compose.onNodeWithText("此 LUT 仅适用于 RAW 显影链路", substring=true).assertExists()
    }
    @Test fun retryButtonDispatchesOnlyTheRetryAction() {
        var retries=0
        editor(EditorState(status="处理失败：手机空间不足，请清理空间后重试", retryLabel="重试保存全尺寸照片"), retry={ retries++ })
        compose.onNodeWithText("重试保存全尺寸照片").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }
    @Test fun busyStateOffersCancelAndDisablesSaving() {
        var cancels=0
        editor(EditorState(photoName="a.jpg", lutName="a.cube", input=0, output=0, busy=true,
            status="正在写入系统相册，可取消"), cancel={ cancels++ })
        compose.onNodeWithText("保存全尺寸").assertIsNotEnabled()
        compose.onNodeWithText("取消", useUnmergedTree=true).performClick()
        compose.runOnIdle { assertEquals(1, cancels) }
    }

    @Test fun savedLibrarySelectsAndConfirmsRemoval() {
        val photo = SavedAsset("sample.jpg", "已保存照片.jpg", AssetKind.PHOTO, java.io.File("sample.jpg"))
        var selected: SavedAsset? = null
        var removed: SavedAsset? = null
        compose.setContent { StudioTheme {
            ImportedLibraryPanel(listOf(photo), emptyList(), null, null, false,
                onSelect = { selected = it }, onRemove = { removed = it }, onPhoto = {}, onLut = {})
        } }
        compose.onNodeWithText("已导入照片（1）").performClick()
        compose.onNodeWithText("已保存照片.jpg").performClick()
        compose.runOnIdle { assertEquals(photo, selected) }
        compose.onNodeWithText("已导入照片（1）").performClick()
        compose.onNodeWithText("移除").performClick()
        compose.onNodeWithText("移除已导入文件？").assertExists()
        compose.runOnIdle { assertEquals(null, removed) }
        compose.onAllNodesWithText("移除").onLast().performClick()
        compose.runOnIdle { assertEquals(photo, removed) }
    }
    @Test fun exportQualitySelectionDispatches100() {
        var selected=95
        compose.setContent { StudioTheme {
            StudioEditor(EditorState(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                onJpegQuality={ selected=it })
        } }
        compose.onNodeWithText("标准 · 95").performScrollTo().performClick()
        compose.onNodeWithText("最高 · 100").performClick()
        compose.runOnIdle { assertEquals(100, selected) }
    }
    @Test fun xiaomiSourceSizeExplainsTheExtraData() {
        editor(EditorState(sourceInfo=SourceFileInfo(9416908,2304,4096,2198446,true)))
        compose.onNodeWithText("当前图像 2.10 MiB · 附加数据 6.88 MiB").performScrollTo().assertIsDisplayed()
    }
    @Test fun changeLutButtonOpensLutLibrary() {
        val first = SavedAsset("first.cube", "当前风格.cube", AssetKind.LUT, java.io.File("first.cube"))
        val second = SavedAsset("second.cube", "人像暖色.cube", AssetKind.LUT, java.io.File("second.cube"))
        var selected: SavedAsset? = null
        var imported = 0
        compose.setContent { StudioTheme {
            StudioEditor(
                state = EditorState(photoName = "a.jpg", lutName = first.name, input = 0, output = 0),
                onPhoto = {}, onLut = { imported++ }, onInput = {}, onOutput = {},
                onStrength = {}, onExposure = {}, onManualWhiteBalance = {},
                onTemperature = {}, onTint = {}, onPreview = {}, onSave = {}, onCancel = {},
                savedLuts = listOf(first, second), lutId = first.id,
                onSelectSaved = { selected = it }
            )
        } }
        compose.onNodeWithText("更换 LUT").performClick()
        compose.onNodeWithText("人像暖色.cube").performClick()
        compose.runOnIdle {
            assertEquals(second, selected)
            assertEquals(0, imported)
        }
    }
}
