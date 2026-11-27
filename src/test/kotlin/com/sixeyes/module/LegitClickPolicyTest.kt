package com.sixeyes.module

import com.sixeyes.module.modules.combat.legit.LegitClickConfig
import com.sixeyes.module.modules.combat.legit.LegitClickContext
import com.sixeyes.module.modules.combat.legit.LegitClickGate
import com.sixeyes.module.modules.combat.legit.LegitClickMode
import com.sixeyes.module.modules.combat.legit.LegitClickPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LegitClickPolicyTest {

    private fun config(
        mode: LegitClickMode = LegitClickMode.MODE_1_9,
        reachVarianceMin: Float = 1.0f,
        missChance: Float = 0.0f,
        missDelay: IntRange = 1..3,
        opportunityDelayMax: Int = 0,
        requiredDwell: Int = 2,
        maxSpeed: Float = 30.0f,
        stallChance: Float = 0.0f,
        burstContinue: Float = 0.0f
    ) = LegitClickConfig(
        mode = mode,
        reachVarianceMin = reachVarianceMin,
        missChance = missChance,
        missDelayMinTicks = missDelay.first,
        missDelayMaxTicks = missDelay.last,
        opportunityDelayMaxTicks = opportunityDelayMax,
        requiredDwellTicks = requiredDwell,
        maxSwingSpeedDeg = maxSpeed,
        stallChance = stallChance,
        burstContinueChance = burstContinue
    )

    private fun ctx(
        nowMs: Long,
        scale: Float = 1.0f,
        distance: Double = 2.0,
        reach: Double = 3.0,
        current: Boolean = true,
        previous: Boolean = true,
        speed: Float = 5.0f,
        critReady: Boolean = true,
        targetChanged: Boolean = false
    ) = LegitClickContext(
        nowMs = nowMs,
        attackStrengthScale = scale,
        distance = distance,
        reach = reach,
        currentHitsBox = current,
        previousHitsBox = previous,
        aimSpeedDegPerTick = speed,
        critReady = critReady,
        targetChanged = targetChanged
    )

    @Test
    fun hitboxGateBlocksOnBothCurrentAndPreviousRotation() {
        val policy = LegitClickPolicy(config())

        val currentMiss = policy.decide(ctx(0, current = false))
        assertFalse(currentMiss.click)
        assertEquals(LegitClickGate.HITBOX, currentMiss.gate)

        val previousMiss = policy.decide(ctx(50, previous = false))
        assertFalse(previousMiss.click)
        assertEquals(LegitClickGate.HITBOX, previousMiss.gate)
    }

    @Test
    fun cooldownBlocksLowAttackStrengthIn19Mode() {
        val policy = LegitClickPolicy(config(mode = LegitClickMode.MODE_1_9))
        assertEquals(LegitClickGate.COOLDOWN, policy.decide(ctx(0, scale = 0.5f)).gate)
        assertTrue(policy.decide(ctx(50, scale = 1.0f)).click)
    }

    @Test
    fun cooldownIsIgnoredIn18Mode() {
        val policy = LegitClickPolicy(config(mode = LegitClickMode.MODE_1_8))
        assertTrue(policy.decide(ctx(0, scale = 0.4f)).click)
    }

    @Test
    fun fastSwingIsBlockedUntilTheAimHasDwelled() {
        val policy = LegitClickPolicy(config(requiredDwell = 2, maxSpeed = 30.0f))

        assertEquals(LegitClickGate.AIM_SPEED, policy.decide(ctx(0, speed = 40.0f)).gate)
        assertTrue(policy.decide(ctx(50, speed = 40.0f)).click, "dwell of 2 must forgive the fast swing")
    }

    @Test
    fun slowAimClicksImmediately() {
        val policy = LegitClickPolicy(config())
        assertTrue(policy.decide(ctx(0, speed = 5.0f)).click)
    }

    @Test
    fun dwellResetsWhenTheAimLeavesTheTarget() {
        val policy = LegitClickPolicy(config(requiredDwell = 2, maxSpeed = 30.0f))

        assertEquals(LegitClickGate.AIM_SPEED, policy.decide(ctx(0, speed = 40.0f)).gate)
        assertEquals(LegitClickGate.HITBOX, policy.decide(ctx(50, speed = 40.0f, current = false)).gate)
        assertEquals(LegitClickGate.AIM_SPEED, policy.decide(ctx(100, speed = 40.0f)).gate)
    }

    @Test
    fun maxRangeIsRarelyCoveredButCloseTargetAlwaysIs() {
        val far = LegitClickPolicy(config(reachVarianceMin = 0.85f), seed = 4L)
        val farGates = (0 until 100).map {
            far.decide(ctx(it * 50L, distance = 3.0, reach = 3.0))
        }
        assertTrue(farGates.all { !it.click }, "clicked at exactly the reach limit")
        assertTrue(farGates.all { it.gate == LegitClickGate.DISTANCE }, "expected distance blocks")

        val close = LegitClickPolicy(config(reachVarianceMin = 0.85f), seed = 4L)
        assertTrue(close.decide(ctx(0, distance = 1.0, reach = 3.0)).click)
    }

    @Test
    fun opportunityDelayPostponesTheFirstClick() {
        val firstClickTicks = (0 until 25).map { seed ->
            val policy = LegitClickPolicy(config(opportunityDelayMax = 2), seed = seed.toLong())
            (0 until 6).first { tick ->
                policy.decide(ctx(tick * 50L)).click
            }
        }
        assertTrue(firstClickTicks.all { it in 0..2 }, "delay outside 0..2 ticks: $firstClickTicks")
        assertTrue(firstClickTicks.any { it > 0 }, "reaction delay never happened: $firstClickTicks")
    }

    @Test
    fun hesitationDelaysTheSwingByTheConfiguredTicks() {
        val policy = LegitClickPolicy(config(missChance = 1.0f, missDelay = 2..2), seed = 1L)

        assertEquals(LegitClickGate.MISS, policy.decide(ctx(0)).gate)
        assertEquals(LegitClickGate.MISS, policy.decide(ctx(50)).gate)
        assertTrue(policy.decide(ctx(100)).click, "swing must be released once the hesitation is paid")
    }

    @Test
    fun zeroHesitationNeverMisses() {
        val policy = LegitClickPolicy(config(missChance = 0.0f), seed = 2L)
        val gates = (0 until 100).map { policy.decide(ctx(it * 50L)) }
        assertTrue(gates.none { it.gate == LegitClickGate.MISS })
        assertTrue(gates.count { it.click } > 5)
    }

    @Test
    fun burstModeGroupsClicksAndPauses() {
        val policy = LegitClickPolicy(config(mode = LegitClickMode.MODE_1_8, burstContinue = 0.0f), seed = 3L)
        val clickTimes = (0 until 140).mapNotNull { tick ->
            val now = tick * 50L
            if (policy.decide(ctx(now)).click) now else null
        }
        assertTrue(clickTimes.size >= 20, "too few clicks: $clickTimes")

        val gaps = clickTimes.zipWithNext { a, b -> b - a }
        assertTrue(
            gaps.all { it in setOf(50L, 100L, 150L, 200L, 250L) },
            "unexpected click gaps: $gaps"
        )
        assertTrue(gaps.any { it >= 150L }, "no pause window in burst mode: $gaps")

        // Clicks between pauses (gaps >= 150 ms) must match the burst length.
        val bursts = mutableListOf<Int>()
        var count = 0
        for (gap in gaps) {
            count++
            if (gap >= 150L) {
                bursts += count
                count = 0
            }
        }
        assertTrue(bursts.isNotEmpty())
        assertTrue(bursts.all { it in 3..6 }, "burst lengths outside 3..6: $bursts")
    }

    @Test
    fun stallsIn19ModeStretchTheInterval() {
        val policy = LegitClickPolicy(config(mode = LegitClickMode.MODE_1_9, stallChance = 1.0f), seed = 5L)
        val clickTimes = (0 until 80).mapNotNull { tick ->
            val now = tick * 50L
            if (policy.decide(ctx(now)).click) now else null
        }
        val gaps = clickTimes.zipWithNext { a, b -> b - a }
        assertTrue(gaps.isNotEmpty())
        assertTrue(gaps.all { it == 100L || it == 150L }, "unexpected stalled gaps: $gaps")
    }

    @Test
    fun critGateHoldsTheSwingWithoutConsumingTheCadence() {
        val policy = LegitClickPolicy(config(), seed = 8L)

        assertEquals(LegitClickGate.CRIT, policy.decide(ctx(0, critReady = false)).gate)
        // Still waiting for the crit after the cadence timer would have expired.
        assertEquals(LegitClickGate.CRIT, policy.decide(ctx(500, critReady = false)).gate)
        // Once the crit lands the swing is immediate: no cadence was consumed.
        assertTrue(policy.decide(ctx(500, critReady = true)).click)
    }

    @Test
    fun resetClearsTheCadenceTimer() {
        val policy = LegitClickPolicy(config(), seed = 6L)
        assertTrue(policy.decide(ctx(0)).click)

        assertFalse(policy.decide(ctx(10)).click)
        assertEquals(LegitClickGate.CADENCE, policy.decide(ctx(10)).gate)

        policy.reset()
        assertTrue(policy.decide(ctx(10)).click)
    }

    @Test
    fun targetChangeRestartsTheDwellWindow() {
        val policy = LegitClickPolicy(config(requiredDwell = 2, maxSpeed = 30.0f), seed = 7L)

        assertEquals(LegitClickGate.AIM_SPEED, policy.decide(ctx(0, speed = 40.0f)).gate)
        assertTrue(policy.decide(ctx(50, speed = 40.0f)).click)
        assertEquals(
            LegitClickGate.AIM_SPEED,
            policy.decide(ctx(100, speed = 40.0f, targetChanged = true)).gate
        )
    }

    @Test
    fun sameSeedProducesTheSameClickSchedule() {
        fun schedule(seed: Long): List<Long> {
            val policy = LegitClickPolicy(
                config(mode = LegitClickMode.MODE_1_8, missChance = 0.1f, opportunityDelayMax = 2),
                seed = seed
            )
            return (0 until 120).mapNotNull { tick ->
                val now = tick * 50L
                if (policy.decide(ctx(now, distance = 2.4, speed = 12.0f)).click) now else null
            }
        }

        assertEquals(schedule(11L), schedule(11L))
        assertTrue(schedule(11L).isNotEmpty())
    }
}
