package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.HudSurface
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.ui.widget.Widget
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import net.minecraft.core.Direction
import org.joml.Matrix4f
import kotlin.math.hypot

class StatusBarWidget : Widget(4f, 435f) {
    override val name: String = "Status bar"

    private var animFps = 0f

    override fun render(matrix: Matrix4f) {
        val player = mc.player
        val x = draggable.x
        val y = draggable.y

        val fontSize = scaled(6.8f)
        val iconSize = scaled(8.5f)
        val padX = scaled(4.5f)
        val padY = scaled(3f)
        val itemGap = scaled(3.5f)
        val sectionGap = scaled(5f)
        val dividerW = 1f
        val height = maxOf(fontSize, iconSize) + padY * 2f
        val cardRadius = scaled(4f)

        // 1. Data calculation
        val (coordsText, dirText) = if (player != null) {
            val facing = player.direction.name.lowercase().replaceFirstChar { it.uppercase() }
            val axisHint = when (player.direction.axis) {
                Direction.Axis.X -> if (player.direction.stepX > 0) "+X" else "-X"
                Direction.Axis.Z -> if (player.direction.stepZ > 0) "+Z" else "-Z"
                else -> ""
            }
            val axis = if (axisHint.isNotEmpty()) "[$facing $axisHint]" else "[$facing]"
            val c = "%.1f, %.1f, %.1f".format(player.x, player.y, player.z)
            c to axis
        } else {
            "0.0, 0.0, 0.0" to "[North]"
        }

        val bpsText = if (player != null) {
            val dx = player.x - player.xo
            val dz = player.z - player.zo
            val bps = hypot(dx, dz) * 20.0
            "%.2f m/s".format(bps)
        } else {
            "0.00 m/s"
        }

        val targetFps = mc.fps.toFloat()
        animFps += (targetFps - animFps) * 0.2f
        val fpsInt = animFps.toInt()
        val frameMs = if (fpsInt > 0) 1000f / fpsInt else 0f
        val fpsText = "%d FPS (%.1fms)".format(fpsInt, frameMs)

        // Widths
        val coordsW = semiBoldFont.getWidth(coordsText, fontSize)
        val dirW = mediumFont.getWidth(dirText, fontSize)
        val sec1W = iconSize + itemGap + coordsW + scaled(2.5f) + dirW

        val bpsW = semiBoldFont.getWidth(bpsText, fontSize)
        val sec2W = iconSize + itemGap + bpsW

        val fpsW = semiBoldFont.getWidth(fpsText, fontSize)
        val sec3W = iconSize + itemGap + fpsW

        val totalW = padX + sec1W + sectionGap + dividerW + sectionGap + sec2W + sectionGap + dividerW + sectionGap + sec3W + padX

        // Draw Card Background
        HudSurface.draw(matrix, x, y, totalW, height, cardRadius)

        var curX = x + padX
        val iconY = y + (height - iconSize) * 0.5f
        val textY = y + (height - fontSize) * 0.5f

        // Section 1: Coordinates
        LucideIcons.draw(matrix, LucideIcons.MAP_PIN, curX, iconY, iconSize, UIColors.primary(), ClientRenderPipeline.GUI_RECT)
        curX += iconSize + itemGap
        semiBoldFont.drawString(matrix, coordsText, curX, textY, fontSize, UIColors.textColor())
        curX += coordsW + scaled(2.5f)
        mediumFont.drawString(matrix, dirText, curX, textY, fontSize, UIColors.inactiveTextColor(180))
        curX += dirW + sectionGap

        // Divider 1
        RenderUtils.roundedRect(matrix, curX, y + padY, dividerW, height - padY * 2f, UIColors.textColor(35), 0.5f)
        curX += dividerW + sectionGap

        // Section 2: Speed / BPS
        LucideIcons.draw(matrix, LucideIcons.GAUGE, curX, iconY, iconSize, UIColors.secondary(), ClientRenderPipeline.GUI_RECT)
        curX += iconSize + itemGap
        semiBoldFont.drawString(matrix, bpsText, curX, textY, fontSize, UIColors.textColor())
        curX += bpsW + sectionGap

        // Divider 2
        RenderUtils.roundedRect(matrix, curX, y + padY, dividerW, height - padY * 2f, UIColors.textColor(35), 0.5f)
        curX += dividerW + sectionGap

        // Section 3: FPS
        LucideIcons.draw(matrix, LucideIcons.CPU, curX, iconY, iconSize, UIColors.primary(), ClientRenderPipeline.GUI_RECT)
        curX += iconSize + itemGap
        semiBoldFont.drawString(matrix, fpsText, curX, textY, fontSize, UIColors.textColor())

        draggable.width = totalW
        draggable.height = height
    }
}
