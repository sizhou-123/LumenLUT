package studio.sonylut.android

import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

internal data class PresetBackupItem(
    val name: String,
    val lutName: String?,
    val settings: SavedSession
)

internal data class PresetBackupPayload(
    val schemaVersion: Int = PresetBackupCodec.SCHEMA_VERSION,
    val app: String = "LumenLUT",
    val exportedAt: Long = System.currentTimeMillis(),
    val presets: List<PresetBackupItem>
)

/**
 * Frozen versioned JSON codec (schemaVersion = 1) for backing up and restoring personal presets.
 * Implemented in pure Kotlin (zero Android org.json dependency) so JVM unit tests run identically.
 */
internal object PresetBackupCodec {
    const val SCHEMA_VERSION = 1

    fun encode(
        presets: List<PersonalPreset>,
        lutNamesById: Map<String, String> = emptyMap(),
        exportedAt: Long = System.currentTimeMillis()
    ): String {
        val sb = StringBuilder(2048)
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(SCHEMA_VERSION).append(",\n")
        sb.append("  \"app\": \"LumenLUT\",\n")
        sb.append("  \"exportedAt\": ").append(exportedAt).append(",\n")
        sb.append("  \"presets\": [")
        if (presets.isNotEmpty()) sb.append('\n')
        presets.forEachIndexed { idx, preset ->
            val s = preset.settings
            val lutName = s.lutId?.let { lutNamesById[it] }
            sb.append("    {\n")
            sb.append("      \"name\": ").append(q(preset.name)).append(",\n")
            if (lutName != null) sb.append("      \"lutName\": ").append(q(lutName)).append(",\n")
            if (s.lutId != null) sb.append("      \"lutId\": ").append(q(s.lutId)).append(",\n")
            if (s.input != null) sb.append("      \"input\": ").append(s.input).append(",\n")
            if (s.output != null) sb.append("      \"output\": ").append(s.output).append(",\n")
            sb.append("      \"pipelineVersion\": ").append(s.pipelineVersion.coerceIn(1, 2)).append(",\n")
            sb.append("      \"strength\": ").append(s.strength).append(",\n")
            sb.append("      \"exposure\": ").append(s.exposure).append(",\n")
            sb.append("      \"contrast\": ").append(s.contrast).append(",\n")
            sb.append("      \"saturation\": ").append(s.saturation).append(",\n")
            sb.append("      \"vibrance\": ").append(s.vibrance).append(",\n")
            sb.append("      \"colorDensity\": ").append(s.colorDensity).append(",\n")
            sb.append("      \"highlightRolloff\": ").append(s.highlightRolloff).append(",\n")
            sb.append("      \"gamutCompression\": ").append(s.gamutCompression).append(",\n")
            sb.append("      \"highlights\": ").append(s.highlights).append(",\n")
            sb.append("      \"shadows\": ").append(s.shadows).append(",\n")
            sb.append("      \"manualWhiteBalance\": ").append(s.manualWhiteBalance).append(",\n")
            sb.append("      \"temperature\": ").append(s.temperature).append(",\n")
            sb.append("      \"tint\": ").append(s.tint).append(",\n")
            sb.append("      \"jpegQuality\": ").append(s.jpegQuality).append(",\n")
            val hsl = s.memoryHsl.sanitized()
            sb.append("      \"memoryHsl\": {")
            sb.append("\"skin\":[${hsl.skin.hue},${hsl.skin.saturation},${hsl.skin.luminance}],")
            sb.append("\"sky\":[${hsl.sky.hue},${hsl.sky.saturation},${hsl.sky.luminance}],")
            sb.append("\"foliage\":[${hsl.foliage.hue},${hsl.foliage.saturation},${hsl.foliage.luminance}]")
            sb.append("},\n")
            val f = s.filmEffects.sanitized()
            sb.append("      \"filmEffects\": {")
            sb.append("\"diffusionType\":${q(f.diffusionType.name)},")
            sb.append("\"diffusionStrength\":${f.diffusionStrength},")
            sb.append("\"diffusionRadius\":${f.diffusionRadius},")
            sb.append("\"diffusionThreshold\":${f.diffusionThreshold},")
            sb.append("\"diffusionWarmth\":${f.diffusionWarmth},")
            sb.append("\"halationStrength\":${f.halationStrength},")
            sb.append("\"halationRadius\":${f.halationRadius},")
            sb.append("\"grainAmount\":${f.grainAmount},")
            sb.append("\"grainSize\":${f.grainSize},")
            sb.append("\"grainRoughness\":${f.grainRoughness},")
            sb.append("\"grainColor\":${f.grainColor}")
            sb.append("},\n")
            sb.append("      \"hiddenParams\": [")
            val sortedHidden = encodeHiddenParams(s.hiddenParams).split(',').filter { it.isNotEmpty() }
            sortedHidden.forEachIndexed { hi, hk ->
                if (hi > 0) sb.append(',')
                sb.append(q(hk))
            }
            sb.append("]\n")
            sb.append("    }")
            if (idx < presets.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append(if (presets.isNotEmpty()) "  ]\n}\n" else "]\n}\n")
        return sb.toString()
    }

    fun decode(json: String): PresetBackupPayload {
        val root = MiniJson.parse(json) as? Map<*, *>
            ?: throw IllegalArgumentException("预设文件格式无效：根节点必须是 JSON 对象")
        val schemaVersion = (root["schemaVersion"] as? Number)?.toInt() ?: 1
        require(schemaVersion in 1..10) { "不支持的预设备份版本：v$schemaVersion" }
        val app = (root["app"] as? String)?.takeIf { it.isNotBlank() } ?: "LumenLUT"
        val exportedAt = (root["exportedAt"] as? Number)?.toLong() ?: 0L
        val rawPresets = root["presets"] as? List<*>
            ?: throw IllegalArgumentException("预设文件缺少 presets 数组")

        val items = rawPresets.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val name = (obj["name"] as? String)?.trim()?.take(60)?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val lutId = (obj["lutId"] as? String)?.takeIf { it.isNotBlank() }
            val lutName = (obj["lutName"] as? String)?.takeIf { it.isNotBlank() }
            fun num(key: String, default: Float, range: ClosedFloatingPointRange<Float>): Float =
                (obj[key] as? Number)?.toFloat()?.takeIf { it.isFinite() }?.coerceIn(range) ?: default

            val hslObj = obj["memoryHsl"] as? Map<*, *>
            fun parseBand(key: String): HslBandState {
                val arr = hslObj?.get(key) as? List<*> ?: return HslBandState()
                val h = (arr.getOrNull(0) as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: 0f
                val sa = (arr.getOrNull(1) as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: 0f
                val l = (arr.getOrNull(2) as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: 0f
                return HslBandState(h, sa, l).sanitized()
            }
            val filmObj = obj["filmEffects"] as? Map<*, *>
            fun filmNum(key: String, d: Float): Float =
                (filmObj?.get(key) as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: d
            val diffTypeName = filmObj?.get("diffusionType") as? String
            val diffType = DiffusionFilterType.values().firstOrNull { it.name == diffTypeName } ?: DiffusionFilterType.NONE
            val film = FilmEffectsState(
                diffusionType = diffType,
                diffusionStrength = filmNum("diffusionStrength", 0f),
                diffusionRadius = filmNum("diffusionRadius", 0.75f),
                diffusionThreshold = filmNum("diffusionThreshold", diffType.defaultThreshold),
                diffusionWarmth = filmNum("diffusionWarmth", 0f),
                halationStrength = filmNum("halationStrength", 0f),
                halationRadius = filmNum("halationRadius", 0.65f),
                grainAmount = filmNum("grainAmount", 0f),
                grainSize = filmNum("grainSize", 1f),
                grainRoughness = filmNum("grainRoughness", 0.35f),
                grainColor = filmNum("grainColor", 0f)
            ).sanitized()

            val hidden = when (val hVal = obj["hiddenParams"]) {
                is List<*> -> decodeHiddenParams(hVal.mapNotNull { it as? String }.joinToString(","))
                is String -> decodeHiddenParams(hVal)
                else -> emptySet()
            }

            val session = SavedSession(
                lutId = lutId,
                input = (obj["input"] as? Number)?.toInt()?.takeIf { it in ColorSpaces.VALID_INPUT_IDS },
                output = (obj["output"] as? Number)?.toInt()?.takeIf { it in ColorSpaces.VALID_OUTPUT_IDS },
                strength = num("strength", 1f, 0f..1f),
                exposure = num("exposure", 0f, -16f..16f),
                manualWhiteBalance = (obj["manualWhiteBalance"] as? Boolean) ?: false,
                temperature = num("temperature", 5500f, 2000f..10000f),
                tint = num("tint", 0f, -100f..100f),
                jpegQuality = (obj["jpegQuality"] as? Number)?.toInt()?.takeIf { it in listOf(95, 98, 100) } ?: 95,
                contrast = num("contrast", 1f, 0.5f..1.5f),
                saturation = num("saturation", 1f, 0f..2f),
                pipelineVersion = (obj["pipelineVersion"] as? Number)?.toInt()?.takeIf { it in listOf(1, 2) } ?: 2,
                vibrance = num("vibrance", 0f, -1f..1f),
                colorDensity = num("colorDensity", 0f, 0f..1f),
                highlightRolloff = num("highlightRolloff", 0.35f, 0f..1f),
                gamutCompression = num("gamutCompression", 1f, 0f..1f),
                highlights = num("highlights", 0f, -1f..1f),
                shadows = num("shadows", 0f, -1f..1f),
                memoryHsl = MemoryHslState(parseBand("skin"), parseBand("sky"), parseBand("foliage")),
                filmEffects = film,
                hiddenParams = hidden
            )
            PresetBackupItem(name = name, lutName = lutName, settings = session)
        }
        return PresetBackupPayload(schemaVersion = schemaVersion, app = app, exportedAt = exportedAt, presets = items)
    }

    fun resolveLutId(item: PresetBackupItem, availableLuts: List<SavedAsset>): String? {
        val byId = item.settings.lutId?.let { id -> availableLuts.firstOrNull { it.id == id }?.id }
        if (byId != null) return byId
        val byName = item.lutName?.let { name -> availableLuts.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id }
        return byName ?: item.settings.lutId
    }

    private fun q(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}

/** Minimal RFC 8259 JSON parser in pure Kotlin for JVM + Android unit test portability. */
private class MiniJson(private val src: String) {
    private var i = 0

    private fun skipWs() {
        while (i < src.length && src[i] in charArrayOf(' ', '\t', '\r', '\n')) i++
    }

    fun parseValue(): Any? {
        skipWs()
        require(i < src.length) { "JSON 提前结束" }
        return when (src[i]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> { expect("true"); true }
            'f' -> { expect("false"); false }
            'n' -> { expect("null"); null }
            else -> parseNumber()
        }
    }

    private fun expect(lit: String) {
        require(src.startsWith(lit, i)) { "JSON 语法错误（位置 $i）" }
        i += lit.length
    }

    private fun parseObject(): Map<String, Any?> {
        i++ // '{'
        skipWs()
        val map = LinkedHashMap<String, Any?>()
        if (i < src.length && src[i] == '}') { i++; return map }
        while (true) {
            skipWs()
            require(i < src.length && src[i] == '"') { "JSON 键必须为字符串（位置 $i）" }
            val key = parseString()
            skipWs()
            require(i < src.length && src[i] == ':') { "缺少冒号（位置 $i）" }
            i++
            map[key] = parseValue()
            skipWs()
            require(i < src.length) { "对象未闭合" }
            if (src[i] == '}') { i++; return map }
            require(src[i] == ',') { "对象缺少逗号（位置 $i）" }
            i++
        }
    }

    private fun parseArray(): List<Any?> {
        i++ // '['
        skipWs()
        val list = ArrayList<Any?>()
        if (i < src.length && src[i] == ']') { i++; return list }
        while (true) {
            list.add(parseValue())
            skipWs()
            require(i < src.length) { "数组未闭合" }
            if (src[i] == ']') { i++; return list }
            require(src[i] == ',') { "数组缺少逗号（位置 $i）" }
            i++
        }
    }

    private fun parseString(): String {
        i++ // '"'
        val sb = StringBuilder()
        while (i < src.length) {
            val ch = src[i++]
            if (ch == '"') return sb.toString()
            if (ch == '\\') {
                require(i < src.length) { "转义不完整" }
                when (val esc = src[i++]) {
                    '"', '\\', '/' -> sb.append(esc)
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        require(i + 4 <= src.length) { "Unicode 转义不完整" }
                        sb.append(src.substring(i, i + 4).toInt(16).toChar())
                        i += 4
                    }
                    else -> throw IllegalArgumentException("无效转义 \\$esc")
                }
            } else {
                sb.append(ch)
            }
        }
        throw IllegalArgumentException("字符串未闭合")
    }

    private fun parseNumber(): Number {
        val start = i
        if (src[i] == '-') i++
        while (i < src.length && src[i] in '0'..'9') i++
        var isFloat = false
        if (i < src.length && src[i] == '.') {
            isFloat = true; i++
            while (i < src.length && src[i] in '0'..'9') i++
        }
        if (i < src.length && (src[i] == 'e' || src[i] == 'E')) {
            isFloat = true; i++
            if (i < src.length && (src[i] == '+' || src[i] == '-')) i++
            while (i < src.length && src[i] in '0'..'9') i++
        }
        val token = src.substring(start, i)
        return if (isFloat) token.toDouble() else token.toLongOrNull() ?: token.toDouble()
    }

    companion object {
        fun parse(text: String): Any? {
            val parser = MiniJson(text)
            val result = parser.parseValue()
            parser.skipWs()
            require(parser.i == text.length) { "JSON 存在多余尾随内容" }
            return result
        }
    }
}

internal data class ExtractedLutFile(val displayName: String, val stagedFile: File)

internal object LutBatchExtractor {
    private const val MAX_SINGLE_CUBE_BYTES = 32L * 1024L * 1024L
    private const val MAX_ZIP_ENTRIES = 100

    fun extractCubesFromZip(
        stream: InputStream,
        stagingDir: File,
        cancelled: () -> Boolean = { false }
    ): List<ExtractedLutFile> {
        stagingDir.mkdirs()
        val extracted = mutableListOf<ExtractedLutFile>()
        try {
            ZipInputStream(stream).use { zis ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    if (cancelled()) throw java.util.concurrent.CancellationException("已取消批量导入")
                    val entry = zis.nextEntry ?: break
                    try {
                        if (entry.isDirectory) continue
                        val rawName = entry.name.replace('\\', '/')
                        if (rawName.contains("..") || rawName.startsWith("__MACOSX/")) continue
                        val baseName = rawName.substringAfterLast('/')
                        if (baseName.startsWith(".") || !baseName.endsWith(".cube", ignoreCase = true)) continue
                        require(extracted.size < MAX_ZIP_ENTRIES) { "单个 ZIP 最多导入 $MAX_ZIP_ENTRIES 个 .cube 文件" }

                        val staged = File(stagingDir, "${UUID.randomUUID()}.cube")
                        var total = 0L
                        try {
                            staged.outputStream().use { out ->
                                while (true) {
                                    if (cancelled()) throw java.util.concurrent.CancellationException("已取消批量导入")
                                    val count = zis.read(buffer)
                                    if (count < 0) break
                                    if (count == 0) continue
                                    total += count
                                    require(total <= MAX_SINGLE_CUBE_BYTES) { "LUT 文件过大：$baseName" }
                                    out.write(buffer, 0, count)
                                }
                            }
                            extracted.add(ExtractedLutFile(baseName, staged))
                        } catch (e: Throwable) {
                            staged.delete()
                            throw e
                        }
                    } finally {
                        zis.closeEntry()
                    }
                }
            }
            return extracted
        } catch (e: Throwable) {
            extracted.forEach { it.stagedFile.delete() }
            throw e
        }
    }
}
