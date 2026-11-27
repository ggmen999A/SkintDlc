package com.sixeyes.module

import com.sixeyes.client.util.render.HandShaderProbe
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Regression tests for the HandShader fail-safe: while the composite of the offscreen hand target
 * is unproven, the renderer samples patches of both targets and disables the redirection when the
 * hand never reaches the screen. If this detection is wrong the hand either stays invisible, or a
 * working HandShader gets disabled - both are regressions worth pinning down.
 */
class HandShaderProbeTest {
    private fun patch(vararg pixels: IntArray): ByteArray {
        val out = ByteArray(pixels.size * 4)
        pixels.forEachIndexed { index, px ->
            out[index * 4] = px[0].toByte()
            out[index * 4 + 1] = px[1].toByte()
            out[index * 4 + 2] = px[2].toByte()
            out[index * 4 + 3] = px[3].toByte()
        }
        return out
    }

    @Test
    fun `coverage uses the alpha channel of opaque hand pixels`() {
        val pixels = patch(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(10, 20, 30, 255),
            intArrayOf(0, 0, 0, 0)
        )

        assertEquals(255, HandShaderProbe.coverage(pixels))
    }

    @Test
    fun `coverage falls back to colour when alpha was never written`() {
        val pixels = patch(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(120, 40, 90, 0),
            intArrayOf(0, 0, 0, 0)
        )

        assertEquals(120, HandShaderProbe.coverage(pixels))
    }

    @Test
    fun `coverage of a cleared patch is zero`() {
        val pixels = patch(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0)
        )

        assertEquals(0, HandShaderProbe.coverage(pixels))
    }

    @Test
    fun `coverage stays below the detection threshold for a cleared patch`() {
        // The renderer treats < 8 as "no hand here"; a fully cleared target must never count.
        val cleared = patch(intArrayOf(7, 7, 7, 7), intArrayOf(0, 0, 0, 0))

        assertTrue(HandShaderProbe.coverage(cleared) < 8)
    }

    @Test
    fun `only the requested prefix of the readback buffer is inspected`() {
        // glReadPixels fills exactly PROBE_BYTES; anything past that is stale scratch data and
        // must not be mistaken for hand coverage.
        val pixels = patch(intArrayOf(0, 0, 0, 0), intArrayOf(255, 255, 255, 255))

        assertEquals(0, HandShaderProbe.coverage(pixels, length = 4))
    }

    @Test
    fun `differs detects a changed main target`() {
        val before = patch(intArrayOf(10, 10, 10, 255), intArrayOf(10, 10, 10, 255))
        val after = patch(intArrayOf(10, 10, 10, 255), intArrayOf(220, 40, 200, 255))

        assertTrue(HandShaderProbe.differs(before, after))
    }

    @Test
    fun `differs ignores noise within the tolerance`() {
        val before = patch(intArrayOf(10, 10, 10, 255), intArrayOf(30, 30, 30, 255))
        val after = patch(intArrayOf(12, 8, 11, 254), intArrayOf(30, 30, 30, 255))

        assertFalse(HandShaderProbe.differs(before, after))
    }

    @Test
    fun `differs spots a change in the very last channel`() {
        val before = patch(intArrayOf(0, 0, 0, 0))
        val after = patch(intArrayOf(0, 0, 0, 200))

        assertTrue(HandShaderProbe.differs(before, after))
    }

    @Test
    fun `probe patches stay inside the target bounds`() {
        for (index in 0 until HandShaderProbe.COUNT) {
            val x = HandShaderProbe.originX(1920, index, 8)
            val y = HandShaderProbe.originY(1080, index, 8)

            assertTrue(x in 0..1912, "x=$x")
            assertTrue(y in 0..1072, "y=$y")
        }
    }

    @Test
    fun `probe patches collapse to the origin on tiny targets`() {
        // Resizing/minimising the window can leave a target smaller than a patch; the read must
        // still stay in range instead of throwing or reading out of bounds.
        for (index in 0 until HandShaderProbe.COUNT) {
            assertEquals(0, HandShaderProbe.originX(4, index, 8))
            assertEquals(0, HandShaderProbe.originY(4, index, 8))
            assertEquals(0, HandShaderProbe.originX(0, index, 8))
            assertEquals(0, HandShaderProbe.originY(0, index, 8))
        }
    }

    @Test
    fun `probe patches sample the lower right area of the frame`() {
        // The first-person hand lives in the bottom-right corner, so a probe that lands in the
        // upper half would never notice a missing hand.
        for (index in 0 until HandShaderProbe.COUNT) {
            val x = HandShaderProbe.originX(1000, index, 8)
            val y = HandShaderProbe.originY(1000, index, 8)

            assertTrue(x > 500, "x=$x")
            assertTrue(y < 500, "y=$y")
        }
    }

    @Test
    fun `probe origins are distinct so one occluded patch cannot decide alone`() {
        val positions = (0 until HandShaderProbe.COUNT)
            .map { HandShaderProbe.originX(1000, it, 8) to HandShaderProbe.originY(1000, it, 8) }

        assertEquals(positions.size, positions.toSet().size)
    }
}
