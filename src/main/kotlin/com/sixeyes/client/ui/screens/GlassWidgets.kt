package com.sixeyes.client.ui.screens

import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.title.Spring
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.VulkanShapes
import com.sixeyes.client.util.render.font.Font
import com.sixeyes.client.util.render.font.Fonts
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.CycleButton
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.ImageButton
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.contents.TranslatableContents
import org.joml.Matrix4f
import java.util.WeakHashMap
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Shared Liquid Glass widget & surface primitives used by the redesigned vanilla
 * screens (multiplayer server list, status screens, options & settings).
 * All colors derive dynamically from [M3Theme.current].
 */
object GlassWidgets {

    private val identityMatrix = Matrix4f()
    private val startNanos = System.nanoTime()

    class GlassButtonStyle(
        val icon: Int,
        val isPrimary: Boolean = false,
        val isDanger: Boolean = false,
        val isIconOnly: Boolean = false,
        val centerContent: Boolean = false
    )

    class GlassEditBoxStyle(
        val icon: Int = LucideIcons.SETTINGS
    )

    private val styles = WeakHashMap<AbstractWidget, GlassButtonStyle>()
    private val hovers = WeakHashMap<AbstractWidget, Spring>()
    private val editBoxStyles = WeakHashMap<EditBox, GlassEditBoxStyle>()
    private val rowSprings = WeakHashMap<Any, Spring>()
    private val scrollSprings = WeakHashMap<Any, Spring>()

    private val sessionPresence = Spring(0.0, 0.4, 0.85)
    private var currentTag: String? = null

    fun time(): Float = ((System.nanoTime() - startNanos) / 1.0e9).toFloat()

    fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /**
     * Marks the start of rendering for a redesigned screen. Call on every
     * frame; switching to a new tag restarts the fade-in animation, while
     * the same tag (resize of the same screen) keeps the current value.
     */
    fun beginScreen(tag: String) {
        if (tag != currentTag) {
            currentTag = tag
            sessionPresence.snap(0.0)
        }
        sessionPresence.setTarget(1.0)
    }

    fun presence(): Float = sessionPresence.getFloat().coerceIn(0f, 1f)

    // ------------------------------------------------------------------ //
    // Widget registry & helpers
    // ------------------------------------------------------------------ //

    fun widgetKey(widget: AbstractWidget): String {
        val contents = widget.message.contents
        if (contents is TranslatableContents) return contents.key
        return widget.message.string.lowercase()
    }

    /**
     * Splits `"Option: Value"` labels (such as [CycleButton] or sliders) into
     * `(label, value)` while ignoring colons inside URLs or trailing colons.
     */
    fun splitLabelValue(raw: String): Pair<String, String>? {
        val idx = raw.lastIndexOf(": ")
        if (idx <= 0 || idx + 2 >= raw.length) return null
        val label = raw.substring(0, idx).trim()
        val value = raw.substring(idx + 2).trim()
        if (label.isEmpty() || value.isEmpty()) return null
        return label to value
    }

    @JvmOverloads
    fun registerScreenButtons(
        screen: Screen,
        icons: Map<String, Int>,
        dangerKeys: Set<String> = emptySet(),
        primaryKeys: Set<String> = emptySet(),
        defaultIcon: Int = LucideIcons.SETTINGS,
        centerContent: Boolean = false
    ) {
        for (child in screen.children()) {
            if (child !is AbstractButton) continue
            val key = widgetKey(child)
            val icon = icons[key] ?: defaultIcon
            val iconOnly = child is ImageButton || (child.width <= 26 && child.height <= 26)
            styles[child] = GlassButtonStyle(
                icon = icon,
                isPrimary = key in primaryKeys,
                isDanger = key in dangerKeys,
                isIconOnly = iconOnly,
                centerContent = centerContent
            )
        }
    }

    fun registerEditBox(editBox: EditBox, icon: Int = LucideIcons.SEARCH) {
        editBoxStyles[editBox] = GlassEditBoxStyle(icon)
    }

    fun clearButtons() {
        styles.clear()
        hovers.clear()
        editBoxStyles.clear()
    }

    fun setStyle(widget: AbstractWidget, style: GlassButtonStyle) {
        styles[widget] = style
    }

    fun isStyled(widget: AbstractWidget): Boolean = styles.containsKey(widget)

    fun isStyledEditBox(editBox: EditBox): Boolean = editBoxStyles.containsKey(editBox)

    fun suppressOtherWidgets(
        screen: Screen,
        keep: (AbstractWidget) -> Boolean
    ) {
        for (child in screen.children()) {
            if (child is AbstractWidget && !keep(child)) {
                child.visible = false
                child.active = false
                child.setPosition(-9999, -9999)
            }
        }
    }

    // ------------------------------------------------------------------ //
    // Shared Liquid Glass surfaces
    // ------------------------------------------------------------------ //

    /**
     * Full-screen frosted atmospheric backdrop rendered over blurred vanilla
     * panorama/world content (via `extractMenuBackground`) or as a standalone canvas.
     */
    @JvmOverloads
    fun drawBackdrop(
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int,
        dangerTint: Boolean = false,
        scrimAlpha: Int = 132
    ) {
        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val p = presence()
            val w = width.toFloat()
            val h = height.toFloat()

            // Base vertical atmospheric tint derived from theme surfaceDim
            val baseTop = palette.surfaceDim.alpha((scrimAlpha * 0.92f * p).roundToInt().coerceIn(0, 255))
            val baseBottom = palette.surfaceContainerLowest.alpha(((scrimAlpha + 26) * p).roundToInt().coerceIn(0, 255))
            VulkanShapes.drawCustom(
                guiGraphics, 0f, 0f, w, h,
                0f, 0f, 0f, 0f,
                baseTop.argb, baseTop.argb, baseBottom.argb, baseBottom.argb
            )

            // Breathing dual chromatic glow cones (primary at top-center, tertiary/error below)
            val breathe = 0.5f + 0.5f * sin(time() * 0.65f)
            val primaryTone = if (dangerTint) palette.error else palette.primary
            val secondaryTone = if (dangerTint) palette.error else palette.tertiary
            val glowAlpha = (((if (dangerTint) 22f else 15f) + 8f * breathe) * p).roundToInt().coerceIn(0, 255)
            val secAlpha = (((if (dangerTint) 14f else 10f) + 5f * (1f - breathe)) * p).roundToInt().coerceIn(0, 255)

            val cx = w * 0.5f
            val glowW = width.coerceAtMost(760).toFloat()
            val topGlow = withAlpha(primaryTone.argb, glowAlpha)
            val botGlow = withAlpha(secondaryTone.argb, secAlpha)

            VulkanShapes.drawCustom(guiGraphics, cx - glowW, 0f, glowW, h, 0f, 0f, 0f, 0f, 0, topGlow, botGlow, 0)
            VulkanShapes.drawCustom(guiGraphics, cx, 0f, glowW, h, 0f, 0f, 0f, 0f, topGlow, 0, 0, botGlow)

            // Soft top & bottom framing vignette
            val edgeTop = (42 * p).roundToInt().coerceIn(0, 255) shl 24
            val edgeBot = (56 * p).roundToInt().coerceIn(0, 255) shl 24
            VulkanShapes.drawCustom(guiGraphics, 0f, 0f, w, h * 0.16f, 0f, 0f, 0f, 0f, edgeTop, edgeTop, 0, 0)
            VulkanShapes.drawCustom(guiGraphics, 0f, h * 0.82f, w, h * 0.18f, 0f, 0f, 0f, 0f, 0, 0, edgeBot, edgeBot)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /** Bold uppercase screen title with a fading gradient accent line and subtitle. */
    fun drawHeader(
        guiGraphics: GuiGraphicsExtractor,
        title: String,
        subtitle: String,
        x: Float,
        y: Float,
        w: Float
    ) {
        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val p = presence()

            val titleAlpha = (250 * p).roundToInt().coerceIn(0, 255)
            Fonts.google_sans_bold.drawString(
                identityMatrix, title, x, y, 13f,
                palette.onSurface.alpha(titleAlpha)
            )

            val linePulse = 140f + 60f * sin(time() * 1.6f)
            val lineAlpha = (linePulse * p).roundToInt().coerceIn(0, 255)
            val cLeft = palette.primary.alpha(lineAlpha).argb
            val cMid = palette.tertiary.alpha((lineAlpha * 0.7f).roundToInt()).argb
            val cFade = palette.tertiary.alpha(0).argb
            VulkanShapes.drawCustom(
                guiGraphics,
                x, y + 18f, w * 0.65f, 1.5f,
                0.75f, 0f, 0f, 0.75f,
                cLeft, cMid, cMid, cLeft
            )
            VulkanShapes.drawCustom(
                guiGraphics,
                x + w * 0.65f, y + 18f, w * 0.35f, 1.5f,
                0f, 0.75f, 0.75f, 0f,
                cMid, cFade, cFade, cMid
            )

            val subAlpha = (190 * p).roundToInt().coerceIn(0, 255)
            Fonts.google_sans_regular.drawString(
                identityMatrix, subtitle, x, y + 24f, 8.5f,
                palette.onSurfaceVariant.alpha(subAlpha)
            )
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /**
     * Compact frosted glass header bar for top-of-screen banners (server list,
     * options) with icon chip, title/subtitle, and an optional right-side badge.
     */
    fun drawScreenHeaderBar(
        guiGraphics: GuiGraphicsExtractor,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        icon: Int,
        title: String,
        subtitle: String? = null,
        badgeText: String? = null,
        extraRightPills: List<Pair<String, Boolean>> = emptyList(),
        compact: Boolean = false
    ) {
        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val p = presence()
            val radius = (h * 0.38f).coerceIn(8f, 14f)

            drawCardInternal(guiGraphics, x, y, w, h, radius, accentTint = 0.06f, p = p)

            val iconBoxSize = (h - 10f).coerceIn(18f, 26f)
            val iconX = x + 7f
            val iconY = y + (h - iconBoxSize) / 2f
            val chipBg = palette.primaryContainer.alpha((165 * p).roundToInt().coerceIn(0, 255))
            val chipBorder = palette.primary.alpha((130 * p).roundToInt().coerceIn(0, 255))
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, iconX, iconY, iconBoxSize, iconBoxSize,
                chipBg, iconBoxSize * 0.35f, 0.9f, chipBorder
            )
            LucideIcons.drawIcon(
                guiGraphics, icon,
                iconX + iconBoxSize / 2f, iconY + iconBoxSize / 2f,
                if (compact) 9.5f else 11f,
                palette.onPrimaryContainer.alpha((245 * p).roundToInt().coerceIn(0, 255)).argb
            )

            // Right-aligned badges & pills
            var cursorRight = x + w - 7f
            if (!badgeText.isNullOrEmpty()) {
                val bw = drawMiniPillInternal(
                    guiGraphics, badgeText, cursorRight, y + h / 2f,
                    accent = true, alignRight = true, p = p, compact = compact
                )
                cursorRight -= bw + 5f
            }
            for ((pillLabel, isAccent) in extraRightPills.asReversed()) {
                val pw = drawMiniPillInternal(
                    guiGraphics, pillLabel, cursorRight, y + h / 2f,
                    accent = isAccent, alignRight = true, p = p, compact = compact
                )
                cursorRight -= pw + 5f
            }

            // Title + optional subtitle clipped safely before right pills
            val textX = iconX + iconBoxSize + 8f
            val maxTextW = (cursorRight - textX - 6f).coerceAtLeast(30f)
            val titleSize = if (compact) 9.5f else 10.5f
            val titleFont = Fonts.google_sans_bold
            val fittedTitle = fitLabel(titleFont, title, maxTextW, baseSize = titleSize, minSize = 7.5f)
            val titleH = titleFont.height(fittedTitle.size)

            if (subtitle.isNullOrEmpty() || compact) {
                val ty = y + (h - titleH) / 2f - 1f
                titleFont.drawString(
                    identityMatrix, fittedTitle.text, textX, ty, fittedTitle.size,
                    palette.onSurface.alpha((245 * p).roundToInt().coerceIn(0, 255))
                )
            } else {
                val subFont = Fonts.google_sans_regular
                val fittedSub = fitLabel(subFont, subtitle, maxTextW, baseSize = 7.8f, minSize = 6.8f)
                val subH = subFont.height(fittedSub.size)
                val totalTextH = titleH + subH + 1f
                val startY = y + (h - totalTextH) / 2f - 1f
                titleFont.drawString(
                    identityMatrix, fittedTitle.text, textX, startY, fittedTitle.size,
                    palette.onSurface.alpha((248 * p).roundToInt().coerceIn(0, 255))
                )
                subFont.drawString(
                    identityMatrix, fittedSub.text, textX, startY + titleH + 1f, fittedSub.size,
                    palette.onSurfaceVariant.alpha((195 * p).roundToInt().coerceIn(0, 255))
                )
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /**
     * Multi-layered Liquid Glass card with two-step ambient shadow, top-to-bottom
     * surface luminance gradient, specular top rim sheen, and optional theme glow.
     */
    @JvmOverloads
    fun drawCard(
        guiGraphics: GuiGraphicsExtractor,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        radius: Float = 14f,
        accentTint: Float = 0.04f,
        glowColor: Color4b? = null
    ) {
        RenderUtils.currentGraphics = guiGraphics
        try {
            drawCardInternal(guiGraphics, x, y, w, h, radius, accentTint, presence(), glowColor)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    private fun drawCardInternal(
        guiGraphics: GuiGraphicsExtractor,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        radius: Float,
        accentTint: Float,
        p: Float,
        glowColor: Color4b? = null
    ) {
        if (w <= 1f || h <= 1f) return
        val palette = M3Theme.current
        val r = radius.coerceAtMost(minOf(w, h) * 0.5f)

        // Two-step ambient shadow
        VulkanShapes.drawRoundedRect(
            guiGraphics, x - 1f, y + 4f, w + 2f, h + 1f,
            Color4b(0, 0, 0, (44 * p).roundToInt().coerceIn(0, 255)), r + 1f
        )
        VulkanShapes.drawRoundedRect(
            guiGraphics, x, y + 1.8f, w, h,
            Color4b(0, 0, 0, (72 * p).roundToInt().coerceIn(0, 255)), r
        )

        val tintTarget = glowColor ?: palette.primary
        val topFill = palette.surfaceContainerHigh
            .interpolateTo(palette.surfaceBright, 0.16)
            .interpolateTo(tintTarget, accentTint.toDouble().coerceIn(0.0, 0.5))
            .alpha((218 * p).roundToInt().coerceIn(0, 255))
        val botFill = palette.surfaceContainerLow
            .interpolateTo(tintTarget, (accentTint * 0.35).coerceIn(0.0, 0.3))
            .alpha((210 * p).roundToInt().coerceIn(0, 255))

        val borderBase = glowColor?.interpolateTo(Color4b(255, 255, 255), 0.45)
            ?: palette.outlineVariant.interpolateTo(Color4b(255, 255, 255), 0.35)
        val border = borderBase.alpha(((if (glowColor != null) 74 else 42) * p).roundToInt().coerceIn(0, 255))

        VulkanShapes.drawCustom(
            guiGraphics, x, y, w, h,
            r, r, r, r,
            topFill.argb, topFill.argb, botFill.argb, botFill.argb,
            1.0f, border.argb
        )

        // Specular top glass rim sheen fading smoothly toward corners
        val sheenInset = (r * 0.7f).coerceAtLeast(6f)
        val sheenW = w - sheenInset * 2f
        if (sheenW > 12f) {
            val sheenCol = Color4b(255, 255, 255, (52 * p).roundToInt().coerceIn(0, 255)).argb
            val halfW = sheenW * 0.5f
            VulkanShapes.drawCustom(
                guiGraphics, x + sheenInset, y + 0.8f, halfW, 1.0f,
                0f, 0f, 0f, 0f, 0, sheenCol, sheenCol, 0
            )
            VulkanShapes.drawCustom(
                guiGraphics, x + sheenInset + halfW, y + 0.8f, halfW, 1.0f,
                0f, 0f, 0f, 0f, sheenCol, 0, 0, sheenCol
            )
        }
    }

    /** Translucent frosted panel used as container behind selection lists. */
    fun drawListPanel(
        guiGraphics: GuiGraphicsExtractor,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        radius: Float = 14f
    ) {
        if (w <= 4f || h <= 4f) return
        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val p = presence()
            val r = radius.coerceAtMost(minOf(w, h) * 0.5f)

            VulkanShapes.drawRoundedRect(
                guiGraphics, x, y + 2.5f, w, h,
                Color4b(0, 0, 0, (46 * p).roundToInt().coerceIn(0, 255)), r
            )

            val topFill = palette.surfaceContainerLow
                .interpolateTo(palette.surfaceContainer, 0.35)
                .alpha((158 * p).roundToInt().coerceIn(0, 255))
            val botFill = palette.surfaceContainerLowest
                .alpha((172 * p).roundToInt().coerceIn(0, 255))
            val border = palette.outlineVariant
                .interpolateTo(Color4b(255, 255, 255), 0.25)
                .alpha((38 * p).roundToInt().coerceIn(0, 255))

            VulkanShapes.drawCustom(
                guiGraphics, x, y, w, h,
                r, r, r, r,
                topFill.argb, topFill.argb, botFill.argb, botFill.argb,
                1.0f, border.argb
            )
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /** Glass list item row card with smooth spring hover and glowing selection indicator. */
    fun drawListRowCard(
        guiGraphics: GuiGraphicsExtractor,
        rowKey: Any,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        hovered: Boolean,
        selected: Boolean,
        radius: Float = 10f
    ) {
        if (w <= 4f || h <= 4f) return
        val spring = rowSprings.computeIfAbsent(rowKey) { Spring(0.0, 0.26, 0.8) }
        val target = when {
            selected -> 1.0
            hovered -> 0.72
            else -> 0.0
        }
        val state = spring.setTarget(target).getFloat().coerceIn(0f, 1.1f)

        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val p = presence()
            val r = radius.coerceAtMost(minOf(w, h) * 0.45f)

            val activeFill = if (selected) {
                palette.surfaceContainerHigh.interpolateTo(palette.primaryContainer, 0.38)
                    .alpha((198 * p).roundToInt().coerceIn(0, 255))
            } else {
                palette.surfaceContainerHigh.interpolateTo(palette.surfaceBright, 0.16)
                    .alpha((168 * p).roundToInt().coerceIn(0, 255))
            }
            val idleFill = palette.surfaceContainer.alpha((118 * p).roundToInt().coerceIn(0, 255))
            val topColor = idleFill.interpolateTo(activeFill, state.toDouble().coerceIn(0.0, 1.0))
            val botColor = topColor.interpolateTo(palette.surfaceContainerLow.alpha(topColor.a), 0.25)

            val borderColor = when {
                selected -> palette.primary.interpolateTo(Color4b(255, 255, 255), 0.22)
                    .alpha(((140 + 95 * state) * p).roundToInt().coerceIn(0, 255))
                hovered -> palette.primary.interpolateTo(Color4b(255, 255, 255), 0.45)
                    .alpha(((60 + 90 * state) * p).roundToInt().coerceIn(0, 255))
                else -> palette.outlineVariant.interpolateTo(Color4b(255, 255, 255), 0.35)
                    .alpha((54 * p).roundToInt().coerceIn(0, 255))
            }

            VulkanShapes.drawCustom(
                guiGraphics, x, y, w, h,
                r, r, r, r,
                topColor.argb, topColor.argb, botColor.argb, botColor.argb,
                1.05f, borderColor.argb
            )

            if (selected) {
                val pillH = (h - 10f).coerceIn(8f, 22f)
                val pillY = y + (h - pillH) * 0.5f
                VulkanShapes.drawRoundedRect(
                    guiGraphics, x + 2.5f, pillY, 2.8f, pillH,
                    palette.primary.alpha((235 * p).roundToInt().coerceIn(0, 255)),
                    1.4f
                )
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /** Sleek frosted capsule scrollbar replacing vanilla sprites. */
    fun drawScrollbar(
        guiGraphics: GuiGraphicsExtractor,
        scrollKey: Any,
        x: Float,
        trackTop: Float,
        trackHeight: Float,
        thumbTop: Float,
        thumbHeight: Float,
        hovered: Boolean,
        scrolling: Boolean
    ) {
        if (trackHeight <= 4f || thumbHeight <= 2f) return
        val spring = scrollSprings.computeIfAbsent(scrollKey) { Spring(0.0, 0.28, 0.8) }
        val active = spring.setTarget(if (scrolling || hovered) 1.0 else 0.0).getFloat().coerceIn(0f, 1.1f)

        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val p = presence()
            val barW = 4.2f + active * 1.4f
            val barX = x + (6f - barW) * 0.5f

            // Subtle glass track groove
            VulkanShapes.drawRoundedRect(
                guiGraphics, barX, trackTop, barW, trackHeight,
                palette.surfaceContainerLowest.alpha(((70 + active * 35) * p).roundToInt().coerceIn(0, 255)),
                barW * 0.5f
            )

            // Luminous thumb
            val clampedThumbTop = thumbTop.coerceIn(trackTop, trackTop + trackHeight - thumbHeight)
            val topCol = palette.onSurfaceVariant
                .interpolateTo(palette.primary, (0.35 + active * 0.6).coerceIn(0.0, 1.0))
                .alpha(((145 + active * 95) * p).roundToInt().coerceIn(0, 255))
            val botCol = palette.primary
                .interpolateTo(palette.tertiary, 0.45)
                .alpha(((160 + active * 90) * p).roundToInt().coerceIn(0, 255))

            VulkanShapes.drawCustom(
                guiGraphics, barX, clampedThumbTop, barW, thumbHeight.coerceAtLeast(10f),
                barW * 0.5f, barW * 0.5f, barW * 0.5f, barW * 0.5f,
                topCol.argb, topCol.argb, botCol.argb, botCol.argb
            )
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /**
     * Liquid Glass progress bar. Pass a non-null `progress` (`0f..1f`) for
     * determinate fill with shimmer, or `null` for a smooth indeterminate comet.
     */
    fun drawProgressBar(
        guiGraphics: GuiGraphicsExtractor,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        progress: Float?,
        alpha: Float = 1f
    ) {
        if (w <= 4f || h <= 1f) return
        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val r = h * 0.5f

            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, x, y, w, h,
                palette.surfaceContainerLowest.alpha((210 * alpha).roundToInt().coerceIn(0, 255)),
                r, 0.9f,
                Color4b(255, 255, 255, (32 * alpha).roundToInt().coerceIn(0, 255))
            )

            val pad = 1.5f
            val innerW = (w - pad * 2f).coerceAtLeast(2f)
            val innerH = (h - pad * 2f).coerceAtLeast(2f)
            val innerR = innerH * 0.5f

            if (progress == null) {
                // Indeterminate smooth comet sweep
                val segW = (innerW * 0.34f).coerceIn(24f, innerW * 0.6f)
                val travel = innerW - segW
                val phase = 0.5f - 0.5f * cos(time() * 2.2f)
                val segX = x + pad + travel * phase
                val cStart = palette.primary.alpha((165 * alpha).roundToInt().coerceIn(0, 255)).argb
                val cEnd = palette.tertiary.alpha((245 * alpha).roundToInt().coerceIn(0, 255)).argb
                VulkanShapes.drawCustom(
                    guiGraphics, segX, y + pad, segW, innerH,
                    innerR, innerR, innerR, innerR,
                    cStart, cEnd, cEnd, cStart
                )
            } else {
                val clamped = progress.coerceIn(0f, 1f)
                val fillW = (innerW * clamped)
                if (fillW > 0.5f) {
                    val safeW = fillW.coerceAtLeast(innerH).coerceAtMost(innerW)
                    val cLeft = palette.primary.alpha((220 * alpha).roundToInt().coerceIn(0, 255)).argb
                    val cRight = palette.tertiary.alpha((245 * alpha).roundToInt().coerceIn(0, 255)).argb
                    VulkanShapes.drawCustom(
                        guiGraphics, x + pad, y + pad, safeW, innerH,
                        innerR, innerR, innerR, innerR,
                        cLeft, cRight, cRight, cLeft
                    )

                    // Travelling specular glint inside filled bar
                    if (safeW > 20f) {
                        val glintW = (safeW * 0.25f).coerceIn(10f, 32f)
                        val tNorm = (time() * 0.7f) % 1.0f
                        val glintX = x + pad + (safeW - glintW) * tNorm
                        val glintAlpha = (75 * alpha).roundToInt().coerceIn(0, 255)
                        VulkanShapes.drawRoundedRect(
                            guiGraphics, glintX, y + pad + 0.5f, glintW, (innerH - 1f).coerceAtLeast(1f),
                            Color4b(255, 255, 255, glintAlpha), innerR
                        )
                    }
                }
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /** Dual-ring orbital Liquid Glass spinner used on connect / loading screens. */
    @JvmOverloads
    fun drawSpinner(
        guiGraphics: GuiGraphicsExtractor,
        cx: Float,
        cy: Float,
        radius: Float,
        alpha: Float,
        danger: Boolean = false
    ) {
        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val t = time()
            val primaryTone = if (danger) palette.error else palette.primary
            val secondaryTone = if (danger) palette.error else palette.tertiary

            // Soft central aura core
            val corePulse = 0.55f + 0.45f * sin(t * 2.6f)
            val coreSize = radius * 0.36f
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                cx - coreSize * 0.5f, cy - coreSize * 0.5f, coreSize, coreSize,
                primaryTone.alpha((alpha * 0.28f * corePulse).roundToInt().coerceIn(0, 255)),
                coreSize * 0.5f
            )

            // Outer comet ring (10 dots)
            val outerCount = 10
            val outerSpeed = t * 2.5f
            for (i in 0 until outerCount) {
                val frac = i.toFloat() / outerCount.toFloat()
                val angle = outerSpeed + frac * (Math.PI.toFloat() * 2f)
                val dx = radius * cos(angle)
                val dy = radius * sin(angle) * 0.75f
                val pulse = 0.5f + 0.5f * sin(angle - outerSpeed)
                val dotAlpha = (alpha * (0.24f + 0.76f * pulse)).roundToInt().coerceIn(0, 255)
                val size = 2.0f + 1.5f * pulse
                VulkanShapes.drawRoundedRect(
                    guiGraphics,
                    cx + dx - size / 2f, cy + dy - size / 2f, size, size,
                    primaryTone.alpha(dotAlpha), size / 2f
                )
            }

            // Inner counter-rotating accent dots (6 dots)
            val innerRadius = radius * 0.52f
            val innerCount = 6
            val innerSpeed = -t * 1.9f
            for (i in 0 until innerCount) {
                val angle = innerSpeed + i * (Math.PI.toFloat() * 2f / innerCount)
                val dx = innerRadius * cos(angle)
                val dy = innerRadius * sin(angle) * 0.75f
                val pulse = 0.5f + 0.5f * cos(angle - innerSpeed)
                val dotAlpha = (alpha * (0.2f + 0.6f * pulse)).roundToInt().coerceIn(0, 255)
                val size = 1.6f + 0.9f * pulse
                VulkanShapes.drawRoundedRect(
                    guiGraphics,
                    cx + dx - size / 2f, cy + dy - size / 2f, size, size,
                    secondaryTone.alpha(dotAlpha), size / 2f
                )
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /** Capsule label used for status badges and pills. */
    fun drawPill(
        guiGraphics: GuiGraphicsExtractor,
        text: String,
        cx: Float,
        y: Float,
        alpha: Float,
        accent: Boolean = false
    ) {
        RenderUtils.currentGraphics = guiGraphics
        try {
            val palette = M3Theme.current
            val font = Fonts.google_sans_medium
            val size = 8.5f
            val textW = font.width(text, size)
            val textH = font.height(size)
            val padH = 11f
            val pillH = textH + 9f
            val pillW = textW + padH * 2f
            val x = cx - pillW / 2f

            val a = (alpha * 255f).roundToInt().coerceIn(0, 255)
            VulkanShapes.drawRoundedRect(
                guiGraphics, x, y + 2f, pillW, pillH,
                Color4b(0, 0, 0, (68 * alpha).roundToInt().coerceIn(0, 255)),
                pillH / 2f
            )
            val bg = if (accent) {
                palette.surfaceContainerHigh.interpolateTo(palette.primaryContainer, 0.45)
                    .alpha((215 * alpha).roundToInt().coerceIn(0, 255))
            } else {
                palette.surfaceContainerHigh.alpha((200 * alpha).roundToInt().coerceIn(0, 255))
            }
            val border = if (accent) {
                palette.primary.alpha((195 * alpha).roundToInt().coerceIn(0, 255))
            } else {
                palette.outlineVariant.interpolateTo(Color4b(255, 255, 255), 0.35)
                    .alpha((64 * alpha).roundToInt().coerceIn(0, 255))
            }
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics, x, y, pillW, pillH,
                bg, pillH / 2f, 1f, border
            )
            val textColor = if (accent) {
                palette.onPrimaryContainer.interpolateTo(palette.primary, 0.45).alpha(a)
            } else {
                palette.onSurface.alpha((235 * alpha).roundToInt().coerceIn(0, 255))
            }
            font.drawString(identityMatrix, text, x + padH, y + (pillH - textH) / 2f - 1f, size, textColor)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    private fun drawMiniPillInternal(
        guiGraphics: GuiGraphicsExtractor,
        text: String,
        anchorX: Float,
        centerY: Float,
        accent: Boolean,
        alignRight: Boolean,
        p: Float,
        compact: Boolean
    ): Float {
        val palette = M3Theme.current
        val font = Fonts.google_sans_semi
        val size = if (compact) 6.8f else 7.4f
        val textW = font.width(text, size)
        val textH = font.height(size)
        val padX = if (compact) 6.5f else 8f
        val pillH = textH + (if (compact) 5f else 6f)
        val pillW = textW + padX * 2f
        val x = if (alignRight) anchorX - pillW else anchorX
        val y = centerY - pillH * 0.5f

        val bg = if (accent) {
            palette.primaryContainer.alpha((165 * p).roundToInt().coerceIn(0, 255))
        } else {
            palette.surfaceContainerHighest.alpha((165 * p).roundToInt().coerceIn(0, 255))
        }
        val border = if (accent) {
            palette.primary.alpha((135 * p).roundToInt().coerceIn(0, 255))
        } else {
            palette.outlineVariant.alpha((95 * p).roundToInt().coerceIn(0, 255))
        }
        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics, x, y, pillW, pillH,
            bg, pillH * 0.5f, 0.85f, border
        )
        val fg = if (accent) {
            palette.onPrimaryContainer.alpha((240 * p).roundToInt().coerceIn(0, 255))
        } else {
            palette.onSurfaceVariant.alpha((230 * p).roundToInt().coerceIn(0, 255))
        }
        font.drawString(identityMatrix, text, x + padX, y + (pillH - textH) * 0.5f - 0.8f, size, fg)
        return pillW
    }

    // ------------------------------------------------------------------ //
    // Button, CycleButton, Slider & EditBox rendering
    // ------------------------------------------------------------------ //

    fun renderButton(button: AbstractButton, guiGraphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val style = styles[button] ?: return
        val hover = hovers.computeIfAbsent(button) { Spring(0.0, 0.28, 0.78) }
        val target = when {
            !button.isActive -> 0.0
            button.isHovered -> 1.0
            button.isFocused -> 0.45
            else -> 0.0
        }
        val h = hover.setTarget(target).getFloat().coerceIn(0f, 1.2f)

        val font = Fonts.google_sans_medium
        val text = button.message.string
        val isIconOnly = style.isIconOnly || button is ImageButton || button.width <= 26 || text.isEmpty()

        val grow = minOf(1.5f, minOf(button.width.toFloat(), button.height.toFloat()) * 0.065f) * h
        val gx = button.x - grow
        val gy = button.y - grow * 0.65f
        val gw = button.width + grow * 2.0f
        val gh = button.height + grow * 1.3f
        val radius = gh / 2.0f

        val palette = M3Theme.current
        val alphaMultiplier = button.alpha * (if (button.isActive) 1.0f else 0.46f)
        val baseAlpha = ((188 + h * 46) * alphaMultiplier).roundToInt().coerceIn(0, 255)

        val topColor: Color4b
        val bottomColor: Color4b
        val borderColor: Color4b
        val iconColor: Color4b
        val textColor: Color4b

        when {
            style.isPrimary -> {
                val baseTop = palette.primaryContainer.interpolateTo(palette.primary, 0.14 + h * 0.22)
                val baseBot = palette.primaryContainer.darker()
                topColor = baseTop.alpha(baseAlpha)
                bottomColor = baseBot.alpha(baseAlpha)
                borderColor = palette.primary.interpolateTo(Color4b(255, 255, 255), 0.18 + h * 0.2)
                    .alpha(((125 + h * 95) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                val fg = palette.onPrimaryContainer.interpolateTo(Color4b(255, 255, 255), 0.15 + h * 0.25)
                val fgAlpha = ((235 + h * 20) * alphaMultiplier).roundToInt().coerceIn(0, 255)
                iconColor = fg.alpha(fgAlpha)
                textColor = iconColor
            }
            style.isDanger -> {
                val darkRuby = palette.surfaceContainerLowest.interpolateTo(palette.error, 0.28 + h * 0.24)
                val rubyBot = palette.surfaceContainerLowest.interpolateTo(palette.error, 0.16 + h * 0.14)
                topColor = darkRuby.alpha(baseAlpha)
                bottomColor = rubyBot.alpha(baseAlpha)
                borderColor = palette.error.interpolateTo(Color4b(255, 190, 200), 0.15)
                    .alpha(((85 + h * 110) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                val fg = palette.error.interpolateTo(Color4b(255, 225, 230), 0.48 + h * 0.22)
                iconColor = fg.alpha(((210 + h * 45) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                textColor = iconColor
            }
            else -> {
                val hoverTint = palette.surfaceContainerHighest.interpolateTo(palette.primaryContainer, 0.18)
                val baseTop = palette.surfaceContainerHigh
                    .interpolateTo(palette.surfaceBright, 0.12)
                    .interpolateTo(hoverTint, (h * 0.85f).toDouble().coerceIn(0.0, 1.0))
                val baseBot = palette.surfaceContainer
                    .interpolateTo(palette.surfaceContainerHigh, (h * 0.6f).toDouble().coerceIn(0.0, 1.0))
                topColor = baseTop.alpha(baseAlpha)
                bottomColor = baseBot.alpha(baseAlpha)
                borderColor = palette.outlineVariant
                    .interpolateTo(if (h > 0.2f) palette.primary else Color4b(255, 255, 255), 0.28 + h * 0.35)
                    .alpha(((42 + h * 72) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                iconColor = palette.onSurface
                    .interpolateTo(palette.primary, 0.25 + h * 0.35)
                    .alpha(((195 + h * 60) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                textColor = palette.onSurface
                    .alpha(((224 + h * 31) * alphaMultiplier).roundToInt().coerceIn(0, 255))
            }
        }

        RenderUtils.currentGraphics = guiGraphics
        try {
            // Soft drop shadow
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                gx, gy + 1.8f, gw, gh,
                Color4b(0, 0, 0, (62 * alphaMultiplier).roundToInt().coerceIn(0, 255)),
                radius
            )
            // Gradient glass body + rim
            VulkanShapes.drawCustom(
                guiGraphics,
                gx, gy, gw, gh,
                radius, radius, radius, radius,
                topColor.argb, topColor.argb, bottomColor.argb, bottomColor.argb,
                1.0f, borderColor.argb
            )
            // Subtle top specular highlight on hover / primary
            val sheenInset = (radius * 0.65f).coerceAtLeast(6f)
            val sheenW = gw - sheenInset * 2f
            if (sheenW > 10f && alphaMultiplier > 0.3f) {
                val sheenAlpha = ((28 + h * 34) * alphaMultiplier).roundToInt().coerceIn(0, 255)
                val sheen = Color4b(255, 255, 255, sheenAlpha).argb
                val halfW = sheenW * 0.5f
                VulkanShapes.drawCustom(guiGraphics, gx + sheenInset, gy + 0.8f, halfW, 0.9f, 0f, 0f, 0f, 0f, 0, sheen, sheen, 0)
                VulkanShapes.drawCustom(guiGraphics, gx + sheenInset + halfW, gy + 0.8f, halfW, 0.9f, 0f, 0f, 0f, 0f, sheen, 0, 0, sheen)
            }

            val iconSize = 10.0f
            if (isIconOnly) {
                LucideIcons.drawIcon(
                    guiGraphics,
                    style.icon,
                    gx + gw / 2.0f, gy + gh / 2.0f,
                    iconSize,
                    iconColor.argb
                )
            } else {
                val cycleSplit = if (button is CycleButton<*> && !style.centerContent && gw >= 115f) {
                    splitLabelValue(text)
                } else {
                    null
                }

                if (cycleSplit != null) {
                    renderIconAndSplitLabel(
                        guiGraphics, style.icon, cycleSplit.first, cycleSplit.second,
                        gx, gy, gw, gh, iconColor, textColor, alphaMultiplier
                    )
                } else {
                    val iconGap = 5.0f
                    val maxTextW = if (style.centerContent) {
                        (gw - 16.0f - iconSize - iconGap).coerceAtLeast(10.0f)
                    } else {
                        (gw - 28.0f - 8.0f).coerceAtLeast(10.0f)
                    }
                    val fitted = fitLabel(font, text, maxTextW)
                    val iconCenterX: Float
                    val textX: Float
                    if (style.centerContent) {
                        val contentW = iconSize + iconGap + fitted.width
                        val startX = gx + (gw - contentW) / 2.0f
                        iconCenterX = startX + iconSize / 2.0f
                        textX = startX + iconSize + iconGap
                    } else {
                        iconCenterX = gx + 15.0f
                        textX = gx + 28.0f
                    }

                    LucideIcons.drawIcon(
                        guiGraphics,
                        style.icon,
                        iconCenterX, gy + gh / 2.0f,
                        iconSize,
                        iconColor.argb
                    )

                    val textH = font.height(fitted.size)
                    val textY = gy + gh / 2.0f - textH / 2.0f - 1.0f
                    font.drawString(identityMatrix, fitted.text, textX, textY, fitted.size, textColor)
                }
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    fun renderSlider(
        slider: AbstractWidget,
        value: Double,
        guiGraphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int
    ) {
        val style = styles[slider] ?: GlassButtonStyle(icon = LucideIcons.SLIDERS)
        val hover = hovers.computeIfAbsent(slider) { Spring(0.0, 0.28, 0.78) }
        val h = hover.setTarget(
            when {
                !slider.isActive -> 0.0
                slider.isHovered -> 1.0
                slider.isFocused -> 0.45
                else -> 0.0
            }
        ).getFloat().coerceIn(0f, 1.2f)

        val grow = minOf(1.5f, minOf(slider.width.toFloat(), slider.height.toFloat()) * 0.065f) * h
        val gx = slider.x - grow
        val gy = slider.y - grow * 0.65f
        val gw = slider.width + grow * 2.0f
        val gh = slider.height + grow * 1.3f
        val radius = gh / 2.0f

        val palette = M3Theme.current
        val alphaMultiplier = slider.alpha * (if (slider.isActive) 1.0f else 0.46f)
        val baseAlpha = ((188 + h * 44) * alphaMultiplier).roundToInt().coerceIn(0, 255)

        val topColor = palette.surfaceContainerHigh
            .interpolateTo(palette.surfaceBright, 0.12)
            .interpolateTo(palette.primaryContainer, (h * 0.22f).toDouble().coerceIn(0.0, 1.0))
            .alpha(baseAlpha)
        val botColor = palette.surfaceContainer
            .interpolateTo(palette.surfaceContainerHigh, (h * 0.5f).toDouble().coerceIn(0.0, 1.0))
            .alpha(baseAlpha)
        val borderColor = palette.outlineVariant
            .interpolateTo(if (h > 0.2f) palette.primary else Color4b(255, 255, 255), 0.3 + h * 0.38)
            .alpha(((46 + h * 76) * alphaMultiplier).roundToInt().coerceIn(0, 255))
        val textColor = palette.onSurface.alpha(((228 + h * 27) * alphaMultiplier).roundToInt().coerceIn(0, 255))

        RenderUtils.currentGraphics = guiGraphics
        try {
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                gx, gy + 1.8f, gw, gh,
                Color4b(0, 0, 0, (60 * alphaMultiplier).roundToInt().coerceIn(0, 255)),
                radius
            )
            VulkanShapes.drawCustom(
                guiGraphics,
                gx, gy, gw, gh,
                radius, radius, radius, radius,
                topColor.argb, topColor.argb, botColor.argb, botColor.argb,
                1.0f, borderColor.argb
            )

            // Precision recessed bottom track + gradient fill + thumb (zero low-value squishing)
            val progress = value.toFloat().coerceIn(0f, 1f)
            val trackPadX = 11f
            val trackW = (gw - trackPadX * 2f).coerceAtLeast(12f)
            val trackH = 3.0f
            val trackX = gx + trackPadX
            val trackY = gy + gh - 5.2f

            VulkanShapes.drawRoundedRect(
                guiGraphics,
                trackX, trackY, trackW, trackH,
                palette.surfaceContainerLowest.alpha((195 * alphaMultiplier).roundToInt().coerceIn(0, 255)),
                trackH * 0.5f
            )

            val fillW = trackW * progress
            if (fillW > 0.5f) {
                val safeW = fillW.coerceAtLeast(trackH).coerceAtMost(trackW)
                val fillAlpha = ((205 + h * 45) * alphaMultiplier).roundToInt().coerceIn(0, 255)
                val cLeft = palette.primary.alpha(fillAlpha).argb
                val cRight = palette.tertiary.alpha(fillAlpha).argb
                VulkanShapes.drawCustom(
                    guiGraphics,
                    trackX, trackY, safeW, trackH,
                    trackH * 0.5f, trackH * 0.5f, trackH * 0.5f, trackH * 0.5f,
                    cLeft, cRight, cRight, cLeft
                )
            }

            // Glowing capsule thumb pip
            val thumbSize = 5.4f + h * 0.9f
            val thumbCenterX = (trackX + fillW).coerceIn(trackX + thumbSize * 0.5f, trackX + trackW - thumbSize * 0.5f)
            val thumbCenterY = trackY + trackH * 0.5f
            val thumbGlow = palette.primary.alpha(((110 + h * 90) * alphaMultiplier).roundToInt().coerceIn(0, 255))
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                thumbCenterX - thumbSize * 0.72f, thumbCenterY - thumbSize * 0.72f,
                thumbSize * 1.44f, thumbSize * 1.44f,
                thumbGlow, thumbSize * 0.72f
            )
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                thumbCenterX - thumbSize * 0.5f, thumbCenterY - thumbSize * 0.5f,
                thumbSize, thumbSize,
                Color4b(255, 255, 255, ((235 + h * 20) * alphaMultiplier).roundToInt().coerceIn(0, 255)),
                thumbSize * 0.5f
            )

            // Icon + label/value lifted slightly above bottom track
            val iconColor = palette.primary.interpolateTo(palette.onSurface, 0.15)
                .alpha(((205 + h * 50) * alphaMultiplier).roundToInt().coerceIn(0, 255))
            val contentCenterY = gy + (gh - 4.0f) * 0.5f
            LucideIcons.drawIcon(
                guiGraphics,
                style.icon,
                gx + 15.0f, contentCenterY,
                9.5f,
                iconColor.argb
            )

            val rawText = slider.message.string
            val split = if (gw >= 115f) splitLabelValue(rawText) else null
            if (split != null) {
                renderIconAndSplitLabel(
                    guiGraphics, style.icon, split.first, split.second,
                    gx, gy, gw, gh - 3.5f, iconColor, textColor, alphaMultiplier, drawIcon = false
                )
            } else {
                val font = Fonts.google_sans_medium
                val fitted = fitLabel(font, rawText, (gw - 28.0f - 8.0f).coerceAtLeast(10.0f), baseSize = 9.0f)
                val textH = font.height(fitted.size)
                val textY = contentCenterY - textH / 2.0f - 1.0f
                font.drawString(identityMatrix, fitted.text, gx + 28.0f, textY, fitted.size, textColor)
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /**
     * Glass input backdrop for styled [EditBox] fields. Vanilla text & selection
     * render right after via `MixinEditBox`.
     */
    fun renderEditBoxBackground(editBox: EditBox, guiGraphics: GuiGraphicsExtractor) {
        val style = editBoxStyles[editBox] ?: GlassEditBoxStyle(LucideIcons.SEARCH)
        val focusSpring = hovers.computeIfAbsent(editBox) { Spring(0.0, 0.25, 0.8) }
        val target = when {
            editBox.isFocused -> 1.0
            editBox.isHovered && editBox.isActive -> 0.45
            else -> 0.0
        }
        val f = focusSpring.setTarget(target).getFloat().coerceIn(0f, 1.15f)

        val palette = M3Theme.current
        val x = editBox.x.toFloat()
        val y = editBox.y.toFloat()
        val w = editBox.width.toFloat()
        val h = editBox.height.toFloat()
        val r = (h * 0.42f).coerceIn(7f, 11f)
        val alphaMul = if (editBox.isActive) 1.0f else 0.5f

        RenderUtils.currentGraphics = guiGraphics
        try {
            // Focus ambient halo
            if (f > 0.05f) {
                val haloColor = palette.primary.alpha((42 * f * alphaMul).roundToInt().coerceIn(0, 255))
                VulkanShapes.drawRoundedRect(guiGraphics, x - 1.5f, y - 1.5f, w + 3f, h + 3f, haloColor, r + 1.5f)
            }

            val topFill = palette.surfaceContainerLowest
                .interpolateTo(palette.surfaceContainerLow, 0.35 + f * 0.35)
                .alpha(((205 + f * 30) * alphaMul).roundToInt().coerceIn(0, 255))
            val botFill = palette.surfaceContainerLowest
                .alpha(((220 + f * 25) * alphaMul).roundToInt().coerceIn(0, 255))
            val border = palette.outlineVariant
                .interpolateTo(palette.primary, (0.25 + f * 0.72).coerceIn(0.0, 1.0))
                .alpha(((75 + f * 145) * alphaMul).roundToInt().coerceIn(0, 255))

            VulkanShapes.drawCustom(
                guiGraphics, x, y, w, h,
                r, r, r, r,
                topFill.argb, topFill.argb, botFill.argb, botFill.argb,
                1.0f, border.argb
            )

            // Right-side trailing icon keeps vanilla EditBox x+4 text cursor aligned
            if (w >= 48f) {
                val iconCol = palette.onSurfaceVariant
                    .interpolateTo(palette.primary, f.toDouble().coerceIn(0.0, 1.0))
                    .alpha(((130 + f * 100) * alphaMul).roundToInt().coerceIn(0, 255))
                LucideIcons.drawIcon(
                    guiGraphics, style.icon,
                    x + w - 12f, y + h * 0.5f,
                    9.0f, iconCol.argb
                )
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    private fun renderIconAndSplitLabel(
        guiGraphics: GuiGraphicsExtractor,
        icon: Int,
        label: String,
        value: String,
        gx: Float,
        gy: Float,
        gw: Float,
        contentH: Float,
        iconColor: Color4b,
        textColor: Color4b,
        alphaMultiplier: Float,
        drawIcon: Boolean = true
    ) {
        val centerY = gy + contentH * 0.5f
        if (drawIcon) {
            LucideIcons.drawIcon(guiGraphics, icon, gx + 15.0f, centerY, 10.0f, iconColor.argb)
        }

        val palette = M3Theme.current
        val labelFont = Fonts.google_sans_medium
        val valueFont = Fonts.google_sans_semi
        val maxValW = (gw * 0.38f).coerceIn(28f, 92f)
        val fittedVal = fitLabel(valueFont, value, maxValW, baseSize = 8.2f, minSize = 6.8f)

        val padX = 6.0f
        val pillH = valueFont.height(fittedVal.size) + 4.5f
        val pillW = fittedVal.width + padX * 2f
        val pillX = gx + gw - 7.0f - pillW
        val pillY = centerY - pillH * 0.5f

        val positive = isPositiveCycleValue(value)
        val pillBg = if (positive) {
            palette.primaryContainer.alpha((165 * alphaMultiplier).roundToInt().coerceIn(0, 255))
        } else {
            palette.surfaceContainerHighest.alpha((170 * alphaMultiplier).roundToInt().coerceIn(0, 255))
        }
        val pillBorder = if (positive) {
            palette.primary.alpha((125 * alphaMultiplier).roundToInt().coerceIn(0, 255))
        } else {
            palette.outlineVariant.alpha((90 * alphaMultiplier).roundToInt().coerceIn(0, 255))
        }
        val pillFg = if (positive) {
            palette.onPrimaryContainer.alpha((240 * alphaMultiplier).roundToInt().coerceIn(0, 255))
        } else {
            palette.onSurfaceVariant.alpha((235 * alphaMultiplier).roundToInt().coerceIn(0, 255))
        }

        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics, pillX, pillY, pillW, pillH,
            pillBg, pillH * 0.5f, 0.8f, pillBorder
        )
        valueFont.drawString(
            identityMatrix, fittedVal.text,
            pillX + padX, pillY + (pillH - valueFont.height(fittedVal.size)) * 0.5f - 0.8f,
            fittedVal.size, pillFg
        )

        val maxLabelW = (pillX - (gx + 28.0f) - 6.0f).coerceAtLeast(16.0f)
        val fittedLabel = fitLabel(labelFont, label, maxLabelW, baseSize = 9.0f, minSize = 7.0f)
        val labelH = labelFont.height(fittedLabel.size)
        labelFont.drawString(
            identityMatrix, fittedLabel.text,
            gx + 28.0f, centerY - labelH * 0.5f - 1.0f,
            fittedLabel.size, textColor
        )
    }

    private fun isPositiveCycleValue(value: String): Boolean {
        val v = value.trim().lowercase()
        return v == "on" || v == "yes" || v == "true" || v == "вкл" || v == "вкл." || v == "да" || v == "fancy" || v == "fabulous!"
    }

    private class FittedLabel(val text: String, val size: Float, val width: Float)

    private fun fitLabel(
        font: Font,
        raw: String,
        maxWidth: Float,
        baseSize: Float = 9.5f,
        minSize: Float = 7.0f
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
