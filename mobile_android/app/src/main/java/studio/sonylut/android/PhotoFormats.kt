package studio.sonylut.android

import java.io.File

/**
 * Single source of truth for supported multi-brand camera/phone photo formats
 * and color spaces (input Log profiles + output delivery spaces).
 */
internal object PhotoFormats {
    val RAW_EXTENSIONS: Set<String> = setOf(
        "arw", "srf", "sr2",
        "cr2", "cr3", "crw",
        "nef", "nrw",
        "raf",
        "rw2", "raw",
        "orf",
        "dng",
        "pef",
        "3fr", "fff",
        "srw",
        "x3f",
        "iiq",
        "rwl",
        "erf",
        "dcr", "kdc",
        "mrw",
        "mos"
    )

    val TRANSCODE_RASTER_EXTENSIONS: Set<String> = setOf("heic", "heif", "hif", "png", "webp")
    val JPEG_EXTENSIONS: Set<String> = setOf("jpg", "jpeg")
    val RASTER_EXTENSIONS: Set<String> = JPEG_EXTENSIONS + TRANSCODE_RASTER_EXTENSIONS
    val ALL_IMPORT_EXTENSIONS: Set<String> = RAW_EXTENSIONS + RASTER_EXTENSIONS
    val STORED_PHOTO_EXTENSIONS: Set<String> = RAW_EXTENSIONS + JPEG_EXTENSIONS

    private val HEIF_BRANDS: Set<String> = setOf(
        "heic", "heix", "hevc", "hevx",
        "mif1", "msf1", "heim", "heis",
        "hevm", "hevs", "avif"
    )

    fun isRawExtension(extension: String?): Boolean =
        extension != null && extension.lowercase() in RAW_EXTENSIONS

    fun isRawFile(file: File?): Boolean =
        file != null && isRawExtension(file.extension)

    fun isTranscodeRasterExtension(extension: String?): Boolean =
        extension != null && extension.lowercase() in TRANSCODE_RASTER_EXTENSIONS

    enum class DetectedPhotoFormat(
        val canonicalExt: String,
        val isRaw: Boolean,
        val needsTranscode: Boolean
    ) {
        JPEG("jpg", false, false),
        PNG("png", false, true),
        WEBP("webp", false, true),
        HEIF("heic", false, true),
        CANON_CR3("cr3", true, false),
        FUJI_RAF("raf", true, false),
        OLYMPUS_ORF("orf", true, false),
        PANASONIC_RW2("rw2", true, false),
        SIGMA_X3F("x3f", true, false),
        MINOLTA_MRW("mrw", true, false),
        CANON_CRW("crw", true, false),
        TIFF_RAW("dng", true, false)
    }

    private fun asciiAt(bytes: ByteArray, offset: Int, text: String): Boolean {
        if (offset < 0 || offset + text.length > bytes.size) return false
        for (i in text.indices) {
            if (bytes[offset + i] != text[i].code.toByte()) return false
        }
        return true
    }

    private fun matchAt(bytes: ByteArray, offset: Int, vararg expected: Int): Boolean {
        if (offset < 0 || offset + expected.size > bytes.size) return false
        for (i in expected.indices) {
            if ((bytes[offset + i].toInt() and 0xFF) != expected[i]) return false
        }
        return true
    }

    fun detectFormat(header: ByteArray, declaredExt: String? = null): DetectedPhotoFormat? {
        if (header.size >= 3 && matchAt(header, 0, 0xFF, 0xD8, 0xFF)) {
            return DetectedPhotoFormat.JPEG
        }
        if (matchAt(header, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return DetectedPhotoFormat.PNG
        }
        if (asciiAt(header, 0, "RIFF") && asciiAt(header, 8, "WEBP")) {
            return DetectedPhotoFormat.WEBP
        }
        if (asciiAt(header, 4, "ftyp")) {
            val end = minOf(header.size, 64)
            var pos = 8
            while (pos + 4 <= end) {
                val brand = String(header, pos, 4, Charsets.ISO_8859_1)
                if (brand == "crx ") return DetectedPhotoFormat.CANON_CR3
                if (brand in HEIF_BRANDS) return DetectedPhotoFormat.HEIF
                pos += 4
                // Skip minor_version right after major brand (offset 12..15)
                if (pos == 12) pos = 16
            }
        }
        if (asciiAt(header, 0, "FUJIFILMCCD-RAW")) return DetectedPhotoFormat.FUJI_RAF
        if (asciiAt(header, 0, "IIRO") || asciiAt(header, 0, "IIRS")) return DetectedPhotoFormat.OLYMPUS_ORF
        if (matchAt(header, 0, 0x49, 0x49, 0x55, 0x00) || matchAt(header, 0, 0x4D, 0x4D, 0x00, 0x55)) {
            return DetectedPhotoFormat.PANASONIC_RW2
        }
        if (asciiAt(header, 0, "FOVb")) return DetectedPhotoFormat.SIGMA_X3F
        if (matchAt(header, 0, 0x00, 0x4D, 0x52, 0x4D)) return DetectedPhotoFormat.MINOLTA_MRW
        if (matchAt(header, 0, 0x49, 0x49, 0x1A, 0x00) && asciiAt(header, 6, "HEAPCCDR")) {
            return DetectedPhotoFormat.CANON_CRW
        }
        val isTiff = matchAt(header, 0, 0x49, 0x49, 0x2A, 0x00) ||
            matchAt(header, 0, 0x4D, 0x4D, 0x00, 0x2A) ||
            matchAt(header, 0, 0x49, 0x49, 0x2B, 0x00) ||
            matchAt(header, 0, 0x4D, 0x4D, 0x00, 0x2B)
        if (isTiff) return DetectedPhotoFormat.TIFF_RAW
        return null
    }

    /**
     * Validates a header against an optional declared extension and resolves the
     * canonical extension used when storing the file in the app workspace.
     */
    fun resolveExtension(header: ByteArray, declaredExt: String?): String {
        val ext = declaredExt?.lowercase()?.takeIf { it.isNotEmpty() }
        val detected = detectFormat(header, ext)
            ?: throw IllegalArgumentException(
                if (ext == null) "无法识别该照片格式，请选择主流相机 RAW 或 JPEG/HEIC/PNG/WebP 照片"
                else "文件内容与照片类型不一致"
            )
        if (ext == null) return detected.canonicalExt
        if (ext in JPEG_EXTENSIONS) {
            require(detected == DetectedPhotoFormat.JPEG) { "文件内容与照片类型不一致" }
            return ext
        }
        if (ext in RAW_EXTENSIONS) {
            require(detected.isRaw) { "文件内容与照片类型不一致" }
            return ext
        }
        if (ext == "png") {
            require(detected == DetectedPhotoFormat.PNG) { "文件内容与照片类型不一致" }
            return ext
        }
        if (ext == "webp") {
            require(detected == DetectedPhotoFormat.WEBP) { "文件内容与照片类型不一致" }
            return ext
        }
        if (ext in setOf("heic", "heif", "hif")) {
            require(detected == DetectedPhotoFormat.HEIF) { "文件内容与照片类型不一致" }
            return ext
        }
        throw IllegalArgumentException("暂不支持该照片格式，请选择主流相机 RAW 或 JPEG/HEIC/PNG/WebP 照片")
    }
}

internal object ColorSpaces {
    data class SpaceSpec(
        val id: Int,
        val shortLabel: String,
        val fullLabel: String,
        val isLog: Boolean
    )

    val INPUT_SPACES: List<SpaceSpec> = listOf(
        SpaceSpec(0, "sRGB", "sRGB（标准照片）", false),
        SpaceSpec(1, "S-Log3", "Sony S-Log3 / S-Gamut3.Cine", true),
        SpaceSpec(3, "C-Log2", "Canon Log 2 / Cinema Gamut", true),
        SpaceSpec(4, "C-Log3", "Canon Log 3 / Cinema Gamut", true),
        SpaceSpec(5, "N-Log", "Nikon N-Log / Rec.2020", true),
        SpaceSpec(6, "F-Log", "Fuji F-Log / F-Gamut", true),
        SpaceSpec(7, "F-Log2", "Fuji F-Log2 / F-Gamut", true),
        SpaceSpec(8, "V-Log", "Lumix V-Log / V-Gamut", true),
        SpaceSpec(9, "Apple Log", "Apple Log / Rec.2020", true)
    )

    val OUTPUT_SPACES: List<SpaceSpec> = listOf(
        SpaceSpec(0, "sRGB", "sRGB", false),
        SpaceSpec(2, "Rec.709", "Rec.709 / Gamma 2.4", false)
    )

    val VALID_INPUT_IDS: Set<Int> = INPUT_SPACES.mapTo(linkedSetOf()) { it.id }
    val VALID_OUTPUT_IDS: Set<Int> = OUTPUT_SPACES.mapTo(linkedSetOf()) { it.id }

    fun isLogInput(id: Int?): Boolean = id != null && id in VALID_INPUT_IDS && id != 0

    fun inputShortLabel(id: Int?): String =
        INPUT_SPACES.firstOrNull { it.id == id }?.shortLabel ?: "未指定"

    fun outputShortLabel(id: Int?): String =
        OUTPUT_SPACES.firstOrNull { it.id == id }?.shortLabel ?: "未指定"
}
