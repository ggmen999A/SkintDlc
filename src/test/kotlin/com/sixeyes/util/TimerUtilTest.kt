package com.sixeyes.util

import com.sixeyes.client.util.other.TimerUtil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TimerUtilTest {

    @Test
    fun testInitialState() {
        val timer = TimerUtil()
        assertTrue(timer.elapsed() >= 0L)
        assertTrue(timer.elapsedNanos() >= 0L)
        assertFalse(timer.isComplete(10_000L))
    }

    @Test
    fun testSetTime() {
        val timer = TimerUtil()
        timer.setTime(500L)
        assertTrue(timer.elapsed() >= 490L)
        assertTrue(timer.isComplete(500L))
    }

    @Test
    fun testHasElapsedWithReset() {
        val timer = TimerUtil()
        timer.setTime(200L)
        assertTrue(timer.hasElapsed(100L, reset = true))
        // After reset, elapsed should be close to 0
        assertTrue(timer.elapsed() < 50L)
    }

    @Test
    fun testReset() {
        val timer = TimerUtil()
        timer.setTime(1000L)
        assertTrue(timer.isComplete(500L))
        timer.reset()
        assertFalse(timer.isComplete(500L))
    }
}
