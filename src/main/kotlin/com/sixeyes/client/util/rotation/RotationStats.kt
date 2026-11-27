package com.sixeyes.client.util.rotation

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Aggregate metrics over a per-tick rotation trace, mirroring the behavioral
 * checks anti-cheats run on aim data: sensitivity grid compliance, duplicated
 * deltas, velocity variance and delta autocorrelation.
 */
class RotationStats private constructor(
    val deltaCount: Int,
    val significantCount: Int,
    val offGridCount: Int,
    val duplicatePairs: Int,
    val maxIdenticalRun: Int,
    val meanAbsAngle: Float,
    val angleStdDev: Float,
    val maxAbsAngle: Float,
    val lag1Autocorrelation: Float,
    val distinctRatio: Float
) {
    val gridCompliance: Float
        get() = if (deltaCount == 0) 1.0f else 1.0f - offGridCount.toFloat() / deltaCount

    fun summary(): String =
        "grid=${(gridCompliance * 100.0f).roundToInt()}% dup=$duplicatePairs run=$maxIdenticalRun " +
            "mean=${fmt(meanAbsAngle)} std=${fmt(angleStdDev)} max=${fmt(maxAbsAngle)} " +
            "ac1=${fmt(lag1Autocorrelation)} dist=${fmt(distinctRatio)}"

    private fun fmt(value: Float): String = String.format(java.util.Locale.ROOT, "%.2f", value)

    companion object {
        const val DUP_TOLERANCE = 1e-4f
        const val GRID_TOLERANCE = 2e-3f
        const val SIGNIFICANT_YAW = 2.0f

        fun of(trace: List<Rotation>, gcd: Float): RotationStats {
            if (trace.size < 2) {
                return RotationStats(0, 0, 0, 0, 0, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
            }

            val count = trace.size - 1
            val dYaw = FloatArray(count)
            val dPitch = FloatArray(count)
            var offGrid = 0
            for (i in 1 until trace.size) {
                val yawDelta = wrapDegrees(trace[i].yaw - trace[i - 1].yaw)
                val pitchDelta = trace[i].pitch - trace[i - 1].pitch
                dYaw[i - 1] = yawDelta
                dPitch[i - 1] = pitchDelta
                if (gcd > 1e-6f && (!onGrid(yawDelta, gcd) || !onGrid(pitchDelta, gcd))) {
                    offGrid++
                }
            }

            // Only deltas where the player actually turned matter for duplicate
            // delta checks; idle zero-deltas are vanilla behaviour.
            val significant = (0 until count).filter { abs(dYaw[it]) >= SIGNIFICANT_YAW }
            var duplicates = 0
            var run = 0
            var maxRun = 0
            for (k in significant.indices) {
                if (k == 0) {
                    run = 1
                    maxRun = maxOf(maxRun, run)
                    continue
                }
                val prev = significant[k - 1]
                val cur = significant[k]
                val same = abs(dYaw[cur] - dYaw[prev]) < DUP_TOLERANCE &&
                    abs(dPitch[cur] - dPitch[prev]) < DUP_TOLERANCE
                if (same) {
                    duplicates++
                    run++
                } else {
                    run = 1
                }
                maxRun = maxOf(maxRun, run)
            }

            val magnitudes = FloatArray(significant.size) {
                hypot(dYaw[significant[it]], dPitch[significant[it]])
            }
            val mean = magnitudes.average().toFloat()
            var variance = 0.0f
            for (m in magnitudes) variance += (m - mean) * (m - mean)
            variance = if (magnitudes.isNotEmpty()) variance / magnitudes.size else 0.0f

            return RotationStats(
                deltaCount = count,
                significantCount = significant.size,
                offGridCount = offGrid,
                duplicatePairs = duplicates,
                maxIdenticalRun = maxRun,
                meanAbsAngle = if (magnitudes.isEmpty()) 0.0f else mean,
                angleStdDev = sqrt(variance.toDouble()).toFloat(),
                maxAbsAngle = magnitudes.maxOrNull() ?: 0.0f,
                lag1Autocorrelation = autocorrelation(magnitudes),
                distinctRatio = distinctRatio(magnitudes)
            )
        }

        private fun onGrid(delta: Float, gcd: Float): Boolean {
            val remainder = abs(delta % gcd)
            return remainder < GRID_TOLERANCE || abs(remainder - gcd) < GRID_TOLERANCE
        }

        private fun wrapDegrees(angle: Float): Float {
            var d = angle % 360.0f
            if (d >= 180.0f) d -= 360.0f
            if (d < -180.0f) d += 360.0f
            return d
        }

        private fun distinctRatio(values: FloatArray): Float {
            if (values.isEmpty()) return 0.0f
            return values.map { (it * 10_000.0f).roundToInt() }.toSet().size.toFloat() / values.size
        }

        private fun autocorrelation(values: FloatArray): Float {
            if (values.size < 3) return 0.0f
            val head = values.copyOfRange(0, values.size - 1)
            val tail = values.copyOfRange(1, values.size)
            val meanHead = head.average()
            val meanTail = tail.average()

            var covariance = 0.0
            var varianceHead = 0.0
            var varianceTail = 0.0
            for (i in head.indices) {
                val dh = head[i] - meanHead
                val dt = tail[i] - meanTail
                covariance += dh * dt
                varianceHead += dh * dh
                varianceTail += dt * dt
            }
            val denom = sqrt(varianceHead * varianceTail)
            if (denom <= 1e-9) return 0.0f
            return (covariance / denom).toFloat()
        }
    }
}
