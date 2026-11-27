package com.sixeyes.client.util.render

/**
 * Pure helpers backing the [HandShaderRenderer] fail-safe verification.
 *
 * The renderer samples three small patches of the offscreen hand target and of the main target
 * every frame while it is still unsure that its composite reaches the screen. Keeping the maths
 * free of GL state makes the decision "is this composite broken?" testable without a graphics
 * context - see `HandShaderProbeTest`.
 */
internal object HandShaderProbe {
    /** Pixel-difference tolerance; anything smaller is treated as untouched background noise. */
    const val DEFAULT_TOLERANCE = 2

    /**
     * Relative positions (x, y from the bottom-left corner, i.e. GL orientation) of the sampled
     * patches. The first-person hand and held item sit in the lower-right area of the frame.
     */
    private val ORIGIN_X_FRACTIONS = floatArrayOf(0.70f, 0.55f, 0.82f)
    private val ORIGIN_Y_FRACTIONS = floatArrayOf(0.10f, 0.22f, 0.28f)

    /** Number of sample patches [HandShaderRenderer] reads per frame. */
    val COUNT: Int get() = ORIGIN_X_FRACTIONS.size

    fun originX(targetWidth: Int, index: Int, patchSize: Int): Int =
        origin(targetWidth, ORIGIN_X_FRACTIONS[index % ORIGIN_X_FRACTIONS.size], patchSize)

    fun originY(targetHeight: Int, index: Int, patchSize: Int): Int =
        origin(targetHeight, ORIGIN_Y_FRACTIONS[index % ORIGIN_Y_FRACTIONS.size], patchSize)

    private fun origin(targetSize: Int, fraction: Float, patchSize: Int): Int {
        val max = (targetSize - patchSize).coerceAtLeast(0)
        return (targetSize * fraction).toInt().coerceIn(0, max)
    }

    /**
     * Highest coverage found in a RGBA patch, `0..255`.
     *
     * Alpha is authoritative, but a pipeline whose alpha write mask is off can leave colour in
     * the offscreen target with a zero alpha channel. Because that target is cleared to zero
     * every frame, any coloured pixel therefore still means "the hand is here" - ignoring this
     * made the composite discard a hand that had in fact been rendered correctly.
     */
    fun coverage(pixels: ByteArray, length: Int = pixels.size): Int {
        var coverage = 0
        var p = 0
        while (p + 3 < length) {
            val a = pixels[p + 3].toInt() and 0xFF
            val rgb = maxOf(
                pixels[p].toInt() and 0xFF,
                pixels[p + 1].toInt() and 0xFF,
                pixels[p + 2].toInt() and 0xFF
            )
            if (a > coverage) coverage = a
            if (rgb > coverage) coverage = rgb
            p += 4
        }
        return coverage
    }

    /** True when [after] differs from [before] by more than [tolerance] in any channel. */
    fun differs(before: ByteArray, after: ByteArray, tolerance: Int = DEFAULT_TOLERANCE): Boolean {
        val limit = minOf(before.size, after.size)
        for (p in 0 until limit) {
            val delta = (before[p].toInt() and 0xFF) - (after[p].toInt() and 0xFF)
            if (delta > tolerance || delta < -tolerance) return true
        }
        return false
    }
}
