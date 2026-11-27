package com.sixeyes.module.modules.combat.legit

import com.sixeyes.module.modules.combat.HitAuraModule.ClickMode
import kotlin.math.roundToInt

/**
 * Raw settings of the legit aura, exactly as the user sees them (milliseconds,
 * percent, degrees). Everything the policies need is derived from this value, so
 * the transformation stays pure and unit-testable — no client state involved.
 */
data class LegitAuraSettings(
    val priority: LegitPriority = LegitPriority.DISTANCE,
    val fovDeg: Float = 90.0f,
    val aimRange: Double = 4.2,
    val attackRange: Double = 3.0,

    val acquireMs: Double = 160.0,
    val reactionMs: Double = 120.0,
    val commitTicks: Int = 8,
    val switchMarginPercent: Double = 22.0,
    val switchDelayMs: Double = 320.0,

    val aimPoint: LegitAimPoint = LegitAimPoint.MULTIPOINT,
    val trackThresholdDeg: Double = 3.0,
    val retargetSubmitDeg: Double = 12.0,

    val clickMode: LegitClickMode = LegitClickMode.MODE_1_9,
    val requiredDwellTicks: Int = 2,
    val reachVariancePercent: Double = 15.0,
    val missChancePercent: Double = 3.0
)

/**
 * Settings → policy configs. Percent values become fractions, milliseconds become
 * server ticks (50 ms each) and every value is clamped to the range the policies
 * accept, so a hand-edited config file cannot build an invalid policy.
 */
object LegitAuraConfigs {
    const val TICK_MS: Double = 50.0
    const val FOV_HYSTERESIS_DEG: Float = 12.0f

    fun targetConfig(settings: LegitAuraSettings): LegitTargetConfig = LegitTargetConfig(
        fovDeg = settings.fovDeg.coerceIn(15.0f, 180.0f),
        fovHysteresisDeg = FOV_HYSTERESIS_DEG,
        acquireTicks = msToTicks(settings.acquireMs),
        reactionTicks = msToTicks(settings.reactionMs).coerceAtLeast(1),
        reactionJitterTicks = 1,
        commitTicks = settings.commitTicks.coerceIn(0, 40),
        switchDelayTicks = msToTicks(settings.switchDelayMs),
        switchDelayJitterTicks = 2,
        switchMargin = percentToFraction(settings.switchMarginPercent, max = 0.95).toFloat(),
        releaseTicks = 3,
        maxDistance = settings.aimRange.coerceAtLeast(1.0),
        priority = settings.priority
    )

    fun aimConfig(settings: LegitAuraSettings): LegitAimConfig = LegitAimConfig(
        point = settings.aimPoint,
        trackThresholdDeg = settings.trackThresholdDeg.toFloat().coerceIn(0.5f, 20.0f),
        retargetSubmitDeg = settings.retargetSubmitDeg.toFloat().coerceAtLeast(
            settings.trackThresholdDeg.toFloat()
        )
    )

    fun clickConfig(settings: LegitAuraSettings): LegitClickConfig = LegitClickConfig(
        mode = settings.clickMode,
        requiredDwellTicks = settings.requiredDwellTicks.coerceIn(1, 10),
        reachVarianceMin = (1.0 - percentToFraction(settings.reachVariancePercent, max = 1.0)).toFloat(),
        missChance = percentToFraction(settings.missChancePercent, max = 1.0).toFloat()
    )

    /**
     * Reach actually used for the hitbox check and the distance gate: the attack
     * range, capped to the vanilla 3 m server limit the legit modes respect.
     */
    fun attackReach(settings: LegitAuraSettings, serverLimit: Double = 3.0): Double =
        settings.attackRange.coerceIn(1.0, serverLimit)

    /** FOV the target selector must scan: base FOV plus the lock hysteresis. */
    fun collectionFov(settings: LegitAuraSettings): Float =
        (settings.fovDeg.coerceIn(15.0f, 180.0f) + FOV_HYSTERESIS_DEG).coerceAtMost(180.0f)

    /** Server-tick count for a duration in milliseconds. */
    fun msToTicks(ms: Double): Int = (ms.coerceAtLeast(0.0) / TICK_MS).roundToInt()

    fun percentToFraction(percent: Double, max: Double = 1.0): Double =
        (percent.coerceAtLeast(0.0) / 100.0).coerceAtMost(max)

    /**
     * Section 6 rule: on the tick the target is switched, the crit gate is
     * waived. A human does not restart a crit jump the moment they change
     * target — waiting for one there reads as a robot and costs the first hit.
     */
    fun critGateOpen(targetChanged: Boolean, critReady: Boolean): Boolean =
        targetChanged || critReady
}

/** Legit click mode → the swing order of the shared attack pipeline. */
fun LegitClickMode.toHitAuraClickMode(): ClickMode = when (this) {
    LegitClickMode.MODE_1_9 -> ClickMode.MODE_1_9
    LegitClickMode.MODE_1_8 -> ClickMode.MODE_1_8
}
