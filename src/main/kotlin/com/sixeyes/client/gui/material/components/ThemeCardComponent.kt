package com.sixeyes.client.gui.material.components

import com.sixeyes.client.gui.material.AnimFloat
import com.sixeyes.client.gui.material.M3Palette
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.ClickGuiModule
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f

class ThemeCardComponent(val theme: M3Palette) : GuiComponent {
    override var x: Float = 0f
    override var y: Float = 0f
    override var width: Float = 0f
    override var height: Float = 34f

    private val hoverAnim = AnimFloat(0f, 0f, 16f)
    private val selectAnim = AnimFloat(
        if (M3Theme.current.name.equals(theme.name, ignoreCase = true)) 1f else 0f,
        if (M3Theme.current.name.equals(theme.name, ignoreCase = true)) 1f else 0f,
        16f
    )

    fun render(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        mouseX: Int,
        mouseY: Int,
        dt: Float
    ): Float {
        this.x = x
        this.y = y
        this.width = width
        this.height = 34f

        val isSelected = M3Theme.current.name.equals(theme.name, ignoreCase = true)
        val hovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), x, y, width, height)

        val hProg = hoverAnim.update(if (hovered) 1f else 0f, dt)
        val sProg = selectAnim.update(if (isSelected) 1f else 0f, dt)

        val palette = M3Theme.current

        // Card background
        val baseBg = palette.surfaceContainer
        val targetBg = if (isSelected) palette.primaryContainer.with(a = 180) else palette.surfaceContainerHigh
        val cardBg = baseBg.interpolateTo(targetBg, maxOf(hProg * 0.6, sProg * 0.9))

        // Outline when selected or hovered
        val borderWidth = 1.0f + 0.5f * sProg
        val borderColor = if (isSelected) {
            theme.primary.with(a = (160 + 95 * sProg).toInt().coerceIn(0, 255))
        } else if (hovered) {
            palette.outlineVariant
        } else {
            Color4b.TRANSPARENT
        }

        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            color = cardBg,
            radius = 7f,
            borderWidth = if (borderColor.a > 0) borderWidth else 0f,
            borderColor = borderColor,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // Theme name
        val nameCol = if (isSelected) palette.primary else palette.onSurface
        Fonts.google_sans_medium.drawString(
            matrix = matrix,
            text = theme.name,
            x = x + 8f,
            y = y + 7f,
            size = 9.5f,
            color = nameCol,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // 4 color swatches previewing this theme
        val swatches = arrayOf(theme.primary, theme.secondary, theme.tertiary, theme.primaryContainer)
        val circleD = 7f
        val circleGap = 3.5f
        val circlesStartX = x + 8f
        val circlesY = y + 20.5f

        for (i in swatches.indices) {
            val cx = circlesStartX + i * (circleD + circleGap)
            RenderUtils.roundedRect(
                matrix = matrix,
                x = cx,
                y = circlesY,
                width = circleD,
                height = circleD,
                color = swatches[i],
                radius = circleD * 0.5f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        // Active indicator on right side
        if (sProg > 0.05f) {
            val badgeW = 28f
            val badgeH = 15f
            val badgeX = x + width - badgeW - 6f
            val badgeY = y + (height - badgeH) * 0.5f
            val badgeBg = theme.primary.with(a = (230 * sProg).toInt().coerceIn(0, 255))
            val badgeTextCol = theme.onPrimary.with(a = (255 * sProg).toInt().coerceIn(0, 255))

            RenderUtils.roundedRect(
                matrix = matrix,
                x = badgeX,
                y = badgeY,
                width = badgeW,
                height = badgeH,
                color = badgeBg,
                radius = 4f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )

            Fonts.google_sans_medium.drawCenteredString(
                matrix = matrix,
                text = "USE",
                centerX = badgeX + badgeW * 0.5f,
                y = badgeY + 2.5f,
                size = 8.5f,
                color = badgeTextCol,
                shadow = false,
                pipeline = ClientRenderPipeline.WINDOW_TEXT
            )
        }

        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 0 && isHovered(mouseX, mouseY, x, y, width, height)) {
            M3Theme.setTheme(theme.name)
            if (ClickGuiModule.sounds) {
                try {
                    Minecraft.getInstance().soundManager.play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15f)
                    )
                } catch (e: Exception) {}
            }
            return true
        }
        return false
    }

    private fun isHovered(mx: Double, my: Double, x: Float, y: Float, w: Float, h: Float): Boolean =
        mx >= x && mx <= x + w && my >= y && my <= y + h
}
