package com.sixeyes.module.modules.combat.legit

import kotlin.random.Random

enum class LegitClickMode(val displayName: String) {
    MODE_1_9("1.9"),
    MODE_1_8("1.8");

    companion object {
        val names: List<String> = entries.map { it.displayName }

        fun fromName(name: String): LegitClickMode =
            entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: MODE_1_9
    }
}

/** Every reason a click can be refused; [READY] means the swing was executed. */
enum class LegitClickGate {
    READY,
    HITBOX,
    COOLDOWN,
    AIM_SPEED,
    OPPORTUNITY,
    MISS,
    DISTANCE,
    CRIT,
    CADENCE
}

data class LegitClickConfig(
    val mode: LegitClickMode = LegitClickMode.MODE_1_9,

    /** 1.9 attack cooldown: swing below this strength looks like spam. */
    val cooldownThreshold: Float = 0.91f,

    /** A swing during a fast turn is held back until the aim has settled. */
    val maxSwingSpeedDeg: Float = 30.0f,
    /** Consecutive on-target ticks after which a fast swing is forgiven. */
    val requiredDwellTicks: Int = 2,

    /** Reaction on a newly available opportunity, in ticks (0..N). */
    val opportunityDelayMaxTicks: Int = 2,

    /** Effective reach is rolled as reach * [reachVarianceMin]..reach. */
    val reachVarianceMin: Float = 0.85f,

    /** "Hesitation" budget: a valid swing is pushed back by a few ticks. */
    val missChance: Float = 0.03f,
    val missDelayMinTicks: Int = 1,
    val missDelayMaxTicks: Int = 3,

    // 1.9 cadence
    val interval19MinMs: Long = 40,
    val interval19MaxMs: Long = 65,
    val stallChance: Float = 0.07f,
    val stallMinMs: Long = 30,
    val stallMaxMs: Long = 80,

    // 1.8 burst cadence
    val burstMinClicks: Int = 3,
    val burstMaxClicks: Int = 6,
    val burstIntervalMinMs: Long = 45,
    val burstIntervalMaxMs: Long = 70,
    val burstContinueChance: Float = 0.7f,
    val pauseMinMs: Long = 120,
    val pauseMaxMs: Long = 250
) {
    init {
        require(requiredDwellTicks >= 1)
        require(opportunityDelayMaxTicks >= 0)
        require(missDelayMinTicks in 1..missDelayMaxTicks)
        require(reachVarianceMin in 0.0f..1.0f)
        require(burstMinClicks >= 1 && burstMinClicks <= burstMaxClicks)
        require(interval19MinMs <= interval19MaxMs)
        require(burstIntervalMinMs <= burstIntervalMaxMs)
        require(pauseMinMs <= pauseMaxMs)
    }
}

/**
 * Per-tick input of the click policy. Everything the policy needs comes from the
 * caller, including the two hitbox checks over the current and previous server
 * rotation, so the decision stays deterministic and testable.
 */
data class LegitClickContext(
    val nowMs: Long,
    val attackStrengthScale: Float,
    val distance: Double,
    val reach: Double,
    val currentHitsBox: Boolean,
    val previousHitsBox: Boolean,
    val aimSpeedDegPerTick: Float,
    /** Critical timing: false while the player is not in a hitting crit fall. */
    val critReady: Boolean = true,
    /** True on the tick the locked target changed: opportunity state restarts. */
    val targetChanged: Boolean = false
)

data class LegitClickResult(val click: Boolean, val gate: LegitClickGate)

/**
 * Click policy of the legit aura: swing only when the cooldown allows, both the
 * current and the previous server rotation are on the hitbox, the aim is either
 * slow or has been settled for a couple of ticks, the rolled effective reach
 * covers the target, the opportunity reaction has elapsed and the cadence timer
 * is free. 1.8 uses burst windows, 1.9 the cooldown plus occasional stalls.
 *
 * Pure Kotlin; deterministic per seed, one [decide] call per client tick.
 */
class LegitClickPolicy(
    private val config: LegitClickConfig = LegitClickConfig(),
    seed: Long = 0L
) {
    private val random = Random(seed)

    private var dwellTicks = 0
    private var opportunityTicks = 0
    private var opportunityDelay = 0
    private var missTicksLeft = 0
    private var nextClickMs = 0L
    private var clicksLeftInBurst = 0

    fun decide(context: LegitClickContext): LegitClickResult {
        if (context.targetChanged) {
            resetOpportunity()
        }

        // Gate 1: the server must see the crosshair on the hitbox now and in the
        // rotation of the previous packet — the "look before you click" rule.
        if (!context.currentHitsBox || !context.previousHitsBox) {
            resetOpportunity()
            return blocked(LegitClickGate.HITBOX)
        }

        dwellTicks++
        opportunityTicks++
        if (opportunityTicks == 1) {
            opportunityDelay = random.nextInt(0, config.opportunityDelayMaxTicks + 1)
        }

        // Gate 2: 1.9 attack cooldown.
        if (config.mode == LegitClickMode.MODE_1_9 && context.attackStrengthScale < config.cooldownThreshold) {
            return blocked(LegitClickGate.COOLDOWN)
        }

        // Gate 3: aim stability — a fast turn is only allowed once the aim has
        // been sitting on the target long enough.
        if (context.aimSpeedDegPerTick > config.maxSwingSpeedDeg && dwellTicks < config.requiredDwellTicks) {
            return blocked(LegitClickGate.AIM_SPEED)
        }

        // Gate 4: reaction on the freshly available opportunity.
        if (opportunityTicks <= opportunityDelay) {
            return blocked(LegitClickGate.OPPORTUNITY)
        }

        // Gate 5: effective reach is rolled, so the aura does not always strike
        // from its maximal range.
        val effectiveReach = context.reach *
            (config.reachVarianceMin + random.nextFloat() * (1.0f - config.reachVarianceMin))
        if (context.distance > effectiveReach) {
            return blocked(LegitClickGate.DISTANCE)
        }

        // Gate 6: crit timing — the module asks to hold until the hit crits.
        if (!context.critReady) {
            return blocked(LegitClickGate.CRIT)
        }

        // Gate 7: cadence.
        if (context.nowMs < nextClickMs) {
            return blocked(LegitClickGate.CADENCE)
        }

        // Gate 8: hesitation. A paid hesitation releases the swing without
        // rolling again; a fresh roll pushes a valid swing back a few ticks.
        if (missTicksLeft > 0) {
            missTicksLeft--
            if (missTicksLeft > 0) {
                return blocked(LegitClickGate.MISS)
            }
            scheduleNext(context.nowMs)
            return LegitClickResult(click = true, gate = LegitClickGate.READY)
        }
        if (random.nextFloat() < config.missChance) {
            missTicksLeft = random.nextInt(config.missDelayMinTicks, config.missDelayMaxTicks + 1)
            return blocked(LegitClickGate.MISS)
        }

        scheduleNext(context.nowMs)
        return LegitClickResult(click = true, gate = LegitClickGate.READY)
    }

    fun reset() {
        dwellTicks = 0
        resetOpportunity()
        nextClickMs = 0L
        clicksLeftInBurst = 0
    }

    private fun resetOpportunity() {
        dwellTicks = 0
        opportunityTicks = 0
        opportunityDelay = 0
        missTicksLeft = 0
    }

    private fun scheduleNext(nowMs: Long) {
        if (config.mode == LegitClickMode.MODE_1_9) {
            var delay = randomRange(config.interval19MinMs, config.interval19MaxMs)
            if (random.nextFloat() < config.stallChance) {
                delay += randomRange(config.stallMinMs, config.stallMaxMs)
            }
            nextClickMs = nowMs + delay
            return
        }

        if (clicksLeftInBurst <= 0) {
            clicksLeftInBurst = random.nextInt(config.burstMinClicks, config.burstMaxClicks + 1)
        }
        clicksLeftInBurst--
        if (clicksLeftInBurst == 0) {
            if (random.nextFloat() < config.burstContinueChance) {
                clicksLeftInBurst = random.nextInt(config.burstMinClicks, config.burstMaxClicks + 1)
                nextClickMs = nowMs + randomRange(config.burstIntervalMinMs, config.burstIntervalMaxMs)
            } else {
                nextClickMs = nowMs + randomRange(config.pauseMinMs, config.pauseMaxMs)
            }
        } else {
            nextClickMs = nowMs + randomRange(config.burstIntervalMinMs, config.burstIntervalMaxMs)
        }
    }

    private fun randomRange(min: Long, max: Long): Long =
        min + (random.nextLong() and Long.MAX_VALUE) % (max - min + 1)

    private fun blocked(gate: LegitClickGate) = LegitClickResult(click = false, gate = gate)
}
