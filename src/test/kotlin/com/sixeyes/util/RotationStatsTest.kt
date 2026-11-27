package com.sixeyes.util

import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RotationStatsTest {

    private fun trace(vararg deltas: Pair<Float, Float>): List<Rotation> {
        val list = mutableListOf(Rotation(0.0f, 0.0f))
        var yaw = 0.0f
        var pitch = 0.0f
        for ((dYaw, dPitch) in deltas) {
            yaw += dYaw
            pitch += dPitch
            list += Rotation(yaw, pitch)
        }
        return list
    }

    @Test
    fun onGridTraceHasFullCompliance() {
        val stats = RotationStats.of(
            trace(0.15f to 0.0f, 0.3f to 0.15f, 0.45f to -0.15f, 9.9f to 0.0f),
            0.15f
        )
        assertEquals(0, stats.offGridCount)
        assertEquals(1.0f, stats.gridCompliance, 1e-6f)
    }

    @Test
    fun offGridDeltaIsDetected() {
        val stats = RotationStats.of(trace(0.07f to 0.0f, 0.3f to 0.3f), 0.15f)
        assertEquals(1, stats.offGridCount)
        assertTrue(stats.gridCompliance < 1.0f)
    }

    @Test
    fun duplicateDeltasAreDetected() {
        val stats = RotationStats.of(trace(9.9f to 0.0f, 9.9f to 0.0f, 9.9f to 0.0f), 0.15f)
        assertEquals(3, stats.significantCount)
        assertEquals(2, stats.duplicatePairs)
        assertEquals(3, stats.maxIdenticalRun)
    }

    @Test
    fun idleMicroDeltasAreNotSignificant() {
        val stats = RotationStats.of(trace(0.9f to 0.0f, 0.9f to 0.0f, 0.9f to 0.0f), 0.15f)
        assertEquals(0, stats.significantCount)
        assertEquals(0, stats.duplicatePairs)
    }

    @Test
    fun wrapAroundDeltaIsHandled() {
        val trace = listOf(Rotation(179.9f, 0.0f), Rotation(-170.2f, 0.0f))
        val stats = RotationStats.of(trace, 0.15f)
        assertEquals(0, stats.offGridCount)
        assertEquals(1, stats.significantCount)
    }

    @Test
    fun risingMagnitudesGivePositiveAutocorrelation() {
        val stats = RotationStats.of(
            trace(3.0f to 0.0f, 4.05f to 0.0f, 5.1f to 0.0f, 6.0f to 0.0f, 7.05f to 0.0f, 8.1f to 0.0f),
            0.15f
        )
        assertTrue(stats.lag1Autocorrelation > 0.5f, "ac1=${stats.lag1Autocorrelation}")
        assertTrue(stats.angleStdDev > 0.0f)
    }

    @Test
    fun alternatingMagnitudesGiveNegativeAutocorrelation() {
        val stats = RotationStats.of(
            trace(3.0f to 0.0f, 30.0f to 0.0f, 3.0f to 0.0f, 30.0f to 0.0f, 3.0f to 0.0f, 30.0f to 0.0f),
            0.15f
        )
        assertTrue(stats.lag1Autocorrelation < 0.0f, "ac1=${stats.lag1Autocorrelation}")
    }

    @Test
    fun distinctRatioReflectsVariety() {
        val constant = RotationStats.of(trace(9.9f to 0.0f, 9.9f to 0.0f, 9.9f to 0.0f, 9.9f to 0.0f), 0.15f)
        assertEquals(0.25f, constant.distinctRatio, 1e-3f)

        val varied = RotationStats.of(trace(3.0f to 0.0f, 6.0f to 0.0f, 9.0f to 0.0f, 12.0f to 0.0f), 0.15f)
        assertEquals(1.0f, varied.distinctRatio, 1e-3f)
    }

    @Test
    fun emptyAndSingleTraceAreSafe() {
        val empty = RotationStats.of(emptyList(), 0.15f)
        assertEquals(0, empty.deltaCount)
        assertEquals(1.0f, empty.gridCompliance, 1e-6f)

        val single = RotationStats.of(listOf(Rotation(0.0f, 0.0f)), 0.15f)
        assertEquals(0, single.deltaCount)
    }
}
