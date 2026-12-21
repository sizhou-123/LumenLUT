package studio.sonylut.android

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class M3WorkflowTest {

    @Test
    fun batchExportPlannerValidatesRawLogCompatibilityAndMissingFiles() {
        val tmp = Files.createTempDirectory("batch-plan").toFile()
        try {
            val rawFile = File(tmp, "a.arw").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val jpgFile = File(tmp, "b.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val missing = File(tmp, "c.jpg")

            val rawAsset = SavedAsset("a.arw", "DSC0001.ARW", AssetKind.PHOTO, rawFile)
            val jpgAsset = SavedAsset("b.jpg", "IMG0001.JPG", AssetKind.PHOTO, jpgFile)
            val missingAsset = SavedAsset("c.jpg", "MISSING.JPG", AssetKind.PHOTO, missing)

            assertNull(BatchExportPlanner.validateAsset(rawAsset, inputSpace = 1, outputSpace = 0))
            assertNull(BatchExportPlanner.validateAsset(jpgAsset, inputSpace = 0, outputSpace = 0))
            assertNotNull(BatchExportPlanner.validateAsset(jpgAsset, inputSpace = 1, outputSpace = 0))
            assertNotNull(BatchExportPlanner.validateAsset(missingAsset, inputSpace = 0, outputSpace = 0))
            assertNotNull(BatchExportPlanner.validateAsset(rawAsset, inputSpace = null, outputSpace = 0))

            val state = BatchExportState(running = true, total = 4, completed = 3)
            assertEquals(0.75f, state.progressFraction, 1e-6f)
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun imageScopeCalculatorProducesAccurateHistogramAndWaveform() {
        // Pure black image -> shadow clip 100%, peak in bin 0
        val black = IntArray(40 * 20) { 0xFF000000.toInt() }
        val blackScope = ImageScopeCalculator.computeFromArgb(black, 40, 20)
        assertEquals(100f, blackScope.shadowClipPct, 0.1f)
        assertEquals(0f, blackScope.highlightClipPct, 0.1f)
        assertTrue(blackScope.histLuma[0] > 0.5f)

        // Pure red image -> high R bin, low G/B bins
        val red = IntArray(32 * 16) { 0xFFFF0000.toInt() }
        val redScope = ImageScopeCalculator.computeFromArgb(red, 32, 16)
        assertEquals(100f, redScope.highlightClipPct, 0.1f)
        assertTrue(redScope.histR[ImageScopeCalculator.HIST_BINS - 1] > 0.5f)
        assertTrue(redScope.histG[0] > 0.5f)
        assertTrue(redScope.histB[0] > 0.5f)

        // Horizontal brightness ramp -> waveform left column dark, right column bright
        val w = 64
        val h = 16
        val ramp = IntArray(w * h) { idx ->
            val v = ((idx % w) * 255) / (w - 1)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val rampScope = ImageScopeCalculator.computeFromArgb(ramp, w, h)
        assertTrue(rampScope.waveGrid[0 * rampScope.waveCols + 0] > 0.5f)
        assertTrue(rampScope.waveGrid[(rampScope.waveRows - 1) * rampScope.waveCols + (rampScope.waveCols - 1)] > 0.5f)

        // Empty input stays safe
        val empty = ImageScopeCalculator.computeFromArgb(IntArray(0), 0, 0)
        assertEquals(ImageScopeCalculator.HIST_BINS, empty.histR.size)
    }

    @Test
    fun presetBackupCodecRoundTripsFullSchemaAndIgnoresUnknownFields() {
        val original = PersonalPreset(
            id = "11111111-2222-3333-4444-555555555555",
            name = "夜景胶片 \"Warm\"",
            settings = SavedSession(
                lutId = "builtin-01.cube",
                input = 1,
                output = 2,
                strength = 0.82f,
                exposure = 0.45f,
                manualWhiteBalance = true,
                temperature = 5800f,
                tint = 12f,
                jpegQuality = 98,
                contrast = 1.15f,
                saturation = 1.08f,
                pipelineVersion = 2,
                vibrance = 0.25f,
                colorDensity = 0.30f,
                highlightRolloff = 0.40f,
                gamutCompression = 0.90f,
                highlights = -0.35f,
                shadows = 0.28f,
                memoryHsl = MemoryHslState(
                    skin = HslBandState(0.1f, -0.2f, 0.05f),
                    sky = HslBandState(-0.1f, 0.3f, -0.05f),
                    foliage = HslBandState(0.05f, 0.1f, 0f)
                ),
                filmEffects = FilmEffectsState(
                    diffusionType = DiffusionFilterType.WARM_BLACK_MIST,
                    diffusionStrength = 0.45f,
                    halationStrength = 0.3f,
                    grainAmount = 0.22f
                ),
                hiddenParams = setOf(ParamKeys.HIGHLIGHTS, ParamKeys.FILM_GRAIN_AMOUNT)
            )
        )

        val json = PresetBackupCodec.encode(
            presets = listOf(original),
            lutNamesById = mapOf("builtin-01.cube" to "Kodak 2383 Warm.cube"),
            exportedAt = 1_766_000_000_000L
        )
        val decoded = PresetBackupCodec.decode(json)
        assertEquals(PresetBackupCodec.SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(1, decoded.presets.size)
        val item = decoded.presets[0]
        assertEquals("夜景胶片 \"Warm\"", item.name)
        assertEquals("Kodak 2383 Warm.cube", item.lutName)
        assertEquals(original.settings.input, item.settings.input)
        assertEquals(original.settings.output, item.settings.output)
        assertEquals(original.settings.strength, item.settings.strength, 1e-5f)
        assertEquals(original.settings.exposure, item.settings.exposure, 1e-5f)
        assertEquals(original.settings.filmEffects.diffusionType, item.settings.filmEffects.diffusionType)
        assertEquals(original.settings.hiddenParams, item.settings.hiddenParams)

        // Unknown future fields and out-of-range values degrade cleanly
        val futureJson = """
            {
              "schemaVersion": 2,
              "app": "LumenLUT",
              "futureMeta": {"nested": [1, true, null]},
              "presets": [
                {
                  "name": "Future Preset",
                  "lutName": "Kodak 2383 Warm.cube",
                  "strength": 99.0,
                  "exposure": -999.0,
                  "futureSlider": 0.77,
                  "hiddenParams": ["exposure"]
                }
              ]
            }
        """.trimIndent()
        val futurePayload = PresetBackupCodec.decode(futureJson)
        assertEquals(1, futurePayload.presets.size)
        assertEquals(1f, futurePayload.presets[0].settings.strength, 1e-6f)
        assertEquals(-16f, futurePayload.presets[0].settings.exposure, 1e-6f)
        assertEquals(setOf("exposure"), futurePayload.presets[0].settings.hiddenParams)

        // LUT name fallback resolution
        val available = listOf(SavedAsset("new-id.cube", "Kodak 2383 Warm.cube", AssetKind.LUT, File("x")))
        assertEquals("new-id.cube", PresetBackupCodec.resolveLutId(futurePayload.presets[0], available))
    }

    @Test
    fun lutBatchExtractorExtractsValidCubesAndRejectsTraversal() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("pack/FilmA.cube"))
            zos.write("LUT_3D_SIZE 2\n0 0 0\n".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("__MACOSX/._FilmA.cube"))
            zos.write("junk".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("../evil.cube"))
            zos.write("evil".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("readme.txt"))
            zos.write("hello".toByteArray())
            zos.closeEntry()
        }
        val staging = Files.createTempDirectory("lut-zip-test").toFile()
        try {
            val extracted = LutBatchExtractor.extractCubesFromZip(
                ByteArrayInputStream(baos.toByteArray()),
                staging
            )
            assertEquals(1, extracted.size)
            assertEquals("FilmA.cube", extracted[0].displayName)
            assertTrue(extracted[0].stagedFile.isFile)
        } finally {
            staging.deleteRecursively()
        }
    }
}
