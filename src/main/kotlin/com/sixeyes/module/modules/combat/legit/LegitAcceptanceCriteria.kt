package com.sixeyes.module.modules.combat.legit

import com.sixeyes.client.util.rotation.RotationStats

/** Outcome of a single acceptance criterion. */
enum class CriterionStatus { PASS, FAIL, SKIP }

data class LegitCriterion(val name: String, val status: CriterionStatus, val detail: String)

/**
 * Machine-checkable form of the acceptance criteria from `legit-aura-plan.md`
 * (section 7). The in-game run cannot be automated here, but the judging can:
 * feed the session numbers in and get PASS/FAIL per criterion instead of eyeballing
 * the HUD.
 */
object LegitAcceptanceCriteria {
    const val FIRST_TICK_MAX = 0
    const val MIN_CV_18 = 0.15f
    const val LOCK_P50_MIN_TICKS = 8
    const val LOCK_P50_MAX_TICKS = 18
    const val MIN_GRID_COMPLIANCE = 0.999f
    const val MAX_DUPLICATE_RATIO = 0.01f
    const val MIN_AUTOCORRELATION = 0.2f
    const val MIN_HIT_RATE_RATIO = 0.85f

    /** Delays below this many significant deltas make ac1 meaningless. */
    const val MIN_SAMPLES_FOR_AC1 = 3

    /**
     * @param smoothHitRate hit rate of the `SMOOTH` baseline on the same setup
     *   (two 60 s runs, plan §7); pass null when the baseline was not measured.
     * @param burstMode18 true when the session ran the 1.8 burst cadence — the
     *   CV criterion only applies there.
     */
    fun check(
        stats: LegitAuraStats.Snapshot,
        rotations: RotationStats,
        smoothHitRate: Float? = null,
        burstMode18: Boolean = true
    ): List<LegitCriterion> {
        val criteria = ArrayList<LegitCriterion>()

        criteria += if (stats.clicks == 0) {
            skip("first_tick", "no clicks in the sample")
        } else if (stats.firstTickClickShare <= 0.0f) {
            pass("first_tick", "0%")
        } else {
            fail("first_tick", pct(stats.firstTickClickShare))
        }

        criteria += when {
            !burstMode18 -> skip("cv_1.8", "not a 1.8 burst session")
            stats.clicks == 0 -> skip("cv_1.8", "no clicks in the sample")
            stats.intervalCv >= MIN_CV_18 -> pass("cv_1.8", fmt(stats.intervalCv))
            else -> fail("cv_1.8", "${fmt(stats.intervalCv)} < ${fmt(MIN_CV_18)}")
        }

        criteria += if (stats.clicks == 0) {
            skip("lock_p50", "no locks measured")
        } else if (stats.timeToLockP50Ticks in LOCK_P50_MIN_TICKS..LOCK_P50_MAX_TICKS) {
            pass("lock_p50", "${stats.timeToLockP50Ticks}t")
        } else {
            fail("lock_p50", "${stats.timeToLockP50Ticks}t outside $LOCK_P50_MIN_TICKS-$LOCK_P50_MAX_TICKS")
        }

        criteria += if (rotations.deltaCount == 0) {
            skip("grid", "no rotation trace")
        } else if (rotations.gridCompliance >= MIN_GRID_COMPLIANCE) {
            pass("grid", pct(rotations.gridCompliance))
        } else {
            fail("grid", pct(rotations.gridCompliance))
        }

        val duplicateRatio = if (rotations.significantCount == 0) {
            null
        } else {
            rotations.duplicatePairs.toFloat() / rotations.significantCount
        }
        criteria += when {
            duplicateRatio == null -> skip("dup_deltas", "no significant deltas")
            duplicateRatio <= MAX_DUPLICATE_RATIO ->
                pass("dup_deltas", "${rotations.duplicatePairs}/${rotations.significantCount}")
            else ->
                fail("dup_deltas", "${rotations.duplicatePairs}/${rotations.significantCount}")
        }

        criteria += if (rotations.significantCount < MIN_SAMPLES_FOR_AC1) {
            skip("ac1", "not enough significant deltas")
        } else if (rotations.lag1Autocorrelation > MIN_AUTOCORRELATION) {
            pass("ac1", fmt(rotations.lag1Autocorrelation))
        } else {
            fail("ac1", "${fmt(rotations.lag1Autocorrelation)} <= ${fmt(MIN_AUTOCORRELATION)}")
        }

        criteria += when {
            smoothHitRate == null || smoothHitRate <= 0.0f ->
                skip("hit_rate", "SMOOTH baseline not measured")
            stats.hitRate >= smoothHitRate * MIN_HIT_RATE_RATIO ->
                pass("hit_rate", "${pct(stats.hitRate)} of ${pct(smoothHitRate)}")
            else ->
                fail("hit_rate", "${pct(stats.hitRate)} of ${pct(smoothHitRate)}")
        }

        return criteria
    }

    fun passed(criteria: List<LegitCriterion>): Int = criteria.count { it.status == CriterionStatus.PASS }

    fun evaluated(criteria: List<LegitCriterion>): Int = criteria.count { it.status != CriterionStatus.SKIP }

    fun failed(criteria: List<LegitCriterion>): List<LegitCriterion> =
        criteria.filter { it.status == CriterionStatus.FAIL }

    /** One line per criterion, for the log file. */
    fun report(criteria: List<LegitCriterion>): String =
        criteria.joinToString(" ") { "${it.status.name.lowercase()} ${it.name}=${it.detail}" }

    /** Compact HUD line: score plus the first failing criterion. */
    fun hudLine(criteria: List<LegitCriterion>): String {
        val failed = failed(criteria)
        val score = "acc ${passed(criteria)}/${evaluated(criteria)}"
        return if (failed.isEmpty()) score else "$score  fail:${failed.first().name}"
    }

    private fun pass(name: String, detail: String) = LegitCriterion(name, CriterionStatus.PASS, detail)

    private fun fail(name: String, detail: String) = LegitCriterion(name, CriterionStatus.FAIL, detail)

    private fun skip(name: String, detail: String) = LegitCriterion(name, CriterionStatus.SKIP, detail)

    private fun pct(value: Float): String = "${(value * 100.0f).toInt()}%"

    private fun fmt(value: Float): String = String.format(java.util.Locale.ROOT, "%.2f", value)
}
