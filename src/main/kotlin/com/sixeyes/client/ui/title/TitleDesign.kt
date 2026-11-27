package com.sixeyes.client.ui.title

import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.VulkanShapes
import com.sixeyes.client.util.render.font.Font
import com.sixeyes.client.util.render.font.Fonts
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.PlayerFaceExtractor
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f
import java.util.WeakHashMap
import kotlin.math.roundToInt
import kotlin.math.sin

object TitleDesign {
    private val MARK = DropletLogo("title")
    private val entranceSpring = Spring(0.0, 0.36, 0.85)
    private val closeHoverSpring = Spring(0.0, 0.25, 0.8)
    private val reopenHoverSpring = Spring(0.0, 0.25, 0.8)
    private val cardPresenceSpring = Spring(1.0, 0.42, 0.84)
    private val userCardHoverSpring = Spring(0.0, 0.25, 0.8)

    private val identityMatrix = Matrix4f()

    var laidOut: Boolean = false
        private set

    var columnX: Int = 0
        private set
    var columnW: Int = 0
        private set
    var headerY: Int = 0
        private set

    private var panelX: Float = 0f
    private var panelY: Float = 0f
    private var panelW: Float = 0f
    private var panelH: Float = 0f
    private var dividerY: Float = 0f

    private var fade: Float = 1.0f
    private var closeX: Float = 0f
    private var closeY: Float = 0f
    private var closeSize: Float = 14f
    private var reopenX: Float = 0f
    private var reopenY: Float = 0f
    private var reopenW: Float = 0f
    private var reopenH: Float = 0f
    private var cardVisible: Boolean = true

    private var currentScreen: TitleScreen? = null
    private var lastAnimatedScreen: TitleScreen? = null
    private var lastSplash: String? = null
    private var playerCardX: Float = 0f
    private var playerCardY: Float = 0f
    private var playerCardW: Float = 0f
    private var playerCardH: Float = 0f

    class ButtonStyle(
        val icon: Int,
        val isLeftAligned: Boolean = true,
        val isIconOnly: Boolean = false,
        val isPrimary: Boolean = false,
        val isQuit: Boolean = false
    )

    private val buttonStyles = WeakHashMap<AbstractWidget, ButtonStyle>()
    private val buttonHovers = WeakHashMap<AbstractWidget, Spring>()

    private val whatsNewLines = listOf(
        "Fixed GrimAC InventoryMove bypass",
        "Liquid Glass Screens & Main Menu",
        "Ultra-smooth spring animations & physics",
        "Full Minecraft 26.3 compatibility"
    )

    fun isActive(): Boolean = true

    fun isTitleWidget(widget: AbstractWidget): Boolean = buttonStyles.containsKey(widget)

    fun setFade(value: Float) {
        fade = value
    }

    private fun margin(width: Int): Int {
        return (width * 0.048f).roundToInt().coerceIn(14, 42)
    }

    fun layout(screen: TitleScreen, width: Int, height: Int) {
        currentScreen = screen
        if (screen !== lastAnimatedScreen) {
            lastAnimatedScreen = screen
            entranceSpring.snap(0.0)
            entranceSpring.setTarget(1.0)
        }
        com.sixeyes.client.util.other.IASCompat.suppress()

        laidOut = false
        buttonStyles.clear()
        buttonHovers.clear()

        var single: AbstractWidget? = null
        var reset: AbstractWidget? = null
        var multi: AbstractWidget? = null
        var realms: AbstractWidget? = null
        var mods: AbstractWidget? = null
        var options: AbstractWidget? = null
        var quit: AbstractWidget? = null
        var language: AbstractWidget? = null
        var accessibility: AbstractWidget? = null

        for (child in screen.children()) {
            if (child is AbstractWidget) {
                val key = getWidgetKey(child)
                val className = child.javaClass.simpleName.lowercase()
                val msg = child.message.string.lowercase()

                if (key == "title.credits" ||
                    child.message.string.contains("Mojang", ignoreCase = true) ||
                    className.contains("friend") ||
                    key.contains("friend") ||
                    msg.contains("friend") ||
                    msg.contains("друзь")
                ) {
                    child.visible = false
                    child.active = false
                    child.setPosition(-9999, -9999)
                    continue
                }

                when (key) {
                    "menu.singleplayer", "menu.playdemo" -> single = child
                    "menu.resetdemo" -> reset = child
                    "menu.multiplayer" -> multi = child
                    "menu.online" -> realms = child
                    "modmenu.title" -> mods = child
                    "menu.options" -> options = child
                    "menu.quit" -> quit = child
                    "options.language" -> language = child
                    "options.accessibility", "accessibility.onboarding.accessibility.button" -> accessibility = child
                }
            }
        }

        if (single == null || options == null || quit == null) {
            return
        }

        val outerMargin = margin(width)
        val padX = 12
        val padTop = 12
        val padBottom = 12

        columnW = (width * 0.255f).coerceIn(168.0f, 212.0f).roundToInt()
        val buttonH = if (height >= 300) 22 else 19
        val gap = if (height >= 300) 5 else 4
        val dividerGap = if (height >= 300) 10 else 8

        val primary = mutableListOf<AbstractWidget>()
        val icons = mutableListOf<Int>()
        val isMainCta = mutableListOf<Boolean>()

        single.let {
            primary.add(it)
            icons.add(if (getWidgetKey(it) == "menu.playdemo") LucideIcons.PLAY_DEMO else LucideIcons.GAMEPAD)
            isMainCta.add(false)
        }
        reset?.let {
            primary.add(it)
            icons.add(LucideIcons.REFRESH)
            isMainCta.add(false)
        }
        multi?.let {
            primary.add(it)
            icons.add(LucideIcons.GLOBE)
            isMainCta.add(true)
        }
        realms?.let {
            primary.add(it)
            icons.add(LucideIcons.CROWN)
            isMainCta.add(false)
        }
        mods?.let {
            primary.add(it)
            icons.add(LucideIcons.PUZZLE)
            isMainCta.add(false)
        }

        val headerH = 56
        val headerGap = 12
        val contentH = headerH + headerGap + primary.size * (buttonH + gap) - gap + dividerGap + buttonH
        val top = maxOf(20, ((height - contentH - 12) * 0.5f).roundToInt())

        panelX = outerMargin.toFloat()
        panelY = (top - padTop).toFloat()
        panelW = (columnW + padX * 2).toFloat()
        panelH = (contentH + padTop + padBottom).toFloat()

        columnX = outerMargin + padX
        headerY = top
        var y = top + headerH + headerGap

        for (i in primary.indices) {
            val widget = primary[i]
            widget.setPosition(columnX, y)
            widget.width = columnW
            widget.height = buttonH
            buttonStyles[widget] = ButtonStyle(
                icon = icons[i],
                isLeftAligned = true,
                isPrimary = isMainCta[i]
            )
            y += buttonH + gap
        }

        // Divider between main navigation and utility row
        dividerY = y - gap + dividerGap * 0.5f
        y = y - gap + dividerGap

        var squares = 1
        if (language != null) squares++
        if (accessibility != null) squares++

        val optionsW = columnW - squares * (buttonH + gap)
        options.setPosition(columnX, y)
        options.width = optionsW
        options.height = buttonH
        buttonStyles[options] = ButtonStyle(icon = LucideIcons.SETTINGS, isLeftAligned = true)

        var x = columnX + optionsW + gap
        if (language != null) {
            language.setPosition(x, y)
            language.width = buttonH
            language.height = buttonH
            buttonStyles[language] = ButtonStyle(icon = LucideIcons.LANGUAGES, isLeftAligned = false, isIconOnly = true)
            x += buttonH + gap
        }

        if (accessibility != null) {
            accessibility.setPosition(x, y)
            accessibility.width = buttonH
            accessibility.height = buttonH
            buttonStyles[accessibility] = ButtonStyle(icon = LucideIcons.ACCESSIBILITY, isLeftAligned = false, isIconOnly = true)
            x += buttonH + gap
        }

        quit.setPosition(x, y)
        quit.width = buttonH
        quit.height = buttonH
        buttonStyles[quit] = ButtonStyle(icon = LucideIcons.POWER, isLeftAligned = false, isIconOnly = true, isQuit = true)
        quit.setTooltip(Tooltip.create(quit.message))

        val handled = setOf(single, reset, multi, realms, mods, options, quit, language, accessibility)
        for (child in screen.children()) {
            if (child is AbstractWidget && !handled.contains(child) && child !is SixEyesTitleButton) {
                child.visible = false
                child.active = false
                child.setPosition(-9999, -9999)
            }
        }

        laidOut = true
        suppressStrayWidgets()
    }

    private fun suppressStrayWidgets() {
        val screen = currentScreen ?: return
        for (child in ArrayList(screen.children())) {
            if (child is AbstractWidget && !buttonStyles.containsKey(child) && child !is SixEyesTitleButton) {
                child.visible = false
                child.active = false
                child.setPosition(-9999, -9999)
            }
        }
    }

    private fun getWidgetKey(widget: AbstractWidget): String {
        val contents = widget.message.contents
        if (contents is TranslatableContents) {
            return contents.key
        }
        val text = widget.message.string.lowercase()
        return when {
            text.contains("single") || text.contains("одиноч") -> "menu.singleplayer"
            text.contains("multi") || text.contains("сетев") -> "menu.multiplayer"
            text.contains("realm") -> "menu.online"
            text.contains("mod") || text.contains("мод") -> "modmenu.title"
            text.contains("option") || text.contains("настрой") -> "menu.options"
            text.contains("quit") || text.contains("выйти") -> "menu.quit"
            else -> text
        }
    }

    private fun uiAlpha(): Float {
        val e = entranceSpring.setTarget(1.0).getFloat().coerceIn(0f, 1f)
        return (fade * e).coerceIn(0f, 1f)
    }

    fun renderBackdrop(guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        if (!laidOut) return

        val alpha = uiAlpha()
        val palette = M3Theme.current
        RenderUtils.currentGraphics = guiGraphics
        try {
            // Soft directional scrim behind left sidebar so bright panorama scenes stay high-contrast
            val leftScrim = palette.surfaceDim.alpha((118 * alpha).roundToInt().coerceIn(0, 255)).argb
            VulkanShapes.drawCustom(
                guiGraphics,
                0f, 0f, width * 0.56f, height.toFloat(),
                0f, 0f, 0f, 0f,
                leftScrim, 0, 0, leftScrim
            )

            // Bottom framing vignette
            val bottomScrim = palette.surfaceContainerLowest.alpha((88 * alpha).roundToInt().coerceIn(0, 255)).argb
            VulkanShapes.drawCustom(
                guiGraphics,
                0f, height * 0.72f, width.toFloat(), height * 0.28f,
                0f, 0f, 0f, 0f,
                0, 0, bottomScrim, bottomScrim
            )

            // Dual breathing atmospheric glows synced to M3Theme
            val breathe = 0.5f + 0.5f * sin(Theme.time() * 0.65f)
            val leftGlowW = width * (0.36f + 0.05f * breathe)
            val leftGlowA = ((14f + 8f * breathe) * alpha).roundToInt().coerceIn(0, 255)
            val leftGlow = palette.primary.alpha(leftGlowA).argb
            VulkanShapes.drawCustom(
                guiGraphics,
                0f, 0f, leftGlowW, height.toFloat(),
                0f, 0f, 0f, 0f,
                leftGlow, 0, 0, leftGlow
            )

            val rightGlowA = ((8f + 5f * (1f - breathe)) * alpha).roundToInt().coerceIn(0, 255)
            val rightGlow = palette.tertiary.alpha(rightGlowA).argb
            VulkanShapes.drawCustom(
                guiGraphics,
                width * 0.62f, 0f, width * 0.38f, height.toFloat(),
                0f, 0f, 0f, 0f,
                0, rightGlow, rightGlow, 0
            )

            // Top soft framing
            val topScrim = (42 * alpha).roundToInt().coerceIn(0, 255) shl 24
            VulkanShapes.drawCustom(
                guiGraphics,
                0f, 0f, width.toFloat(), height * 0.14f,
                0f, 0f, 0f, 0f,
                topScrim, topScrim, 0, 0
            )

            // Frosted Liquid Glass sidebar container behind navigation buttons
            drawGlassCard(
                guiGraphics,
                panelX, panelY, panelW, panelH,
                radius = 16f, alpha = alpha, accentTint = 0.06f
            )

            // Subtle hairline divider above Options/Quit utility row
            val divLeft = palette.outlineVariant.alpha((90 * alpha).roundToInt().coerceIn(0, 255)).argb
            val divFade = palette.outlineVariant.alpha(0).argb
            val divX = columnX + 2f
            val divW = columnW - 4f
            VulkanShapes.drawCustom(guiGraphics, divX, dividerY, divW * 0.5f, 1.0f, 0f, 0f, 0f, 0f, divFade, divLeft, divLeft, divFade)
            VulkanShapes.drawCustom(guiGraphics, divX + divW * 0.5f, dividerY, divW * 0.5f, 1.0f, 0f, 0f, 0f, 0f, divLeft, divFade, divFade, divLeft)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    fun renderForeground(
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int,
        mouseX: Int,
        mouseY: Int,
        splash: String?
    ) {
        if (!laidOut) return
        if (!splash.isNullOrBlank()) {
            lastSplash = splash
        }

        com.sixeyes.client.util.other.IASCompat.suppress()
        suppressStrayWidgets()

        val alpha = uiAlpha()
        RenderUtils.currentGraphics = guiGraphics
        try {
            header(guiGraphics, lastSplash, alpha)
            version(height, alpha)
            val cardBottom = whatsNew(guiGraphics, width, height, mouseX, mouseY, alpha)
            playerCard(guiGraphics, width, height, mouseX, mouseY, cardBottom, alpha)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    private fun header(guiGraphics: GuiGraphicsExtractor, splash: String?, alpha: Float) {
        val palette = M3Theme.current
        val markW = 16.5f
        val markH = markW * 1.34f
        MARK.draw(guiGraphics, columnX.toFloat(), headerY.toFloat(), markW, 0.6f, alpha)

        val fontTitle = Fonts.google_sans_bold
        val textX = columnX + markW + 8.0f
        val textY = headerY + 1.5f
        val maxTitleW = (columnW - markW - 42f).coerceAtLeast(60f)
        val fittedTitle = fitLabel(fontTitle, "BUTERBROD DLC", maxTitleW, baseSize = 11.8f, minSize = 9.0f)
        fontTitle.drawString(
            identityMatrix, fittedTitle.text, textX, textY, fittedTitle.size,
            palette.onSurface.alpha((252 * alpha).roundToInt().coerceIn(0, 255))
        )

        // Compact right-aligned version pill
        val tagFont = Fonts.google_sans_semi
        val verLabel = "1.0.1"
        val verW = tagFont.width(verLabel, 6.6f) + 9f
        val verH = 12f
        val verX = columnX + columnW - verW
        val verY = headerY + 2f
        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics, verX, verY, verW, verH,
            palette.primaryContainer.alpha((165 * alpha).roundToInt().coerceIn(0, 255)),
            verH * 0.5f, 0.8f,
            palette.primary.alpha((135 * alpha).roundToInt().coerceIn(0, 255))
        )
        tagFont.drawString(
            identityMatrix, verLabel,
            verX + (verW - tagFont.width(verLabel, 6.6f)) * 0.5f,
            verY + (verH - tagFont.height(6.6f)) * 0.5f - 0.8f,
            6.6f,
            palette.onPrimaryContainer.alpha((240 * alpha).roundToInt().coerceIn(0, 255))
        )

        // Pulsing gradient accent divider bar
        val lineY = headerY + markH + 3.0f
        val linePulse = 145f + 60f * sin(Theme.time() * 1.6f)
        val lineAlpha = (linePulse * alpha).roundToInt().coerceIn(0, 255)
        val cLeft = palette.primary.alpha(lineAlpha).argb
        val cMid = palette.tertiary.alpha((lineAlpha * 0.72f).roundToInt()).argb
        val cFade = palette.tertiary.alpha(0).argb
        VulkanShapes.drawCustom(guiGraphics, columnX.toFloat(), lineY, columnW * 0.65f, 1.5f, 0.75f, 0f, 0f, 0.75f, cLeft, cMid, cMid, cLeft)
        VulkanShapes.drawCustom(guiGraphics, columnX + columnW * 0.65f, lineY, columnW * 0.35f, 1.5f, 0f, 0.75f, 0.75f, 0f, cMid, cFade, cFade, cMid)

        // Meta line: Minecraft 26.3 · @skintclient
        val subY = lineY + 5.5f
        val subFont = Fonts.google_sans_regular
        val meta = fitLabel(subFont, "MC 26.3  ·  @skintclient", columnW - 2f, baseSize = 7.9f, minSize = 6.8f)
        subFont.drawString(
            identityMatrix, meta.text, columnX + 1f, subY, meta.size,
            palette.onSurfaceVariant.alpha((200 * alpha).roundToInt().coerceIn(0, 255))
        )

        // Animated splash pill bounded cleanly inside columnW
        if (!splash.isNullOrBlank()) {
            val splashY = subY + 12.0f
            val sineVal = 0.86f + 0.14f * sin(Theme.time() * 2.2f)
            val medFont = Fonts.google_sans_medium
            val fittedSplash = fitLabel(medFont, splash, columnW - 14f, baseSize = 7.7f, minSize = 6.6f)
            val pillW = (fittedSplash.width + 12f).coerceAtMost(columnW.toFloat())
            val pillH = 13f
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics,
                columnX.toFloat(), splashY, pillW, pillH,
                palette.surfaceContainerHighest.alpha((145 * alpha).roundToInt().coerceIn(0, 255)),
                pillH * 0.5f, 0.75f,
                palette.primary.alpha((105 * alpha * sineVal).roundToInt().coerceIn(0, 255))
            )
            val splashColor = palette.primary
                .interpolateTo(palette.onSurface, 0.42)
                .alpha((242 * alpha * sineVal).roundToInt().coerceIn(0, 255))
            medFont.drawString(
                identityMatrix, fittedSplash.text,
                columnX + 6f, splashY + (pillH - medFont.height(fittedSplash.size)) * 0.5f - 0.8f,
                fittedSplash.size, splashColor
            )
        }
    }

    private fun version(height: Int, alpha: Float) {
        val palette = M3Theme.current
        val font = Fonts.google_sans_medium
        val text = "Minecraft 26.3  ·  Skint Client 1.0.1  ·  Liquid Glass"
        val size = 7.5f
        val pillW = font.width(text, size) + 16f
        val pillH = 15f
        val pillX = panelX
        val pillY = (height - pillH - 8f).coerceAtLeast(panelY + panelH + 4f)

        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics(), pillX, pillY, pillW, pillH,
            palette.surfaceContainerLow.alpha((165 * alpha).roundToInt().coerceIn(0, 255)),
            pillH * 0.5f, 0.8f,
            palette.outlineVariant.alpha((65 * alpha).roundToInt().coerceIn(0, 255))
        )
        font.drawString(
            identityMatrix, text,
            pillX + 8f, pillY + (pillH - font.height(size)) * 0.5f - 0.8f,
            size,
            palette.onSurfaceVariant.alpha((215 * alpha).roundToInt().coerceIn(0, 255))
        )
    }

    private fun guiGraphics(): GuiGraphicsExtractor =
        RenderUtils.currentGraphics ?: throw IllegalStateException("No active GuiGraphicsExtractor")

    private fun whatsNew(
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int,
        mouseX: Int,
        mouseY: Int,
        alpha: Float
    ): Float {
        val canShow = width >= 480 && height >= 240
        val showCard = cardVisible && canShow
        val presence = cardPresenceSpring.setTarget(if (showCard) 1.0 else 0.0).getFloat().coerceIn(0f, 1f)
        val outerMargin = margin(width)

        if (presence <= 0.02f) {
            if (canShow) {
                reopenW = 86f
                reopenH = 20f
                reopenX = width - outerMargin - reopenW
                reopenY = 34f
                val hovered = mouseX >= reopenX && mouseX <= reopenX + reopenW && mouseY >= reopenY && mouseY <= reopenY + reopenH
                val h = reopenHoverSpring.setTarget(if (hovered) 1.0 else 0.0).getFloat().coerceIn(0f, 1f)
                val palette = M3Theme.current

                drawGlassCard(guiGraphics, reopenX, reopenY, reopenW, reopenH, radius = 10f, alpha = alpha, accentTint = 0.06f + 0.08f * h)
                LucideIcons.drawIcon(
                    guiGraphics, LucideIcons.SPARKLES,
                    reopenX + 12f, reopenY + reopenH * 0.5f,
                    9.0f, palette.primary.alpha((235 * alpha).roundToInt().coerceIn(0, 255)).argb
                )
                val labelFont = Fonts.google_sans_medium
                labelFont.drawString(
                    identityMatrix, "What's New",
                    reopenX + 21f, reopenY + (reopenH - labelFont.height(7.8f)) * 0.5f - 0.8f,
                    7.8f, palette.onSurface.alpha(((210 + 45 * h) * alpha).roundToInt().coerceIn(0, 255))
                )
            }
            return 58.0f
        }

        val cardW = (width * 0.27f).coerceIn(182.0f, 226.0f)
        val x = width - outerMargin - cardW
        val y = 34.0f
        val pad = 12.0f
        val lineH = 12.5f
        val headerRowH = 19.0f
        val cardH = pad + headerRowH + 8.0f + whatsNewLines.size * lineH + pad - 2.0f

        val cardAlpha = alpha * presence
        val lift = (1.0f - presence) * -8.0f
        val palette = M3Theme.current

        drawGlassCard(guiGraphics, x, y + lift, cardW, cardH, radius = 15f, alpha = cardAlpha, accentTint = 0.06f)

        val rowY = y + lift + pad + 7.5f

        // Sparkle icon chip
        val chipSize = 16f
        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics, x + pad, rowY - chipSize * 0.5f, chipSize, chipSize,
            palette.primaryContainer.alpha((160 * cardAlpha).roundToInt().coerceIn(0, 255)),
            5.5f, 0.8f,
            palette.primary.alpha((130 * cardAlpha).roundToInt().coerceIn(0, 255))
        )
        LucideIcons.drawIcon(
            guiGraphics,
            LucideIcons.SPARKLES,
            x + pad + chipSize * 0.5f, rowY,
            9.2f,
            palette.onPrimaryContainer.alpha((245 * cardAlpha).roundToInt().coerceIn(0, 255)).argb
        )

        val title = "What's New"
        val fontBold = Fonts.google_sans_bold
        val titleWidth = fontBold.width(title, 9.5f)
        fontBold.drawString(
            identityMatrix, title, x + pad + chipSize + 7.0f, rowY - 5.2f, 9.5f,
            palette.onSurface.alpha((250 * cardAlpha).roundToInt().coerceIn(0, 255))
        )

        // "v1.0.1" Pill badge
        val versionText = "v1.0.1"
        val fontSemi = Fonts.google_sans_semi
        val badgeW = fontSemi.width(versionText, 6.8f) + 9.0f
        val badgeH = 11.5f
        val badgeX = x + pad + chipSize + 7.0f + titleWidth + 6.0f
        val badgeY = rowY - badgeH * 0.5f - 0.5f
        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics, badgeX, badgeY, badgeW, badgeH,
            palette.primaryContainer.alpha((150 * cardAlpha).roundToInt().coerceIn(0, 255)),
            badgeH * 0.5f, 0.8f,
            palette.primary.alpha((125 * cardAlpha).roundToInt().coerceIn(0, 255))
        )
        fontSemi.drawString(
            identityMatrix, versionText,
            badgeX + (badgeW - fontSemi.width(versionText, 6.8f)) * 0.5f,
            badgeY + (badgeH - fontSemi.height(6.8f)) * 0.5f - 0.8f,
            6.8f,
            palette.onPrimaryContainer.alpha((240 * cardAlpha).roundToInt().coerceIn(0, 255))
        )

        // Close button (X)
        closeSize = 14.0f
        closeX = x + cardW - pad - closeSize + 2.0f
        closeY = rowY - closeSize * 0.5f
        val hovered = mouseX >= closeX && mouseX <= closeX + closeSize && mouseY >= closeY && mouseY <= closeY + closeSize
        val h = closeHoverSpring.setTarget(if (hovered) 1.0 else 0.0).getFloat().coerceIn(0f, 1f)

        if (h > 0.01f) {
            VulkanShapes.drawRoundedRect(
                guiGraphics, closeX, closeY, closeSize, closeSize,
                palette.surfaceContainerHighest.alpha((155 * h * cardAlpha).roundToInt().coerceIn(0, 255)),
                closeSize * 0.5f
            )
        }
        LucideIcons.drawIcon(
            guiGraphics, LucideIcons.X,
            closeX + closeSize * 0.5f, closeY + closeSize * 0.5f,
            8.5f,
            palette.onSurfaceVariant
                .interpolateTo(palette.onSurface, h.toDouble())
                .alpha(((170 + 85 * h) * cardAlpha).roundToInt().coerceIn(0, 255)).argb
        )

        // Gradient divider under What's New header
        val divY = y + lift + pad + headerRowH
        val cLeft = palette.primary.alpha((130 * cardAlpha).roundToInt().coerceIn(0, 255)).argb
        val cZero = palette.primary.alpha(0).argb
        VulkanShapes.drawCustom(guiGraphics, x + pad, divY, cardW - pad * 2f, 1.0f, 0f, 0f, 0f, 0f, cLeft, cZero, cZero, cLeft)

        // Bullet lines
        var lineY = divY + 7.0f
        val fontReg = Fonts.google_sans_regular
        val textCol = palette.onSurfaceVariant.alpha((220 * cardAlpha).roundToInt().coerceIn(0, 255))
        val dotCol = palette.primary.alpha((240 * cardAlpha).roundToInt().coerceIn(0, 255))
        val maxLineW = cardW - pad * 2f - 12f

        for (line in whatsNewLines) {
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                x + pad + 2.0f, lineY + 3.0f, 3.6f, 3.6f,
                dotCol, 1.8f
            )
            val fitted = fitLabel(fontReg, line, maxLineW, baseSize = 8.1f, minSize = 6.9f)
            fontReg.drawString(identityMatrix, fitted.text, x + pad + 10.0f, lineY - 0.8f, fitted.size, textCol)
            lineY += lineH
        }

        return y + cardH
    }

    private fun playerCard(
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int,
        mouseX: Int,
        mouseY: Int,
        cardBottom: Float,
        alpha: Float
    ) {
        if (width < 420 || height < 220) return

        val outerMargin = margin(width)
        val cardW = (width * 0.27f).coerceIn(182.0f, 226.0f)
        val cardX = width - outerMargin - cardW
        val cardH = 54.0f
        val cardY = height - outerMargin - cardH

        playerCardX = cardX
        playerCardY = cardY
        playerCardW = cardW
        playerCardH = cardH

        if (cardY < cardBottom + 10f) return

        val isHovered = mouseX >= cardX && mouseX <= cardX + cardW && mouseY >= cardY && mouseY <= cardY + cardH
        val h = userCardHoverSpring.setTarget(if (isHovered) 1.0 else 0.0).getFloat().coerceIn(0f, 1f)
        val palette = M3Theme.current

        drawGlassCard(
            guiGraphics,
            cardX, cardY - h * 1.2f, cardW, cardH,
            radius = 15f, alpha = alpha, accentTint = 0.05f + 0.08f * h
        )

        val mc = Minecraft.getInstance()
        val skin = mc.skinManager.createLookup(mc.gameProfile, false).get()
        val name = mc.user.name

        val avatarSize = 32f
        val avatarX = cardX + 11.0f
        val avatarY = cardY - h * 1.2f + (cardH - avatarSize) / 2.0f

        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics,
            avatarX - 2.0f, avatarY - 2.0f, avatarSize + 4.0f, avatarSize + 4.0f,
            palette.surfaceContainerLowest.alpha((225 * alpha).roundToInt().coerceIn(0, 255)),
            9.0f, 1.0f,
            palette.outlineVariant.interpolateTo(palette.primary, 0.35 + h * 0.5)
                .alpha(((95 + 95 * h) * alpha).roundToInt().coerceIn(0, 255))
        )

        PlayerFaceExtractor.extractRenderState(
            guiGraphics,
            skin,
            avatarX.toInt(),
            avatarY.toInt(),
            avatarSize.toInt()
        )

        // Pulsing status dot on bottom-right corner of avatar
        val dotCenterX = avatarX + avatarSize - 1.0f
        val dotCenterY = avatarY + avatarSize - 1.0f
        VulkanShapes.drawRoundedRect(
            guiGraphics, dotCenterX - 4.5f, dotCenterY - 4.5f, 9f, 9f,
            palette.surfaceContainerLow.alpha((235 * alpha).roundToInt().coerceIn(0, 255)),
            4.5f
        )
        val pulse = 0.85f + 0.15f * sin(Theme.time() * 2.5f)
        VulkanShapes.drawRoundedRect(
            guiGraphics, dotCenterX - 2.8f, dotCenterY - 2.8f, 5.6f, 5.6f,
            Color4b(Theme.red(Theme.positive), Theme.green(Theme.positive), Theme.blue(Theme.positive), (245 * pulse * alpha).roundToInt().coerceIn(0, 255)),
            2.8f
        )

        val textX = avatarX + avatarSize + 11.0f
        val topTextY = cardY - h * 1.2f + 10.5f
        val isIAS = com.sixeyes.client.util.other.IASCompat.isIASPresent()

        // Right-side pill ("SWITCH" if IAS hovered, else "ACTIVE")
        val fontSemi = Fonts.google_sans_semi
        val pillLabel = if (isHovered && isIAS) "SWITCH" else "ACTIVE"
        val pillW = fontSemi.width(pillLabel, 6.5f) + 9f
        val pillH = 12f
        val pillX = cardX + cardW - 10f - pillW
        val pillY = topTextY
        val accentPill = isHovered && isIAS
        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics, pillX, pillY, pillW, pillH,
            if (accentPill) palette.primaryContainer.alpha((190 * alpha).roundToInt())
            else palette.surfaceContainerHighest.alpha((175 * alpha).roundToInt()),
            pillH * 0.5f, 0.8f,
            if (accentPill) palette.primary.alpha((165 * alpha).roundToInt())
            else Color4b(Theme.red(Theme.positive), Theme.green(Theme.positive), Theme.blue(Theme.positive), (120 * alpha).roundToInt())
        )
        fontSemi.drawString(
            identityMatrix, pillLabel,
            pillX + (pillW - fontSemi.width(pillLabel, 6.5f)) * 0.5f,
            pillY + (pillH - fontSemi.height(6.5f)) * 0.5f - 0.8f,
            6.5f,
            if (accentPill) palette.onPrimaryContainer.alpha((245 * alpha).roundToInt())
            else Color4b(150, 238, 175, (235 * alpha).roundToInt())
        )

        val fontBold = Fonts.google_sans_bold
        val maxNameW = (pillX - textX - 6f).coerceAtLeast(36f)
        val fittedName = fitLabel(fontBold, name, maxNameW, baseSize = 10.2f, minSize = 7.8f)
        fontBold.drawString(
            identityMatrix, fittedName.text, textX, topTextY - 0.5f, fittedName.size,
            palette.onSurface.alpha((250 * alpha).roundToInt().coerceIn(0, 255))
        )

        val fontReg = Fonts.google_sans_regular
        val subLine = if (isHovered && isIAS) "Click to switch account" else "Signed in  ·  Skint Client"
        val fittedSub = fitLabel(fontReg, subLine, cardX + cardW - 10f - textX, baseSize = 7.6f, minSize = 6.6f)
        fontReg.drawString(
            identityMatrix, fittedSub.text, textX, topTextY + 15.5f, fittedSub.size,
            if (isHovered && isIAS) palette.primary.alpha((235 * alpha).roundToInt())
            else palette.onSurfaceVariant.alpha((195 * alpha).roundToInt())
        )
    }

    fun renderButton(
        button: AbstractButton,
        guiGraphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int
    ) {
        val style = buttonStyles[button] ?: return
        val hover = buttonHovers.computeIfAbsent(button) { Spring(0.0, 0.28, 0.78) }
        val h = hover.setTarget(if (button.isHovered && button.isActive) 1.0 else 0.0).getFloat().coerceIn(0f, 1.2f)

        val grow = minOf(1.5f, minOf(button.width.toFloat(), button.height.toFloat()) * 0.065f) * h
        val gx = button.x - grow
        val gy = button.y - grow * 0.65f
        val gw = button.width + grow * 2.0f
        val gh = button.height + grow * 1.3f
        val radius = gh / 2.0f

        val palette = M3Theme.current
        val alphaMultiplier = button.alpha * (if (button.isActive) 1.0f else 0.48f) * uiAlpha()
        val baseAlpha = ((186 + h * 46) * alphaMultiplier).roundToInt().coerceIn(0, 255)

        val topColor: Color4b
        val bottomColor: Color4b
        val borderColor: Color4b
        val iconColor: Color4b
        val textColor: Color4b

        when {
            style.isQuit -> {
                topColor = palette.surfaceContainerLowest
                    .interpolateTo(palette.error, (0.24 + h * 0.26).coerceIn(0.0, 1.0))
                    .alpha(baseAlpha)
                bottomColor = palette.surfaceContainerLowest
                    .interpolateTo(palette.error, (0.14 + h * 0.14).coerceIn(0.0, 1.0))
                    .alpha(baseAlpha)
                borderColor = palette.error
                    .alpha(((80 + h * 115) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                iconColor = palette.error
                    .interpolateTo(Color4b(255, 220, 225), 0.42 + h * 0.25)
                    .alpha(((210 + h * 45) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                textColor = iconColor
            }
            style.isPrimary -> {
                topColor = palette.primaryContainer
                    .interpolateTo(palette.primary, (0.14 + h * 0.24).coerceIn(0.0, 1.0))
                    .alpha(baseAlpha)
                bottomColor = palette.primaryContainer.darker().alpha(baseAlpha)
                borderColor = palette.primary
                    .interpolateTo(Color4b(255, 255, 255), 0.18 + h * 0.22)
                    .alpha(((130 + h * 95) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                iconColor = palette.onPrimaryContainer
                    .interpolateTo(Color4b(255, 255, 255), 0.16 + h * 0.25)
                    .alpha(((235 + h * 20) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                textColor = iconColor
            }
            else -> {
                val hoverTint = palette.surfaceContainerHighest.interpolateTo(palette.primaryContainer, 0.20)
                topColor = palette.surfaceContainerHigh
                    .interpolateTo(palette.surfaceBright, 0.14)
                    .interpolateTo(hoverTint, (h * 0.85f).toDouble().coerceIn(0.0, 1.0))
                    .alpha(baseAlpha)
                bottomColor = palette.surfaceContainer
                    .interpolateTo(palette.surfaceContainerHigh, (h * 0.6f).toDouble().coerceIn(0.0, 1.0))
                    .alpha(baseAlpha)
                borderColor = palette.outlineVariant
                    .interpolateTo(if (h > 0.2f) palette.primary else Color4b(255, 255, 255), 0.28 + h * 0.38)
                    .alpha(((48 + h * 76) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                iconColor = palette.onSurface
                    .interpolateTo(palette.primary, 0.25 + h * 0.35)
                    .alpha(((200 + h * 55) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                textColor = palette.onSurface
                    .alpha(((226 + h * 29) * alphaMultiplier).roundToInt().coerceIn(0, 255))
            }
        }

        RenderUtils.currentGraphics = guiGraphics
        try {
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                gx, gy + 1.8f, gw, gh,
                Color4b(0, 0, 0, (64 * alphaMultiplier).roundToInt().coerceIn(0, 255)),
                radius
            )

            VulkanShapes.drawCustom(
                guiGraphics,
                gx, gy, gw, gh,
                radius, radius, radius, radius,
                topColor.argb, topColor.argb, bottomColor.argb, bottomColor.argb,
                1.0f, borderColor.argb
            )

            val sheenInset = (radius * 0.65f).coerceAtLeast(6f)
            val sheenW = gw - sheenInset * 2f
            if (sheenW > 10f && alphaMultiplier > 0.25f) {
                val sheen = Color4b(255, 255, 255, ((26 + h * 34) * alphaMultiplier).roundToInt().coerceIn(0, 255)).argb
                val halfW = sheenW * 0.5f
                VulkanShapes.drawCustom(guiGraphics, gx + sheenInset, gy + 0.8f, halfW, 0.9f, 0f, 0f, 0f, 0f, 0, sheen, sheen, 0)
                VulkanShapes.drawCustom(guiGraphics, gx + sheenInset + halfW, gy + 0.8f, halfW, 0.9f, 0f, 0f, 0f, 0f, sheen, 0, 0, sheen)
            }

            val iconCenterY = gy + gh / 2.0f
            val iconCenterX = if (style.isIconOnly) gx + gw / 2.0f else gx + 15.0f
            LucideIcons.drawIcon(
                guiGraphics,
                style.icon,
                iconCenterX, iconCenterY,
                10.0f,
                iconColor.argb
            )

            if (!style.isIconOnly) {
                val font = Fonts.google_sans_medium
                val textStartX = gx + 28.0f
                val maxTextW = (gw - 36.0f).coerceAtLeast(16.0f)
                val fitted = fitLabel(font, button.message.string, maxTextW, baseSize = 9.3f, minSize = 7.2f)
                val textH = font.height(fitted.size)
                val textX = if (style.isLeftAligned) textStartX else gx + (gw - fitted.width) / 2.0f
                val textY = iconCenterY - textH / 2.0f - 1.0f

                val drawColor = if (button.isActive) textColor else palette.onSurfaceVariant.alpha((120 * alphaMultiplier).roundToInt().coerceIn(0, 255))
                font.drawString(identityMatrix, fitted.text, textX, textY, fitted.size, drawColor)
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    fun mouseClicked(mouseX: Double, mouseY: Double): Boolean {
        if (!laidOut) return false

        if (cardVisible && mouseX >= closeX && mouseX <= closeX + closeSize && mouseY >= closeY && mouseY <= closeY + closeSize) {
            cardVisible = false
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
            return true
        }

        if (!cardVisible && reopenW > 0f &&
            mouseX >= reopenX && mouseX <= reopenX + reopenW &&
            mouseY >= reopenY && mouseY <= reopenY + reopenH
        ) {
            cardVisible = true
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
            return true
        }

        if (mouseX >= playerCardX && mouseX <= playerCardX + playerCardW &&
            mouseY >= playerCardY && mouseY <= playerCardY + playerCardH
        ) {
            if (com.sixeyes.client.util.other.IASCompat.openAccountScreen(currentScreen)) {
                Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
                return true
            }
        }

        return false
    }

    private fun drawGlassCard(
        guiGraphics: GuiGraphicsExtractor,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        radius: Float,
        alpha: Float,
        accentTint: Float
    ) {
        if (w <= 2f || h <= 2f || alpha <= 0.01f) return
        val palette = M3Theme.current
        val r = radius.coerceAtMost(minOf(w, h) * 0.5f)

        VulkanShapes.drawRoundedRect(
            guiGraphics, x - 1f, y + 4f, w + 2f, h + 1f,
            Color4b(0, 0, 0, (44 * alpha).roundToInt().coerceIn(0, 255)), r + 1f
        )
        VulkanShapes.drawRoundedRect(
            guiGraphics, x, y + 1.8f, w, h,
            Color4b(0, 0, 0, (74 * alpha).roundToInt().coerceIn(0, 255)), r
        )

        val topFill = palette.surfaceContainerHigh
            .interpolateTo(palette.surfaceBright, 0.16)
            .interpolateTo(palette.primary, accentTint.toDouble().coerceIn(0.0, 0.4))
            .alpha((212 * alpha).roundToInt().coerceIn(0, 255))
        val botFill = palette.surfaceContainerLow
            .interpolateTo(palette.primary, (accentTint * 0.35).coerceIn(0.0, 0.25))
            .alpha((204 * alpha).roundToInt().coerceIn(0, 255))
        val border = palette.outlineVariant
            .interpolateTo(Color4b(255, 255, 255), 0.35)
            .alpha((46 * alpha).roundToInt().coerceIn(0, 255))

        VulkanShapes.drawCustom(
            guiGraphics, x, y, w, h,
            r, r, r, r,
            topFill.argb, topFill.argb, botFill.argb, botFill.argb,
            1.0f, border.argb
        )

        val sheenInset = (r * 0.7f).coerceAtLeast(6f)
        val sheenW = w - sheenInset * 2f
        if (sheenW > 12f) {
            val sheen = Color4b(255, 255, 255, (48 * alpha).roundToInt().coerceIn(0, 255)).argb
            val halfW = sheenW * 0.5f
            VulkanShapes.drawCustom(guiGraphics, x + sheenInset, y + 0.8f, halfW, 1.0f, 0f, 0f, 0f, 0f, 0, sheen, sheen, 0)
            VulkanShapes.drawCustom(guiGraphics, x + sheenInset + halfW, y + 0.8f, halfW, 1.0f, 0f, 0f, 0f, 0f, sheen, 0, 0, sheen)
        }
    }

    private class FittedLabel(val text: String, val size: Float, val width: Float)

    private fun fitLabel(
        font: Font,
        raw: String,
        maxWidth: Float,
        baseSize: Float,
        minSize: Float
    ): FittedLabel {
        var size = baseSize
        var width = font.width(raw, size)
        if (width > maxWidth && width > 0f) {
            size = (size * (maxWidth / width)).coerceAtLeast(minSize)
            width = font.width(raw, size)
        }
        var display = raw
        if (width > maxWidth && display.length > 1) {
            while (display.length > 1 && font.width("$display…", size) > maxWidth) {
                display = display.dropLast(1)
            }
            display += "…"
            width = font.width(display, size)
        }
        return FittedLabel(display, size, width)
    }
}
