package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.title.Spring
import com.sixeyes.client.ui.widget.ChangeFlash
import com.sixeyes.client.ui.widget.GlassHudAnim
import com.sixeyes.client.ui.widget.GlassHudStyles
import com.sixeyes.client.ui.widget.HudSurface
import com.sixeyes.client.ui.widget.PanelReveal
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.Module
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.numbers.StyledFormat
import net.minecraft.world.scores.Objective
import org.joml.Matrix4f
import java.util.Optional
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Modern frosted glass scoreboard sidebar with layout caching, optional MSDF
 * typography, score-change flashes and smooth reveal animations.
 */
object GlassScoreboardModule : Module(
    name = "GlassScoreboard",
    category = RENDER,
    description = "Modern liquid glass scoreboard replacement with glowing accent styling",
    subCategory = SubCategory.CLIENT
) {
    private const val PANEL_PAD_LEFT = 6f
    private const val PANEL_PAD_RIGHT = 6f
    private const val PANEL_PAD_TOP = 8f
    private const val PANEL_PAD_BOTTOM = 5f
    private const val VANILLA_LINE_HEIGHT = 9
    private const val REVEAL_SLIDE_PX = 26f
    private const val REVEAL_MS = 260L
    private const val FLASH_MS = 600L

    enum class FontMode(val displayName: String) { VANILLA("Vanilla"), CUSTOM("Custom") }

    enum class TitleStyle(val displayName: String) { VANILLA("Vanilla"), ACCENT("Accent"), BOLD("Bold"), UPPERCASE("Uppercase") }

    val numbers by boolean(
        name = "Numbers",
        value = true,
        description = "Display scores/ranks on the right side of entries"
    )

    val accentLine by boolean(
        name = "Accent Underline",
        value = true,
        description = "Render glowing horizontal accent gradient line beneath title"
    )

    val textShadow by boolean(
        name = "Text Shadow",
        value = false,
        description = "Render drop shadow for scoreboard text"
    )

    val roundedRadius by number(
        name = "Radius",
        value = 9.0,
        min = 2.0,
        max = 16.0,
        step = 1.0,
        precision = 0,
        description = "Card corner radius",
        isVisible = { useOwnStyle }
    )

    val yOffset by number(
        name = "Y Offset",
        value = 0.0,
        min = -200.0,
        max = 200.0,
        step = 5.0,
        precision = 0,
        description = "Vertical offset adjustment from center"
    )

    val maxEntries by number(
        name = "Max Entries",
        value = 15.0,
        min = 3.0,
        max = 25.0,
        step = 1.0,
        precision = 0,
        description = "Maximum entries displayed on scoreboard"
    )

    val scale by number(
        name = "Scale",
        value = 1.0,
        min = 0.75,
        max = 1.25,
        step = 0.05,
        precision = 2,
        description = "Panel scale around the right screen edge"
    )

    val xOffset by number(
        name = "X Offset",
        value = 0.0,
        min = -64.0,
        max = 64.0,
        step = 1.0,
        precision = 0,
        description = "Horizontal offset from the right screen edge"
    )

    val hideEmptyLines by boolean(
        name = "Hide Empty Lines",
        value = false,
        description = "Hide blank spacer rows used by server sidebars"
    )

    val compactNumbers by boolean(
        name = "Compact Numbers",
        value = false,
        description = "Shorten long plain numeric scores (12500 -> 12.5k)"
    )

    val fontMode by enum(
        name = "Font",
        defaultValue = FontMode.VANILLA,
        description = "Scoreboard text font",
        nameMapper = { it.displayName }
    )

    val fontSize by number(
        name = "Font Size",
        value = 8.5,
        min = 6.0,
        max = 11.0,
        step = 0.5,
        precision = 1,
        description = "Custom font pixel size",
        isVisible = { fontMode == FontMode.CUSTOM }
    )

    val scoreFlash by boolean(
        name = "Score Flash",
        value = false,
        description = "Flash entries with the theme accent when their score changes"
    )

    val titleStyle by enum(
        name = "Title Style",
        defaultValue = TitleStyle.VANILLA,
        description = "Header text styling",
        nameMapper = { it.displayName }
    )

    val animations by boolean(
        name = "Animations",
        value = false,
        description = "Animate panel reveal, height changes and score flashes"
    )

    val useOwnStyle by boolean(
        name = "Use Own Style",
        value = true,
        description = "Use this module's radius/scale instead of the shared Glass HUD style"
    )

    val blurStrength by number(
        name = "Blur Strength",
        value = 1.0,
        min = 0.0,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "How strongly the frosted blur layer shows through",
        isVisible = { useOwnStyle }
    )

    private val layoutCache = ScoreboardLayoutCache()
    private val scoreFlashTracker = ChangeFlash(FLASH_MS)
    private val reveal = PanelReveal(REVEAL_MS)
    private val heightSpring = Spring(0.0, 0.32, 0.82)
    private var lastRevisionSeen = -1
    private var revealedObjective: Any? = null
    private var heightPlaced = false

    // Reusable styled-segment visitor: draws a Component through the MSDF font
    // while preserving per-segment colors. No per-frame lambda allocations.
    private val segmentDrawer = object : FormattedText.StyledContentConsumer<Any> {
        var matrix: Matrix4f? = null
        var x = 0f
        var y = 0f
        var size = 8.5f
        var shadow = false
        var baseColor = Color4b.WHITE
        var flashColor = Color4b.WHITE
        var flashFactor = 0f

        override fun accept(style: Style, text: String): Optional<Any> {
            if (text.isNotEmpty()) {
                val m = matrix ?: return Optional.empty()
                var color = styledSegmentColor(style, baseColor)
                if (flashFactor > 0.001f) {
                    color = color.interpolateTo(flashColor, flashFactor.toDouble())
                }
                val font = Fonts.google_sans_medium
                font.drawString(m, text, x, y, size, color, shadow)
                x += font.width(text, size)
            }
            return Optional.empty()
        }
    }

    // Reusable styled-segment width measurement for the custom font.
    private val segmentMeasurer = object : FormattedText.StyledContentConsumer<Any> {
        var width = 0f
        var size = 8.5f

        override fun accept(style: Style, text: String): Optional<Any> {
            if (text.isNotEmpty()) {
                width += Fonts.google_sans_medium.width(text, size)
            }
            return Optional.empty()
        }
    }

    override fun onEnable() {
        resetAnimators()
    }

    override fun onDisable() {
        resetAnimators()
    }

    override fun reset() {
        layoutCache.invalidate()
        scoreFlashTracker.clear()
        resetAnimators()
    }

    private fun resetAnimators() {
        reveal.reset()
        heightPlaced = false
        revealedObjective = null
        lastRevisionSeen = -1
    }

    private fun settingsStamp(): Int {
        var stamp = 0
        if (numbers) stamp = stamp or 1
        if (hideEmptyLines) stamp = stamp or 2
        if (compactNumbers) stamp = stamp or 4
        stamp = stamp or (maxEntries.toInt().coerceIn(3, 25) shl 3)
        if (fontMode == FontMode.CUSTOM) {
            stamp = stamp or 0x100 or (fontSize.toFloat().toRawBits() and 0x7FFFFFFF)
        }
        return stamp
    }

    private fun measureComponent(component: Component): Int {
        return if (fontMode == FontMode.CUSTOM) {
            val size = fontSize.toFloat()
            segmentMeasurer.width = 0f
            segmentMeasurer.size = size
            component.visit(segmentMeasurer, Style.EMPTY)
            ceil(segmentMeasurer.width).toInt().coerceAtLeast(1)
        } else {
            Minecraft.getInstance().font.width(component)
        }
    }

    fun render(guiGraphics: GuiGraphicsExtractor, objective: Objective) {
        val mc = Minecraft.getInstance()
        val font = mc.font
        val scoreboard = objective.scoreboard
        val numberFormat = objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT)

        val style = GlassHudStyles.resolve(
            useOwn = useOwnStyle,
            ownRadius = roundedRadius,
            ownScale = scale,
            ownBlurStrength = blurStrength
        )

        val layout = layoutCache.compute(
            entries = scoreboard.listPlayerScores(objective),
            objectiveIdentity = objective,
            teamOf = { scoreboard.getPlayersTeam(it) },
            numberFormat = numberFormat,
            title = styledTitle(objective.displayName),
            widthOf = ::measureComponent,
            colonWidth = measureComponent(COLON_COMPONENT),
            numbers = numbers,
            hideSpacers = hideEmptyLines,
            compactNumbers = compactNumbers,
            limit = maxEntries.toInt(),
            settingsStamp = settingsStamp()
        )

        if (layout.revision != lastRevisionSeen) {
            lastRevisionSeen = layout.revision
            if (scoreFlash) {
                layout.changedOwners.forEach { scoreFlashTracker.trigger(it) }
                scoreFlashTracker.prune(layout.lines.asSequence().map { it.owner }.toSet())
            }
        }

        val customFont = fontMode == FontMode.CUSTOM
        val fontPx = fontSize.toFloat()
        val lineH = if (customFont) (fontPx + 3.0f).roundToInt() else VANILLA_LINE_HEIGHT
        val textInsetY = if (customFont) (lineH - fontPx) * 0.5f else 0f

        val count = layout.lines.size
        val screenW = guiGraphics.guiWidth().toFloat()
        val screenH = guiGraphics.guiHeight().toFloat()
        val bottom = screenH / 2f + count * lineH / 3f + yOffset.toFloat()
        val right = screenW - 8f - xOffset.toFloat()
        val left = right - layout.maxRowWidth
        val top = bottom - count * lineH

        val panelX = left - PANEL_PAD_LEFT
        val panelY = top - lineH - PANEL_PAD_TOP
        val panelW = layout.maxRowWidth + PANEL_PAD_LEFT + PANEL_PAD_RIGHT
        val panelH = bottom - panelY + PANEL_PAD_BOTTOM

        val revealFactor = if (animations) {
            if (revealedObjective !== objective) {
                revealedObjective = objective
                reveal.begin()
            }
            reveal.factor()
        } else {
            revealedObjective = objective
            1f
        }

        val drawnH = if (animations) {
            if (!heightPlaced) {
                heightSpring.snap(panelH.toDouble())
                heightPlaced = true
            }
            heightSpring.setTarget(panelH.toDouble()).getFloat().coerceAtLeast(4f)
        } else {
            panelH
        }
        val drawnPanelY = bottom + PANEL_PAD_BOTTOM - drawnH

        val scaleF = style.scale
        val pivotX = right
        val pivotY = screenH / 2f + yOffset.toFloat()
        val slideX = (1f - revealFactor) * REVEAL_SLIDE_PX
        val alphaFactor = revealFactor
        val matrix = MatrixControl.matrix4fStack

        val pose = guiGraphics.pose()
        pose.pushMatrix()
        RenderUtils.currentGraphics = guiGraphics
        try {
            pose.translate(pivotX + slideX, pivotY)
            pose.scale(scaleF, scaleF)
            pose.translate(-pivotX, -pivotY)

            val cardAlpha = (style.alpha * alphaFactor).toInt().coerceIn(0, 255)

            // 1. Frosted glass panel background
            HudSurface.draw(matrix, panelX, drawnPanelY, panelW, drawnH, style.radius, cardAlpha, style.blurStrength)

            // 2. Glowing theme accent underline beneath title
            if (accentLine) {
                val accent = style.accent
                val lineY = top - 3.5f
                val lineX = panelX + 7f
                val lineW = panelW - 14f
                val breath = if (animations) {
                    0.85f + 0.15f * GlassHudAnim.pulse(System.nanoTime() / 1_000_000, 3200L)
                } else {
                    1f
                }
                val aEdge = if (animations) (34 * breath * alphaFactor).toInt().coerceIn(0, 255) else 0
                val aCore = (220 * breath * alphaFactor).toInt().coerceIn(0, 255)
                RenderUtils.roundedGradientRect(
                    matrix = matrix,
                    x = lineX,
                    y = lineY,
                    width = lineW,
                    height = 1.0f,
                    radius = 0.5f,
                    topLeft = accent.alpha(aEdge),
                    topRight = accent.alpha(aCore),
                    bottomRight = accent.alpha(aCore),
                    bottomLeft = accent.alpha(aEdge),
                    pipeline = ClientRenderPipeline.GUI_RECT
                )
            }

            // 3. Scoreboard title centered
            val title = layout.title
            val titleX = left + (layout.maxRowWidth - layout.titleWidth) / 2f
            val titleY = top - lineH - 3f
            val titleColor = when (titleStyle) {
                TitleStyle.ACCENT -> style.accent.alpha((255 * alphaFactor).toInt().coerceIn(0, 255)).argb
                else -> withAlpha(-1, alphaFactor)
            }
            if (customFont) {
                drawComponentCustom(
                    matrix, title, titleX, titleY + textInsetY, fontPx,
                    titleColor, style.accent, 0f, textShadow
                )
            } else {
                guiGraphics.text(font, title, titleX.roundToInt(), titleY.roundToInt(), titleColor, textShadow)
            }

            // 4. Render player entries. While the card height is still catching
            //    up to a newly grown layout, clip rows to the card rect.
            val growing = animations && drawnH < panelH - 0.5f
            if (growing) {
                val sx0 = (pivotX + (panelX - pivotX) * scaleF).roundToInt()
                val sy0 = (pivotY + (drawnPanelY - pivotY) * scaleF).roundToInt()
                val sx1 = (pivotX + (panelX + panelW - pivotX) * scaleF).roundToInt()
                val sy1 = (pivotY + (drawnPanelY + drawnH - pivotY) * scaleF).roundToInt()
                guiGraphics.enableScissor(sx0, sy0, sx1, sy1)
            }
            try {
                for (i in 0 until count) {
                    val line = layout.lines[i]
                    val y = bottom - (count - i) * lineH
                    val flashF = if (scoreFlash) scoreFlashTracker.factor(line.owner) else 0f
                    val nameX = left + flashF * 2f
                    val rowAlphaColor = withAlpha(-1, alphaFactor)
                    if (customFont) {
                        drawComponentCustom(
                            matrix, line.name, nameX, y + textInsetY, fontPx,
                            rowAlphaColor, style.accent, flashF, textShadow
                        )
                    } else {
                        val vanillaColor = if (flashF > 0.001f) {
                            withAlpha(Color4b.WHITE.interpolateTo(style.accent, flashF.toDouble()).argb, alphaFactor)
                        } else {
                            rowAlphaColor
                        }
                        guiGraphics.text(font, line.name, nameX.roundToInt(), y.roundToInt(), vanillaColor, textShadow)
                    }
                    if (line.scoreWidth > 0) {
                        val scoreX = right - line.scoreWidth - flashF * 2f
                        if (customFont) {
                            drawComponentCustom(
                                matrix, line.score, scoreX, y + textInsetY, fontPx,
                                rowAlphaColor, style.accent, flashF, textShadow
                            )
                        } else {
                            val vanillaColor = if (flashF > 0.001f) {
                                withAlpha(Color4b.WHITE.interpolateTo(style.accent, flashF.toDouble()).argb, alphaFactor)
                            } else {
                                rowAlphaColor
                            }
                            guiGraphics.text(font, line.score, scoreX.roundToInt(), y.roundToInt(), vanillaColor, textShadow)
                        }
                    }
                }
            } finally {
                if (growing) {
                    guiGraphics.disableScissor()
                }
            }
        } finally {
            RenderUtils.currentGraphics = null
            pose.popMatrix()
        }
    }

    /**
     * Styled title with identity caching: BOLD/UPPERCASE transformations
     * allocate, so the result is memoized per (source, style) pair.
     */
    private var styledTitleCache: Component? = null
    private var styledTitleSrc: Component? = null
    private var styledTitleStyle: TitleStyle? = null

    private fun styledTitle(title: Component): Component {
        val style = titleStyle
        if (style == TitleStyle.VANILLA || style == TitleStyle.ACCENT) return title
        if (styledTitleSrc === title && styledTitleStyle == style) return styledTitleCache!!
        val styled = when (style) {
            TitleStyle.BOLD -> title.copy().withStyle(ChatFormatting.BOLD)
            TitleStyle.UPPERCASE -> Component.literal(title.getString().uppercase())
            else -> title
        }
        styledTitleSrc = title
        styledTitleStyle = style
        styledTitleCache = styled
        return styled
    }

    private fun drawComponentCustom(
        matrix: Matrix4f,
        component: Component,
        x: Float,
        y: Float,
        size: Float,
        baseColor: Int,
        flashColor: Color4b,
        flashFactor: Float,
        shadow: Boolean
    ) {
        segmentDrawer.matrix = matrix
        segmentDrawer.x = x
        segmentDrawer.y = y
        segmentDrawer.size = size
        segmentDrawer.shadow = shadow
        segmentDrawer.baseColor = Color4b(baseColor)
        segmentDrawer.flashColor = flashColor
        segmentDrawer.flashFactor = flashFactor
        component.visit(segmentDrawer, Style.EMPTY)
    }

    private fun withAlpha(argb: Int, factor: Float): Int {
        if (factor >= 0.999f) return argb
        val a = (argb ushr 24) and 0xFF
        val na = (a * factor.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return (na shl 24) or (argb and 0x00FFFFFF)
    }

    private val COLON_COMPONENT: Component = Component.literal(": ")
}

/**
 * Resolves a styled segment's color for the custom MSDF font path.
 * [TextColor.value] packs RGB only (its alpha byte is 0), so wrapping it
 * directly renders the segment fully transparent. The base color's alpha
 * (row alpha + reveal fade) is applied on top of the text color's RGB.
 */
internal fun styledSegmentColor(style: Style, baseColor: Color4b): Color4b =
    style.color?.let { Color4b.fullAlpha(it.value).alpha(baseColor.a) } ?: baseColor
