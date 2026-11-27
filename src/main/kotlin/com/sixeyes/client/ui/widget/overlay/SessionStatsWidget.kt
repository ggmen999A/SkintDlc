package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.HudEditorScreen
import com.sixeyes.client.ui.widget.HudSurface
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.ui.widget.Widget
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import org.joml.Matrix4f

/**
 * SessionStatsWidget: Displays current combat & gameplay session statistics
 * including Kills, Deaths, K/D Ratio, and Session Playtime.
 */
class SessionStatsWidget : Widget(4f, 160f) {
    override val name: String = "Session info"

    companion object {
        var kills: Int = 0
        var deaths: Int = 0
        val sessionStartTime: Long = System.currentTimeMillis()

        fun recordKill() { kills++ }
        fun recordDeath() { deaths++ }
        fun reset() { kills = 0; deaths = 0 }
    }

    override fun render(matrix: Matrix4f) {
        val x = draggable.x
        val y = draggable.y

        val width = scaled(106f)
        val height = scaled(52f)
        val cardRadius = scaled(5f)
        val pad = scaled(5f)

        // 1. Frosted Liquid Glass Card
        HudSurface.draw(matrix, x, y, width, height, cardRadius)

        // 2. Title Bar: [Swords Icon] Session Info
        val iconSize = scaled(8.5f)
        val iconX = x + pad
        val iconY = y + pad + scaled(0.5f)
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.SWORDS,
            x = iconX,
            y = iconY,
            size = iconSize,
            color = UIColors.primary(240),
            pipeline = ClientRenderPipeline.GUI_RECT
        )

        val titleX = iconX + iconSize + scaled(3.5f)
        val titleFontSize = scaled(6.8f)
        semiBoldFont.drawString(
            matrix,
            "Session Info",
            titleX,
            y + pad,
            titleFontSize,
            UIColors.textColor(240)
        )

        // Thin divider line
        val divY = y + pad + titleFontSize + scaled(3f)
        RenderUtils.rect(
            matrix = matrix,
            x = x + pad,
            y = divY,
            width = width - pad * 2f,
            height = 1f,
            color = Color4b(255, 255, 255, 25)
        )

        // 3. Stat rows
        val curKills = if (HudEditorScreen.isDummyActive && kills == 0) 7 else kills
        val curDeaths = if (HudEditorScreen.isDummyActive && deaths == 0) 2 else deaths
        val kdRatio = if (curDeaths == 0) curKills.toFloat() else (curKills.toFloat() / curDeaths.toFloat())
        val kdStr = "%.2f".format(kdRatio)

        val elapsedSec = (System.currentTimeMillis() - sessionStartTime) / 1000L
        val mins = (elapsedSec / 60L) % 60L
        val hours = elapsedSec / 3600L
        val timeStr = if (hours > 0) "${hours}h ${mins}m" else "${mins}m ${elapsedSec % 60}s"

        val labelFontSize = scaled(5.8f)
        val valFontSize = scaled(6.0f)
        val row1Y = divY + scaled(4f)
        val row2Y = row1Y + scaled(11f)
        val row3Y = row2Y + scaled(11f)

        // Row 1: Kills & Deaths
        mediumFont.drawString(matrix, "Kills:", x + pad, row1Y, labelFontSize, UIColors.inactiveTextColor(200))
        semiBoldFont.drawString(matrix, "$curKills", x + pad + scaled(20f), row1Y, valFontSize, UIColors.positiveColor(240))

        val col2X = x + width * 0.52f
        mediumFont.drawString(matrix, "Deaths:", col2X, row1Y, labelFontSize, UIColors.inactiveTextColor(200))
        semiBoldFont.drawString(matrix, "$curDeaths", col2X + scaled(26f), row1Y, valFontSize, UIColors.negativeColor(240))

        // Row 2: K/D Ratio
        mediumFont.drawString(matrix, "K/D:", x + pad, row2Y, labelFontSize, UIColors.inactiveTextColor(200))
        val kdColor = if (kdRatio >= 1.0f) UIColors.positiveColor(240) else UIColors.negativeColor(240)
        semiBoldFont.drawString(matrix, kdStr, x + pad + scaled(20f), row2Y, valFontSize, kdColor)

        // Row 3: Playtime
        mediumFont.drawString(matrix, "Time:", x + pad, row3Y, labelFontSize, UIColors.inactiveTextColor(200))
        semiBoldFont.drawString(matrix, timeStr, x + pad + scaled(20f), row3Y, valFontSize, UIColors.textColor(220))

        draggable.width = width
        draggable.height = height
    }
}
