package com.sixeyes.util

import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.Rotation
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GCDUtilTest {

    @Test
    fun testComputeGCD() {
        val gcdZero = GCDUtil.computeGCD(0.0)
        assertTrue(gcdZero > 0f)

        val gcdHalf = GCDUtil.computeGCD(0.5)
        assertTrue(gcdHalf > gcdZero)

        val gcdOne = GCDUtil.computeGCD(1.0)
        assertTrue(gcdOne > gcdHalf)
    }

    @Test
    fun testApplyGCD() {
        val gcd = 0.15f
        val prev = Rotation(0f, 0f)
        val target = Rotation(0.32f, 0.44f)

        val snapped = GCDUtil.applyGCD(target, prev, gcd)

        // Delta yaw should be a multiple of gcd (0.30f)
        val deltaYaw = snapped.yaw - prev.yaw
        val remainderYaw = abs(deltaYaw % gcd)
        assertTrue(remainderYaw < 0.001f || abs(remainderYaw - gcd) < 0.001f)

        // Delta pitch should be a multiple of gcd (0.45f)
        val deltaPitch = snapped.pitch - prev.pitch
        val remainderPitch = abs(deltaPitch % gcd)
        assertTrue(remainderPitch < 0.001f || abs(remainderPitch - gcd) < 0.001f)
    }

    @Test
    fun testApplyGCDClamping() {
        val gcd = 0.15f
        val prev = Rotation(0f, 85f)
        val target = Rotation(0f, 120f)

        val snapped = GCDUtil.applyGCD(target, prev, gcd)
        assertTrue(snapped.pitch <= 90.0f)
        assertTrue(snapped.pitch >= -90.0f)
    }
}
