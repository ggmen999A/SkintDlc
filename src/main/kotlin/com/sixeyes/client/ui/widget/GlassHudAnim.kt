package com.sixeyes.client.ui.widget

import kotlin.math.sin

/**
 * Shared animation helpers for the Glass HUD family. All timings use the same
 * wall-clock source as [com.sixeyes.client.ui.title.Spring] so spring physics
 * and tweened effects stay in sync within a frame.
 */
object GlassHudAnim {

    fun easeOutCubic(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        val inv = 1f - c
        return 1f - inv * inv * inv
    }

    /** Smooth 0..1 sine pulse with the given period, for alert effects. */
    fun pulse(timeMs: Long, periodMs: Long): Float {
        if (periodMs <= 0) return 1f
        val w = 2.0 * Math.PI / periodMs.toDouble()
        return (0.5 + 0.5 * sin(timeMs.toDouble() * w)).toFloat()
    }
}

private fun nowMs(): Long = System.nanoTime() / 1_000_000

/**
 * One-shot reveal (fade + slide) factor for panel appearance and objective
 * changes. Returns 1.0 until [begin] is called, so disabled animations render
 * the final state.
 */
class PanelReveal(private val durationMs: Long = 260L) {
    private var startMs = -1L

    fun begin() {
        startMs = nowMs()
    }

    fun factor(): Float {
        if (startMs < 0 || durationMs <= 0) return 1f
        val t = (nowMs() - startMs).toFloat() / durationMs
        return GlassHudAnim.easeOutCubic(t)
    }

    fun reset() {
        startMs = -1L
    }
}

/**
 * Idle detection for the hotbar selection lens: 1.0 while active, easing down
 * to [minAlpha] after [timeoutMs] of inactivity.
 */
class IdleFadeTracker {
    private var lastActivityMs = 0L
    private var everNoted = false

    fun note() {
        lastActivityMs = nowMs()
        everNoted = true
    }

    fun alphaFactor(timeoutMs: Long, fadeMs: Long, minAlpha: Float): Float {
        if (timeoutMs <= 0 || fadeMs <= 0 || !everNoted) return 1f
        val idle = nowMs() - lastActivityMs
        if (idle <= timeoutMs) return 1f
        val f = ((idle - timeoutMs).toFloat() / fadeMs).coerceIn(0f, 1f)
        return 1f - (1f - minAlpha) * GlassHudAnim.easeOutCubic(f)
    }

    fun reset() {
        everNoted = false
        lastActivityMs = 0L
    }
}

/**
 * Time-based flash factor per tracked key (score owners, hotbar slots).
 * Cheap steady-state: a hash lookup plus arithmetic per queried key.
 */
class ChangeFlash(private val durationMs: Long = 550L) {
    private val flashAtMs = HashMap<String, Long>()

    fun trigger(key: String) {
        flashAtMs[key] = nowMs()
    }

    fun factor(key: String): Float {
        val at = flashAtMs[key] ?: return 0f
        val t = (nowMs() - at).toFloat() / durationMs
        return (1f - t).coerceIn(0f, 1f)
    }

    fun prune(validKeys: Set<String>) {
        flashAtMs.keys.retainAll(validKeys)
    }

    fun clear() {
        flashAtMs.clear()
    }
}
