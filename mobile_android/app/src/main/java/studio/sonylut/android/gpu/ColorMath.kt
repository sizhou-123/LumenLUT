package studio.sonylut.android.gpu

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Pure Kotlin Bradford chromatic adaptation and Kang 2002 CCT/tint math matching color_core.cpp.
 * Returned 3x3 matrices are column-major (9 floats) for direct glUniformMatrix3fv upload.
 */
internal object ColorMath {
    val identityMatrix3: FloatArray = floatArrayOf(
        1f, 0f, 0f,
        0f, 1f, 0f,
        0f, 0f, 1f
    )

    val d65White: DoubleArray = doubleArrayOf(0.9505, 1.0, 1.0890)

    private val bradford = arrayOf(
        doubleArrayOf(0.8951, 0.2664, -0.1614),
        doubleArrayOf(-0.7502, 1.7135, 0.0367),
        doubleArrayOf(0.0389, -0.0685, 1.0296)
    )

    private val bradfordInv = arrayOf(
        doubleArrayOf(0.9869929054667123, -0.1470542564209901, 0.1599626516637512),
        doubleArrayOf(0.4323052697233945, 0.5183602715367776, 0.0492912282128556),
        doubleArrayOf(-0.0085286645751773, 0.0400428216540849, 0.9684866957875502)
    )

    val jpegRefWhite: DoubleArray by lazy { whitePointForTemperature(6500.0, 0.0) }

    private fun kangXy(t: Double): Pair<Double, Double> {
        val x = if (t <= 4000.0) {
            -0.2661239e9 / (t * t * t) - 0.2343580e6 / (t * t) + 0.8776956e3 / t + 0.179910
        } else {
            -3.0258469e9 / (t * t * t) + 2.1070379e6 / (t * t) + 0.2226347e3 / t + 0.240390
        }
        val y = when {
            t <= 2222.0 -> -1.1063814 * x * x * x - 1.34811020 * x * x + 2.18555832 * x - 0.20219683
            t <= 4000.0 -> -0.9549476 * x * x * x - 1.37418593 * x * x + 2.09137015 * x - 0.16748867
            else -> 3.0817580 * x * x * x - 5.87338670 * x * x + 3.75112997 * x - 0.37001483
        }
        return x to y
    }

    fun whitePointForTemperature(temperature: Double, tint: Double = 0.0): DoubleArray {
        val t = temperature.coerceIn(2000.0, 10000.0)
        val ti = tint.coerceIn(-100.0, 100.0)
        var (x, y) = kangXy(t)
        if (ti != 0.0) {
            fun toUv(cx: Double, cy: Double): Pair<Double, Double> {
                val denom = -2.0 * cx + 12.0 * cy + 3.0
                return (4.0 * cx / denom) to (6.0 * cy / denom)
            }
            val dt = if (t >= 10000.0 || (t > 3999.0 && t <= 4000.0)) -1.0 else 1.0
            val (x2, y2) = kangXy(t + dt)
            val (u0, v0) = toUv(x, y)
            val (u1, v1) = toUv(x2, y2)
            val du = (u1 - u0) * dt
            val dv = (v1 - v0) * dt
            val len = hypot(dv, -du)
            if (len > 1e-12) {
                val duv = ti * 0.0005
                val u = u0 + duv * (dv / len)
                val v = v0 + duv * (-du / len)
                val denom = 2.0 * u - 8.0 * v + 4.0
                if (abs(denom) > 1e-9) {
                    x = (3.0 * u / denom).coerceIn(0.01, 0.85)
                    y = (2.0 * v / denom).coerceIn(0.05, 0.85)
                }
            }
        }
        val z = max(0.01, 1.0 - x - y)
        return doubleArrayOf(x / y, 1.0, z / y)
    }

    private fun mulMatVec(m: Array<DoubleArray>, p: DoubleArray): DoubleArray = doubleArrayOf(
        m[0][0] * p[0] + m[0][1] * p[1] + m[0][2] * p[2],
        m[1][0] * p[0] + m[1][1] * p[1] + m[1][2] * p[2],
        m[2][0] * p[0] + m[2][1] * p[1] + m[2][2] * p[2]
    )

    /** Returns a column-major 3x3 float matrix for GLSL mat3 * vec3. */
    fun bradfordAdaptation(sourceWhite: DoubleArray, destinationWhite: DoubleArray): FloatArray {
        if (sourceWhite.contentEquals(destinationWhite)) return identityMatrix3.copyOf()
        val lmsSrc = mulMatVec(bradford, sourceWhite)
        val lmsDst = mulMatVec(bradford, destinationWhite)
        for (i in 0 until 3) {
            if (abs(lmsSrc[i]) < 1e-12) return identityMatrix3.copyOf()
        }
        val scale = doubleArrayOf(lmsDst[0] / lmsSrc[0], lmsDst[1] / lmsSrc[1], lmsDst[2] / lmsSrc[2])
        val colMajor = FloatArray(9)
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                val value =
                    bradfordInv[row][0] * scale[0] * bradford[0][col] +
                        bradfordInv[row][1] * scale[1] * bradford[1][col] +
                        bradfordInv[row][2] * scale[2] * bradford[2][col]
                colMajor[col * 3 + row] = value.toFloat()
            }
        }
        return colMajor
    }

    fun maskWbMatrix(temperature: Double, tint: Double): FloatArray {
        val targetKelvin = (6500.0 + temperature * 35.0).coerceIn(2000.0, 10000.0)
        val targetTint = tint.coerceIn(-100.0, 100.0)
        return bradfordAdaptation(whitePointForTemperature(targetKelvin, targetTint), jpegRefWhite)
    }
}
