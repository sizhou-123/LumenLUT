package studio.sonylut.android

import java.util.Locale

internal data class VideoSettings(
    val width: Int, val height: Int, val rotation: Int, val durationUs: Long,
    val fps: Int, val sourceBitrate: Int, val audioMime: String?
) {
    init {
        require(width > 0 && height > 0 && durationUs > 0) { "无法读取视频尺寸或时长" }
        require(rotation in listOf(0, 90, 180, 270)) { "无法识别视频方向" }
    }
    val portraitRotation get() = rotation % 180 != 0
    val displayWidth get() = if (portraitRotation) height else width
    val displayHeight get() = if (portraitRotation) width else height
    val hasAudio get() = audioMime != null
    val canCopyAudio get() = audioMime == "audio/mp4a-latm"
    val bitrate get() = maxOf(sourceBitrate.toLong(), width.toLong() * height * fps / 6)
        .coerceIn(2_000_000L, 100_000_000L).toInt()

    fun progress(ptsUs: Long) = (ptsUs.toDouble() * 100 / durationUs).toInt().coerceIn(0, 99)
}

internal fun videoTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}
