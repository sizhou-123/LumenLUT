package studio.sonylut.android

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ToneSettingsTest {
    private fun withLibrary(test: (ImportLibrary, File) -> Unit) {
        val root = Files.createTempDirectory("tone-settings").toFile()
        try { test(ImportLibrary(root), root) } finally { root.deleteRecursively() }
    }
    @Test fun toneSettingsSurviveRestart() = withLibrary { library, root ->
        val settings = SavedSession(contrast = .85f, saturation = 0f, exposure = 2f, jpegQuality = 100)
        library.saveSession(settings)
        assertEquals(settings, ImportLibrary(root).loadSession())
    }
    @Test fun olderSessionsUseNeutralTone() = withLibrary { library, _ ->
        assertEquals(1f, library.loadSession().contrast)
        assertEquals(1f, library.loadSession().saturation)
    }
    @Test fun corruptToneValuesCannotReachNative() = withLibrary { library, _ ->
        library.saveSession(SavedSession(contrast = Float.NaN, saturation = 99f, pipelineVersion = 99, vibrance = 5f, colorDensity = -2f))
        val loaded = library.loadSession()
        assertEquals(1f, loaded.contrast)
        assertEquals(2f, loaded.saturation)
        assertEquals(1f, loaded.vibrance)
        assertEquals(0f, loaded.colorDensity)
    }
    @Test fun v2SettingsPersistAndLegacyFilesDefaultToV1() = withLibrary { library, root ->
        val v2 = SavedSession(pipelineVersion = 2, vibrance = -0.35f, colorDensity = 0.6f, contrast = 1.2f, saturation = 1.1f)
        library.saveSession(v2)
        assertEquals(v2, ImportLibrary(root).loadSession())
        File(root, "editor-session.properties").writeText("contrast=1.15\nsaturation=0.9\n")
        val legacy = ImportLibrary(root).loadSession()
        assertEquals(1, legacy.pipelineVersion)
        assertEquals(0f, legacy.vibrance, 0f)
        assertEquals(0f, legacy.colorDensity, 0f)
    }
}
