package com.sixeyes.client.util.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CrispTextureIconTest {

    @Test
    fun `sandwich icon asset loads and resamples cleanly across hud sizes`() {
        val icon = CrispTextureIcon("textures/hud/sandwich.png", "test_sandwich")
        val src = assertNotNull(icon.loadSource(), "sandwich.png should load from assets")
        assertEquals(256, src.width)
        assertEquals(256, src.height)

        for (size in listOf(18, 24, 27, 32, 64)) {
            val abgr = icon.resampleToAbgr(src, size)
            assertEquals(size * size, abgr.size)

            // Corners must stay fully transparent so CLAMP_TO_EDGE never smears borders
            val cornerIndices = listOf(0, size - 1, (size - 1) * size, size * size - 1)
            for (idx in cornerIndices) {
                val alpha = (abgr[idx] ushr 24) and 0xFF
                assertEquals(0, alpha, "Corner pixel at size=$size should be transparent")
            }

            // Center region must contain opaque vibrant colors (non-grayscale sandwich layers)
            var opaqueCount = 0
            var vibrantCount = 0
            for (pixel in abgr) {
                val a = (pixel ushr 24) and 0xFF
                val b = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val r = pixel and 0xFF
                if (a >= 200) {
                    opaqueCount++
                    val spread = maxOf(r, g, b) - minOf(r, g, b)
                    if (spread >= 40) vibrantCount++
                }
            }
            assertTrue(opaqueCount > (size * size) / 4, "Icon should fill a solid portion at size=$size")
            assertTrue(vibrantCount > opaqueCount / 2, "Sandwich icon should have vibrant saturated colors at size=$size")
        }
    }
}
