package com.sixeyes.module

import com.sixeyes.module.modules.combat.legit.LegitPriority
import com.sixeyes.module.modules.combat.legit.LegitTargetCandidate
import com.sixeyes.module.modules.combat.legit.LegitTargetConfig
import com.sixeyes.module.modules.combat.legit.LegitTargetPolicy
import com.sixeyes.module.modules.combat.legit.LegitTargetPolicy.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LegitTargetPolicyTest {

    private fun config(
        acquire: Int = 2,
        reaction: Int = 2,
        commit: Int = 8,
        switchDelay: Int = 4,
        switchJitter: Int = 0,
        switchMargin: Float = 0.22f,
        hysteresis: Float = 0.15f,
        release: Int = 3,
        fov: Float = 90.0f,
        fovHysteresis: Float = 12.0f,
        priority: LegitPriority = LegitPriority.DISTANCE
    ) = LegitTargetConfig(
        fovDeg = fov,
        fovHysteresisDeg = fovHysteresis,
        acquireTicks = acquire,
        reactionTicks = reaction,
        reactionJitterTicks = 0,
        commitTicks = commit,
        switchDelayTicks = switchDelay,
        switchDelayJitterTicks = switchJitter,
        switchMargin = switchMargin,
        hysteresis = hysteresis,
        noiseAmplitude = 0.0f,
        releaseTicks = release,
        priority = priority
    )

    private fun candidate(
        id: Int,
        distance: Double = 3.0,
        angle: Float = 0.0f,
        health: Float = 20.0f,
        hurtTime: Int = 0,
        armor: Int = 0
    ) = LegitTargetCandidate(id, distance, angle, health, hurtTime, armor)

    /** Runs [ticks] updates and returns the decision of every tick. */
    private fun run(
        policy: LegitTargetPolicy,
        ticks: Int,
        candidates: List<LegitTargetCandidate>
    ) = (1..ticks).map { policy.update(candidates) }

    @Test
    fun staysIdleWithoutCandidates() {
        val policy = LegitTargetPolicy(config())
        repeat(10) {
            val decision = policy.update(emptyList())
            assertNull(decision.targetId)
            assertEquals(State.IDLE, decision.state)
        }
    }

    @Test
    fun locksAfterAcquirePlusReactionTicks() {
        val policy = LegitTargetPolicy(config(acquire = 2, reaction = 2))
        val decisions = run(policy, 4, listOf(candidate(1)))

        assertNull(decisions[0].targetId)
        assertEquals(State.ACQUIRING, decisions[0].state)
        assertNull(decisions[1].targetId)
        assertNull(decisions[2].targetId)
        assertEquals(1, decisions[3].targetId)
        assertEquals(State.LOCKED, decisions[3].state)
        assertTrue(decisions[3].acquiredThisTick)
        assertEquals(1, decisions.count { it.acquiredThisTick })
    }

    @Test
    fun longerAcquireWindowDelaysTheLock() {
        val policy = LegitTargetPolicy(config(acquire = 4, reaction = 1))
        val decisions = run(policy, 6, listOf(candidate(1)))

        assertTrue(decisions.take(4).all { it.targetId == null })
        assertEquals(1, decisions[4].targetId)
        assertEquals(State.LOCKED, decisions[4].state)
    }

    @Test
    fun candidateOutsideFovIsIgnored() {
        val policy = LegitTargetPolicy(config(fov = 90.0f, fovHysteresis = 0.0f))
        repeat(12) {
            val decision = policy.update(listOf(candidate(1, angle = 91.0f)))
            assertNull(decision.targetId)
            assertEquals(State.IDLE, decision.state)
        }
    }

    @Test
    fun lockedTargetSurvivesEdgeOfFovWithinHysteresis() {
        val policy = LegitTargetPolicy(config(fov = 60.0f, fovHysteresis = 12.0f))
        run(policy, 4, listOf(candidate(1, angle = 0.0f)))
        assertEquals(1, policy.targetId)

        // 70 deg is outside the 60 deg acquisition FOV but inside 60 + 12.
        val decision = policy.update(listOf(candidate(1, angle = 70.0f)))
        assertEquals(1, decision.targetId)
        assertEquals(State.LOCKED, decision.state)
    }

    @Test
    fun lockedTargetIsReleasedBeyondHysteresisFov() {
        val policy = LegitTargetPolicy(config(fov = 60.0f, fovHysteresis = 12.0f, release = 2))
        run(policy, 4, listOf(candidate(1, angle = 0.0f)))

        val lost = policy.update(listOf(candidate(1, angle = 80.0f)))
        assertEquals(1, lost.lostId)
        assertNull(lost.targetId)
        assertEquals(State.RELEASING, lost.state)

        assertEquals(State.RELEASING, policy.update(listOf(candidate(1, angle = 80.0f))).state)
        assertEquals(State.RELEASING, policy.update(listOf(candidate(1, angle = 80.0f))).state)
        assertEquals(State.IDLE, policy.update(listOf(candidate(1, angle = 80.0f))).state)
    }

    @Test
    fun commitBlocksSwitchToClearlyBetterTarget() {
        val policy = LegitTargetPolicy(config(commit = 6, switchDelay = 0, hysteresis = 0.0f, switchMargin = 0.0f))
        run(policy, 4, listOf(candidate(1, distance = 3.0)))
        assertEquals(1, policy.targetId)

        val withBetter = listOf(candidate(1, distance = 3.0), candidate(2, distance = 1.0))
        val duringCommit = run(policy, 6, withBetter)
        assertTrue(duringCommit.all { it.targetId == 1 }, "commit leaked: $duringCommit")

        val afterCommit = policy.update(withBetter)
        assertEquals(2, afterCommit.targetId)
        assertEquals(1, afterCommit.switchedFrom)
        assertTrue(afterCommit.acquiredThisTick)
    }

    @Test
    fun marginalImprovementDoesNotTriggerSwitch() {
        val policy = LegitTargetPolicy(
            config(commit = 0, switchDelay = 0, switchMargin = 0.22f, hysteresis = 0.15f)
        )
        run(policy, 4, listOf(candidate(1, distance = 3.0)))

        // 3.0 -> 2.7 is a ~10% improvement, below the 22% switch margin.
        val candidates = listOf(candidate(1, distance = 3.0), candidate(2, distance = 2.7))
        val decisions = run(policy, 20, candidates)
        assertTrue(decisions.all { it.targetId == 1 }, "switched on a marginal gain")
    }

    @Test
    fun switchDelayBlocksTheSwitchEvenWithoutCommit() {
        val policy = LegitTargetPolicy(
            config(commit = 0, switchDelay = 5, switchMargin = 0.0f, hysteresis = 0.0f)
        )
        run(policy, 4, listOf(candidate(1, distance = 3.0)))

        val candidates = listOf(candidate(1, distance = 3.0), candidate(2, distance = 1.0))
        val held = run(policy, 4, candidates)
        assertTrue(held.all { it.targetId == 1 }, "switch delay not respected: $held")

        assertEquals(2, policy.update(candidates).targetId)
    }

    @Test
    fun switchTimingIsDeterministicForTheSameSeed() {
        fun switchTick(seed: Long): Int {
            val policy = LegitTargetPolicy(
                config(commit = 0, switchDelay = 2, switchJitter = 3, switchMargin = 0.0f, hysteresis = 0.0f),
                seed = seed
            )
            run(policy, 4, listOf(candidate(1, distance = 3.0)))
            val candidates = listOf(candidate(1, distance = 3.0), candidate(2, distance = 1.0))
            repeat(20) { index ->
                val decision = policy.update(candidates)
                if (decision.targetId == 2) return 5 + index
            }
            return -1
        }

        assertEquals(switchTick(seed = 42L), switchTick(seed = 42L))
        assertEquals(switchTick(seed = 7L), switchTick(seed = 7L))
        assertTrue(switchTick(seed = 42L) > 0, "no switch happened at all")
    }

    @Test
    fun priorityChangesWhichCandidateIsPicked() {
        val near = candidate(1, distance = 1.0, angle = 80.0f)
        val centered = candidate(2, distance = 5.0, angle = 5.0f)

        val byDistance = LegitTargetPolicy(config(priority = LegitPriority.DISTANCE))
        run(byDistance, 4, listOf(near, centered))
        assertEquals(1, byDistance.targetId)

        val byFov = LegitTargetPolicy(config(priority = LegitPriority.FOV))
        run(byFov, 4, listOf(near, centered))
        assertEquals(2, byFov.targetId)
    }

    @Test
    fun healthPriorityPrefersWeakestTarget() {
        val healthy = candidate(1, distance = 2.0, health = 20.0f)
        val weak = candidate(2, distance = 3.0, health = 4.0f)

        val policy = LegitTargetPolicy(config(priority = LegitPriority.HEALTH))
        run(policy, 4, listOf(healthy, weak))
        assertEquals(2, policy.targetId)
    }

    @Test
    fun entityNoiseIsBoundedAndStable() {
        val policy = LegitTargetPolicy(LegitTargetConfig(noiseAmplitude = 0.02f))
        val a = candidate(11)
        val b = candidate(12)

        val first = policy.scoreOf(a)
        repeat(5) { assertEquals(first, policy.scoreOf(a), 1e-6f) }
        assertTrue(kotlin.math.abs(policy.scoreOf(a) - policy.scoreOf(b)) <= 0.04f)
    }

    @Test
    fun tiesAreBrokenByListOrderWithoutNoise() {
        val first = candidate(1)
        val second = candidate(2)

        val policyA = LegitTargetPolicy(config())
        run(policyA, 4, listOf(first, second))
        assertEquals(1, policyA.targetId)

        val policyB = LegitTargetPolicy(config())
        run(policyB, 4, listOf(second, first))
        assertEquals(2, policyB.targetId)
    }

    @Test
    fun lostTargetRequiresFreshAcquisitionDelay() {
        val policy = LegitTargetPolicy(config(release = 2))
        run(policy, 4, listOf(candidate(1)))
        assertEquals(1, policy.targetId)

        policy.update(emptyList())
        repeat(2) { policy.update(emptyList()) }

        val reacquired = run(policy, 4, listOf(candidate(1)))
        assertTrue(reacquired.take(3).all { it.targetId == null }, "re-acquired too early: $reacquired")
        assertEquals(1, reacquired[3].targetId)
        assertTrue(reacquired[3].acquiredThisTick)
    }

    @Test
    fun candidateVanishingDuringReactionRestartsDetection() {
        val policy = LegitTargetPolicy(config(acquire = 2, reaction = 3))
        policy.update(listOf(candidate(1)))
        policy.update(listOf(candidate(1)))

        // Candidate disappears one tick before the lock; detection restarts.
        val vanished = policy.update(emptyList())
        assertEquals(State.IDLE, vanished.state)

        val restarted = run(policy, 4, listOf(candidate(1)))
        assertEquals(State.ACQUIRING, restarted.first().state)
        assertTrue(restarted.take(3).all { it.targetId == null })
    }

    @Test
    fun resetClearsLockAndCommit() {
        val policy = LegitTargetPolicy(config())
        run(policy, 4, listOf(candidate(1)))
        assertNotNull(policy.targetId)

        policy.reset()
        assertEquals(State.IDLE, policy.state)
        assertNull(policy.targetId)

        val afterReset = run(policy, 3, listOf(candidate(1)))
        assertTrue(afterReset.all { it.targetId == null }, "lock survived reset")
    }

    @Test
    fun collectionFovIncludesHysteresisMargin() {
        val policy = LegitTargetPolicy(config(fov = 60.0f, fovHysteresis = 12.0f))
        assertEquals(72.0f, policy.collectionFovDeg, 1e-6f)
    }
}
