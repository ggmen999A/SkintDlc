package com.sixeyes.util

import com.sixeyes.client.util.rotation.SmoothNoise1D
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SmoothNoise1DTest {

    @Test
    fun outputIsBounded() {
        val noise = SmoothNoise1D(3L)
        for (i in 0 until 500) {
            val v = noise.sample(i * 0.1f)
            assertTrue(v >= -1.0f && v <= 1.0f, "value $v out of bounds at t=${i * 0.1f}")
        }
    }

    @Test
    fun consecutiveSamplesAreSmooth() {
        val noise = SmoothNoise1D(5L, wavelength = 3.0f)
        var prev = noise.sample(0.0f)
        for (i in 1 until 200) {
            val v = noise.sample(i * 0.05f)
            assertTrue(abs(v - prev) < 0.35f, "jump ${v - prev} at t=${i * 0.05f}")
            prev = v
        }
    }

    @Test
    fun deterministicPerSeed() {
        val a = SmoothNoise1D(42L).sample(7.3f)
        val b = SmoothNoise1D(42L).sample(7.3f)
        assertEquals(a, b, 1e-6f)
    }

    @Test
    fun differentSeedsDiffer() {
        val a = SmoothNoise1D(1L)
        val b = SmoothNoise1D(2L)
        var differs = false
        for (i in 0 until 50) {
            if (abs(a.sample(i.toFloat()) - b.sample(i.toFloat())) > 1e-3f) {
                differs = true
                break
            }
        }
        assertTrue(differs)
    }
}
