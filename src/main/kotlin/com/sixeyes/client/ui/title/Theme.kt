package com.sixeyes.client.ui.title

import kotlin.math.roundToInt

object Theme {
    private val START = System.nanoTime()

    var accent: Int = 0xFF39A5BB.toInt() // -12991045
    var accent2: Int = 0xFFFF5CAE.toInt() // -41826
    var accent3: Int = 0xFF8FD7E3.toInt()
    var danger: Int = 0xFFFF453A.toInt() // -47814
    var positive: Int = 0xFF30D158.toInt() // -13577896
    var warning: Int = 0xFFFF9F0A.toInt() // -24822

    fun time(): Float = ((System.nanoTime() - START) / 1.0e9).toFloat()

    fun withAlpha(color: Int, alpha: Int): Int {
        val clampedAlpha = alpha.coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (clampedAlpha shl 24)
    }

    fun fade(color: Int, alphaMultiplier: Float): Int {
        val a = ((color ushr 24) and 0xFF)
        val na = (a * alphaMultiplier.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (na shl 24)
    }

    fun lerpColor(c1: Int, c2: Int, t: Float): Int {
        val factor = t.coerceIn(0f, 1f)
        val a1 = (c1 ushr 24) and 0xFF
        val r1 = (c1 ushr 16) and 0xFF
        val g1 = (c1 ushr 8) and 0xFF
        val b1 = c1 and 0xFF

        val a2 = (c2 ushr 24) and 0xFF
        val r2 = (c2 ushr 16) and 0xFF
        val g2 = (c2 ushr 8) and 0xFF
        val b2 = c2 and 0xFF

        val a = (a1 + (a2 - a1) * factor).roundToInt()
        val r = (r1 + (r2 - r1) * factor).roundToInt()
        val g = (g1 + (g2 - g1) * factor).roundToInt()
        val b = (b1 + (b2 - b1) * factor).roundToInt()

        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun red(color: Int): Int = (color ushr 16) and 0xFF
    fun green(color: Int): Int = (color ushr 8) and 0xFF
    fun blue(color: Int): Int = color and 0xFF
    fun alpha(color: Int): Int = (color ushr 24) and 0xFF
}
