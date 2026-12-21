package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Properties
import java.util.concurrent.CancellationException

class ImportLibraryTest {
    private fun withLibrary(test: (File, File) -> Unit) {
        val directory = Files.createTempDirectory("saved-imports").toFile()
        try { test(File(directory, "files"), File(directory, "cache").apply { mkdirs() }) }
        finally { directory.deleteRecursively() }
    }

    @Test fun photosAndLutsSurviveCacheRemovalAndReopening() = withLibrary { root, cache ->
        val library = ImportLibrary(root)
        val photoBytes = byteArrayOf(-1, -40, -1, 42)
        val photo = library.add(File(cache, "temp.jpg").apply { writeBytes(photoBytes) }, "旅行照片.JPG", AssetKind.PHOTO)
        val lut = library.add(File(cache, "temp.cube").apply { writeText("LUT_3D_SIZE 2") }, "电影风格.cube", AssetKind.LUT)
        cache.deleteRecursively()
        val reopened = ImportLibrary(root)
        assertEquals("旅行照片.JPG", reopened.entries(AssetKind.PHOTO).single().name)
        assertArrayEquals(photoBytes, reopened.entries(AssetKind.PHOTO).single().file.readBytes())
        assertEquals(lut.id, reopened.entries(AssetKind.LUT).single().id)
        assertTrue(photo.file.isFile)
    }

    @Test fun sessionAndLutSpacesAreRestored() = withLibrary { root, cache ->
        val library = ImportLibrary(root)
        val photo = library.add(File(cache, "temp.arw").apply { writeText("raw") }, "相机.ARW", AssetKind.PHOTO)
        val lut = library.add(File(cache, "temp.cube").apply { writeText("cube") }, "胶片.cube", AssetKind.LUT)
        val session = SavedSession(photo.id, lut.id, 1, 2, .63f, 3.8f, true, 7300f, -42f)
        library.saveSession(session)
        val reopened = ImportLibrary(root)
        assertEquals(session, reopened.loadSession())
        val savedLut = reopened.entries(AssetKind.LUT).single()
        assertEquals(1, savedLut.input); assertEquals(2, savedLut.output)
        assertEquals("胶片.cube", savedLut.name)
    }

    @Test fun sameNamesDoNotOverwriteAndRemovalLeavesOriginalUntouched() = withLibrary { root, cache ->
        val library = ImportLibrary(root)
        val original = File(cache, "original.jpg").apply { writeText("first") }
        val first = library.add(File(cache, "copy.jpg").apply { original.copyTo(this) }, "同名.jpg", AssetKind.PHOTO)
        val second = library.add(File(cache, "copy.jpg").apply { writeText("second") }, "同名.jpg", AssetKind.PHOTO)
        assertNotEquals(first.id, second.id)
        assertEquals(2, library.entries(AssetKind.PHOTO).size)
        library.saveSession(SavedSession(photoId = first.id))
        library.remove(first)
        assertEquals("first", original.readText())
        assertEquals("second", library.entries(AssetKind.PHOTO).single().file.readText())
        assertNull(ImportLibrary(root).loadSession().photoId)
    }

    @Test fun cancellationRollsBackDataAndMetadata() = withLibrary { root, cache ->
        val library = ImportLibrary(root)
        var checks = 0
        assertThrows(CancellationException::class.java) {
            library.add(File(cache, "copy.cube").apply { writeText("cube") }, "test.cube", AssetKind.LUT) { ++checks == 2 }
        }
        assertTrue(library.entries(AssetKind.LUT).isEmpty())
        assertTrue(File(root, "luts").listFiles().orEmpty().isEmpty())
    }

    @Test fun legacyLutsRemainUsableWithoutMetadata() = withLibrary { root, _ ->
        val folder = File(root, "luts").apply { mkdirs() }
        val old = File(folder, "abcd-1234.cube").apply { writeText("old cube") }
        File(folder, "incomplete.tmp").writeText("interrupted write")
        val entry = ImportLibrary(root).entries(AssetKind.LUT).single()
        assertEquals(old.name, entry.name)
        assertEquals(old, entry.file)
    }

    @Test fun validatorReceivesTheFinalPathBeforePublishing() = withLibrary { root, cache ->
        val library=ImportLibrary(root)
        var validated: File?=null
        val staged=File(cache,"valid.cube").apply { writeText("test") }
        val saved=library.add(staged,"valid.cube",AssetKind.LUT,validate={
            assertTrue(it.isFile)
            validated=it
        })
        assertEquals(saved.file,validated)
        assertEquals(saved.id,library.entries(AssetKind.LUT).single().id)
    }

    @Test fun failedLutValidationRollsBackFileAndMetadata() = withLibrary { root, cache ->
        val library=ImportLibrary(root)
        val staged=File(cache,"invalid.cube").apply { writeText("invalid") }
        var rejected=false
        var moved: File?=null
        try {
            library.add(staged,"invalid.cube",AssetKind.LUT,validate={moved=it;throw java.io.IOException("invalid LUT")})
        } catch(_: java.io.IOException) { rejected=true }
        assertTrue(rejected)
        assertTrue(library.entries(AssetKind.LUT).isEmpty())
        assertFalse(moved!!.exists())
        assertTrue(moved!!.parentFile!!.listFiles().orEmpty().isEmpty())
    }

    @Test fun corruptSessionCannotEscapeLibraryOrRestoreInvalidSliders() = withLibrary { root, _ ->
        root.mkdirs()
        File(root, "editor-session.properties").outputStream().use { output ->
            Properties().apply {
                setProperty("photo", "../../outside.jpg"); setProperty("lut", "../outside.cube")
                setProperty("strength", "NaN"); setProperty("exposure", "999")
                setProperty("temperature", "Infinity"); setProperty("tint", "-999")
                setProperty("input", "999"); setProperty("output", "1")
            }.store(output, null)
        }
        val session = ImportLibrary(root).loadSession()
        assertNull(session.photoId); assertNull(session.lutId)
        assertNull(session.input); assertNull(session.output)
        assertEquals(1f, session.strength, 0f); assertEquals(4f, session.exposure, 0f)
        assertEquals(5500f, session.temperature, 0f); assertEquals(-100f, session.tint, 0f)
    }

    @Test fun numericRawExtensionsAndNewLogSpacesPersist() = withLibrary { root, cache ->
        val library = ImportLibrary(root)
        val rawIds = listOf("cr3", "cr2", "rw2", "3fr", "x3f").map { ext ->
            library.add(File(cache, "temp.$ext").apply { writeText("raw-$ext") }, "shot.$ext", AssetKind.PHOTO)
        }
        val lut = library.add(File(cache, "temp.cube").apply { writeText("cube") }, "clog3.cube", AssetKind.LUT)
        val session = SavedSession(photoId = rawIds.first().id, lutId = lut.id, input = 4, output = 2)
        library.saveSession(session)

        val reopened = ImportLibrary(root)
        assertEquals(5, reopened.entries(AssetKind.PHOTO).size)
        assertEquals(4, reopened.loadSession().input)
        assertEquals(4, reopened.entries(AssetKind.LUT).single().input)

        val appleLut = reopened.add(File(cache, "apple.cube").apply { writeText("cube") }, "apple.cube", AssetKind.LUT)
        reopened.saveSession(SavedSession(photoId = rawIds.last().id, lutId = appleLut.id, input = 9, output = 0))
        assertEquals(9, ImportLibrary(root).loadSession().input)
        assertEquals(rawIds.last().id, ImportLibrary(root).loadSession().photoId)
    }
}
