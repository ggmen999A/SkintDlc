package com.sixeyes.module.modules.combat.legit

import com.sixeyes.client.util.combat.AuraTelemetry
import kotlin.math.roundToInt

/**
 * Legit-specific analytics on top of [AuraTelemetry]: how long it takes to lock a
 * target, how accurate the swing actually was, whether the aura ever clicks on
 * the first tick of a lock, and how often it switches targets.
 *
 * Pure Kotlin: the caller feeds click/switch events with the client tick and
 * timestamp, so acceptance criteria from `legit-aura-plan.md` can be unit tested
 * without a running client.
 */
class LegitAuraStats {
    private val timeToLockTicks = ArrayList<Int>()
    private val aimErrors = ArrayList<Float>()
    private val clickIntervals = ArrayList<Long>()
    private val switchIntervals = ArrayList<Long>()

    private var clicks: Int = 0
    private var firstTickClicks: Int = 0
    private var switches: Int = 0

    private var firstEventMs: Long? = null
    private var lastClickMs: Long? = null
    private var lastSwitchMs: Long? = null

    /**
     * Records a swing.
     *
     * @param ticksToLock ticks from the first FOV contact to this click, or null
     *   when the contact was not observed (e.g. the target appeared already locked).
     * @param aimErrorDeg angle between the server rotation and the nearest point of
     *   the hitbox at the moment of the swing.
     * @param ticksSinceLock ticks since the target was locked; ≤1 means the aura
     *   struck on the very first tick of the lock, which must never happen.
     */
    fun recordClick(nowMs: Long, ticksToLock: Int?, aimErrorDeg: Float, ticksSinceLock: Int) {
        clicks++
        markEvent(nowMs)

        lastClickMs?.let { previous ->
            val delta = nowMs - previous
            if (delta in 1..AuraTelemetry.MAX_INTERVAL_MS) clickIntervals += delta
        }
        lastClickMs = nowMs

        if (ticksToLock != null) timeToLockTicks += ticksToLock
        aimErrors += aimErrorDeg
        if (ticksSinceLock <= 1) firstTickClicks++
    }

    fun recordSwitch(nowMs: Long) {
        switches++
        markEvent(nowMs)
        lastSwitchMs?.let { previous ->
            val delta = nowMs - previous
            if (delta in 1..MAX_SWITCH_INTERVAL_MS) switchIntervals += delta
        }
        lastSwitchMs = nowMs
    }

    fun snapshot(
        telemetry: AuraTelemetry.Snapshot,
        rotationSummary: String = "-"
    ): Snapshot {
        val durationMs = firstEventMs?.let { start ->
            val end = maxOf(lastClickMs ?: start, lastSwitchMs ?: start)
            end - start
        } ?: 0L

        return Snapshot(
            label = telemetry.label,
            clicks = clicks,
            hits = telemetry.hits,
            hitRate = if (clicks == 0) 0.0f else telemetry.hits.toFloat() / clicks,
            meanIntervalMs = telemetry.meanIntervalMs,
            stdIntervalMs = telemetry.stdIntervalMs,
            intervalCv = telemetry.intervalCv,
            burstShare = burstShare(),
            timeToLockP50Ticks = median(timeToLockTicks),
            meanAimErrorDeg = aimErrors.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: 0.0f,
            firstTickClickShare = if (clicks == 0) 0.0f else firstTickClicks.toFloat() / clicks,
            switchesPerMinute = if (durationMs < MIN_SWITCH_WINDOW_MS) {
                0.0f
            } else {
                switches * 60_000.0f / durationMs
            },
            meanSwitchDelayMs = switchIntervals.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: 0.0f,
            rotationSummary = rotationSummary
        )
    }

    fun reset() {
        timeToLockTicks.clear()
        aimErrors.clear()
        clickIntervals.clear()
        switchIntervals.clear()
        clicks = 0
        firstTickClicks = 0
        switches = 0
        firstEventMs = null
        lastClickMs = null
        lastSwitchMs = null
    }

    private fun markEvent(nowMs: Long) {
        if (firstEventMs == null) firstEventMs = nowMs
    }

    /** Share of click intervals short enough to belong to a burst window. */
    private fun burstShare(): Float {
        if (clickIntervals.isEmpty()) return 0.0f
        return clickIntervals.count { it <= BURST_GAP_MS }.toFloat() / clickIntervals.size
    }

    private fun median(values: List<Int>): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            ((sorted[middle - 1] + sorted[middle]) / 2.0).roundToInt()
        } else {
            sorted[middle]
        }
    }

    data class Snapshot(
        val label: String,
        val clicks: Int,
        val hits: Int,
        val hitRate: Float,
        val meanIntervalMs: Float,
        val stdIntervalMs: Float,
        val intervalCv: Float,
        val burstShare: Float,
        val timeToLockP50Ticks: Int,
        val meanAimErrorDeg: Float,
        val firstTickClickShare: Float,
        val switchesPerMinute: Float,
        val meanSwitchDelayMs: Float,
        val rotationSummary: String
    ) {
        fun summary(): String = buildString {
            append(label)
            append(" clicks=").append(clicks)
            append(" hits=").append(hits)
            append(" hr=").append(pct(hitRate))
            append(" burst=").append(pct(burstShare))
            append(" lock_p50=").append(timeToLockP50Ticks).append("t")
            append(" aim_err=").append(fmt(meanAimErrorDeg))
            append(" first_tick=").append(pct(firstTickClickShare))
            append(" swpm=").append(fmt(switchesPerMinute))
            append(" sw_delay=").append(fmt(meanSwitchDelayMs)).append("ms")
            append(" cv=").append(fmt(intervalCv))
            append(" rot[").append(rotationSummary).append("]")
        }

        /** Extra HUD lines next to the shared swing/interval counters. */
        fun hudLines(): List<String> = listOf(
            "lock ${timeToLockP50Ticks}t  aim_err ${fmt(meanAimErrorDeg)}°  first_tick ${pct(firstTickClickShare)}",
            "burst ${pct(burstShare)}  switches ${fmt(switchesPerMinute)}/min  delay ${fmt(meanSwitchDelayMs)}ms"
        )

        private fun pct(value: Float): String = "${(value * 100.0f).toInt()}%"

        private fun fmt(value: Float): String = String.format(java.util.Locale.ROOT, "%.2f", value)
    }

    companion object {
        /** Click intervals at or below this are treated as burst clicks. */
        const val BURST_GAP_MS = 100L

        /** Switch-rate needs a window this long to be meaningful. */
        const val MIN_SWITCH_WINDOW_MS = 1_000L
        const val MAX_SWITCH_INTERVAL_MS = 30_000L
    }
}
