package com.sixeyes.module

import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.module.modules.combat.legit.LegitAimConfig
import com.sixeyes.module.modules.combat.legit.LegitAimPoint
import com.sixeyes.module.modules.combat.legit.LegitAimPolicy
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LegitAimPolicyTest {

    private val eye = Vec3(0.0, 1.62, 0.0)

    private fun box(
        x: Double = 0.0,
        y: Double = 0.0,
        z: Double = 3.0,
        width: Double = 0.6,
        height: Double = 1.8
    ) = AABB(x - width / 2.0, y, z - width / 2.0, x + width / 2.0, y + height, z + width / 2.0)

    private fun yFraction(point: LegitAimPoint, id: Int = 1): Double {
        val policy = LegitAimPolicy(LegitAimConfig(point = point))
        val target = box()
        policy.onLock(id, 0)
        val sample = policy.sample(id, target, eye, 0)
        return (sample.aimPoint.y - target.minY) / (target.maxY - target.minY)
    }

    @Test
    fun aimPointStaysInsideInsetHitbox() {
        val policy = LegitAimPolicy()
        val target = box()
        val inset = 0.15
        val insetX = (target.maxX - target.minX) * inset
        val insetZ = (target.maxZ - target.minZ) * inset

        repeat(40) { i ->
            policy.onLock(i, i)
            val sample = policy.sample(i, target, eye, i)
            assertTrue(sample.aimPoint.x >= target.minX + insetX - 1e-9, "x below inset")
            assertTrue(sample.aimPoint.x <= target.maxX - insetX + 1e-9, "x above inset")
            assertTrue(sample.aimPoint.z >= target.minZ + insetZ - 1e-9, "z below inset")
            assertTrue(sample.aimPoint.z <= target.maxZ - insetZ + 1e-9, "z above inset")
            assertTrue(sample.aimPoint.y >= target.minY && sample.aimPoint.y <= target.maxY, "y outside")
        }
    }

    @Test
    fun headAimsHighAndChestAimsLow() {
        val head = yFraction(LegitAimPoint.HEAD)
        val chest = yFraction(LegitAimPoint.CHEST)
        val multipoint = yFraction(LegitAimPoint.MULTIPOINT)

        assertTrue(head in 0.78..0.92, "head fraction $head")
        assertTrue(chest in 0.48..0.62, "chest fraction $chest")
        assertTrue(multipoint in 0.71..0.85, "multipoint fraction $multipoint")
        assertTrue(head > multipoint && multipoint > chest)
    }

    @Test
    fun idealRotationLooksExactlyAtTheAimPoint() {
        val policy = LegitAimPolicy(seed = 3L)
        val target = box(z = 2.5)
        policy.onLock(1, 0)
        val sample = policy.sample(1, target, eye, 0)

        val expected = RotationUtil.getRotationToVec(sample.aimPoint, eye)
        assertEquals(expected.yaw, sample.idealRotation.yaw, 1e-4f)
        assertEquals(expected.pitch, sample.idealRotation.pitch, 1e-4f)
    }

    @Test
    fun personalOffsetIsBounded() {
        val config = LegitAimConfig(personalOffsetDeg = 0.3f)
        val policy = LegitAimPolicy(config, seed = 11L)
        val target = box()

        repeat(60) { lock ->
            policy.onLock(lock, lock * 7)
            repeat(5) { tick ->
                val sample = policy.sample(lock, target, eye, lock * 7 + tick)
                assertTrue(abs(sample.yawOffset) <= config.personalOffsetDeg + 1e-4f, "yaw ${sample.yawOffset}")
                assertTrue(abs(sample.pitchOffset) <= config.personalOffsetDeg + 1e-4f, "pitch ${sample.pitchOffset}")
            }
        }
    }

    @Test
    fun personalOffsetDriftsSmoothly() {
        val policy = LegitAimPolicy(LegitAimConfig(personalDriftDeg = 0.12f), seed = 21L)
        val target = box()
        policy.onLock(1, 0)

        var previous = policy.sample(1, target, eye, 0).yawOffset
        var maxStep = 0.0f
        var totalVariation = 0.0f
        for (tick in 1..60) {
            val current = policy.sample(1, target, eye, tick).yawOffset
            val step = abs(current - previous)
            maxStep = maxOf(maxStep, step)
            totalVariation += step
            previous = current
        }

        assertTrue(maxStep < 0.05f, "offset jumped by $maxStep deg in one tick")
        assertTrue(totalVariation > 0.01f, "offset did not drift at all")
    }

    @Test
    fun consecutiveLocksDoNotShareTheSameOffset() {
        val policy = LegitAimPolicy(seed = 31L)
        val target = box()
        val offsets = (0 until 20).map { id ->
            policy.onLock(id, 0)
            val offset = policy.sample(id, target, eye, 0).yawOffset
            (offset * 10_000.0f).toInt()
        }
        assertTrue(offsets.toSet().size >= 15, "too many identical offsets: $offsets")
    }

    @Test
    fun offsetIsClampedOnTinyDistantHitbox() {
        val policy = LegitAimPolicy(seed = 5L)
        // 2 cm hitbox ~5 m away: any 0.3 deg offset overshoots it.
        val tiny = AABB(-0.01, 1.50, 5.0, 0.01, 1.52, 5.02)

        var clamped = 0
        repeat(80) { i ->
            policy.onLock(1, i)
            val sample = policy.sample(1, tiny, eye, i)
            if (sample.offsetClamped) clamped++
            assertTrue(policy.rotationHitsBox(eye, sample.rotation, tiny), "ray left the hitbox at lock $i")
        }
        assertTrue(clamped > 0, "offset was never clamped on a tiny hitbox")
    }

    @Test
    fun normalHitboxNeverNeedsClampingAndAlwaysHits() {
        val policy = LegitAimPolicy(seed = 7L)
        val target = box()
        policy.onLock(1, 0)

        repeat(200) { tick ->
            val sample = policy.sample(1, target, eye, tick)
            assertFalse(sample.offsetClamped, "0.3 deg clamped on a 0.6 m hitbox at 3 m")
            assertTrue(policy.rotationHitsBox(eye, sample.rotation, target))
        }
    }

    @Test
    fun rayTestHandlesInsideBoxAndBehind() {
        val policy = LegitAimPolicy()
        val aroundPlayer = box(y = 0.0, z = 0.0)
        assertTrue(policy.rotationHitsBox(eye, Rotation(0.0f, 0.0f), aroundPlayer), "eye inside box")

        val behind = box(z = -3.0)
        assertFalse(policy.rotationHitsBox(eye, Rotation(0.0f, 0.0f), behind), "box behind the look direction")
    }

    @Test
    fun retargetUsesConfiguredThreshold() {
        val policy = LegitAimPolicy(LegitAimConfig(trackThresholdDeg = 3.0f))
        assertTrue(policy.shouldRetarget(Rotation(0.0f, 0.0f), Rotation(3.5f, 0.0f)))
        assertFalse(policy.shouldRetarget(Rotation(0.0f, 0.0f), Rotation(2.0f, 0.0f)))
        assertFalse(policy.shouldRetarget(Rotation(0.0f, 0.0f), Rotation(3.0f, 0.0f)))
    }

    @Test
    fun explicitThresholdDistinguishesCorrectionsFromNewMoves() {
        val policy = LegitAimPolicy(LegitAimConfig(trackThresholdDeg = 3.0f, retargetSubmitDeg = 12.0f))
        val planned = Rotation(0.0f, 0.0f)

        // Below the tracking threshold: nothing to do at all.
        assertFalse(policy.shouldRetarget(planned, Rotation(2.0f, 0.0f)))
        // A short correction: retarget in place, no reaction.
        assertTrue(policy.shouldRetarget(planned, Rotation(5.0f, 0.0f)))
        assertFalse(policy.shouldRetarget(planned, Rotation(5.0f, 0.0f), 12.0f))
        // A genuinely new movement: replan with reaction.
        assertTrue(policy.shouldRetarget(planned, Rotation(20.0f, 0.0f), 12.0f))
        assertFalse(policy.shouldRetarget(planned, Rotation(11.9f, 0.0f), 12.0f))
    }

    @Test
    fun turnConfigCarriesCombatTuning() {
        val config = LegitAimConfig(speedFactor = 1.4f, reactionMinTicks = 1, reactionMaxTicks = 2)
        val policy = LegitAimPolicy(config)
        val turn = policy.turnConfig(0.15f)

        assertEquals(0.15f, turn.gcd)
        assertEquals(1.4f, turn.speedFactor)
        assertEquals(1, turn.reactionMinTicks)
        assertEquals(2, turn.reactionMaxTicks)
        assertTrue(turn.speedFactor > 1.0f, "combat turn must be faster than the scaffold default")
    }

    @Test
    fun sampleLazilyLocksOntoNewTarget() {
        val policy = LegitAimPolicy()
        val target = box()
        assertEquals(null, policy.lockId)

        policy.sample(4, target, eye, 0)
        assertEquals(4, policy.lockId)

        policy.sample(5, target, eye, 1)
        assertEquals(5, policy.lockId)
    }

    @Test
    fun resetClearsLockAndReproducesTheFirstSample() {
        val policy = LegitAimPolicy(seed = 9L)
        val target = box()

        policy.onLock(1, 0)
        val first = policy.sample(1, target, eye, 0)

        policy.sample(2, target, eye, 5)
        policy.reset()
        assertNull(policy.lockId)

        policy.onLock(1, 0)
        val again = policy.sample(1, target, eye, 0)
        assertEquals(first.rotation.yaw, again.rotation.yaw, 1e-6f)
        assertEquals(first.rotation.pitch, again.rotation.pitch, 1e-6f)
    }
}
