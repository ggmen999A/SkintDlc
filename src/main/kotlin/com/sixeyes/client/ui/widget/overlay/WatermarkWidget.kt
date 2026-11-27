package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.widget.HudSurface
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.ui.widget.Widget
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.CrispTextureIcon
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.module.modules.render.InterfaceModule
import net.minecraft.client.player.AbstractClientPlayer
import org.joml.Matrix4f

class WatermarkWidget : Widget(4f, 4f) {
    override val name: String = "Watermark"

    override fun render(matrix: Matrix4f) {
        val x = draggable.x
        val y = draggable.y

        val player = mc.player as? AbstractClientPlayer
        val clientName = getClientName()
        val clientVersion = getClientVersion()
        val subtitle = getSubtitle()

        val titleSize = scaled(9.5f)
        val versionSize = scaled(7.5f)
        val subSize = scaled(7.5f)

        val padX = scaled(6f)
        val padY = scaled(5f)

        val avatarSize = scaled(26f)
        val avatarRadius = scaled(6f)

        val iconSize = scaled(14f)
        val iconPad = scaled(3f)
        val iconBoxSize = iconSize + iconPad * 2f
        val iconGap = scaled(4.5f)

        val nameGap = scaled(5f)
        val verPadX = scaled(4.5f)
        val verPadY = scaled(2f)
        val verHeight = versionSize + verPadY * 2f

        val nameW = semiBoldFont.getWidth(clientName, titleSize)
        val verW = mediumFont.getWidth(clientVersion, versionSize) + verPadX * 2f
        val row1W = iconBoxSize + iconGap + nameW + nameGap + verW

        val rowGap = scaled(3f)
        val row2W = mediumFont.getWidth(subtitle, subSize)

        val contentW = maxOf(row1W, row2W)
        val dividerW = 1f
        val dividerGap = scaled(6f)

        val totalWidth = padX + avatarSize + dividerGap + dividerW + dividerGap + contentW + padX
        val totalHeight = maxOf(avatarSize, titleSize + rowGap + subSize) + padY * 2f
        val cardRadius = scaled(7f)

        // 1. Frosted glass card
        HudSurface.draw(matrix, x, y, totalWidth, totalHeight, cardRadius)

        // 2. Player avatar
        val avatarX = x + padX
        val avatarY = y + (totalHeight - avatarSize) * 0.5f
        RenderUtils.drawPlayerFace(matrix, player, avatarX, avatarY, avatarSize, avatarRadius, 1f)
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = avatarX,
            y = avatarY,
            width = avatarSize,
            height = avatarSize,
            color = Color4b.TRANSPARENT,
            radius = avatarRadius,
            borderWidth = 0.8f,
            borderColor = UIColors.textColor(70),
            pipeline = ClientRenderPipeline.GUI_RECT
        )

        // 3. Vertical separator
        val divX = avatarX + avatarSize + dividerGap
        val divH = totalHeight - padY * 2f
        val divY = y + (totalHeight - divH) * 0.5f
        RenderUtils.roundedRect(
            matrix = matrix,
            x = divX,
            y = divY,
            width = dividerW,
            height = divH,
            color = UIColors.textColor(55),
            radius = 0.5f,
            pipeline = ClientRenderPipeline.GUI_RECT
        )

        // 4. Content rows
        val textX = divX + dividerW + dividerGap
        val contentH = titleSize + rowGap + subSize
        val row1Y = y + (totalHeight - contentH) * 0.5f

        // Row 1: Skint badge + gradient name + version pill
        val iconBoxX = textX
        val iconBoxY = row1Y + (titleSize - iconBoxSize) * 0.5f
        RenderUtils.roundedRect(
            matrix = matrix,
            x = iconBoxX,
            y = iconBoxY,
            width = iconBoxSize,
            height = iconBoxSize,
            color = UIColors.primary(32),
            radius = scaled(4f),
            pipeline = ClientRenderPipeline.GUI_RECT
        )
        SKINT_ICON.draw(
            matrix = matrix,
            x = iconBoxX + iconPad,
            y = iconBoxY + iconPad,
            size = iconSize,
            pipeline = ClientRenderPipeline.GUI_RECT
        )

        val nameX = iconBoxX + iconBoxSize + iconGap
        semiBoldFont.drawGradientString(
            matrix = matrix,
            text = clientName,
            x = nameX,
            y = row1Y,
            size = titleSize,
            color1 = UIColors.primary(),
            color2 = UIColors.secondary(),
            offset = nameW / 4f
        )

        val verX = nameX + nameW + nameGap
        val verY = row1Y + (titleSize - verHeight) * 0.5f
        RenderUtils.roundedRect(
            matrix = matrix,
            x = verX,
            y = verY,
            width = verW,
            height = verHeight,
            color = UIColors.primary(26),
            radius = verHeight * 0.5f,
            pipeline = ClientRenderPipeline.GUI_RECT
        )
        mediumFont.drawString(
            matrix = matrix,
            text = clientVersion,
            x = verX + verPadX,
            y = verY + verPadY,
            size = versionSize,
            color = UIColors.inactiveTextColor(200)
        )

        // Row 2: Live status / Subtitle
        mediumFont.drawString(
            matrix = matrix,
            text = subtitle,
            x = textX,
            y = row1Y + titleSize + rowGap,
            size = subSize,
            color = UIColors.inactiveTextColor(190)
        )

        draggable.width = totalWidth
        draggable.height = totalHeight
    }

    private fun getSubtitle(): String {
        val server = if (mc.hasSingleplayerServer()) "Одиночная игра" else (mc.currentServer?.ip ?: "Сервер")
        val ping = mc.player?.uuid?.let { mc.connection?.getPlayerInfo(it)?.latency }?.takeIf { it >= 0 } ?: 0
        val fps = mc.fps
        return if (mc.hasSingleplayerServer()) "$server | ${fps} FPS" else "$server | ${ping}ms | ${fps} FPS"
    }

    private fun getClientVersion(): String = "v1.0.1"
    private fun getClientName(): String = InterfaceModule.clientName

    companion object {
        private val SKINT_ICON = CrispTextureIcon("textures/hud/skint_icon.png", "watermark_skint")
    }
}
