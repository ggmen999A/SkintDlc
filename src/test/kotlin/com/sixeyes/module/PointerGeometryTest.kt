package com.sixeyes.module

import com.sixeyes.module.modules.render.PointerGeometry
import com.sixeyes.module.modules.render.PointerGeometry.ArrowStyle
import com.sixeyes.module.modules.render.PointerGeometry.SpriteLayer
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PointerGeometryTest {

    @Test
    fun `all arrow styles rasterize cleanly with transparent corners and outline wider than fill`() {
        val size = 64
        for (style in ArrowStyle.entries) {
            val fill = PointerGeometry.rasterizeAbgr(style, SpriteLayer.FILL, size)
            val outline = PointerGeometry.rasterizeAbgr(style, SpriteLayer.OUTLINE, size)

            assertEquals(size * size, fill.size)
            assertEquals(size * size, outline.size)

            val corners = listOf(0, size - 1, (size - 1) * size, size * size - 1)
            for (idx in corners) {
                assertEquals(0, (fill[idx] ushr 24) and 0xFF, "Corner must be transparent for $style FILL")
                assertEquals(0, (outline[idx] ushr 24) and 0xFF, "Corner must be transparent for $style OUTLINE")
            }

            var fillOpaque = 0
            var outlineOpaque = 0
            var leftSum = 0L
            var leftCount = 0
            var rightSum = 0L
            var rightCount = 0

            for (y in 0 until size) {
                for (x in 0 until size) {
                    val idx = y * size + x
                    val fa = (fill[idx] ushr 24) and 0xFF
                    val oa = (outline[idx] ushr 24) and 0xFF
                    if (fa >= 200) {
                        fillOpaque++
                        val lum = fill[idx] and 0xFF
                        if (x < size / 2 - 2) {
                            leftSum += lum
                            leftCount++
                        } else if (x > size / 2 + 2) {
                            rightSum += lum
                            rightCount++
                        }
                    }
                    if (oa >= 200) {
                        outlineOpaque++
                    }
                }
            }

            assertTrue(fillOpaque > size * 2, "$style FILL should cover meaningful pixels")
            assertTrue(outlineOpaque > fillOpaque, "$style OUTLINE should strictly surround FILL")
            assertTrue(leftCount > 0 && rightCount > 0, "$style should have pixels on both sides of spine")
            val avgLeft = leftSum.toFloat() / leftCount
            val avgRight = rightSum.toFloat() / rightCount
            assertTrue(avgLeft > avgRight, "$style origami left wing ($avgLeft) should be brighter than right wing ($avgRight)")
        }
    }

    @Test
    fun `glow layer is zero at corners and bright near center`() {
        val size = 64
        val glow = PointerGeometry.rasterizeAbgr(ArrowStyle.DELTA, SpriteLayer.GLOW, size)
        val centerAlpha = (glow[(size / 2) * size + (size / 2)] ushr 24) and 0xFF
        val cornerAlpha = (glow[0] ushr 24) and 0xFF
        assertTrue(centerAlpha >= 200, "Glow center should be strong, was $centerAlpha")
        assertEquals(0, cornerAlpha, "Glow corner must fade cleanly to 0")
    }

    @Test
    fun `stepAngleDeg wraps shortest arc across 180 boundary`() {
        val next = PointerGeometry.stepAngleDeg(currentDeg = 175f, targetDeg = -175f, dt = 0.016f, speed = 20f)
        // Shortest delta is +10 degrees (through +180 -> -180), so result must sit near 177..-177, never turning toward 0.
        assertTrue(abs(next) > 170f, "Expected angle near +-180 seam, got $next")
    }

    @Test
    fun `badge placement flips outward at tight radius and clamps inside viewport`() {
        val tight = PointerGeometry.computeBadgePlacement(
            centerX = 400f,
            centerY = 300f,
            arrowX = 400f,
            arrowY = 276f, // radius = 24 directly upward
            dirX = 0f,
            dirY = -1f,
            effectiveRadius = 24f,
            arrowVisualHalf = 8f,
            badgeWidth = 30f,
            badgeHeight = 14f,
            screenWidth = 800f,
            screenHeight = 600f
        )
        // Must push outward (above arrowY = 276) rather than downward into the crosshair at y = 300.
        assertTrue(tight.y + 7f < 276f, "Tight radius badge should flip outward above arrow, placed at y=${tight.y}")

        val edgeClamped = PointerGeometry.computeBadgePlacement(
            centerX = 400f,
            centerY = 300f,
            arrowX = 795f,
            arrowY = 595f,
            dirX = 1f,
            dirY = 0f,
            effectiveRadius = 20f,
            arrowVisualHalf = 10f,
            badgeWidth = 40f,
            badgeHeight = 16f,
            screenWidth = 800f,
            screenHeight = 600f,
            margin = 4f
        )
        assertTrue(edgeClamped.x + 40f <= 796.01f, "Badge should clamp inside right margin, x=${edgeClamped.x}")
        assertTrue(edgeClamped.y + 16f <= 596.01f, "Badge should clamp inside bottom margin, y=${edgeClamped.y}")
    }
}
