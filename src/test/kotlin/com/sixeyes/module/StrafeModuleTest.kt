package com.sixeyes.module

import com.sixeyes.module.modules.movement.StrafeModule
import com.sixeyes.module.modules.movement.StrafeModule.StrafeMode
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StrafeModuleTest {

    @Test
    fun `computeBaseSpeed handles sprint, speed, and slowness effects`() {
        val normal = StrafeModule.computeBaseSpeed(speedLevel = 0, slownessLevel = 0, canSprint = true)
        assertEquals(0.2873, normal, 1e-6)

        val speedTwo = StrafeModule.computeBaseSpeed(speedLevel = 2, slownessLevel = 0, canSprint = true)
        assertEquals(0.2873 * 1.4, speedTwo, 1e-6)

        val slowOne = StrafeModule.computeBaseSpeed(speedLevel = 0, slownessLevel = 1, canSprint = true)
        assertEquals(0.2873 * 0.85, slowOne, 1e-6)

        val extremeSlow = StrafeModule.computeBaseSpeed(speedLevel = 0, slownessLevel = 10, canSprint = true)
        assertEquals(0.2873 * 0.1, extremeSlow, 1e-6)

        val lowHunger = StrafeModule.computeBaseSpeed(speedLevel = 0, slownessLevel = 0, canSprint = false)
        assertEquals(0.2873 / 1.3, lowHunger, 1e-6)
    }

    @Test
    fun `computeTargetSpeed respects mode rules and damage boost`() {
        val base = 0.2873

        assertEquals(base, StrafeModule.computeTargetSpeed(StrafeMode.DEFAULT, base, false, 0.7), 1e-6)
        assertEquals(base + 0.7, StrafeModule.computeTargetSpeed(StrafeMode.DEFAULT, base, true, 0.7), 1e-6)

        assertEquals(base * 1.2, StrafeModule.computeTargetSpeed(StrafeMode.META_HVH, base, false, 0.7), 1e-6)
        assertEquals((base + 0.7) * 1.2, StrafeModule.computeTargetSpeed(StrafeMode.META_HVH, base, true, 0.7), 1e-6)

        val matrixNormal = StrafeModule.computeTargetSpeed(StrafeMode.MATRIX, base, true, 0.7, matrixJitter = 0.0004)
        assertEquals(0.2496, matrixNormal, 1e-6)

        // When slowed below 0.25, Matrix caps to baseSpeed so Slowness does not flag
        val slowedBase = 0.18
        val matrixSlowed = StrafeModule.computeTargetSpeed(StrafeMode.MATRIX, slowedBase, false, 0.7, matrixJitter = 0.0004)
        assertEquals(slowedBase, matrixSlowed, 1e-6)
    }

    @Test
    fun `computeStrafeVector normalizes diagonal and arbitrary inputs to exact speed`() {
        val speed = 0.2873

        val forwardSouth = StrafeModule.computeStrafeVector(yawDegrees = 0.0f, forward = 1.0f, sideways = 0.0f, speed = speed)
        assertEquals(0.0, forwardSouth.x, 1e-6)
        assertEquals(speed, forwardSouth.z, 1e-6)

        val leftEast = StrafeModule.computeStrafeVector(yawDegrees = 0.0f, forward = 0.0f, sideways = 1.0f, speed = speed)
        assertEquals(speed, leftEast.x, 1e-6)
        assertEquals(0.0, leftEast.z, 1e-6)

        val diagonal = StrafeModule.computeStrafeVector(yawDegrees = 0.0f, forward = 1.0f, sideways = 1.0f, speed = speed)
        assertEquals(speed, hypot(diagonal.x, diagonal.z), 1e-6)
        assertTrue(diagonal.x > 0.0 && diagonal.z > 0.0)

        val rotatedWest = StrafeModule.computeStrafeVector(yawDegrees = 90.0f, forward = 1.0f, sideways = 0.0f, speed = speed)
        assertEquals(-speed, rotatedWest.x, 1e-6)
        assertEquals(0.0, rotatedWest.z, 1e-6)

        val zeroInput = StrafeModule.computeStrafeVector(yawDegrees = 45.0f, forward = 0.0f, sideways = 0.0f, speed = speed)
        assertEquals(0.0, zeroInput.x, 1e-6)
        assertEquals(0.0, zeroInput.z, 1e-6)
    }
}
