package com.sixeyes.client.util.rotation

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Vanilla mouse input simulation: rotation deltas are produced as integer "dots"
 * (sensor steps) multiplied by the current GCD, so every emitted delta sits on the
 * sensitivity grid and inherits vanilla float accumulation artifacts instead of
 * hand-picked round values.
 */
object MouseSimulator {
    const val DEFAULT_FLICK_CAP_DOTS = 300
    const val DEFAULT_TRACK_CAP_DOTS = 60

    const val EPSILON = 1e-6f

    /**
     * Per-axis quantizer with residual feedback: sub-grid error of each step is
     * folded into the next one, so a path converges on its target instead of
     * systematically drifting below the grid.
     */
    class AxisQuantizer(private val gcd: Float) {
        var residual = 0.0f
            private set

        /** Returns the on-grid delta in degrees actually applied this tick. */
        fun step(desiredDelta: Float, maxDots: Int): Float {
            if (gcd <= EPSILON) return desiredDelta

            val goal = desiredDelta + residual
            val dots = (goal / gcd).roundToInt().coerceIn(-maxDots, maxDots)
            val actual = dots * gcd
            residual = goal - actual
            return actual
        }
    }

    /**
     * Discrete asymmetric ease profile of a human turn: fast acceleration
     * (small [accelExp]), gradual deceleration (large [decelExp]). Returns
     * cumulative progress per tick; strictly increasing, ends at exactly 1.
     */
    fun turnProgress(ticks: Int, accelExp: Float, decelExp: Float): FloatArray {
        require(ticks >= 1) { "ticks must be >= 1" }
        if (ticks == 1) return floatArrayOf(1.0f)

        val weights = FloatArray(ticks) { i ->
            val t = (i + 0.5f) / ticks
            t.pow(accelExp) * (1.0f - t).pow(decelExp)
        }

        var total = 0.0f
        for (w in weights) total += w
        if (total <= EPSILON) {
            return FloatArray(ticks) { i -> (i + 1.0f) / ticks }
        }

        val progress = FloatArray(ticks)
        var acc = 0.0f
        for (i in 0 until ticks) {
            acc += weights[i]
            progress[i] = (acc / total).coerceAtMost(1.0f)
        }
        progress[ticks - 1] = 1.0f
        return progress
    }

    /** Largest per-tick progress jump of a profile — used to size turn duration. */
    fun maxStep(progress: FloatArray): Float {
        var prev = 0.0f
        var max = 0.0f
        for (p in progress) {
            val step = p - prev
            if (step > max) max = step
            prev = p
        }
        return max
    }
}
