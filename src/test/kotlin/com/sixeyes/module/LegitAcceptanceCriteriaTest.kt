package com.sixeyes.module

import com.sixeyes.client.util.combat.AuraTelemetry
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationStats
import com.sixeyes.module.modules.combat.legit.CriterionStatus
import com.sixeyes.module.modules.combat.legit.LegitAcceptanceCriteria
import com.sixeyes.module.modules.combat.legit.LegitAuraStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LegitAcceptanceCriteriaTest {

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

    /** On-grid, rising magnitudes: grid 100 %, no duplicates, ac1 > 0.5. */
    private fun cleanRotations() = RotationStats.of(
        trace(3.0f to 0.0f, 4.05f to 0.0f, 5.1f to 0.0f, 6.0f to 0.0f, 7.05f to 0.0f, 8.1f to 0.0f),
        0.15f
    )

    /** Repeating identical deltas: duplicates and a flat ac1. */
    private fun duplicatedRotations() = RotationStats.of(
        trace(9.9f to 0.0f, 9.9f to 0.0f, 9.9f to 0.0f),
        0.15f
    )

    private fun offGridRotations() = RotationStats.of(trace(0.07f to 0.0f, 0.3f to 0.0f), 0.15f)

    private fun telemetry(
        hits: Int = 0,
        meanIntervalMs: Float = 0.0f,
        stdIntervalMs: Float = 0.0f
    ) = AuraTelemetry.Snapshot(
        label = "LegitAura",
        swings = 0,
        hits = hits,
        unconfirmed = 0,
        intervalSamples = 0,
        meanIntervalMs = meanIntervalMs,
        stdIntervalMs = stdIntervalMs,
        lastIntervalMs = 0L,
        durationMs = 0L
    )

    private fun goodStats(): LegitAuraStats {
        val stats = LegitAuraStats()
        repeat(20) { i ->
            stats.recordClick(1000L + i * 50L, ticksToLock = 10, aimErrorDeg = 0.5f, ticksSinceLock = 5)
        }
        return stats
    }

    private fun statusOf(criteria: List<com.sixeyes.module.modules.combat.legit.LegitCriterion>, name: String) =
        criteria.first { it.name == name }.status

    @Test
    fun aCleanSessionPassesEveryCriterion() {
        val criteria = LegitAcceptanceCriteria.check(
            stats = goodStats().snapshot(telemetry(hits = 18, meanIntervalMs = 55.0f, stdIntervalMs = 20.0f)),
            rotations = cleanRotations(),
            smoothHitRate = 0.9f
        )

        assertTrue(
            criteria.all { it.status == CriterionStatus.PASS },
            "not all passed: ${LegitAcceptanceCriteria.report(criteria)}"
        )
        assertEquals(7, LegitAcceptanceCriteria.passed(criteria))
        assertEquals(7, LegitAcceptanceCriteria.evaluated(criteria))
        assertTrue(LegitAcceptanceCriteria.failed(criteria).isEmpty())
    }

    @Test
    fun clickingOnTheFirstTickOfALockFailsTheFirstCriterion() {
        val stats = LegitAuraStats()
        stats.recordClick(1000L, ticksToLock = 3, aimErrorDeg = 0.2f, ticksSinceLock = 1)
        stats.recordClick(1050L, ticksToLock = 4, aimErrorDeg = 0.2f, ticksSinceLock = 5)

        val criteria = LegitAcceptanceCriteria.check(
            stats = stats.snapshot(telemetry(hits = 2)),
            rotations = cleanRotations()
        )
        assertEquals(CriterionStatus.FAIL, statusOf(criteria, "first_tick"))
        assertTrue(LegitAcceptanceCriteria.hudLine(criteria).contains("fail:first_tick"))
    }

    @Test
    fun lowIntervalCvFailsOnlyInBurstMode() {
        val stats = goodStats()
        val flat = telemetry(hits = 18, meanIntervalMs = 50.0f, stdIntervalMs = 2.0f)

        val burst = LegitAcceptanceCriteria.check(stats.snapshot(flat), cleanRotations(), burstMode18 = true)
        assertEquals(CriterionStatus.FAIL, statusOf(burst, "cv_1.8"))

        val cooldown = LegitAcceptanceCriteria.check(stats.snapshot(flat), cleanRotations(), burstMode18 = false)
        assertEquals(CriterionStatus.SKIP, statusOf(cooldown, "cv_1.8"))
    }

    @Test
    fun slowLockFailsTheLockCriterion() {
        val stats = LegitAuraStats()
        repeat(5) { i ->
            stats.recordClick(1000L + i * 200L, ticksToLock = 30, aimErrorDeg = 0.5f, ticksSinceLock = 5)
        }
        val criteria = LegitAcceptanceCriteria.check(stats.snapshot(telemetry(hits = 5)), cleanRotations())
        assertEquals(CriterionStatus.FAIL, statusOf(criteria, "lock_p50"))

        val fast = LegitAuraStats()
        repeat(5) { i ->
            fast.recordClick(1000L + i * 200L, ticksToLock = 12, aimErrorDeg = 0.5f, ticksSinceLock = 5)
        }
        val ok = LegitAcceptanceCriteria.check(fast.snapshot(telemetry(hits = 5)), cleanRotations())
        assertEquals(CriterionStatus.PASS, statusOf(ok, "lock_p50"))
    }

    @Test
    fun duplicateDeltasAndFlatAutocorrelationFailTheirCriteria() {
        val criteria = LegitAcceptanceCriteria.check(
            goodStats().snapshot(telemetry(hits = 18)),
            duplicatedRotations()
        )
        assertEquals(CriterionStatus.PASS, statusOf(criteria, "grid"))
        assertEquals(CriterionStatus.FAIL, statusOf(criteria, "dup_deltas"))
        assertEquals(CriterionStatus.FAIL, statusOf(criteria, "ac1"))
    }

    @Test
    fun offGridDeltasFailTheGridCriterion() {
        val criteria = LegitAcceptanceCriteria.check(
            goodStats().snapshot(telemetry(hits = 18)),
            offGridRotations()
        )
        assertEquals(CriterionStatus.FAIL, statusOf(criteria, "grid"))
    }

    @Test
    fun hitRateIsComparedAgainstTheSmoothBaselineOnly() {
        val stats = goodStats()

        val withoutBaseline = LegitAcceptanceCriteria.check(stats.snapshot(telemetry(hits = 18)), cleanRotations())
        assertEquals(CriterionStatus.SKIP, statusOf(withoutBaseline, "hit_rate"))

        val close = LegitAcceptanceCriteria.check(
            stats.snapshot(telemetry(hits = 16)),
            cleanRotations(),
            smoothHitRate = 0.9f
        )
        assertEquals(CriterionStatus.PASS, statusOf(close, "hit_rate"))

        val dropped = LegitAcceptanceCriteria.check(
            stats.snapshot(telemetry(hits = 10)),
            cleanRotations(),
            smoothHitRate = 0.9f
        )
        assertEquals(CriterionStatus.FAIL, statusOf(dropped, "hit_rate"))
    }

    @Test
    fun anEmptySessionSkipsEverythingInsteadOfFailing() {
        val criteria = LegitAcceptanceCriteria.check(
            stats = LegitAuraStats().snapshot(telemetry()),
            rotations = RotationStats.of(emptyList(), 0.15f)
        )
        assertTrue(
            criteria.all { it.status == CriterionStatus.SKIP },
            "expected only skips: ${LegitAcceptanceCriteria.report(criteria)}"
        )
        assertEquals(0, LegitAcceptanceCriteria.evaluated(criteria))
        assertEquals("acc 0/0", LegitAcceptanceCriteria.hudLine(criteria))
    }

    @Test
    fun reportListsEveryCriterionForTheLog() {
        val criteria = LegitAcceptanceCriteria.check(
            goodStats().snapshot(telemetry(hits = 18, meanIntervalMs = 55.0f, stdIntervalMs = 20.0f)),
            cleanRotations(),
            smoothHitRate = 0.9f
        )
        val report = LegitAcceptanceCriteria.report(criteria)
        listOf("first_tick", "cv_1.8", "lock_p50", "grid", "dup_deltas", "ac1", "hit_rate").forEach { name ->
            assertTrue(report.contains("pass $name="), "missing $name in: $report")
        }
    }
}
