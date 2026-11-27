package com.sixeyes.client.util.other

class TimerUtil {
    private var lastNanos: Long = System.nanoTime()

    fun reset() {
        lastNanos = System.nanoTime()
    }

    fun isComplete(ms: Long): Boolean {
        return (System.nanoTime() - lastNanos) / 1_000_000L >= ms
    }

    fun hasElapsed(ms: Long, reset: Boolean = false): Boolean {
        if ((System.nanoTime() - lastNanos) / 1_000_000L >= ms) {
            if (reset) reset()
            return true
        }
        return false
    }

    fun elapsed(): Long = (System.nanoTime() - lastNanos) / 1_000_000L
    fun elapsedNanos(): Long = System.nanoTime() - lastNanos

    fun setTime(ms: Long) {
        lastNanos = System.nanoTime() - (ms * 1_000_000L)
    }
}
