package com.sixeyes.client.ui.screens

import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.VulkanShapes
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.mixin.LevelLoadingScreenAccessor
import com.sixeyes.module.modules.render.ScreensModule
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.MultiLineTextWidget
import net.minecraft.client.gui.components.StringWidget
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.DisconnectedScreen
import net.minecraft.client.gui.screens.GenericMessageScreen
import net.minecraft.client.gui.screens.LevelLoadingScreen
import net.minecraft.client.gui.screens.ProgressScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.joml.Matrix4f
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Status screens redesign:
 * - `ConnectScreen`: frosted blurred panorama + dual-ring orbital spinner, elapsed timer, comet bar
 * - `DisconnectedScreen`: glass danger card strictly behind reason text (`MultiLineTextWidget`)
 * - `LevelLoadingScreen`: portal/panorama backdrop + dynamic dimension title + shimmer bar
 * - `GenericMessageScreen` / `ProgressScreen`: centered frosted card framing status text
 */
object StatusDesign {

    private val identityMatrix = Matrix4f()

    private var messageX = 0f
    private var messageY = 0f
    private var messageW = 0f
    private var messageH = 0f
    private var hasMessageRect = false

    private var titleY = 0f
    private var hasTitleY = false

    private var connectStartTime = 0f
    private var connectActiveSession = false

    fun isActive(): Boolean = ScreensModule.isEnabled() && ScreensModule.statusScreens

    // ------------------------------------------------------------------ //
    // Disconnected screen
    // ------------------------------------------------------------------ //

    fun layoutDisconnect(screen: DisconnectedScreen) {
        if (!isActive()) return

        GlassWidgets.clearButtons()
        GlassWidgets.registerScreenButtons(
            screen,
            icons = mapOf(
                "gui.toMenu" to LucideIcons.GLOBE,
                "gui.toTitle" to LucideIcons.POWER,
                "gui.back" to LucideIcons.GLOBE,
                "gui.report_to_server" to LucideIcons.SHIELD_ALERT,
                "gui.open_report_dir" to LucideIcons.FOLDER
            ),
            primaryKeys = setOf("gui.toMenu", "gui.back", "gui.toTitle"),
            dangerKeys = setOf("gui.report_to_server"),
            defaultIcon = LucideIcons.SETTINGS,
            centerContent = true
        )

        hasMessageRect = false
        hasTitleY = false
        for (child in screen.children()) {
            if (child is StringWidget) {
                // Keep vanilla "Disconnected" title coordinates, hide raw text so our danger header renders cleanly
                titleY = child.y.toFloat()
                hasTitleY = true
                child.visible = false
                child.active = false
                child.setPosition(-9999, -9999)
            } else if (child is MultiLineTextWidget && !hasMessageRect) {
                messageX = child.x.toFloat()
                messageY = child.y.toFloat()
                messageW = child.width.toFloat()
                messageH = child.height.toFloat()
                hasMessageRect = true
            } else if (child is AbstractWidget && child !is AbstractButton && !hasMessageRect) {
                messageX = child.x.toFloat()
                messageY = child.y.toFloat()
                messageW = child.width.toFloat()
                messageH = child.height.toFloat()
                hasMessageRect = true
            }
        }
    }

    /**
     * Renders the danger glass card strictly at `extractBackground` TAIL so
     * disconnect reason text and buttons draw cleanly on top of the card.
     */
    fun renderDisconnectBackground(guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        if (!isActive()) return
        GlassWidgets.beginScreen(DisconnectedScreen::class.java.name)

        RenderUtils.currentGraphics = guiGraphics
        try {
            val p = GlassWidgets.presence()
            val palette = M3Theme.current

            val headerSpace = 42f
            val sidePad = 20f
            val botPad = 14f

            val cardW: Float
            val cardX: Float
            val cardY: Float
            val cardH: Float
            if (hasMessageRect && messageW > 0f) {
                cardW = (messageW + sidePad * 2f).coerceIn(280f, (width - 24f).coerceAtLeast(240f))
                cardX = (width - cardW) * 0.5f
                cardY = (messageY - headerSpace).coerceAtLeast(14f)
                cardH = (messageH + headerSpace + botPad).coerceAtLeast(108f)
            } else {
                cardW = 360f.coerceAtMost(width - 24f)
                cardH = 148f
                cardX = (width - cardW) * 0.5f
                cardY = (if (hasTitleY) titleY - 12f else height * 0.5f - 90f).coerceAtLeast(14f)
            }

            // Frosted danger-tinted glass card behind MultiLineTextWidget
            GlassWidgets.drawCard(
                guiGraphics,
                cardX, cardY, cardW, cardH,
                radius = 16f,
                accentTint = 0.08f,
                glowColor = palette.error
            )

            // Header row inside card: alert icon badge + title + right badge + divider
            val iconSize = 20f
            val iconX = cardX + 14f
            val iconY = cardY + 11f
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, iconX, iconY, iconSize, iconSize,
                palette.error.alpha((56 * p).roundToInt().coerceIn(0, 255)),
                7f, 0.9f,
                palette.error.alpha((165 * p).roundToInt().coerceIn(0, 255))
            )
            LucideIcons.drawIcon(
                guiGraphics, LucideIcons.SHIELD_ALERT,
                iconX + iconSize * 0.5f, iconY + iconSize * 0.5f,
                10.5f,
                palette.error.interpolateTo(Color4b(255, 220, 225), 0.35)
                    .alpha((245 * p).roundToInt().coerceIn(0, 255)).argb
            )

            val bold = Fonts.google_sans_bold
            bold.drawString(
                identityMatrix, "CONNECTION LOST",
                iconX + iconSize + 8f, iconY + 3f, 10.5f,
                palette.onSurface.alpha((248 * p).roundToInt().coerceIn(0, 255))
            )

            val tagFont = Fonts.google_sans_semi
            val tagText = "DISCONNECTED"
            val tagW = tagFont.width(tagText, 6.8f) + 12f
            val tagX = cardX + cardW - 14f - tagW
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, tagX, iconY + 2f, tagW, 15f,
                palette.error.alpha((42 * p).roundToInt().coerceIn(0, 255)),
                7.5f, 0.8f,
                palette.error.alpha((125 * p).roundToInt().coerceIn(0, 255))
            )
            tagFont.drawString(
                identityMatrix, tagText,
                tagX + 6f, iconY + 5f, 6.8f,
                palette.error.interpolateTo(Color4b(255, 210, 215), 0.45)
                    .alpha((235 * p).roundToInt().coerceIn(0, 255))
            )

            // Fading danger gradient divider below header
            val lineY = cardY + 36f
            val cLeft = palette.error.alpha((155 * p).roundToInt().coerceIn(0, 255)).argb
            val cZero = palette.error.alpha(0).argb
            VulkanShapes.drawCustom(
                guiGraphics, cardX + 14f, lineY, cardW - 28f, 1.0f,
                0f, 0f, 0f, 0f, cLeft, cZero, cZero, cLeft
            )
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    // ------------------------------------------------------------------ //
    // Connect screen
    // ------------------------------------------------------------------ //

    fun resetConnectSession() {
        connectActiveSession = false
    }

    fun renderConnectCard(
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int,
        status: Component
    ) {
        if (!isActive()) return
        GlassWidgets.beginScreen(ConnectScreen::class.java.name)

        if (!connectActiveSession) {
            connectStartTime = GlassWidgets.time()
            connectActiveSession = true
        }
        val elapsedSec = (GlassWidgets.time() - connectStartTime).coerceAtLeast(0f)

        RenderUtils.currentGraphics = guiGraphics
        try {
            val p = GlassWidgets.presence()
            val palette = M3Theme.current

            val cardW = 316f.coerceAtMost(width - 28f)
            val cardH = 128f
            val cardX = (width - cardW) * 0.5f
            val cardY = (height * 0.5f - 98f).coerceAtLeast(18f)

            GlassWidgets.drawCard(guiGraphics, cardX, cardY, cardW, cardH, radius = 16f, accentTint = 0.07f)

            // Top row: brand badge left + elapsed timer pill right
            val pillFont = Fonts.google_sans_semi
            val brand = "BUTERBROD DLC"
            val brandH = 14f
            val brandW = pillFont.width(brand, 6.8f) + 12f
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, cardX + 14f, cardY + 12f, brandW, brandH,
                palette.primaryContainer.alpha((150 * p).roundToInt().coerceIn(0, 255)),
                brandH * 0.5f, 0.8f,
                palette.primary.alpha((125 * p).roundToInt().coerceIn(0, 255))
            )
            pillFont.drawString(
                identityMatrix, brand,
                cardX + 20f, cardY + 14.5f, 6.8f,
                palette.onPrimaryContainer.alpha((240 * p).roundToInt().coerceIn(0, 255))
            )

            val timerText = String.format(java.util.Locale.US, "%.1fs", elapsedSec)
            val timerW = pillFont.width(timerText, 7.2f) + 12f
            val timerX = cardX + cardW - 14f - timerW
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, timerX, cardY + 12f, timerW, brandH,
                palette.surfaceContainerHighest.alpha((165 * p).roundToInt().coerceIn(0, 255)),
                brandH * 0.5f, 0.8f,
                palette.outlineVariant.alpha((95 * p).roundToInt().coerceIn(0, 255))
            )
            pillFont.drawString(
                identityMatrix, timerText,
                timerX + 6f, cardY + 14.3f, 7.2f,
                palette.onSurfaceVariant.alpha((230 * p).roundToInt().coerceIn(0, 255))
            )

            // Center spinner + title
            val cx = cardX + cardW * 0.5f
            GlassWidgets.drawSpinner(guiGraphics, cx, cardY + 46f, 15f, p)

            val fontBold = Fonts.google_sans_bold
            val title = "CONNECTING"
            val titleSize = 11.5f
            val titleW = fontBold.width(title, titleSize)
            fontBold.drawString(
                identityMatrix, title,
                cx - titleW * 0.5f, cardY + 70f, titleSize,
                palette.onSurface.alpha((248 * p).roundToInt().coerceIn(0, 255))
            )

            // Indeterminate comet progress bar
            val barPad = 24f
            GlassWidgets.drawProgressBar(
                guiGraphics,
                cardX + barPad, cardY + 89f, cardW - barPad * 2f, 4.5f,
                progress = null, alpha = p
            )

            // Status caption pill cleanly beneath card
            val statusText = status.string.ifBlank { "Establishing connection..." }
            GlassWidgets.drawPill(guiGraphics, statusText, cx, cardY + 101f, p, accent = true)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    // ------------------------------------------------------------------ //
    // Level loading screen
    // ------------------------------------------------------------------ //

    fun renderLevelLoadingScreen(
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int,
        screen: LevelLoadingScreen
    ) {
        if (!isActive()) return
        GlassWidgets.beginScreen(screen.javaClass.name)

        val accessor = screen as? LevelLoadingScreenAccessor
        val progress = accessor?.smoothedProgress?.coerceIn(0f, 1f) ?: 0.5f
        val reason = accessor?.reason ?: LevelLoadingScreen.Reason.OTHER
        val tracker = accessor?.loadTracker

        val (heading, subtitle, glowColor) = when (reason) {
            LevelLoadingScreen.Reason.NETHER_PORTAL -> Triple(
                "ENTERING THE NETHER",
                "Crossing dimensional rift...",
                Color4b(235, 95, 70)
            )
            LevelLoadingScreen.Reason.END_PORTAL -> Triple(
                "ENTERING THE END",
                "Warping into void expanse...",
                M3Theme.current.tertiary
            )
            LevelLoadingScreen.Reason.OTHER -> Triple(
                "LOADING WORLD",
                if (tracker?.hasProgress() == true) "Generating & lighting terrain..." else "Preparing dimension...",
                M3Theme.current.primary
            )
        }

        // For portals keep native animation bright behind card; add mild framing scrim only
        if (reason != LevelLoadingScreen.Reason.OTHER) {
            GlassWidgets.drawBackdrop(
                guiGraphics, width, height,
                dangerTint = reason == LevelLoadingScreen.Reason.NETHER_PORTAL,
                scrimAlpha = 56
            )
        }

        RenderUtils.currentGraphics = guiGraphics
        try {
            val p = GlassWidgets.presence()
            val palette = M3Theme.current

            val cardW = 348f.coerceAtMost(width - 28f)
            val cardH = 114f
            val cardX = (width - cardW) * 0.5f
            val cardY = (height - cardH) * 0.5f

            GlassWidgets.drawCard(
                guiGraphics, cardX, cardY, cardW, cardH,
                radius = 16f, accentTint = 0.07f, glowColor = glowColor
            )

            // Top badge row
            val pillFont = Fonts.google_sans_semi
            val brand = "BUTERBROD DLC"
            val brandW = pillFont.width(brand, 6.8f) + 12f
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, cardX + 16f, cardY + 13f, brandW, 14f,
                palette.primaryContainer.alpha((150 * p).roundToInt().coerceIn(0, 255)),
                7f, 0.8f,
                palette.primary.alpha((125 * p).roundToInt().coerceIn(0, 255))
            )
            pillFont.drawString(
                identityMatrix, brand,
                cardX + 22f, cardY + 15.5f, 6.8f,
                palette.onPrimaryContainer.alpha((240 * p).roundToInt().coerceIn(0, 255))
            )

            // Percentage pill on top-right
            val pctText = "${(progress * 100f).roundToInt()}%"
            val pctW = pillFont.width(pctText, 7.6f) + 12f
            val pctX = cardX + cardW - 16f - pctW
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, pctX, cardY + 13f, pctW, 14f,
                palette.surfaceContainerHighest.alpha((180 * p).roundToInt().coerceIn(0, 255)),
                7f, 0.8f,
                glowColor.alpha((145 * p).roundToInt().coerceIn(0, 255))
            )
            pillFont.drawString(
                identityMatrix, pctText,
                pctX + 6f, cardY + 15.1f, 7.6f,
                palette.onSurface.alpha((245 * p).roundToInt().coerceIn(0, 255))
            )

            // Centered title + mini orbital spinner beside heading
            val fontBold = Fonts.google_sans_bold
            val titleSize = 11.5f
            val titleW = fontBold.width(heading, titleSize)
            val titleX = cardX + (cardW - titleW) * 0.5f + 8f
            GlassWidgets.drawSpinner(
                guiGraphics, titleX - 14f, cardY + 42f, 6.8f, p,
                danger = reason == LevelLoadingScreen.Reason.NETHER_PORTAL
            )
            fontBold.drawString(
                identityMatrix, heading,
                titleX, cardY + 37f, titleSize,
                palette.onSurface.alpha((250 * p).roundToInt().coerceIn(0, 255))
            )

            // Luminous gradient progress bar
            val barPad = 20f
            val barX = cardX + barPad
            val barW = cardW - barPad * 2f
            val barY = cardY + 66f
            GlassWidgets.drawProgressBar(guiGraphics, barX, barY, barW, 6.0f, progress = progress, alpha = p)

            // Pulsing tip dot
            val breathe = 0.82f + 0.18f * sin(GlassWidgets.time() * 3.2f)
            val dotX = (barX + barW * progress - 3.5f).coerceIn(barX, barX + barW - 7f)
            VulkanShapes.drawRoundedRect(
                guiGraphics, dotX, barY - 1.2f, 8.4f, 8.4f,
                glowColor.alpha((220 * breathe * p).roundToInt().coerceIn(0, 255)),
                4.2f
            )

            // Bottom subtitle
            val subFont = Fonts.google_sans_regular
            val subW = subFont.width(subtitle, 8.2f)
            subFont.drawString(
                identityMatrix, subtitle,
                cardX + (cardW - subW) * 0.5f, barY + 15f, 8.2f,
                palette.onSurfaceVariant.alpha((215 * p).roundToInt().coerceIn(0, 255))
            )
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    // ------------------------------------------------------------------ //
    // Generic message / progress transition screens
    // ------------------------------------------------------------------ //

    fun isTransitionScreen(screen: Screen): Boolean =
        isActive() && (screen is GenericMessageScreen || screen is ProgressScreen)

    fun renderTransitionBackground(screen: Screen, guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        if (!isTransitionScreen(screen)) return
        GlassWidgets.beginScreen(screen.javaClass.name)

        val cardW = 320f.coerceAtMost(width - 28f)
        val cardH = 86f
        val cardX = (width - cardW) * 0.5f
        val cardY = (height * 0.5f - cardH * 0.5f).coerceAtLeast(24f)

        GlassWidgets.drawCard(guiGraphics, cardX, cardY, cardW, cardH, radius = 15f, accentTint = 0.06f)
        GlassWidgets.drawSpinner(guiGraphics, cardX + cardW * 0.5f, cardY - 16f, 9f, GlassWidgets.presence())
    }
}
