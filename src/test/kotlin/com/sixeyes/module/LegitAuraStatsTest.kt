package com.sixeyes.module

import com.sixeyes.client.util.combat.AuraTelemetry
import com.sixeyes.module.modules.combat.legit.LegitAuraStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LegitAuraStatsTest {

    private fun telemetrySnapshot(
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

    @Test
    fun hitRateIsHitsOverClicksNotOverTelemetrySwings() {
        val stats = LegitAuraStats()
        repeat(10) { i ->
            stats.recordClick(nowMs = 1000L + i * 100L, ticksToLock = 10, aimErrorDeg = 1.0f, ticksSinceLock = 5)
        }
        val snapshot = stats.snapshot(telemetrySnapshot(hits = 8))
        assertEquals(10, snapshot.clicks)
        assertEquals(8, snapshot.hits)
        assertEquals(0.8f, snapshot.hitRate, 1e-6f)
    }

    @Test
    fun zeroClicksMeansZeroShares() {
        val snapshot = LegitAuraStats().snapshot(telemetrySnapshot())
        assertEquals(0, snapshot.clicks)
        assertEquals(0.0f, snapshot.hitRate)
        assertEquals(0.0f, snapshot.firstTickClickShare)
        assertEquals(0.0f, snapshot.burstShare)
        assertEquals(0, snapshot.timeToLockP50Ticks)
    }

    @Test
    fun timeToLockUsesTheMedian() {
        val stats = LegitAuraStats()
        listOf(6, 20, 8, 12, 10).forEachIndexed { i, ticks ->
            stats.recordClick(2000L + i * 100L, ticks, 0.5f, ticksSinceLock = 5)
        }
        assertEquals(10, stats.snapshot(telemetrySnapshot()).timeToLockP50Ticks)
    }

    @Test
    fun evenSampleCountAveragesTheMiddlePair() {
        val stats = LegitAuraStats()
        listOf(8, 18, 10, 12).forEachIndexed { i, ticks ->
            stats.recordClick(2000L + i * 100L, ticks, 0.5f, ticksSinceLock = 5)
        }
        assertEquals(11, stats.snapshot(telemetrySnapshot()).timeToLockP50Ticks)
    }

    @Test
    fun firstTickClicksAreCountedSoTheCriteriaCanBeChecked() {
        val stats = LegitAuraStats()
        stats.recordClick(1000L, ticksToLock = 2, aimErrorDeg = 0.5f, ticksSinceLock = 1)
        stats.recordClick(1100L, ticksToLock = 3, aimErrorDeg = 0.5f, ticksSinceLock = 4)
        stats.recordClick(1200L, ticksToLock = 4, aimErrorDeg = 0.5f, ticksSinceLock = 3)
        stats.recordClick(1300L, ticksToLock = 5, aimErrorDeg = 0.5f, ticksSinceLock = 6)

        assertEquals(0.25f, stats.snapshot(telemetrySnapshot()).firstTickClickShare, 1e-6f)
    }

    @Test
    fun burstShareCountsShortClickIntervals() {
        val stats = LegitAuraStats()
        // 50, 50, 50, 200, 50 ms intervals: 4 of 5 are burst clicks.
        val clickTimes = listOf(0L, 50L, 100L, 150L, 350L, 400L)
        clickTimes.forEach { stats.recordClick(it, null, 0.0f, ticksSinceLock = 5) }

        assertEquals(0.8f, stats.snapshot(telemetrySnapshot()).burstShare, 1e-6f)
    }

    @Test
    fun idleGapsDoNotPoisonClickIntervals() {
        val stats = LegitAuraStats()
        stats.recordClick(0L, null, 0.0f, 5)
        stats.recordClick(5000L, null, 0.0f, 5)
        stats.recordClick(5050L, null, 0.0f, 5)

        // Only the 50 ms gap counts as an interval, so burst share is 100 %.
        assertEquals(1.0f, stats.snapshot(telemetrySnapshot()).burstShare, 1e-6f)
    }

    @Test
    fun switchesPerMinuteUsesTheSessionWindow() {
        val stats = LegitAuraStats()
        // Four switch events in a four-second window: 60 switches per minute.
        stats.recordSwitch(0L)
        stats.recordSwitch(1000L)
        stats.recordSwitch(2000L)
        stats.recordSwitch(4000L)

        val snapshot = stats.snapshot(telemetrySnapshot())
        assertEquals(60.0f, snapshot.switchesPerMinute, 1e-3f)
        assertEquals(1333.3333f, snapshot.meanSwitchDelayMs, 0.01f)
    }

    @Test
    fun switchRateIsSuppressedForTinyWindows() {
        val stats = LegitAuraStats()
        stats.recordSwitch(0L)
        stats.recordSwitch(100L)
        assertEquals(0.0f, stats.snapshot(telemetrySnapshot()).switchesPerMinute)
    }

    @Test
    fun meanAimErrorIsAveraged() {
        val stats = LegitAuraStats()
        stats.recordClick(0L, null, 1.0f, 5)
        stats.recordClick(100L, null, 3.0f, 5)
        assertEquals(2.0f, stats.snapshot(telemetrySnapshot()).meanAimErrorDeg, 1e-6f)
    }

    @Test
    fun summaryCarriesRotationMetricsAndKeyCounters() {
        val stats = LegitAuraStats()
        repeat(4) { i ->
            stats.recordClick(1000L + i * 50L, ticksToLock = 10, aimErrorDeg = 0.4f, ticksSinceLock = 4)
        }
        val summary = stats.snapshot(telemetrySnapshot(hits = 4), rotationSummary = "grid=100%")
        assertEquals(true, summary.summary().contains("grid=100%"))
        assertTrue(summary.summary().contains("first_tick=0%"))
        assertTrue(summary.summary().contains("lock_p50=10t"))
    }

    @Test
    fun resetClearsEveryCounter() {
        val stats = LegitAuraStats()
        stats.recordClick(0L, ticksToLock = 9, aimErrorDeg = 2.0f, ticksSinceLock = 1)
        stats.recordSwitch(500L)
        stats.reset()

        val snapshot = stats.snapshot(telemetrySnapshot(hits = 5))
        assertEquals(0, snapshot.clicks)
        assertEquals(0, snapshot.timeToLockP50Ticks)
        assertEquals(0.0f, snapshot.firstTickClickShare)
        assertEquals(0.0f, snapshot.meanAimErrorDeg)
        assertEquals(0.0f, snapshot.switchesPerMinute)
    }
}
