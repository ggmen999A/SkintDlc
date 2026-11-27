package com.sixeyes.client.gui.material.components

import com.sixeyes.client.config.ConfigManager
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.AnimFloat
import com.sixeyes.client.gui.material.M3Palette
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.ScissorUtil
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.ClickGuiModule
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f

/**
 * Slide-out Frosted Glass Theme Drawer.
 * Replaces the old monolithic Themes category column.
 * Slides out smoothly from the right side of the screen when triggered.
 * Features background style switching (Dark/OLED/Tinted), Chroma RGB mode,
 * and a rich 2-column grid of 27 top-tier aesthetic presets.
 */
object ThemeDrawer {
    var isOpen: Boolean = false
    val slideAnim = AnimFloat(0f, 0f, 18f)

    const val WIDTH: Float = 200f
    private var lastScreenW: Float = 1920f
    private var lastScreenH: Float = 1080f

    // Scroll state
    var scrollY: Float = 0f
    private val scrollAnim = AnimFloat(0f, 0f, 18f)
    private var totalContentHeight: Float = 400f

    // Cached layout bounding box (updated on render)
    private var currentDrawerX = 1920f

    private fun playClick() {
        if (ClickGuiModule.sounds) {
            runCatching {
                Minecraft.getInstance().soundManager.play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.25f, 0.45f)
                )
            }
        }
    }

    fun syncFromTheme() {
        // Presets read directly from M3Theme.activePresetName and M3Theme.current
    }

    fun toggle() {
        isOpen = !isOpen
        playClick()
    }

    fun close() {
        if (isOpen) {
            isOpen = false
            playClick()
        }
    }

    fun open() {
        if (!isOpen) {
            isOpen = true
            playClick()
        }
    }

    // =================================================================
    // RENDERING
    // =================================================================

    fun render(
        matrix: Matrix4f,
        screenW: Float,
        screenH: Float,
        mouseX: Int,
        mouseY: Int,
        dt: Float
    ) {
        lastScreenW = screenW
        lastScreenH = screenH

        val targetProgress = if (isOpen) 1f else 0f
        val progress = slideAnim.update(targetProgress, dt)

        // Don't render anything if fully closed
        if (progress <= 0.002f && !isOpen) return

        val palette = M3Theme.current
        val drawerW = WIDTH
        val drawerX = screenW - (drawerW * progress)
        currentDrawerX = drawerX

        // 1. Soft dimming overlay behind drawer
        val overlayAlpha = (75 * progress).toInt().coerceIn(0, 255)
        if (overlayAlpha > 0) {
            RenderUtils.rect(
                matrix = matrix,
                x = 0f,
                y = 0f,
                width = screenW,
                height = screenH,
                color = Color4b(0, 0, 0, overlayAlpha),
                pipeline = ClientRenderPipeline.LOW
            )
        }

        // 2. Ambient neon glow behind the drawer edge
        val glowAlpha = (36 * progress).toInt().coerceIn(0, 255)
        if (glowAlpha > 0) {
            val glowW = 18f
            val glowColor = palette.primary.with(a = glowAlpha)
            RenderUtils.gradientRect(
                matrix = matrix,
                x = drawerX - glowW,
                y = 0f,
                width = glowW,
                height = screenH,
                topLeft = Color4b.TRANSPARENT,
                topRight = glowColor,
                bottomRight = glowColor,
                bottomLeft = Color4b.TRANSPARENT,
                pipeline = ClientRenderPipeline.LOW
            )
        }

        // 3. Frosted Glass Drawer Background
        val bgAlpha = (248 * progress).toInt().coerceIn(0, 255)
        val bgColor = when (M3Theme.backgroundStyle) {
            M3Theme.BackgroundStyle.OLED -> Color4b(7, 7, 10, bgAlpha)
            M3Theme.BackgroundStyle.TINTED -> palette.surfaceContainer.with(a = bgAlpha)
            M3Theme.BackgroundStyle.DARK -> Color4b(13, 14, 18, bgAlpha)
        }
        RenderUtils.rect(
            matrix = matrix,
            x = drawerX,
            y = 0f,
            width = drawerW,
            height = screenH,
            color = bgColor,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // 4. Subtle frosted glass border on the left edge (1px gradient)
        val borderAlpha = (70 * progress).toInt().coerceIn(0, 255)
        val bTop = Color4b(255, 255, 255, borderAlpha)
        val bBottom = palette.primary.with(a = (borderAlpha * 0.5f).toInt())
        RenderUtils.gradientRect(
            matrix = matrix,
            x = drawerX,
            y = 0f,
            width = 1f,
            height = screenH,
            topLeft = bTop,
            topRight = bTop,
            bottomRight = bBottom,
            bottomLeft = bBottom,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // 5. Header (Fixed at top)
        val headerH = 34f
        renderHeader(matrix, drawerX, drawerW, headerH, mouseX, mouseY, palette)

        // 6. Scrollable Content Area
        val contentY = headerH
        val contentH = screenH - headerH
        val curScroll = scrollAnim.update(clampScroll(scrollAnim.target, contentH), dt)

        ScissorUtil.withScissor(drawerX + 1f, contentY, drawerW - 1f, contentH) {
            renderContent(matrix, drawerX + 8f, contentY + 6f + curScroll, drawerW - 16f, mouseX, mouseY, palette)
        }

        // 7. Scrollbar
        if (totalContentHeight > contentH) {
            val scrollbarH = ((contentH / totalContentHeight) * contentH).coerceIn(24f, contentH - 12f)
            val maxScroll = totalContentHeight - contentH
            val scrollProgress = (-curScroll / maxScroll).coerceIn(0f, 1f)
            val scrollbarY = contentY + scrollProgress * (contentH - scrollbarH)
            RenderUtils.roundedRect(
                matrix = matrix,
                x = drawerX + drawerW - 4.5f,
                y = scrollbarY,
                width = 2.5f,
                height = scrollbarH,
                color = palette.primary.with(a = 120),
                radius = 1.25f,
                pipeline = ClientRenderPipeline.POPUP_RECT
            )
        }
    }

    private fun clampScroll(candidate: Float, visibleH: Float): Float {
        val maxScroll = 0f
        val minScroll = (visibleH - totalContentHeight - 16f).coerceAtMost(0f)
        return candidate.coerceIn(minScroll, maxScroll)
    }

    private fun renderHeader(
        matrix: Matrix4f,
        drawerX: Float,
        drawerW: Float,
        headerH: Float,
        mouseX: Int,
        mouseY: Int,
        palette: M3Palette
    ) {
        // Title with Palette icon
        val titleIconSize = 14f
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.PALETTE,
            x = drawerX + 10f,
            y = (headerH - titleIconSize) * 0.5f,
            size = titleIconSize,
            color = palette.primary,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        Fonts.google_sans_bold.drawString(
            matrix = matrix,
            text = "Themes & Presets",
            x = drawerX + 10f + titleIconSize + 6f,
            y = (headerH - 9.5f) * 0.5f,
            size = 9.5f,
            color = Color4b.WHITE,
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        // Close button (✕)
        val closeBtnSize = 16f
        val closeBtnX = drawerX + drawerW - closeBtnSize - 8f
        val closeBtnY = 9f
        val isCloseHovered = mouseX >= closeBtnX && mouseX <= closeBtnX + closeBtnSize &&
                mouseY >= closeBtnY && mouseY <= closeBtnY + closeBtnSize

        if (isCloseHovered) {
            RenderUtils.roundedRect(
                matrix = matrix,
                x = closeBtnX,
                y = closeBtnY,
                width = closeBtnSize,
                height = closeBtnSize,
                color = palette.surfaceContainerHighest,
                radius = 4f,
                pipeline = ClientRenderPipeline.POPUP_RECT
            )
        }

        val closeIconSize = 11f
        LucideIcons.drawCentered(
            matrix = matrix,
            codepoint = LucideIcons.X,
            centerX = closeBtnX + closeBtnSize * 0.5f,
            centerY = closeBtnY + closeBtnSize * 0.5f,
            size = closeIconSize,
            color = if (isCloseHovered) palette.primary else palette.onSurfaceVariant,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // Divider
        RenderUtils.gradientRect(
            matrix = matrix,
            x = drawerX + 8f,
            y = headerH - 1f,
            width = drawerW - 16f,
            height = 1f,
            topLeft = Color4b(255, 255, 255, 6),
            topRight = Color4b(255, 255, 255, 24),
            bottomRight = Color4b(255, 255, 255, 24),
            bottomLeft = Color4b(255, 255, 255, 6),
            pipeline = ClientRenderPipeline.POPUP_RECT
        )
    }

    private fun renderContent(
        matrix: Matrix4f,
        x: Float,
        startY: Float,
        contentW: Float,
        mouseX: Int,
        mouseY: Int,
        palette: M3Palette
    ) {
        var curY = startY

        // 1. BACKGROUND STYLE (Segmented 3-button selector)
        renderSectionLabel(matrix, "BACKGROUND STYLE", x, curY, palette)
        curY += 12f

        val styleBtnH = 17f
        val styleGap = 3f
        val styleBtnW = (contentW - styleGap * 2f) / 3f
        val styles = M3Theme.BackgroundStyle.entries

        for (i in styles.indices) {
            val style = styles[i]
            val sx = x + i * (styleBtnW + styleGap)
            val isStyleActive = M3Theme.backgroundStyle == style
            val isHovered = mouseX >= sx && mouseX <= sx + styleBtnW && mouseY >= curY && mouseY <= curY + styleBtnH

            val bg = if (isStyleActive) {
                palette.primaryContainer.with(a = 180)
            } else if (isHovered) {
                palette.surfaceContainerHighest.with(a = 190)
            } else {
                palette.surfaceContainer.with(a = 140)
            }

            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = sx,
                y = curY,
                width = styleBtnW,
                height = styleBtnH,
                color = bg,
                radius = 4f,
                borderWidth = if (isStyleActive) 1f else 0f,
                borderColor = if (isStyleActive) palette.primary else Color4b.TRANSPARENT,
                pipeline = ClientRenderPipeline.POPUP_RECT
            )

            val col = if (isStyleActive) palette.primary else if (isHovered) Color4b.WHITE else palette.onSurfaceVariant
            Fonts.google_sans_medium.drawCenteredString(
                matrix = matrix,
                text = style.displayName,
                centerX = sx + styleBtnW * 0.5f,
                y = curY + 4f,
                size = 7.5f,
                color = col,
                shadow = false,
                pipeline = ClientRenderPipeline.POPUP_TEXT
            )
        }
        curY += styleBtnH + 8f

        // 2. CHROMA RGB RAINBOW TOGGLE
        val rainbowH = 18f
        val isRainbowActive = M3Theme.isRainbow
        val isRainbowHovered = mouseX >= x && mouseX <= x + contentW && mouseY >= curY && mouseY <= curY + rainbowH

        val rainbowBg = if (isRainbowActive) {
            palette.primaryContainer.with(a = 170)
        } else if (isRainbowHovered) {
            palette.surfaceContainerHighest.with(a = 180)
        } else {
            palette.surfaceContainer.with(a = 130)
        }

        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = x,
            y = curY,
            width = contentW,
            height = rainbowH,
            color = rainbowBg,
            radius = 4f,
            borderWidth = if (isRainbowActive) 1f else 0f,
            borderColor = if (isRainbowActive) palette.primary else Color4b.TRANSPARENT,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        val rainbowLabel = if (isRainbowActive) "Chroma RGB: Active" else "Chroma RGB: Off"
        val rainbowTextColor = if (isRainbowActive) palette.primary else palette.onSurface
        Fonts.google_sans_medium.drawString(
            matrix = matrix,
            text = rainbowLabel,
            x = x + 8f,
            y = curY + 4.5f,
            size = 7.5f,
            color = rainbowTextColor,
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        // Right side indicator dot
        val dotRadius = 3f
        val dotX = x + contentW - 10f
        val dotY = curY + rainbowH * 0.5f
        RenderUtils.roundedRect(
            matrix = matrix,
            x = dotX - dotRadius,
            y = dotY - dotRadius,
            width = dotRadius * 2f,
            height = dotRadius * 2f,
            color = if (isRainbowActive) palette.primary else palette.surfaceContainerHighest,
            radius = dotRadius,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )
        curY += rainbowH + 8f

        // Divider
        RenderUtils.rect(
            matrix = matrix,
            x = x,
            y = curY,
            width = contentW,
            height = 1f,
            color = Color4b(255, 255, 255, 14),
            pipeline = ClientRenderPipeline.POPUP_RECT
        )
        curY += 7f

        // 3. PRESETS (2 Columns Grid)
        val themes = M3Theme.themes
        renderSectionLabel(matrix, "PRESETS (${themes.size})", x, curY, palette)
        curY += 12f

        val gap = 4f
        val cardW = (contentW - gap) * 0.5f
        val cardH = 22f

        for (i in themes.indices) {
            val theme = themes[i]
            val col = i % 2
            val row = i / 2
            val cx = x + col * (cardW + gap)
            val cy = curY + row * (cardH + gap)

            val isSelected = theme.name.equals(M3Theme.activePresetName, ignoreCase = true)
            val isHovered = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + cardH

            // Card background
            val cardBg = if (isSelected) {
                palette.primaryContainer.with(a = 160)
            } else if (isHovered) {
                palette.surfaceContainerHighest.with(a = 180)
            } else {
                palette.surfaceContainer.with(a = 140)
            }

            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = cx,
                y = cy,
                width = cardW,
                height = cardH,
                color = cardBg,
                radius = 4f,
                borderWidth = if (isSelected) 1f else 0f,
                borderColor = if (isSelected) palette.primary else Color4b.TRANSPARENT,
                pipeline = ClientRenderPipeline.POPUP_RECT
            )

            // Mini dual-color swatch indicator bar on the left
            RenderUtils.roundedGradientRect(
                matrix = matrix,
                x = cx + 3.5f,
                y = cy + 4f,
                width = 3.5f,
                height = cardH - 8f,
                radius = 1.5f,
                topLeft = theme.primary,
                topRight = theme.primary,
                bottomRight = theme.secondary,
                bottomLeft = theme.secondary,
                pipeline = ClientRenderPipeline.POPUP_RECT
            )

            // Theme name
            val textColor = if (isSelected) palette.primary else if (isHovered) Color4b.WHITE else palette.onSurface
            Fonts.google_sans_medium.drawString(
                matrix = matrix,
                text = theme.name,
                x = cx + 10f,
                y = cy + 6.5f,
                size = 7.5f,
                color = textColor,
                shadow = false,
                pipeline = ClientRenderPipeline.POPUP_TEXT
            )

            // Right side checkmark icon if selected
            if (isSelected) {
                val iconSize = 9f
                LucideIcons.draw(
                    matrix = matrix,
                    codepoint = LucideIcons.CHECK,
                    x = cx + cardW - iconSize - 5f,
                    y = cy + (cardH - iconSize) * 0.5f,
                    size = iconSize,
                    color = palette.primary,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )
            }
        }

        val totalRows = (themes.size + 1) / 2
        curY += totalRows * (cardH + gap) + 6f
        totalContentHeight = curY - startY
    }

    private fun renderSectionLabel(matrix: Matrix4f, label: String, x: Float, y: Float, palette: M3Palette) {
        Fonts.google_sans_bold.drawString(
            matrix = matrix,
            text = label,
            x = x,
            y = y,
            size = 7f,
            color = palette.onSurfaceVariant.with(a = 180),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )
    }

    // =================================================================
    // INPUT HANDLING
    // =================================================================

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (!isOpen && slideAnim.value <= 0.05f) return false

        val drawerX = currentDrawerX
        if (mouseX < drawerX) {
            // Click outside drawer -> close
            isOpen = false
            playClick()
            return true
        }

        if (button != 0) return true

        // 1. Close button
        val closeBtnSize = 16f
        val closeBtnX = drawerX + WIDTH - closeBtnSize - 8f
        val closeBtnY = 9f
        if (mouseX >= closeBtnX && mouseX <= closeBtnX + closeBtnSize &&
            mouseY >= closeBtnY && mouseY <= closeBtnY + closeBtnSize) {
            isOpen = false
            playClick()
            return true
        }

        val contentW = WIDTH - 16f
        val x = drawerX + 8f
        val contentY = 34f
        val curScroll = scrollAnim.value
        var curY = contentY + 6f + curScroll

        // Style Selector clicks
        curY += 12f
        val styleBtnH = 17f
        val styleGap = 3f
        val styleBtnW = (contentW - styleGap * 2f) / 3f
        val styles = M3Theme.BackgroundStyle.entries
        for (i in styles.indices) {
            val sx = x + i * (styleBtnW + styleGap)
            if (mouseX >= sx && mouseX <= sx + styleBtnW && mouseY >= curY && mouseY <= curY + styleBtnH) {
                M3Theme.backgroundStyle = styles[i]
                ConfigManager.saveConfigAsync()
                playClick()
                return true
            }
        }
        curY += styleBtnH + 8f

        // Chroma RGB button clicks
        val rainbowH = 18f
        if (mouseX >= x && mouseX <= x + contentW && mouseY >= curY && mouseY <= curY + rainbowH) {
            M3Theme.isRainbow = !M3Theme.isRainbow
            ConfigManager.saveConfigAsync()
            playClick()
            return true
        }
        curY += rainbowH + 8f

        // Divider
        curY += 7f

        // Presets Grid clicks
        curY += 12f
        val themes = M3Theme.themes
        val gap = 4f
        val cardW = (contentW - gap) * 0.5f
        val cardH = 22f

        for (i in themes.indices) {
            val col = i % 2
            val row = i / 2
            val cx = x + col * (cardW + gap)
            val cy = curY + row * (cardH + gap)

            if (mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + cardH) {
                M3Theme.setPreset(themes[i].name)
                ConfigManager.saveConfigAsync()
                playClick()
                return true
            }
        }

        return true
    }

    fun mouseReleased(button: Int): Boolean = false

    fun mouseDragged(mouseX: Double, mouseY: Double, button: Int): Boolean = false

    fun mouseScrolled(mouseX: Double, mouseY: Double, deltaY: Double): Boolean {
        if (!isOpen && slideAnim.value <= 0.05f) return false
        val drawerX = lastScreenW - (WIDTH * slideAnim.value)
        if (mouseX < drawerX) return false
        val step = 26f
        scrollAnim.target = clampScroll(scrollAnim.target + deltaY.toFloat() * step, lastScreenH - 34f)
        return true
    }
}
