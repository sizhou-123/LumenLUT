package studio.sonylut.android

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID
import java.util.concurrent.CancellationException

enum class AssetKind(val folder: String, val extensions: Set<String>) {
    PHOTO("photos", PhotoFormats.STORED_PHOTO_EXTENSIONS), LUT("luts", setOf("cube"))
}

data class SavedAsset(
    val id: String, val name: String, val kind: AssetKind, val file: File,
    val input: Int? = null, val output: Int? = null,
    val favorite: Boolean = false, val category: String = ""
)

data class SavedSession(
    val photoId: String? = null, val lutId: String? = null,
    val input: Int? = null, val output: Int? = null,
    val strength: Float = 1f, val exposure: Float = 0f,
    val manualWhiteBalance: Boolean = false, val temperature: Float = 5500f, val tint: Float = 0f,
    val jpegQuality: Int = 95, val contrast: Float = 1f, val saturation: Float = 1f,
    val pipelineVersion: Int = 2, val vibrance: Float = 0f, val colorDensity: Float = 0f,
    val highlightRolloff: Float = 0.35f, val gamutCompression: Float = 1f,
    val highlights: Float = 0f, val shadows: Float = 0f,
    val memoryHsl: MemoryHslState = MemoryHslState(),
    val masks: List<MaskLayerState> = emptyList(),
    val filmEffects: FilmEffectsState = FilmEffectsState(),
    val hiddenParams: Set<String> = emptySet()
)

/** Private, durable copies; cache cleanup must never touch these directories. */
class ImportLibrary(private val root: File) {
    companion object { private val lock = Any() }

    fun entries(kind: AssetKind): List<SavedAsset> = synchronized(lock) {
        File(root, kind.folder).listFiles().orEmpty()
            .filter { it.isFile && validId(it.name, kind) }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                val meta = readProperties(File(file.parentFile, "${file.name}.properties"))
                SavedAsset(file.name, meta.getProperty("name") ?: file.name, kind, file,
                    meta.getProperty("input")?.toIntOrNull()?.takeIf { it in ColorSpaces.VALID_INPUT_IDS },
                    meta.getProperty("output")?.toIntOrNull()?.takeIf { it in ColorSpaces.VALID_OUTPUT_IDS },
                    meta.getProperty("favorite")=="true",meta.getProperty("category").orEmpty())
            }
    }

    /** Takes ownership of an app-private staging copy by moving it. Never pass an external original. */
    fun add(staged: File, name: String, kind: AssetKind, validate: (File) -> Unit = {}, cancelled: () -> Boolean = { false }): SavedAsset = synchronized(lock) {
        require(staged.isFile && staged.extension.lowercase() in kind.extensions)
        if (cancelled()) throw CancellationException("已取消导入")
        val folder = File(root, kind.folder)
        check(folder.isDirectory || folder.mkdirs()) { "无法创建文件库，请检查手机空间" }
        val file = File(folder, "${UUID.randomUUID()}.${staged.extension.lowercase()}")
        val metadata = File(folder, "${file.name}.properties")
        try {
            writeProperties(metadata, Properties().apply { setProperty("name", name) })
            Files.move(staged.toPath(), file.toPath())
            validate(file)
            if (cancelled()) throw CancellationException("已取消导入")
            SavedAsset(file.name, name, kind, file)
        } catch (error: Exception) {
            file.delete(); metadata.delete()
            throw error
        }
    }

    fun installBundledLut(id: String,name: String,category: String,restoreMissing: Boolean=false,open: () -> java.io.InputStream) = synchronized(lock) {
        require(id.startsWith("builtin-") && validId(id,AssetKind.LUT))
        val folder=File(root,AssetKind.LUT.folder)
        check(folder.isDirectory||folder.mkdirs())
        val ledgerFile=File(root,"bundled-luts.properties")
        val ledger=readProperties(ledgerFile)
        val target=File(folder,id)
        if(ledger.getProperty(id)=="installed" && (target.isFile||!restoreMissing))return@synchronized
        if(!target.isFile) {
            val temporary=File(folder,"$id.installing")
            try {
                open().use{input->FileOutputStream(temporary).use{output->input.copyTo(output,256*1024);output.fd.sync()}}
                try{Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE)}
                catch(_:AtomicMoveNotSupportedException){Files.move(temporary.toPath(),target.toPath())}
            }finally{temporary.delete()}
        }
        val metadata=File(folder,"$id.properties")
        if(!metadata.isFile)writeProperties(metadata,Properties().apply{setProperty("name",name);setProperty("category",category)})
        ledger.setProperty(id,"installed");writeProperties(ledgerFile,ledger)
    }

    fun updateLut(asset: SavedAsset,name: String,category: String,favorite: Boolean) = synchronized(lock) {
        require(asset.kind==AssetKind.LUT && validId(asset.id,AssetKind.LUT))
        require(name.trim().isNotEmpty() && name.trim().length<=100 && category.trim().length<=40)
        val file=File(File(root,AssetKind.LUT.folder),asset.id)
        check(file.isFile){"LUT 已被移除"}
        val metadata=File(file.parentFile,"${file.name}.properties")
        val p=readProperties(metadata)
        p.setProperty("name",name.trim());p.setProperty("category",category.trim());p.setProperty("favorite",favorite.toString())
        writeProperties(metadata,p)
    }

    fun remove(asset: SavedAsset) = synchronized(lock) {
        require(validId(asset.id, asset.kind))
        val file = File(File(root, asset.kind.folder), asset.id)
        check(!file.exists() || file.delete()) { "移除失败，请重试" }
        File(file.parentFile, "${file.name}.properties").delete()
        Unit
    }

    fun saveSession(session: SavedSession) = synchronized(lock) {
        // Colour-space declarations belong to the LUT and are reused when it is selected again.
        session.lutId?.takeIf { validId(it, AssetKind.LUT) }?.let { id ->
            val file = File(File(root, AssetKind.LUT.folder), id)
            if (file.isFile) {
                val metadata = File(file.parentFile, "$id.properties")
                val properties = readProperties(metadata)
                properties.setProperty("input", session.input?.toString().orEmpty())
                properties.setProperty("output", session.output?.toString().orEmpty())
                writeProperties(metadata, properties)
            }
        }
        writeProperties(File(root, "editor-session.properties"), Properties().apply {
            setProperty("photo", session.photoId.orEmpty()); setProperty("lut", session.lutId.orEmpty())
            setProperty("input", session.input?.toString().orEmpty()); setProperty("output", session.output?.toString().orEmpty())
            setProperty("strength", session.strength.toString()); setProperty("exposure", session.exposure.toString())
            setProperty("manualWhiteBalance", session.manualWhiteBalance.toString())
            setProperty("temperature", session.temperature.toString()); setProperty("tint", session.tint.toString())
            setProperty("jpegQuality", session.jpegQuality.toString())
            setProperty("contrast", session.contrast.toString()); setProperty("saturation", session.saturation.toString())
            setProperty("pipelineVersion", session.pipelineVersion.coerceIn(1, 2).toString())
            setProperty("vibrance", session.vibrance.toString()); setProperty("colorDensity", session.colorDensity.toString())
            writePhaseBProperties(this, session)
            writePhaseDProperties(this, session.filmEffects)
            setProperty("hiddenParams", encodeHiddenParams(session.hiddenParams))
        })
    }

    fun loadSession(): SavedSession = synchronized(lock) {
        val sessionFile = File(root, "editor-session.properties")
        val p = readProperties(sessionFile)
        val missingVersionDefault = if (sessionFile.isFile) 1 else 2
        val phaseB = readPhaseBProperties(p, sessionFile.isFile)
        val phaseD = readPhaseDProperties(p)
        fun number(key: String, default: Float, range: ClosedFloatingPointRange<Float>): Float =
            p.getProperty(key)?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(range) ?: default
        SavedSession(
            photoId = p.getProperty("photo")?.takeIf { validId(it, AssetKind.PHOTO) && File(File(root, "photos"), it).isFile },
            lutId = p.getProperty("lut")?.takeIf { validId(it, AssetKind.LUT) && File(File(root, "luts"), it).isFile },
            input = p.getProperty("input")?.toIntOrNull()?.takeIf { it in ColorSpaces.VALID_INPUT_IDS },
            output = p.getProperty("output")?.toIntOrNull()?.takeIf { it in ColorSpaces.VALID_OUTPUT_IDS },
            strength = number("strength", 1f, 0f..1f), exposure = number("exposure", 0f, -4f..4f),
            manualWhiteBalance = p.getProperty("manualWhiteBalance") == "true",
            temperature = number("temperature", 5500f, 2000f..10000f), tint = number("tint", 0f, -100f..100f),
            jpegQuality = p.getProperty("jpegQuality")?.toIntOrNull()?.takeIf { it in jpegQualityChoices } ?: 95,
            contrast = number("contrast", 1f, .5f..1.5f), saturation = number("saturation", 1f, 0f..2f),
            pipelineVersion = p.getProperty("pipelineVersion")?.toIntOrNull()?.takeIf { it in listOf(1, 2) } ?: missingVersionDefault,
            vibrance = number("vibrance", 0f, -1f..1f), colorDensity = number("colorDensity", 0f, 0f..1f),
            highlightRolloff = phaseB.highlightRolloff, gamutCompression = phaseB.gamutCompression,
            highlights = phaseB.highlights, shadows = phaseB.shadows,
            memoryHsl = phaseB.memoryHsl, masks = phaseB.masks,
            filmEffects = phaseD,
            hiddenParams = decodeHiddenParams(p.getProperty("hiddenParams"))
        )
    }

    private fun validId(id: String, kind: AssetKind): Boolean =
        id.matches(Regex("[A-Za-z0-9-]+\\.[A-Za-z0-9]+")) && id.substringAfterLast('.').lowercase() in kind.extensions

    private fun readProperties(file: File): Properties = Properties().apply {
        if (file.isFile) try { file.inputStream().use { load(it) } } catch (_: java.io.IOException) { clear() }
        catch (_: IllegalArgumentException) { clear() }
    }

    private fun writeProperties(file: File, properties: Properties) {
        check(root.isDirectory || root.mkdirs()) { "无法创建文件库，请检查手机空间" }
        val temporary = File(file.parentFile, "${file.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temporary).use { output -> properties.store(output, null); output.fd.sync() }
            try {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally { temporary.delete() }
    }
}
