package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SelectionSettingsTest {
    @get:Rule val temporary = TemporaryFolder()
    private val edited = SavedSession(
        photoId = "old.arw", lutId = "old.cube", input = 1, output = 2,
        strength = .25f, exposure = 2f, manualWhiteBalance = true, temperature = 7800f,
        tint = 30f, jpegQuality = 100, contrast = 1.3f, saturation = 0f
    )

    @Test fun newPhotoResetsAllAdjustmentsAndExportQuality() {
        val asset = SavedAsset("new.arw", "新照片.ARW", AssetKind.PHOTO, File("new.arw"))
        assertEquals(SavedSession(photoId = asset.id, lutId = edited.lutId, input = 1, output = 2), edited.forSelection(asset))
    }

    @Test fun anotherLutResetsAdjustmentsAndUsesItsOwnColorSpaces() {
        val asset = SavedAsset("new.cube", "新风格.cube", AssetKind.LUT, File("new.cube"), 0, 0)
        assertEquals(SavedSession(photoId = edited.photoId, lutId = asset.id, input = 0, output = 0), edited.forSelection(asset))
    }

    @Test fun freshLutCannotInheritThePreviousLutsColorSpaces() {
        val asset = SavedAsset("new.cube", "新风格.cube", AssetKind.LUT, File("new.cube"))
        assertEquals(SavedSession(photoId = edited.photoId, lutId = asset.id), edited.forSelection(asset))
    }

    @Test fun selectingTheSamePhotoKeepsCurrentEdits() {
        val asset = SavedAsset(edited.photoId!!, "当前照片.ARW", AssetKind.PHOTO, File(edited.photoId))
        assertSame(edited, edited.forSelection(asset))
    }

    @Test fun selectingTheSameLutKeepsCurrentEdits() {
        val asset = SavedAsset(edited.lutId!!, "当前风格.cube", AssetKind.LUT, File(edited.lutId))
        assertSame(edited, edited.forSelection(asset))
    }

    @Test fun switchingPhotoOrLutPreservesPipelineVersion() {
        val v1Edited = edited.copy(pipelineVersion = 1)
        val nextPhoto = SavedAsset("next.arw", "新照片.ARW", AssetKind.PHOTO, File("next.arw"))
        val nextLut = SavedAsset("next.cube", "新风格.cube", AssetKind.LUT, File("next.cube"), 0, 0)
        assertEquals(1, v1Edited.forSelection(nextPhoto).pipelineVersion)
        assertEquals(1, v1Edited.forSelection(nextLut).pipelineVersion)
    }

    @Test fun aNewFileWithTheSameDisplayNameStillResetsEdits() {
        val asset = SavedAsset("new-copy.arw", "相机照片.ARW", AssetKind.PHOTO, File("new-copy.arw"))
        val first = edited.copy(photoId = "old-copy.arw")
        assertEquals(1f, first.forSelection(asset).strength, 0f)
        assertEquals(0f, first.forSelection(asset).exposure, 0f)
        assertEquals(1f, first.forSelection(asset).saturation, 0f)
    }

    @Test fun automaticDefaultsArePersistedForTheNextLaunch() {
        val library = ImportLibrary(temporary.newFolder("files"))
        val old = library.add(temporary.newFile("old.arw"), "旧照片.ARW", AssetKind.PHOTO)
        val next = library.add(temporary.newFile("next.arw"), "新照片.ARW", AssetKind.PHOTO)
        val lut = library.add(temporary.newFile("look.cube"), "风格.cube", AssetKind.LUT)
        val dirty = edited.copy(photoId = old.id, lutId = lut.id)
        val reset = dirty.forSelection(next)
        library.saveSession(reset)
        assertEquals(reset, library.loadSession())
    }
}
