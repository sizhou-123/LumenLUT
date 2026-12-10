package studio.sonylut.android

/** Keep failures actionable without exposing native paths or English exceptions. */
fun editorFailure(error: Exception): String = when (error) {
    is SecurityException -> "文件访问权限已失效，请重新选择照片或 LUT"
    is java.io.FileNotFoundException -> "找不到文件，请重新选择照片或 LUT"
    else -> {
        val detail = error.message.orEmpty()
        when {
            detail.contains("space", true) || detail.contains("ENOSPC", true) -> "手机空间不足，请清理空间后重试"
            detail.any { it in '\u4e00'..'\u9fff' } -> detail
            else -> "文件读取或处理失败，请检查照片和 LUT 后重试"
        }
    }
}
