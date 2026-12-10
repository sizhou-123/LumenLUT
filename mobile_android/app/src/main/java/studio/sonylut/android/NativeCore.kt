package studio.sonylut.android

object NativeCore {
    init { System.loadLibrary("sony_lut") }
    external fun version(): String
    external fun createJob(): Long
    external fun cancelJob(job: Long)
    external fun releaseJob(job: Long)
    /** Validate and retain the parsed LUT on a worker thread, using its final private path. */
    external fun prepareLut(path: String)
    external fun renderFile(
        job: Long, source: String, lut: String, destination: String, profile: String,
        input: Int, output: Int, strength: Double, ev: Double, maximumEdge: Int,
        orientation: Int, temperature: Double, tint: Double, jpegQuality: Int = 95,
        contrast: Double = 1.0, saturation: Double = 1.0, pipelineVersion: Int = 1,
        vibrance: Double = 0.0, colorDensity: Double = 0.0,
        phaseBParams: DoubleArray? = null, maskParams: DoubleArray? = null
    )
    external fun renderPreview(
        job: Long, source: String, lut: String, input: Int, output: Int,
        strength: Double, ev: Double, maximumEdge: Int, orientation: Int,
        temperature: Double, tint: Double, contrast: Double, saturation: Double,
        draft: Boolean, pipelineVersion: Int = 1, vibrance: Double = 0.0,
        colorDensity: Double = 0.0, phaseBParams: DoubleArray? = null,
        maskParams: DoubleArray? = null, overlayMaskIndex: Int = -1
    ): android.graphics.Bitmap
    external fun renderPreviewTile(
        job: Long, source: String, lut: String, input: Int, output: Int,
        strength: Double, ev: Double, orientation: Int,
        temperature: Double, tint: Double, contrast: Double, saturation: Double,
        pipelineVersion: Int = 1, vibrance: Double = 0.0, colorDensity: Double = 0.0,
        phaseBParams: DoubleArray? = null, maskParams: DoubleArray? = null,
        overlayMaskIndex: Int = -1, u0: Double, v0: Double, u1: Double, v1: Double,
        maxTileEdge: Int
    ): android.graphics.Bitmap
    external fun extractGpuBaseFrame(
        job: Long, source: String, edge: Int, orientation: Int, v2: Boolean, draft: Boolean
    ): Array<Any>
    external fun extractGpuDetailTile(
        job: Long, source: String, orientation: Int, v2: Boolean,
        u0: Double, v0: Double, u1: Double, v1: Double, maxTileEdge: Int
    ): Array<Any>
    external fun extractGpuLut(lut: String): Array<Any>
    external fun extractGpuGuidedField(
        job: Long, source: String, lut: String, input: Int, output: Int,
        strength: Double, ev: Double, edge: Int, orientation: Int,
        temperature: Double, tint: Double, pipelineVersion: Int, phaseBParams: DoubleArray?
    ): Array<Any>
    external fun extractGpuSceneMasks(job: Long, source: String, orientation: Int): Array<Any>
    external fun analyzeSceneMasks(job: Long, source: String, orientation: Int): DoubleArray
    /** Call on a worker thread using an app-private file path. */
    external fun inspectRaw(path: String): IntArray
    external fun renderPixel(cube: String, xyz: DoubleArray, input: Int, output: Int, strength: Double, ev: Double): DoubleArray
}
