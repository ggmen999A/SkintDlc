package com.sixeyes.client.ui.title

import com.sixeyes.client.gui.material.ClickGuiScreen
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.VulkanShapes
import com.sixeyes.client.util.render.font.Fonts
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.input.InputWithModifiers
import net.minecraft.network.chat.Component
import org.joml.Matrix4f
import kotlin.math.ceil
import kotlin.math.roundToInt

class SixEyesTitleButton(x: Int, y: Int, width: Int, height: Int) :
    AbstractButton(x, y, width, height, Component.literal("BUTERBROD DLC")) {

    private val hoverSpring = Spring(0.0, 0.24, 0.78)
    private val identityMatrix = Matrix4f()

    override fun onPress(input: InputWithModifiers) {
        Minecraft.getInstance().gui.setScreen(ClickGuiScreen)
    }

    override fun extractContents(guiGraphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        val font = Fonts.google_sans_bold
        val tagFont = Fonts.google_sans_semi
        val label = "BUTERBROD DLC"
        val tag = "GUI"
        val textSize = 8.4f
        val tagSize = 6.5f
        val tagW = tagFont.width(tag, tagSize) + 9f
        val iconSize = height * 0.48f
        val neededW = ceil(11f + iconSize + 6f + font.width(label, textSize) + 7f + tagW + 7f).toInt()
        if (neededW > width) {
            x -= (neededW - width)
            width = neededW
        }

        val h = hoverSpring.setTarget(if (isHovered) 1.0 else 0.0).getFloat().coerceIn(0f, 1.2f)
        val grow = 1.0f + 0.045f * h
        val w = width * grow
        val hg = height * grow
        val gx = x + (width - w) / 2.0f
        val gy = y + (height - hg) / 2.0f
        val radius = hg / 2.0f

        val palette = M3Theme.current
        val baseAlpha = (196 + h * 44).roundToInt().coerceIn(0, 255)
        val topFill = palette.surfaceContainerHigh
            .interpolateTo(palette.surfaceBright, 0.14)
            .interpolateTo(palette.primaryContainer, (0.12 + h * 0.32).coerceIn(0.0, 1.0))
            .alpha(baseAlpha)
        val botFill = palette.surfaceContainerLow
            .interpolateTo(palette.primaryContainer, (0.06 + h * 0.18).coerceIn(0.0, 1.0))
            .alpha(baseAlpha)
        val borderColor = palette.outlineVariant
            .interpolateTo(palette.primary, (0.45 + h * 0.55).coerceIn(0.0, 1.0))
            .alpha((95 + h * 115).roundToInt().coerceIn(0, 255))

        // Ambient shadow
        VulkanShapes.drawRoundedRect(
            guiGraphics,
            gx, gy + 2.0f, w, hg,
            Color4b(0, 0, 0, (78 + h * 24).roundToInt().coerceIn(0, 255)),
            radius
        )

        // Liquid glass pill surface
        VulkanShapes.drawCustom(
            guiGraphics,
            gx, gy, w, hg,
            radius, radius, radius, radius,
            topFill.argb, topFill.argb, botFill.argb, botFill.argb,
            1.0f, borderColor.argb
        )

        // Top specular rim sheen
        val sheenInset = (radius * 0.7f).coerceAtLeast(6f)
        val sheenW = w - sheenInset * 2f
        if (sheenW > 10f) {
            val sheen = Color4b(255, 255, 255, (36 + h * 36).roundToInt().coerceIn(0, 255)).argb
            val halfW = sheenW * 0.5f
            VulkanShapes.drawCustom(guiGraphics, gx + sheenInset, gy + 0.8f, halfW, 0.9f, 0f, 0f, 0f, 0f, 0, sheen, sheen, 0)
            VulkanShapes.drawCustom(guiGraphics, gx + sheenInset + halfW, gy + 0.8f, halfW, 0.9f, 0f, 0f, 0f, 0f, sheen, 0, 0, sheen)
        }

        val iconColor = palette.onSurface
            .interpolateTo(palette.primary, (0.55 + h * 0.45).coerceIn(0.0, 1.0))
            .alpha((225 + h * 30).roundToInt().coerceIn(0, 255))
        val iconX = gx + 9f + iconSize * 0.5f
        val iconY = gy + hg * 0.5f

        LucideIcons.drawIcon(
            guiGraphics,
            LucideIcons.LAYERS,
            iconX,
            iconY,
            iconSize,
            iconColor.argb
        )

        val textX = gx + 14f + iconSize
        val textY = gy + (hg - font.height(textSize)) / 2.0f - 0.8f
        val textColor = palette.onSurface.alpha((225 + h * 30).roundToInt().coerceIn(0, 255))

        // Right "GUI" micro pill
        val pillH = hg - 6f
        val pillX = gx + w - 4f - tagW
        val pillY = gy + 3f
        val pillBg = palette.primaryContainer.alpha((145 + h * 70).roundToInt().coerceIn(0, 255))
        val pillBorder = palette.primary.alpha((105 + h * 90).roundToInt().coerceIn(0, 255))
        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics, pillX, pillY, tagW, pillH,
            pillBg, pillH * 0.5f, 0.8f, pillBorder
        )

        RenderUtils.currentGraphics = guiGraphics
        try {
            font.drawString(identityMatrix, label, textX, textY, textSize, textColor)
            tagFont.drawString(
                identityMatrix, tag,
                pillX + (tagW - tagFont.width(tag, tagSize)) * 0.5f,
                pillY + (pillH - tagFont.height(tagSize)) * 0.5f - 0.8f,
                tagSize,
                palette.onPrimaryContainer.alpha(245)
            )
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    override fun updateWidgetNarration(output: NarrationElementOutput) {
        defaultButtonNarrationText(output)
    }
}
