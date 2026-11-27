package com.sixeyes.client.util.rotation

import kotlin.math.floor
import kotlin.random.Random

/**
 * 1D value noise with smoothstep interpolation: smooth, autocorrelated signal
 * in [-1, 1]. Used for hand tremor — per-tick deltas of a real hand are
 * correlated, unlike i.i.d. white noise.
 */
class SmoothNoise1D(
    seed: Long,
    private val wavelength: Float = 3.0f,
    private val latticeSize: Int = 64
) {
    private val lattice: FloatArray

    init {
        val rng = Random(seed)
        lattice = FloatArray(latticeSize) { rng.nextFloat() * 2.0f - 1.0f }
    }

    fun sample(t: Float): Float {
        val x = t / wavelength
        val i = floor(x).toInt()
        val frac = x - i

        val a = latticeValue(i)
        val b = latticeValue(i + 1)

        val s = frac * frac * (3.0f - 2.0f * frac)
        return a + (b - a) * s
    }

    private fun latticeValue(i: Int): Float {
        val idx = ((i % latticeSize) + latticeSize) % latticeSize
        return lattice[idx]
    }
}
