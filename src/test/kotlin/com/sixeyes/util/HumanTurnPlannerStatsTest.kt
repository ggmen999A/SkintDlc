package com.sixeyes.util

import com.sixeyes.client.util.rotation.HumanTurnPlanner
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationStats
import com.sixeyes.client.util.rotation.TurnConfig
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.random.Random

class HumanTurnPlannerStatsTest {

    private val config = TurnConfig(gcd = 0.15f)
    private val planner = HumanTurnPlanner(config)

    private data class Case(val from: Rotation, val to: Rotation, val seed: Long)

    private fun cases(count: Int = 200): List<Case> = (0 until count).map { i ->
        val rng = Random(i.toLong())
        val from = Rotation(rng.nextFloat() * 360.0f - 180.0f, rng.nextFloat() * 160.0f - 80.0f)
        val to = Rotation(
            from.yaw + (rng.nextFloat() * 300.0f - 150.0f),
            rng.nextFloat() * 160.0f - 80.0f
        )
        Case(from, to, i.toLong() * 31L + 7L)
    }

    private fun wrapDeg(angle: Float): Float {
        var d = angle % 360.0f
        if (d >= 180.0f) d -= 360.0f
        if (d < -180.0f) d += 360.0f
        return d
    }

    @Test
    fun generatedPathsStayOnSensitivityGrid() {
        var offGrid = 0
        var deltas = 0
        for (case in cases()) {
            val stats = RotationStats.of(planner.plan(case.from, case.to, case.seed).steps, config.gcd)
            offGrid += stats.offGridCount
            deltas += stats.deltaCount
        }
        assertTrue(deltas > 2_000, "only $deltas deltas generated")
        assertEquals(0, offGrid, "$offGrid of $deltas deltas are off the sensitivity grid")
    }

    @Test
    fun adjacentDuplicateDeltaRateStaysLow() {
        var duplicates = 0
        var significant = 0
        for (case in cases()) {
            val stats = RotationStats.of(planner.plan(case.from, case.to, case.seed).steps, config.gcd)
            duplicates += stats.duplicatePairs
            significant += stats.significantCount
        }
        assertTrue(significant > 1_000, "only $significant significant deltas")
        val rate = duplicates.toFloat() / significant
        assertTrue(rate < 0.05f, "adjacent duplicate delta rate $rate ($duplicates of $significant)")
    }

    @Test
    fun deltasAtPlacementLikeMomentsDiffer() {
        // Mirrors Grim's DuplicateRotPlace: compares deltas whenever a block
        // could be placed, i.e. every other tick.
        var duplicates = 0
        var samples = 0
        for (case in cases()) {
            val path = planner.plan(case.from, case.to, case.seed)
            var previous: Rotation? = null
            var i = 0
            while (i + 1 < path.steps.size) {
                val delta = Rotation(
                    wrapDeg(path.steps[i + 1].yaw - path.steps[i].yaw),
                    path.steps[i + 1].pitch - path.steps[i].pitch
                )
                if (abs(delta.yaw) >= 2.0f) {
                    val prev = previous
                    if (prev != null &&
                        abs(delta.yaw - prev.yaw) < 1e-4f &&
                        abs(delta.pitch - prev.pitch) < 1e-4f
                    ) {
                        duplicates++
                    }
                    previous = delta
                    samples++
                }
                i += 2
            }
        }
        assertTrue(samples > 300, "only $samples placement-like samples")
        val rate = duplicates.toFloat() / samples
        assertTrue(rate < 0.05f, "placement-like duplicate rate $rate ($duplicates of $samples)")
    }

    @Test
    fun motionIsSmoothAndVariable() {
        var ac1Sum = 0.0f
        var stdSum = 0.0f
        var count = 0
        for (case in cases()) {
            val stats = RotationStats.of(planner.plan(case.from, case.to, case.seed).steps, config.gcd)
            if (stats.significantCount < 4) continue
            ac1Sum += stats.lag1Autocorrelation
            stdSum += stats.angleStdDev
            count++
        }
        assertTrue(count > 100, "only $count usable paths")
        val meanAc1 = ac1Sum / count
        val meanStd = stdSum / count
        assertTrue(meanAc1 > 0.2f, "mean delta autocorrelation $meanAc1 — motion not coherent")
        assertTrue(meanStd > 0.5f, "mean velocity std $meanStd — motion too constant")
    }
}
