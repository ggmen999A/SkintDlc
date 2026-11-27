package com.sixeyes.client.ui.widget

import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import org.joml.Matrix4f

abstract class InformationWidget(initialX: Float, initialY: Float) : Widget(initialX, initialY) {
    open val icon: Int? = null

    override fun render(matrix: Matrix4f) {
        val x = draggable.x
        val y = draggable.y

        val valueText = " " + getValue()

        val fontSize = scaled(7.5f)
        val nameWidth = semiBoldFont.getWidth(name, fontSize)
        val valueWidth = semiBoldFont.getWidth(valueText, fontSize)

        val ic = icon
        val iconSize = if (ic != null) scaled(10f) else 0f
        val iconGap = if (ic != null) getGap() * 0.8f else 0f
        val iconOffset = if (ic != null) iconSize + iconGap else 0f

        val backgroundWidth = iconOffset + nameWidth + valueWidth + getGap() * 2f
        val backgroundHeight = maxOf(fontSize, iconSize) + getGap() * 2f
        val round = backgroundHeight * 0.3f

        val textX = x + getGap()
        val textY = y + (backgroundHeight - fontSize) * 0.5f

        HudSurface.draw(matrix, x, y, backgroundWidth, backgroundHeight, round)

        if (ic != null) {
            val iconY = y + (backgroundHeight - iconSize) * 0.5f
            LucideIcons.draw(
                matrix = matrix,
                codepoint = ic,
                x = textX,
                y = iconY,
                size = iconSize,
                color = UIColors.primary(),
                pipeline = ClientRenderPipeline.GUI_RECT
            )
        }

        semiBoldFont.drawGradientString(
            matrix, name, textX + iconOffset, textY, fontSize,
            UIColors.primary(), UIColors.secondary(), nameWidth / 4f
        )
        semiBoldFont.drawString(
            matrix, valueText, textX + iconOffset + nameWidth, textY, fontSize,
            UIColors.textColor()
        )

        draggable.width = backgroundWidth
        draggable.height = backgroundHeight
    }

    abstract fun getValue(): String
}
