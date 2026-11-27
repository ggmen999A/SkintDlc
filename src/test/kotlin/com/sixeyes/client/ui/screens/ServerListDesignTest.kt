package com.sixeyes.client.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerListDesignTest {

    @Test
    fun `footer rows share identical outer bounds with uniform gaps and aligned IAS button`() {
        val footer = ServerListDesign.computeFooterLayout(screenWidth = 960, screenHeight = 600, hasIasButton = true)
        val row1 = ServerListDesign.computeRowRects(3, footer.startX, footer.row1Y, footer.rowW, footer.buttonH, footer.gapX)
        val row2 = ServerListDesign.computeRowRects(4, footer.startX, footer.row2Y, footer.rowW, footer.buttonH, footer.gapX)

        assertEquals(3, row1.size)
        assertEquals(4, row2.size)
        assertEquals(114, row1[0].width)
        assertEquals(84, row2[0].width)

        // Both rows align pixel-for-pixel at left and right edges
        assertEquals(row1.first().x, row2.first().x)
        assertEquals(row1.last().x + row1.last().width, row2.last().x + row2.last().width)

        // Uniform 6px gap within both rows and before IAS button
        for (i in 0 until row1.size - 1) {
            assertEquals(footer.gapX, row1[i + 1].x - (row1[i].x + row1[i].width))
        }
        for (i in 0 until row2.size - 1) {
            assertEquals(footer.gapX, row2[i + 1].x - (row2[i].x + row2[i].width))
        }
        assertEquals(footer.gapX, footer.iasX - (row2.last().x + row2.last().width))

        // Vertical spacing inside 60px footer keeps rows separated even under hover grow
        assertTrue(footer.row1Y >= 600 - 60)
        assertEquals(footer.buttonH + 5, footer.row2Y - footer.row1Y)
        assertTrue(footer.row2Y + footer.buttonH < 600)
    }

    @Test
    fun `narrow screen clamps footer width without clipping IAS button`() {
        val footer = ServerListDesign.computeFooterLayout(screenWidth = 360, screenHeight = 320, hasIasButton = true)
        val row2 = ServerListDesign.computeRowRects(4, footer.startX, footer.row2Y, footer.rowW, footer.buttonH, footer.gapX)

        assertTrue(footer.startX > 0)
        assertTrue(footer.iasX + footer.buttonH <= 360)
        assertEquals(row2.last().x + row2.last().width + footer.gapX, footer.iasX)
    }

    @Test
    fun `splitLabelValue separates option name and value badges across locales`() {
        assertEquals("Graphics" to "Fancy", GlassWidgets.splitLabelValue("Graphics: Fancy"))
        assertEquals("Поле зрения" to "90", GlassWidgets.splitLabelValue("Поле зрения: 90"))
        assertNull(GlassWidgets.splitLabelValue("Video Settings..."))
        assertNull(GlassWidgets.splitLabelValue("Empty: "))
    }
}
