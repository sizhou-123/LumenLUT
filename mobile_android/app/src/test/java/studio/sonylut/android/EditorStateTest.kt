package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test

class EditorStateTest {
    @Test fun exportRequiresFilesAndExplicitSpaces() {
        val state = EditorState(photoName = "sample.jpg", lutName = "film.cube")
        assertFalse(state.canRender)
        assertFalse(state.copy(input = 0).canRender)
        assertTrue(state.copy(input = 0, output = 0).canRender)
    }
    @Test fun jpegCannotUseRawLogInput() {
        val state = EditorState(photoName = "sample.jpg", lutName = "film.cube", input = 1, output = 2)
        assertFalse(state.canRender)
        assertTrue(state.copy(raw = true).canRender)
    }
    @Test fun unsupportedSpaceCodesAreBlocked() {
        val valid = EditorState(photoName="a.arw", lutName="a.cube", raw=true, input=1, output=2)
        assertTrue(valid.canRender)
        assertFalse(valid.copy(input=2).canRender)
        assertFalse(valid.copy(input=99).canRender)
        assertFalse(valid.copy(output=1).canRender)
    }
    @Test fun allMultiBrandLogSpacesRequireRaw() {
        for (logId in ColorSpaces.VALID_INPUT_IDS.filter { it != 0 }) {
            assertTrue(ColorSpaces.isLogInput(logId))
            assertTrue(EditorState(photoName="raw.cr3", lutName="lut.cube", raw=true, input=logId, output=0).canRender)
            assertFalse(EditorState(photoName="img.jpg", lutName="lut.cube", raw=false, input=logId, output=0).canRender)
        }
    }
    @Test fun failuresOfferUsefulChineseDirections() {
        assertTrue(editorFailure(SecurityException()).contains("重新选择"))
        assertTrue(editorFailure(java.io.FileNotFoundException()).contains("找不到"))
        assertTrue(editorFailure(java.io.IOException("ENOSPC")).contains("空间不足"))
        assertEquals("请选择 CUBE 文件", editorFailure(IllegalArgumentException("请选择 CUBE 文件")))
        assertFalse(editorFailure(IllegalArgumentException("/private/path/native failed")).contains("/private"))
    }
}
