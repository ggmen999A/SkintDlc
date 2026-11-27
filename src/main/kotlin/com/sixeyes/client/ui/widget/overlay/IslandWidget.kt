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
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * IslandWidget: iOS-style Dynamic Island HUD pill at the top of the screen.
 *
 * Smoothly expands to announce module toggles, totem pops, combat alerts,
 * and collapses into a compact status pill showing clock, ping and FPS.
 */
class IslandWidget : Widget(240f, 6f) {
    override val name: String = "Dynamic Island"

    private var currentWidth = 88f
    private var currentHeight = 17f

    companion object {
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

        var alertTitle: String = ""
            private set
        var alertSubtitle: String = ""
            private set
        var alertIcon: Int = LucideIcons.SPARKLES
            private set
        var alertColor: Color4b = Color4b(120, 210, 255, 255)
            private set
        var alertExpireMs: Long = 0L
            private set

        init {
            triggerAlert("SixEyes Visuals", "Dynamic Island Active", LucideIcons.SPARKLES, durationMs = 4500L)
        }

        fun triggerAlert(
            title: String,
            subtitle: String,
            icon: Int = LucideIcons.SPARKLES,
            color: Color4b = Color4b(120, 210, 255, 255),
            durationMs: Long = 2600L
        ) {
            alertTitle = title
            alertSubtitle = subtitle
            alertIcon = icon
            alertColor = color
            alertExpireMs = System.currentTimeMillis() + durationMs
        }

        fun triggerTotemPop(targetName: String, popCount: Int) {
            triggerAlert(
                title = "$targetName popped!",
                subtitle = "Totem count: #$popCount",
                icon = LucideIcons.SHIELD,
                color = Color4b(255, 205, 60, 255),
                durationMs = 2800L
            )
        }

        fun triggerLowHp() {
            triggerAlert(
                title = "WARNING: Low HP!",
                subtitle = "Health below 30%",
                icon = LucideIcons.HEART_FILL,
                color = Color4b(255, 75, 75, 255),
                durationMs = 2500L
            )
        }
    }

    override fun render(matrix: Matrix4f) {
        val now = System.currentTimeMillis()
        val isRealAlert = now < alertExpireMs && alertTitle.isNotEmpty()
        val isDummy = HudEditorScreen.isDummyActive && !isRealAlert
        val isAlertActive = isRealAlert || isDummy

        val displayTitle = if (isRealAlert) alertTitle else "Totem Pop #2"
        val displaySubtitle = if (isRealAlert) alertSubtitle else "Opponent at 6.0 HP"
        val displayIcon = if (isRealAlert) alertIcon else LucideIcons.SHIELD
        val displayColor = if (isRealAlert) alertColor else Color4b(255, 215, 60, 255)

        val desiredW = if (isAlertActive) scaled(156f) else scaled(88f)
        val desiredH = if (isAlertActive) scaled(24f) else scaled(17f)

        currentWidth += (desiredW - currentWidth) * 0.22f
        currentHeight += (desiredH - currentHeight) * 0.22f

        val winW = mc.window.guiScaledWidth.toFloat()
        val x = draggable.x.coerceIn(0f, winW - currentWidth)
        val y = draggable.y

        val radius = currentHeight * 0.5f
        val alpha = 255

        // 1. Frosted Liquid Glass Surface
        HudSurface.draw(matrix, x, y, currentWidth, currentHeight, radius, alpha)

        // 2. Content rendering
        val padX = scaled(7f)
        val centerY = y + currentHeight * 0.5f

        if (isAlertActive && (currentWidth - scaled(110f)) > 0f) {
            // Expanded alert state
            val iconSize = scaled(10f)
            LucideIcons.draw(
                matrix = matrix,
                codepoint = displayIcon,
                x = x + padX,
                y = centerY - iconSize * 0.5f,
                size = iconSize,
                color = displayColor,
                pipeline = ClientRenderPipeline.GUI_RECT
            )

            val textX = x + padX + iconSize + scaled(4.5f)
            val titleSize = scaled(6.8f)
            val subSize = scaled(5.6f)

            semiBoldFont.drawString(
                matrix,
                displayTitle,
                textX,
                centerY - titleSize - scaled(0.5f),
                titleSize,
                UIColors.textColor(alpha)
            )

            mediumFont.drawString(
                matrix,
                displaySubtitle,
                textX,
                centerY + scaled(1f),
                subSize,
                UIColors.inactiveTextColor(alpha)
            )
        } else {
            // Compact idle pill: [Dot] Time • FPS
            val dotRadius = scaled(2.2f)
            val dotX = x + padX
            val dotY = centerY - dotRadius

            RenderUtils.roundedRect(
                matrix = matrix,
                x = dotX,
                y = dotY,
                width = dotRadius * 2f,
                height = dotRadius * 2f,
                color = UIColors.activeAccent(alpha),
                radius = dotRadius,
                pipeline = ClientRenderPipeline.GUI_RECT
            )

            val timeStr = LocalTime.now().format(TIME_FORMAT)
            val fpsStr = "${mc.fps}fps"
            val textStr = "$timeStr • $fpsStr"
            val fontSize = scaled(6.2f)

            val textX = dotX + dotRadius * 2f + scaled(4.5f)
            mediumFont.drawString(
                matrix,
                textStr,
                textX,
                centerY - fontSize * 0.5f,
                fontSize,
                UIColors.textColor(alpha)
            )
        }

        draggable.width = currentWidth
        draggable.height = currentHeight
    }
}
