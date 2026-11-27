package com.sixeyes.client.util.combat

/**
 * Swing/hit telemetry for an aura module: how often it swings, how many swings
 * actually confirmed as damage, and the profile of click intervals.
 *
 * Pure Kotlin — all timestamps and the pending-target lookup are passed in, so
 * the metrics are unit testable without a Minecraft client. A swing is
 * "confirmed" when the target's [net.minecraft.world.entity.LivingEntity.hurtTime]
 * grows within [confirmTicks] client ticks, which is how the client observes that
 * the server accepted the hit.
 *
 * Created for the baseline measurement described in `legit-aura-plan.md` (phase 0),
 * reused later by LegitAuraStats.
 */
class AuraTelemetry(
    val label: String = "Aura",
    private val intervalWindow: Int = 60,
    private val confirmTicks: Int = 3
) {
    private class PendingSwing(val entityId: Int, val hurtTimeAtSwing: Int, var ticksLeft: Int)

    var swings: Int = 0
        private set
    var hits: Int = 0
        private set
    var unconfirmed: Int = 0
        private set

    private val intervals = ArrayDeque<Long>()
    private var pending: PendingSwing? = null
    private var firstSwingMs: Long = 0L
    private var lastSwingMs: Long = 0L

    val pendingEntityId: Int?
        get() = pending?.entityId

    /** Registers an executed swing against [entityId] at [nowMs]. */
    fun recordSwing(nowMs: Long, entityId: Int, hurtTime: Int) {
        swings++
        if (firstSwingMs == 0L) firstSwingMs = nowMs

        if (lastSwingMs != 0L) {
            val delta = nowMs - lastSwingMs
            // Gaps longer than a second are target switches or idle time, not
            // click rhythm; they would poison the interval statistics.
            if (delta in 1..MAX_INTERVAL_MS) {
                intervals.addLast(delta)
                while (intervals.size > intervalWindow) intervals.removeFirst()
            }
        }
        lastSwingMs = nowMs
        pending = PendingSwing(entityId, hurtTime, confirmTicks)
    }

    /**
     * Call once per client tick. [resolveHurtTime] looks up the pending target's
     * current hurt time (null when the entity is gone).
     */
    fun advanceTick(resolveHurtTime: (entityId: Int) -> Int?) {
        val current = pending ?: return
        val hurtTime = resolveHurtTime(current.entityId)
        if (hurtTime == null) {
            pending = null
            unconfirmed++
            return
        }
        if (hurtTime > current.hurtTimeAtSwing) {
            hits++
            pending = null
            return
        }

        current.ticksLeft--
        if (current.ticksLeft <= 0) {
            pending = null
            unconfirmed++
        }
    }

    fun snapshot(): Snapshot {
        val samples = intervals.toList()
        val mean = if (samples.isEmpty()) 0.0f else samples.average().toFloat()
        var variance = 0.0f
        for (interval in samples) {
            variance += (interval - mean) * (interval - mean)
        }
        variance = if (samples.isEmpty()) 0.0f else variance / samples.size

        return Snapshot(
            label = label,
            swings = swings,
            hits = hits,
            unconfirmed = unconfirmed,
            intervalSamples = samples.size,
            meanIntervalMs = mean,
            stdIntervalMs = kotlin.math.sqrt(variance.toDouble()).toFloat(),
            lastIntervalMs = samples.lastOrNull() ?: 0L,
            durationMs = if (swings > 1) lastSwingMs - firstSwingMs else 0L
        )
    }

    fun reset() {
        swings = 0
        hits = 0
        unconfirmed = 0
        intervals.clear()
        pending = null
        firstSwingMs = 0L
        lastSwingMs = 0L
    }

    data class Snapshot(
        val label: String,
        val swings: Int,
        val hits: Int,
        val unconfirmed: Int,
        val intervalSamples: Int,
        val meanIntervalMs: Float,
        val stdIntervalMs: Float,
        val lastIntervalMs: Long,
        val durationMs: Long
    ) {
        val hitRate: Float
            get() = if (swings == 0) 0.0f else hits.toFloat() / swings

        val intervalCv: Float
            get() = if (meanIntervalMs <= 0.0f) 0.0f else stdIntervalMs / meanIntervalMs

        val swingsPerMinute: Float
            get() = if (durationMs <= 0L) 0.0f else swings * 60_000.0f / durationMs

        fun summary(): String = buildString {
            append(label)
            append(" swings=").append(swings)
            append(" hits=").append(hits)
            append(" hr=").append(pct(hitRate))
            append(" unconf=").append(unconfirmed)
            append(" interval=").append(fmt(meanIntervalMs)).append("ms")
            append(" std=").append(fmt(stdIntervalMs))
            append(" cv=").append(fmt(intervalCv))
            append(" spm=").append(fmt(swingsPerMinute))
        }

        private fun pct(value: Float): String = "${(value * 100.0f).toInt()}%"

        private fun fmt(value: Float): String = String.format(java.util.Locale.ROOT, "%.2f", value)
    }

    companion object {
        const val MAX_INTERVAL_MS = 1_000L
    }
}
