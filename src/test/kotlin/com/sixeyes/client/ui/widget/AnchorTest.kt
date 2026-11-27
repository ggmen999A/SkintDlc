package com.sixeyes.client.ui.widget

import kotlin.test.Test
import kotlin.test.assertEquals

class AnchorTest {

    @Test
    fun `test top-left anchor maintains absolute offset`() {
        val anchor = Anchor.TOP_LEFT
        val screenW = 1920f
        val screenH = 1080f
        val width = 100f
        val height = 40f
        val offsetX = 10f
        val offsetY = 15f

        val absX = anchor.computeAbsoluteX(screenW, width, offsetX)
        val absY = anchor.computeAbsoluteY(screenH, height, offsetY)

        assertEquals(10f, absX)
        assertEquals(15f, absY)

        // Resizing screen should still keep it at 10, 15
        val newAbsX = anchor.computeAbsoluteX(960f, width, offsetX)
        val newAbsY = anchor.computeAbsoluteY(540f, height, offsetY)
        assertEquals(10f, newAbsX)
        assertEquals(15f, newAbsY)
    }

    @Test
    fun `test top-right anchor stays pinned to right edge across screen resize`() {
        val anchor = Anchor.TOP_RIGHT
        val screenW1 = 1920f
        val screenH1 = 1080f
        val width = 120f
        val height = 50f

        // 10px margin from right edge
        val initialX = screenW1 - width - 10f
        val offsetX = anchor.computeOffsetX(screenW1, width, initialX)
        assertEquals(-10f, offsetX)

        // When screen is resized to 1280x720, widget should still be 10px from right edge
        val screenW2 = 1280f
        val screenH2 = 720f
        val recomputedX = anchor.computeAbsoluteX(screenW2, width, offsetX)
        assertEquals(screenW2 - width - 10f, recomputedX)
    }

    @Test
    fun `test center anchor stays centered across screen resize`() {
        val anchor = Anchor.CENTER
        val screenW1 = 1920f
        val screenH1 = 1080f
        val width = 200f
        val height = 60f

        val initialX = (screenW1 - width) / 2f
        val initialY = (screenH1 - height) / 2f

        val offsetX = anchor.computeOffsetX(screenW1, width, initialX)
        val offsetY = anchor.computeOffsetY(screenH1, height, initialY)

        assertEquals(0f, offsetX, 1e-4f)
        assertEquals(0f, offsetY, 1e-4f)

        // Resize screen
        val screenW2 = 960f
        val screenH2 = 540f
        val newX = anchor.computeAbsoluteX(screenW2, width, offsetX)
        val newY = anchor.computeAbsoluteY(screenH2, height, offsetY)

        assertEquals((screenW2 - width) / 2f, newX, 1e-4f)
        assertEquals((screenH2 - height) / 2f, newY, 1e-4f)
    }

    @Test
    fun `test findClosest anchor`() {
        val screenW = 1000f
        val screenH = 1000f

        // Near top-left
        assertEquals(Anchor.TOP_LEFT, Anchor.findClosest(screenW, screenH, 20f, 20f, 50f, 50f))
        // Near top-right
        assertEquals(Anchor.TOP_RIGHT, Anchor.findClosest(screenW, screenH, 900f, 20f, 50f, 50f))
        // Center
        assertEquals(Anchor.CENTER, Anchor.findClosest(screenW, screenH, 475f, 475f, 50f, 50f))
        // Bottom-center
        assertEquals(Anchor.BOTTOM_CENTER, Anchor.findClosest(screenW, screenH, 475f, 920f, 50f, 50f))
    }
}
