package com.sixeyes.util

import com.sixeyes.client.util.rotation.MouseSimulator
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.random.Random

class MouseSimulatorTest {

    @Test
    fun quantizerStepsLieOnSensitivityGrid() {
        val rng = Random(7L)
        val q = MouseSimulator.AxisQuantizer(0.15f)
        repeat(200) {
            val desired = rng.nextFloat() * 80.0f - 40.0f
            val step = q.step(desired, 300)
            val remainder = abs(step % 0.15f)
            assertTrue(remainder < 1e-3f || abs(remainder - 0.15f) < 1e-3f, "step $desired -> $step off grid")
        }
    }

    @Test
    fun quantizerConvergesWithResidual() {
        val q = MouseSimulator.AxisQuantizer(0.15f)
        var sum = 0.0f
        repeat(100) { sum += q.step(0.07f, 60) }
        // 100 * 0.07 = 7.0; residual feedback keeps the cumulative error under one grid step
        assertTrue(abs(sum - 7.0f) <= 0.15f + 1e-3f, "cumulative sum $sum drifted from 7.0")
    }

    @Test
    fun quantizerRespectsDotsCap() {
        val q = MouseSimulator.AxisQuantizer(0.15f)
        val step = q.step(500.0f, 5)
        assertEquals(0.75f, step, 1e-4f)
    }

    @Test
    fun quantizerDegenerateGcdPassesThrough() {
        val q = MouseSimulator.AxisQuantizer(0.0f)
        assertEquals(2.5f, q.step(2.5f, 10), 1e-6f)
    }

    @Test
    fun turnProgressIsMonotonicAndComplete() {
        val p = MouseSimulator.turnProgress(8, 0.8f, 4.0f)
        assertEquals(8, p.size)
        assertTrue(p[0] > 0.0f)
        for (i in 1 until p.size) {
            assertTrue(p[i] > p[i - 1], "progress not increasing at $i")
        }
        assertEquals(1.0f, p.last(), 1e-6f)
    }

    @Test
    fun turnProgressPeaksEarlyForAsymmetricProfile() {
        val p = MouseSimulator.turnProgress(10, 0.8f, 4.0f)
        var maxStepIdx = 0
        var maxStep = 0.0f
        var prev = 0.0f
        for (i in p.indices) {
            val step = p[i] - prev
            if (step > maxStep) {
                maxStep = step
                maxStepIdx = i
            }
            prev = p[i]
        }
        assertTrue(maxStepIdx <= 4, "peak velocity at tick $maxStepIdx, expected early")
    }

    @Test
    fun turnProgressHandlesSingleTick() {
        val p = MouseSimulator.turnProgress(1, 0.8f, 4.0f)
        assertEquals(1, p.size)
        assertEquals(1.0f, p[0])
    }
}
