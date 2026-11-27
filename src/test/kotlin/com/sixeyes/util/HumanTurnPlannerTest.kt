package com.sixeyes.util

import com.sixeyes.client.util.rotation.HumanTurnPlanner
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.TurnConfig
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HumanTurnPlannerTest {

    private val config = TurnConfig(gcd = 0.15f)
    private val planner = HumanTurnPlanner(config)

    private fun wrapDeg(a: Float): Float {
        var d = a % 360.0f
        if (d >= 180.0f) d -= 360.0f
        if (d < -180.0f) d += 360.0f
        return d
    }

    @Test
    fun pathArrivesAtTarget() {
        val cases = listOf(
            Rotation(0.0f, 0.0f) to Rotation(40.0f, -12.0f),
            Rotation(150.0f, 20.0f) to Rotation(-150.0f, 5.0f), // yaw wrap-around
            Rotation(-60.0f, 10.0f) to Rotation(-60.0f, 10.0f), // zero distance
            Rotation(0.0f, 80.0f) to Rotation(30.0f, 89.0f)     // near pitch pole
        )
        for ((from, to) in cases) {
            val path = planner.plan(from, to, seed = 1234L)
            assertTrue(path.settleIndex in path.steps.indices, "no settle step for $from -> $to")
            for (i in path.settleIndex until path.steps.size) {
                val error = path.steps[i].angleTo(to)
                assertTrue(
                    error <= config.settleToleranceDeg,
                    "case $from -> $to step $i error $error exceeds tolerance"
                )
            }
        }
    }

    @Test
    fun reactionHoldsStartPosition() {
        val path = planner.plan(Rotation(10.0f, 5.0f), Rotation(80.0f, -20.0f), seed = 99L)
        val held = path.steps.takeWhile { it.yaw == 10.0f && it.pitch == 5.0f }.size
        assertTrue(held in config.reactionMinTicks..config.reactionMaxTicks, "held $held ticks")
    }

    @Test
    fun deltasLieOnSensitivityGrid() {
        val path = planner.plan(Rotation(0.0f, 0.0f), Rotation(120.0f, 30.0f), seed = 5L)
        var prev = path.start
        for (step in path.steps) {
            val dYaw = wrapDeg(step.yaw - prev.yaw)
            val dPitch = step.pitch - prev.pitch
            for (d in listOf(dYaw, dPitch)) {
                val remainder = abs(d % 0.15f)
                assertTrue(
                    remainder < 2e-3f || abs(remainder - 0.15f) < 2e-3f,
                    "delta $d off grid"
                )
            }
            prev = step
        }
    }

    @Test
    fun sameSeedIsDeterministic() {
        val a = planner.plan(Rotation(0.0f, 0.0f), Rotation(60.0f, 10.0f), seed = 77L)
        val b = planner.plan(Rotation(0.0f, 0.0f), Rotation(60.0f, 10.0f), seed = 77L)
        assertEquals(a.steps.size, b.steps.size)
        assertEquals(a.settleIndex, b.settleIndex)
        for (i in a.steps.indices) {
            assertEquals(a.steps[i].yaw, b.steps[i].yaw, 1e-5f)
            assertEquals(a.steps[i].pitch, b.steps[i].pitch, 1e-5f)
        }
    }

    @Test
    fun differentSeedsProduceDifferentPaths() {
        val from = Rotation(0.0f, 0.0f)
        val to = Rotation(50.0f, 15.0f)
        val sequences = (0L until 20L).map { seed ->
            planner.plan(from, to, seed).steps.joinToString(",") { "${it.yaw},${it.pitch}" }
        }.toSet()
        assertTrue(sequences.size >= 15, "only ${sequences.size} distinct paths out of 20 seeds")
    }

    @Test
    fun motionDeltasAreNotConstant() {
        val path = planner.plan(Rotation(0.0f, 0.0f), Rotation(90.0f, 0.0f), seed = 11L)
        val deltas = mutableListOf<Float>()
        var prev = path.steps.first()
        for (i in 1 until path.steps.size) {
            deltas += wrapDeg(path.steps[i].yaw - prev.yaw)
            prev = path.steps[i]
        }
        val motion = deltas.filter { abs(it) > 1e-4f }
        assertTrue(motion.size >= 3, "too few motion ticks: $motion")
        val distinct = motion.map { (it * 10_000.0f).roundToInt() }.toSet()
        assertTrue(distinct.size >= motion.size / 2, "deltas too repetitive: $motion")
    }

    @Test
    fun noLongRunsOfIdenticalDeltas() {
        val path = planner.plan(Rotation(20.0f, -5.0f), Rotation(-30.0f, 25.0f), seed = 21L)
        var prev: Float? = null
        var run = 1
        var maxRun = 1
        var prevStep: Rotation? = null
        for (s in path.steps) {
            val last = prevStep
            if (last != null) {
                val d = wrapDeg(s.yaw - last.yaw)
                if (abs(d) > 1e-4f) {
                    if (prev != null && abs(d - prev) < 1e-4f) {
                        run++
                    } else {
                        maxRun = maxOf(maxRun, run)
                        run = 1
                    }
                    prev = d
                }
            }
            prevStep = s
        }
        maxRun = maxOf(maxRun, run)
        assertTrue(maxRun <= 4, "run of $maxRun identical deltas")
    }

    @Test
    fun zeroDistancePathStaysPut() {
        val target = Rotation(15.0f, 3.0f)
        val path = planner.plan(target, target, seed = 8L)
        assertTrue(path.steps.isNotEmpty())
        for (s in path.steps) {
            assertTrue(s.angleTo(target) <= config.settleToleranceDeg)
        }
    }

    @Test
    fun pollAdvancesAndFinishes() {
        val path = planner.plan(Rotation(0.0f, 0.0f), Rotation(40.0f, 0.0f), seed = 4L)
        var count = 0
        while (path.poll() != null) count++
        assertEquals(path.steps.size, count)
        assertTrue(path.isFinished)
        assertTrue(path.isSettled)
        assertEquals(null, path.peek())
    }

    @Test
    fun pitchIsAlwaysClamped() {
        val path = planner.plan(Rotation(0.0f, 88.0f), Rotation(20.0f, 120.0f), seed = 6L)
        for (s in path.steps) {
            assertTrue(s.pitch <= 90.0f)
            assertTrue(s.pitch >= -90.0f)
        }
    }
}
