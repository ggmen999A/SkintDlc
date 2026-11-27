package com.sixeyes.module

import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.module.modules.movement.SpiderModule
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SpiderModuleTest {

    @Test
    fun `isEyeOnCorrectSideOfFace enforces half-space for all six directions`() {
        val sup = BlockPos(10, 64, -20)

        assertTrue(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 65.0, -19.5), sup, Direction.UP))
        assertTrue(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 66.2, -19.5), sup, Direction.UP))
        assertFalse(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 64.99, -19.5), sup, Direction.UP))

        assertTrue(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 64.0, -19.5), sup, Direction.DOWN))
        assertFalse(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 64.01, -19.5), sup, Direction.DOWN))

        assertTrue(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(11.0, 64.5, -19.5), sup, Direction.EAST))
        assertFalse(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.99, 64.5, -19.5), sup, Direction.EAST))

        assertTrue(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.0, 64.5, -19.5), sup, Direction.WEST))
        assertFalse(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.01, 64.5, -19.5), sup, Direction.WEST))

        assertTrue(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 64.5, -19.0), sup, Direction.SOUTH))
        assertFalse(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 64.5, -19.01), sup, Direction.SOUTH))

        assertTrue(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 64.5, -20.0), sup, Direction.NORTH))
        assertFalse(SpiderModule.isEyeOnCorrectSideOfFace(Vec3(10.5, 64.5, -19.99), sup, Direction.NORTH))
    }

    @Test
    fun `computeUpFaceAimPoint clamps within inner face bounds and preserves forward bias`() {
        val center = SpiderModule.computeUpFaceAimPoint(
            playerX = 5.5,
            playerZ = -3.5,
            yawDegrees = 0.0f,
            supX = 5,
            supY = 70,
            supZ = -4
        )
        assertEquals(71.0, center.y, 1e-6)
        assertEquals(5.5, center.x, 1e-6)
        assertEquals(-3.42, center.z, 1e-6)

        val eastBiased = SpiderModule.computeUpFaceAimPoint(
            playerX = 5.5,
            playerZ = -3.5,
            yawDegrees = -90.0f,
            supX = 5,
            supY = 70,
            supZ = -4
        )
        assertEquals(5.58, eastBiased.x, 1e-6)
        assertEquals(-3.5, eastBiased.z, 1e-6)

        val clampedMin = SpiderModule.computeUpFaceAimPoint(
            playerX = 5.0,
            playerZ = -4.0,
            yawDegrees = 0.0f,
            supX = 5,
            supY = 70,
            supZ = -4,
            jitterX = -1.0,
            jitterZ = -1.0
        )
        assertEquals(5.16, clampedMin.x, 1e-6)
        assertEquals(-3.84, clampedMin.z, 1e-6)

        val clampedMax = SpiderModule.computeUpFaceAimPoint(
            playerX = 6.0,
            playerZ = -3.0,
            yawDegrees = 0.0f,
            supX = 5,
            supY = 70,
            supZ = -4,
            jitterX = 1.0,
            jitterZ = 1.0
        )
        assertEquals(5.84, clampedMax.x, 1e-6)
        assertEquals(-3.16, clampedMax.z, 1e-6)
    }

    @Test
    fun `computeSteppedGcdRotation caps speed quantizes to gcd and applies dot jitter`() {
        val gcd = 0.15f
        val current = Rotation(10.0f, 45.0f)
        val target = Rotation(130.0f, 80.0f)

        val stepped = SpiderModule.computeSteppedGcdRotation(
            current = current,
            target = target,
            gcd = gcd,
            maxStep = 30.0f
        )

        val dYaw = stepped.yaw - current.yaw
        val dPitch = stepped.pitch - current.pitch
        assertTrue(hypot(dYaw, dPitch) <= 30.0f + gcd)

        val yawMultiple = dYaw / gcd
        val pitchMultiple = dPitch / gcd
        assertTrue(abs(yawMultiple - yawMultiple.roundToInt()) < 1e-4f)
        assertTrue(abs(pitchMultiple - pitchMultiple.roundToInt()) < 1e-4f)

        // Small non-zero yaw delta (> 0.05f) guarantees non-zero GCD dot step
        val subtleStep = SpiderModule.computeSteppedGcdRotation(
            current = Rotation(0.0f, 80.0f),
            target = Rotation(0.08f, 80.0f),
            gcd = 0.5f,
            maxStep = 38.0f
        )
        assertEquals(0.5f, subtleStep.yaw, 1e-5f)

        // Dot jitter shifts output by exact GCD increments
        val base = SpiderModule.computeSteppedGcdRotation(
            current = Rotation(0.0f, 80.0f),
            target = Rotation(0.0f, 85.0f),
            gcd = gcd
        )
        val jittered = SpiderModule.computeSteppedGcdRotation(
            current = Rotation(0.0f, 80.0f),
            target = Rotation(0.0f, 85.0f),
            gcd = gcd,
            dotJitterYaw = 1,
            dotJitterPitch = -1
        )
        assertNotEquals(base.yaw, jittered.yaw)
        assertEquals(base.yaw + gcd, jittered.yaw, 1e-5f)
        assertEquals(base.pitch - gcd, jittered.pitch, 1e-5f)

        // Pitch clamps strictly to [-90, 90] and tiny gcd falls back to 0.0086f floor
        val clampedPitch = SpiderModule.computeSteppedGcdRotation(
            current = Rotation(0.0f, 89.5f),
            target = Rotation(0.0f, 95.0f),
            gcd = 0.0f,
            dotJitterPitch = 200
        )
        assertEquals(90.0f, clampedPitch.pitch, 1e-6f)
    }
}
