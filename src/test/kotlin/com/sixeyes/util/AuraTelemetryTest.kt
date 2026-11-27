package com.sixeyes.util

import com.sixeyes.client.util.combat.AuraTelemetry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AuraTelemetryTest {

    private fun telemetry(window: Int = 60, confirmTicks: Int = 3) =
        AuraTelemetry(label = "Test", intervalWindow = window, confirmTicks = confirmTicks)

    @Test
    fun emptySnapshotIsSafe() {
        val snapshot = telemetry().snapshot()
        assertEquals(0, snapshot.swings)
        assertEquals(0, snapshot.hits)
        assertEquals(0.0f, snapshot.hitRate)
        assertEquals(0.0f, snapshot.meanIntervalMs)
        assertEquals(0.0f, snapshot.intervalCv)
    }

    @Test
    fun swingWithRisingHurtTimeConfirmsHit() {
        val telemetry = telemetry()
        telemetry.recordSwing(1_000L, entityId = 7, hurtTime = 0)
        telemetry.advanceTick { 5 }

        val snapshot = telemetry.snapshot()
        assertEquals(1, snapshot.swings)
        assertEquals(1, snapshot.hits)
        assertEquals(0, snapshot.unconfirmed)
        assertEquals(1.0f, snapshot.hitRate)
    }

    @Test
    fun swingWithoutDamageBecomesUnconfirmed() {
        val telemetry = telemetry(confirmTicks = 3)
        telemetry.recordSwing(1_000L, entityId = 7, hurtTime = 0)

        repeat(3) { telemetry.advanceTick { 0 } }

        val snapshot = telemetry.snapshot()
        assertEquals(1, snapshot.swings)
        assertEquals(0, snapshot.hits)
        assertEquals(1, snapshot.unconfirmed)
    }

    @Test
    fun damageOnLastConfirmationTickStillCounts() {
        val telemetry = telemetry(confirmTicks = 3)
        telemetry.recordSwing(1_000L, entityId = 7, hurtTime = 0)

        telemetry.advanceTick { 0 }
        telemetry.advanceTick { 0 }
        telemetry.advanceTick { 10 }

        assertEquals(1, telemetry.snapshot().hits)
        assertEquals(0, telemetry.snapshot().unconfirmed)
    }

    @Test
    fun missingEntityCountsAsUnconfirmed() {
        val telemetry = telemetry()
        telemetry.recordSwing(1_000L, entityId = 7, hurtTime = 0)
        telemetry.advanceTick { null }

        assertEquals(1, telemetry.snapshot().unconfirmed)
        assertEquals(0, telemetry.snapshot().hits)
    }

    @Test
    fun freshSwingReplacesPendingConfirmation() {
        val telemetry = telemetry()
        telemetry.recordSwing(1_000L, entityId = 7, hurtTime = 0)
        telemetry.recordSwing(1_070L, entityId = 7, hurtTime = 0)
        telemetry.advanceTick { 10 }

        val snapshot = telemetry.snapshot()
        assertEquals(2, snapshot.swings)
        assertEquals(1, snapshot.hits)
        assertEquals(0, snapshot.unconfirmed)
    }

    @Test
    fun intervalsAreAveragedAndDeviationComputed() {
        val telemetry = telemetry()
        telemetry.recordSwing(1_000L, entityId = 1, hurtTime = 0)
        telemetry.recordSwing(1_070L, entityId = 1, hurtTime = 0)
        telemetry.recordSwing(1_150L, entityId = 1, hurtTime = 0)

        val snapshot = telemetry.snapshot()
        assertEquals(2, snapshot.intervalSamples)
        assertEquals(75.0f, snapshot.meanIntervalMs, 1e-3f)
        assertEquals(5.0f, snapshot.stdIntervalMs, 1e-3f)
        assertEquals(80L, snapshot.lastIntervalMs)
        assertEquals(5.0f / 75.0f, snapshot.intervalCv, 1e-3f)
    }

    @Test
    fun longGapsAreExcludedFromIntervals() {
        val telemetry = telemetry()
        telemetry.recordSwing(1_000L, entityId = 1, hurtTime = 0)
        telemetry.recordSwing(2_500L, entityId = 1, hurtTime = 0)

        assertEquals(0, telemetry.snapshot().intervalSamples)
    }

    @Test
    fun intervalWindowKeepsOnlyRecentSamples() {
        val telemetry = telemetry(window = 3)
        var now = 1_000L
        repeat(6) {
            telemetry.recordSwing(now, entityId = 1, hurtTime = 0)
            now += 70L
        }

        assertEquals(3, telemetry.snapshot().intervalSamples)
    }

    @Test
    fun swingsPerMinuteUsesSampleDuration() {
        val telemetry = telemetry()
        telemetry.recordSwing(1_000L, entityId = 1, hurtTime = 0)
        telemetry.recordSwing(1_500L, entityId = 1, hurtTime = 0)
        telemetry.recordSwing(2_000L, entityId = 1, hurtTime = 0)

        // 3 swings across 1000 ms -> 180 swings per minute.
        assertEquals(180.0f, telemetry.snapshot().swingsPerMinute, 1e-3f)
    }

    @Test
    fun resetClearsCountersAndPending() {
        val telemetry = telemetry()
        telemetry.recordSwing(1_000L, entityId = 1, hurtTime = 0)
        telemetry.recordSwing(1_070L, entityId = 1, hurtTime = 0)
        telemetry.advanceTick { 10 }

        telemetry.reset()
        val snapshot = telemetry.snapshot()
        assertEquals(0, snapshot.swings)
        assertEquals(0, snapshot.hits)
        assertEquals(0, snapshot.unconfirmed)
        assertEquals(0, snapshot.intervalSamples)
        assertEquals(null, telemetry.pendingEntityId)
    }

    @Test
    fun summaryReportsCounters() {
        val telemetry = telemetry()
        telemetry.recordSwing(1_000L, entityId = 1, hurtTime = 0)
        telemetry.recordSwing(1_070L, entityId = 1, hurtTime = 0)
        telemetry.advanceTick { 10 }

        val summary = telemetry.snapshot().summary()
        assertTrue(summary.contains("swings=2"), summary)
        assertTrue(summary.contains("hits=1"), summary)
        assertTrue(summary.contains("hr=50%"), summary)
    }
}
