package com.sixeyes.util

import com.sixeyes.client.util.rotation.Rotation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RotationUtilTest {

    @Test
    fun testClamped() {
        val r1 = Rotation(180f, 95f).clamped()
        assertEquals(90f, r1.pitch)

        val r2 = Rotation(0f, -100f).clamped()
        assertEquals(-90f, r2.pitch)
    }

    @Test
    fun testAngleTo() {
        val r1 = Rotation(0f, 0f)
        val r2 = Rotation(3f, 4f)
        val angle = r1.angleTo(r2)
        assertEquals(5f, angle, 0.001f)
    }

    @Test
    fun testNormalizeToWrapDegrees() {
        val prev = Rotation(170f, 0f)
        val curr = Rotation(-170f, 0f)
        val normalized = curr.normalizeTo(prev)
        // -170 - 170 = -340 -> wraps to +20 -> prev + 20 = 190
        assertEquals(190f, normalized.yaw, 0.01f)
    }
}
