package com.sixeyes.client.gui.material.components

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.AnimFloat
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.gui.material.toHex
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.ClickGuiModule
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f
import java.awt.Color
import kotlin.random.Random

class ThemePickerComponent : GuiComponent {
    override var x: Float = 0f
    override var y: Float = 0f
    override var width: Float = 116f
    override var height: Float = 360f

    enum class TargetTab { PRIMARY, SECONDARY }
    private var activeTab = TargetTab.PRIMARY

    // Primary HSB
    private var primHue = 0.75f
    private var primSat = 0.28f
    private var primBri = 1.0f

    // Secondary HSB
    private var secHue = 0.72f
    private var secSat = 0.17f
    private var secBri = 0.91f

    private var lastThemePrimary: Color4b? = null
    private var lastThemeSecondary: Color4b? = null

    // Dragging state
    private enum class Drag { NONE, SV, HUE }
    private var drag = Drag.NONE

    // Cached layout bounding boxes
    private var svBoxX = 0f
    private var svBoxY = 0f
    private var svBoxW = 0f
    private var svBoxH = 80f
    private var hueBarX = 0f
    private var hueBarY = 0f
    private var hueBarW = 12f

    // Presets collapsible state
    var presetsExpanded = true
    private val presetsExpandAnim = AnimFloat(1f, 1f, 14f)

    // Animated toggle for chroma
    private val chromaAnim = AnimFloat(if (M3Theme.isRainbow) 1f else 0f, if (M3Theme.isRainbow) 1f else 0f, 14f)

    // Copy notification timer
    private var copyTimer = 0f

    init {
        syncFromTheme()
    }

    private fun syncFromTheme() {
        val prim = M3Theme.currentPrimary
        val sec = M3Theme.currentSecondary

        if (lastThemePrimary == null || lastThemePrimary != prim) {
            lastThemePrimary = prim
            val hsb = Color.RGBtoHSB(prim.r, prim.g, prim.b, null)
            if (hsb[1] > 0.01f && hsb[2] > 0.01f) {
                primHue = hsb[0]
            }
            primSat = hsb[1]
            primBri = hsb[2]
        }

        if (lastThemeSecondary == null || lastThemeSecondary != sec) {
            lastThemeSecondary = sec
            val hsb = Color.RGBtoHSB(sec.r, sec.g, sec.b, null)
            if (hsb[1] > 0.01f && hsb[2] > 0.01f) {
                secHue = hsb[0]
            }
            secSat = hsb[1]
            secBri = hsb[2]
        }
    }

    private fun applyPickedColor() {
        if (activeTab == TargetTab.PRIMARY) {
            val newPrim = Color4b.ofHSB(primHue, primSat, primBri)
            lastThemePrimary = newPrim
            M3Theme.setCustomColors(primary = newPrim, secondary = M3Theme.currentSecondary)
        } else {
            val newSec = Color4b.ofHSB(secHue, secSat, secBri)
            lastThemeSecondary = newSec
            M3Theme.setCustomColors(primary = M3Theme.currentPrimary, secondary = newSec)
        }
    }

    fun computeHeight(): Float {
        val pProgress = presetsExpandAnim.target
        val themesCount = M3Theme.themes.size
        val baseH = 2f + 20f + 4f + 3f + 6f + 80f + 6f + 20f + 6f + 18f + 6f + 18f + 6f + 1f + 6f + 16f
        val presetsH = (themesCount * (21f + 3f) + 2f) * pProgress
        val actionsH = 18f + 4f
        return baseH + presetsH + actionsH
    }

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
        val contentW = width

        if (copyTimer > 0f) {
            copyTimer = (copyTimer - dt).coerceAtLeast(0f)
        }

        syncFromTheme()
        val palette = M3Theme.current
        val pAlpha = ClickGuiModule.panelAlpha.toInt().coerceIn(40, 255)
        var curY = y + 2f

        // -------------------------------------------------------------
        // 1. Target Tabs: [ Primary ● ]   [ Secondary ● ]
        // -------------------------------------------------------------
        val tabContainerH = 20f
        val tabW = (contentW - 3f) * 0.5f
        val primTabX = x
        val secTabX = x + tabW + 3f

        val isPrimActive = activeTab == TargetTab.PRIMARY
        val primHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), primTabX, curY, tabW, tabContainerH)
        val secHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), secTabX, curY, tabW, tabContainerH)

        // Primary tab
        val primBg = if (isPrimActive) palette.primaryContainer.with(a = (pAlpha * 1.05f).toInt().coerceIn(0, 255))
        else if (primHovered) palette.surfaceContainerHigh.alpha((pAlpha * 1.05f).toInt().coerceIn(0, 255))
        else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        val primBorder = if (isPrimActive) palette.primary.with(a = 200) else Color4b.TRANSPARENT
        RenderUtils.roundedRectWithBorder(matrix, primTabX, curY, tabW, tabContainerH, primBg, 5f, if (isPrimActive) 1f else 0f, primBorder, ClientRenderPipeline.WINDOW_RECT)

        // Dot for Primary
        RenderUtils.roundedRect(matrix, primTabX + 6f, curY + (tabContainerH - 7f) * 0.5f, 7f, 7f, M3Theme.currentPrimary, 3.5f, ClientRenderPipeline.WINDOW_RECT)
        Fonts.google_sans_medium.drawString(
            matrix, "Primary", primTabX + 17f, curY + 4.5f, 8.5f,
            if (isPrimActive) palette.primary else palette.onSurfaceVariant, false, ClientRenderPipeline.WINDOW_TEXT
        )

        // Secondary tab
        val secBg = if (!isPrimActive) palette.primaryContainer.with(a = (pAlpha * 1.05f).toInt().coerceIn(0, 255))
        else if (secHovered) palette.surfaceContainerHigh.alpha((pAlpha * 1.05f).toInt().coerceIn(0, 255))
        else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        val secBorder = if (!isPrimActive) palette.secondary.with(a = 200) else Color4b.TRANSPARENT
        RenderUtils.roundedRectWithBorder(matrix, secTabX, curY, tabW, tabContainerH, secBg, 5f, if (!isPrimActive) 1f else 0f, secBorder, ClientRenderPipeline.WINDOW_RECT)

        // Dot for Secondary
        RenderUtils.roundedRect(matrix, secTabX + 6f, curY + (tabContainerH - 7f) * 0.5f, 7f, 7f, M3Theme.currentSecondary, 3.5f, ClientRenderPipeline.WINDOW_RECT)
        Fonts.google_sans_medium.drawString(
            matrix, "Secondary", secTabX + 17f, curY + 4.5f, 8.5f,
            if (!isPrimActive) palette.secondary else palette.onSurfaceVariant, false, ClientRenderPipeline.WINDOW_TEXT
        )

        curY += tabContainerH + 4f

        // -------------------------------------------------------------
        // 1b. Dual Color Gradient Preview Line
        // -------------------------------------------------------------
        val gradH = 3f
        RenderUtils.gradientRect(
            matrix, x, curY, contentW, gradH,
            M3Theme.currentPrimary, M3Theme.currentSecondary, M3Theme.currentSecondary, M3Theme.currentPrimary,
            ClientRenderPipeline.WINDOW_RECT
        )
        curY += gradH + 6f

        // -------------------------------------------------------------
        // 2. Interactive Color Picker: SV Box + Hue Bar
        // -------------------------------------------------------------
        val curHue = if (activeTab == TargetTab.PRIMARY) primHue else secHue
        val curSat = if (activeTab == TargetTab.PRIMARY) primSat else secSat
        val curBri = if (activeTab == TargetTab.PRIMARY) primBri else secBri

        val gap = 6f
        hueBarW = 12f
        svBoxW = contentW - hueBarW - gap
        svBoxH = 80f
        svBoxX = x
        svBoxY = curY
        hueBarX = svBoxX + svBoxW + gap
        hueBarY = svBoxY

        // SV Box background & border
        RenderUtils.roundedRectWithBorder(
            matrix, svBoxX - 1f, svBoxY - 1f, svBoxW + 2f, svBoxH + 2f,
            palette.surfaceContainerLowest, 5f, 1f, palette.outlineVariant.with(a = 110),
            ClientRenderPipeline.WINDOW_RECT
        )
        RenderUtils.gradientRect(
            matrix, svBoxX, svBoxY, svBoxW, svBoxH,
            Color4b.WHITE, Color4b.ofHSB(curHue, 1f, 1f), Color4b.BLACK, Color4b.BLACK,
            ClientRenderPipeline.WINDOW_RECT
        )

        // Precision Reticle (outer ring + white ring + colored dot)
        val curDotX = (svBoxX + curSat * svBoxW).coerceIn(svBoxX, svBoxX + svBoxW)
        val curDotY = (svBoxY + (1f - curBri) * svBoxH).coerceIn(svBoxY, svBoxY + svBoxH)
        val activePickedCol = Color4b.ofHSB(curHue, curSat, curBri)
        RenderUtils.roundedRect(matrix, curDotX - 4f, curDotY - 4f, 8f, 8f, Color4b(0, 0, 0, 180), 4f, ClientRenderPipeline.WINDOW_RECT)
        RenderUtils.roundedRect(matrix, curDotX - 2.5f, curDotY - 2.5f, 5f, 5f, Color4b.WHITE, 2.5f, ClientRenderPipeline.WINDOW_RECT)
        RenderUtils.roundedRect(matrix, curDotX - 1.25f, curDotY - 1.25f, 2.5f, 2.5f, activePickedCol, 1.25f, ClientRenderPipeline.WINDOW_RECT)

        // Hue Bar
        RenderUtils.roundedRectWithBorder(
            matrix, hueBarX - 1f, hueBarY - 1f, hueBarW + 2f, svBoxH + 2f,
            palette.surfaceContainerLowest, 4f, 1f, palette.outlineVariant.with(a = 110),
            ClientRenderPipeline.WINDOW_RECT
        )
        val segH = svBoxH / 12f
        for (i in 0 until 12) {
            val c1 = Color4b.ofHSB(i / 12f, 1f, 1f)
            val c2 = Color4b.ofHSB((i + 1) / 12f, 1f, 1f)
            RenderUtils.gradientRect(matrix, hueBarX, hueBarY + i * segH, hueBarW, segH, c1, c1, c2, c2, ClientRenderPipeline.WINDOW_RECT)
        }

        // Hue Indicator
        val indY = (hueBarY + curHue * svBoxH).coerceIn(hueBarY, hueBarY + svBoxH)
        RenderUtils.roundedRect(matrix, hueBarX - 1.5f, indY - 2.5f, hueBarW + 3f, 5f, Color4b(0, 0, 0, 180), 2.5f, ClientRenderPipeline.WINDOW_RECT)
        RenderUtils.roundedRect(matrix, hueBarX - 0.5f, indY - 1.5f, hueBarW + 1f, 3f, Color4b.WHITE, 1.5f, ClientRenderPipeline.WINDOW_RECT)

        curY += svBoxH + 6f

        // -------------------------------------------------------------
        // 3. Color Card: Swatch + Hex Code + Copy Button
        // -------------------------------------------------------------
        val hexCardH = 20f
        val activeCol = if (activeTab == TargetTab.PRIMARY) M3Theme.currentPrimary else M3Theme.currentSecondary
        val hexText = activeCol.toHex()

        RenderUtils.roundedRect(matrix, x, curY, contentW, hexCardH, palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt()), 5f, ClientRenderPipeline.WINDOW_RECT)

        // Swatch
        val swatchW = 18f
        val swatchH = 13f
        val swatchY = curY + (hexCardH - swatchH) * 0.5f
        RenderUtils.roundedRectWithBorder(matrix, x + 4f, swatchY, swatchW, swatchH, activeCol, 3f, 1f, palette.outlineVariant, ClientRenderPipeline.WINDOW_RECT)

        // Hex string
        Fonts.google_sans_medium.drawString(
            matrix, hexText, x + swatchW + 9f, curY + 5f, 9f, palette.onSurface, false, ClientRenderPipeline.WINDOW_TEXT
        )

        // Copy button
        val copyW = 32f
        val copyH = 14f
        val copyX = x + contentW - copyW - 3f
        val copyY = curY + (hexCardH - copyH) * 0.5f
        val copyHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), copyX, copyY, copyW, copyH)
        val copyBg = if (copyHovered) palette.primaryContainer else palette.surfaceContainerHigh
        val copyText = if (copyTimer > 0f) "COPIED" else "COPY"
        val copyCol = if (copyTimer > 0f) palette.primary else palette.onSurfaceVariant

        RenderUtils.roundedRect(matrix, copyX, copyY, copyW, copyH, copyBg, 3.5f, ClientRenderPipeline.WINDOW_RECT)
        Fonts.google_sans_medium.drawCenteredString(matrix, copyText, copyX + copyW * 0.5f, copyY + 2.5f, 7.5f, copyCol, false, ClientRenderPipeline.WINDOW_TEXT)

        curY += hexCardH + 6f

        // -------------------------------------------------------------
        // 4. Background Style Selector: [ Dark ] [ OLED ] [ Tinted ]
        // -------------------------------------------------------------
        val styleRowH = 18f
        RenderUtils.roundedRect(matrix, x, curY, contentW, styleRowH, palette.surfaceContainerLowest.alpha((pAlpha * 0.9f).toInt()), 5f, ClientRenderPipeline.WINDOW_RECT)

        val styleBtnW = (contentW - 4f) / 3f
        val styles = M3Theme.BackgroundStyle.entries

        for (i in styles.indices) {
            val st = styles[i]
            val bx = x + 2f + i * styleBtnW
            val by = curY + 1.5f
            val bh = styleRowH - 3f
            val isSelected = M3Theme.backgroundStyle == st
            val isHover = isHovered(mouseX.toDouble(), mouseY.toDouble(), bx, by, styleBtnW, bh)

            if (isSelected) {
                RenderUtils.roundedRectWithBorder(matrix, bx, by, styleBtnW, bh, palette.primaryContainer.with(a = 190), 4f, 1f, palette.primary.with(a = 180), ClientRenderPipeline.WINDOW_RECT)
            } else if (isHover) {
                RenderUtils.roundedRect(matrix, bx, by, styleBtnW, bh, palette.surfaceContainerHigh, 4f, ClientRenderPipeline.WINDOW_RECT)
            }

            Fonts.google_sans_medium.drawCenteredString(
                matrix, st.displayName, bx + styleBtnW * 0.5f, by + 2.5f, 8f,
                if (isSelected) palette.primary else palette.onSurfaceVariant, false, ClientRenderPipeline.WINDOW_TEXT
            )
        }

        curY += styleRowH + 6f

        // -------------------------------------------------------------
        // 5. Chroma / Rainbow Mode Switch
        // -------------------------------------------------------------
        val chromaRowH = 18f
        val chromaActive = M3Theme.isRainbow
        val cProg = chromaAnim.update(if (chromaActive) 1f else 0f, dt)

        val chromaLabelCol = if (chromaActive) palette.primary else palette.onSurface
        Fonts.google_sans_medium.drawString(matrix, "Rainbow Chroma", x + 3f, curY + 4f, 8.5f, chromaLabelCol, false, ClientRenderPipeline.WINDOW_TEXT)

        // Pill toggle switch
        val switchW = 22f
        val switchH = 12f
        val switchX = x + contentW - switchW - 2f
        val switchY = curY + (chromaRowH - switchH) * 0.5f

        val switchBg = palette.surfaceContainerHighest.interpolateTo(palette.primary, cProg.toDouble())
        RenderUtils.roundedRect(matrix, switchX, switchY, switchW, switchH, switchBg, switchH * 0.5f, ClientRenderPipeline.WINDOW_RECT)

        val thumbD = 8f
        val thumbX = switchX + 2f + cProg * (switchW - thumbD - 4f)
        val thumbY = switchY + (switchH - thumbD) * 0.5f
        RenderUtils.roundedRect(matrix, thumbX, thumbY, thumbD, thumbD, Color4b.WHITE, thumbD * 0.5f, ClientRenderPipeline.WINDOW_RECT)

        curY += chromaRowH + 6f

        // -------------------------------------------------------------
        // 6. Section Divider
        // -------------------------------------------------------------
        RenderUtils.rect(matrix, x, curY, contentW, 1f, palette.outlineVariant.with(a = 60), ClientRenderPipeline.WINDOW_RECT)
        curY += 6f

        // -------------------------------------------------------------
        // 7. Presets Header (Collapsible with procedural chevron)
        // -------------------------------------------------------------
        val presetsHeaderH = 16f
        val pHeaderHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), x, curY, contentW, presetsHeaderH)
        val expProgress = presetsExpandAnim.update(if (presetsExpanded) 1f else 0f, dt)

        Fonts.google_sans_medium.drawString(
            matrix, "PRESETS", x + 3f, curY + 3.5f, 8f,
            if (pHeaderHovered) palette.primary else palette.onSurfaceVariant.with(a = 180),
            false, ClientRenderPipeline.WINDOW_TEXT
        )

        // Procedural chevron (NO broken unicode glyphs!)
        val pChevX = x + contentW - 8f
        val pChevY = curY + presetsHeaderH * 0.5f
        val pChevCol = if (pHeaderHovered) palette.primary else palette.onSurfaceVariant.with(a = 180)
        val pChevT = 1.3f
        if (presetsExpanded) {
            RenderUtils.line(matrix, pChevX - 3f, pChevY - 1.5f, pChevX, pChevY + 1.5f, pChevT, pChevCol, ClientRenderPipeline.WINDOW_RECT)
            RenderUtils.line(matrix, pChevX, pChevY + 1.5f, pChevX + 3f, pChevY - 1.5f, pChevT, pChevCol, ClientRenderPipeline.WINDOW_RECT)
        } else {
            RenderUtils.line(matrix, pChevX - 1.5f, pChevY - 3f, pChevX + 1.5f, pChevY, pChevT, pChevCol, ClientRenderPipeline.WINDOW_RECT)
            RenderUtils.line(matrix, pChevX + 1.5f, pChevY, pChevX - 1.5f, pChevY + 3f, pChevT, pChevCol, ClientRenderPipeline.WINDOW_RECT)
        }

        curY += presetsHeaderH + 2f

        // -------------------------------------------------------------
        // 8. Presets Full-Width Cards (NO TRUNCATED TEXT!)
        // -------------------------------------------------------------
        if (expProgress > 0.01f) {
            val cardH = 21f
            val cardGap = 3f
            val themesList = M3Theme.themes

            for (theme in themesList) {
                val cy = curY
                val isSelected = theme.name.equals(M3Theme.activePresetName, ignoreCase = true)
                val cardHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), x, cy, contentW, cardH)

                val cardBg = if (isSelected) palette.primaryContainer.with(a = (pAlpha * 1.05f * expProgress).toInt().coerceIn(0, 255))
                else if (cardHovered) palette.surfaceContainerHigh.alpha((pAlpha * 1.05f * expProgress).toInt().coerceIn(0, 255))
                else palette.surfaceContainer.alpha((pAlpha * 0.95f * expProgress).toInt().coerceIn(0, 255))

                val cardBorder = if (isSelected) theme.primary.with(a = (230 * expProgress).toInt())
                else Color4b.TRANSPARENT

                RenderUtils.roundedRectWithBorder(matrix, x, cy, contentW, cardH, cardBg, 5f, if (isSelected) 1f else 0f, cardBorder, ClientRenderPipeline.WINDOW_RECT)

                // Swatch dot
                RenderUtils.roundedRect(matrix, x + 6f, cy + (cardH - 7f) * 0.5f, 7f, 7f, theme.primary.with(a = (255 * expProgress).toInt()), 3.5f, ClientRenderPipeline.WINDOW_RECT)

                // Full, untruncated theme name
                Fonts.google_sans_medium.drawString(
                    matrix, theme.name, x + 18f, cy + 5f, 8.5f,
                    if (isSelected) palette.primary.with(a = (255 * expProgress).toInt())
                    else palette.onSurface.with(a = (230 * expProgress).toInt()),
                    false, ClientRenderPipeline.WINDOW_TEXT
                )

                // Right side: Active badge or palette dots
                if (isSelected) {
                    val badgeW = 24f
                    val badgeH = 12f
                    val badgeX = x + contentW - badgeW - 5f
                    val badgeY = cy + (cardH - badgeH) * 0.5f
                    RenderUtils.roundedRect(matrix, badgeX, badgeY, badgeW, badgeH, theme.primary.with(a = (230 * expProgress).toInt()), 3f, ClientRenderPipeline.WINDOW_RECT)
                    Fonts.google_sans_medium.drawCenteredString(
                        matrix, "USE", badgeX + badgeW * 0.5f, badgeY + 1.5f, 7f,
                        theme.onPrimary.with(a = (255 * expProgress).toInt()), false, ClientRenderPipeline.WINDOW_TEXT
                    )
                } else {
                    // Mini preview dots (secondary & tertiary)
                    val dotD = 5f
                    val dot2X = x + contentW - 5f - dotD
                    val dot1X = dot2X - dotD - 3f
                    val dotY = cy + (cardH - dotD) * 0.5f
                    RenderUtils.roundedRect(matrix, dot1X, dotY, dotD, dotD, theme.secondary.with(a = (160 * expProgress).toInt()), 2.5f, ClientRenderPipeline.WINDOW_RECT)
                    RenderUtils.roundedRect(matrix, dot2X, dotY, dotD, dotD, theme.tertiary.with(a = (160 * expProgress).toInt()), 2.5f, ClientRenderPipeline.WINDOW_RECT)
                }

                curY += (cardH + cardGap) * expProgress
            }
            curY += 2f
        }

        // -------------------------------------------------------------
        // 9. Quick Actions: [ Random ]   [ Reset ]
        // -------------------------------------------------------------
        val actionH = 18f
        val actionW = (contentW - 3f) * 0.5f
        val randX = x
        val resetX = x + actionW + 3f

        val randHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), randX, curY, actionW, actionH)
        val resetHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), resetX, curY, actionW, actionH)

        // Random button
        val randBg = if (randHovered) palette.surfaceContainerHighest.alpha((pAlpha * 1.05f).toInt().coerceIn(0, 255)) else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        RenderUtils.roundedRectWithBorder(matrix, randX, curY, actionW, actionH, randBg, 4f, if (randHovered) 1f else 0f, palette.outlineVariant, ClientRenderPipeline.WINDOW_RECT)
        Fonts.google_sans_medium.drawCenteredString(matrix, "Random", randX + actionW * 0.5f, curY + 4f, 8f, palette.onSurfaceVariant, false, ClientRenderPipeline.WINDOW_TEXT)

        // Reset button
        val resetBg = if (resetHovered) palette.surfaceContainerHighest.alpha((pAlpha * 1.05f).toInt().coerceIn(0, 255)) else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        RenderUtils.roundedRectWithBorder(matrix, resetX, curY, actionW, actionH, resetBg, 4f, if (resetHovered) 1f else 0f, palette.outlineVariant, ClientRenderPipeline.WINDOW_RECT)
        Fonts.google_sans_medium.drawCenteredString(matrix, "Reset", resetX + actionW * 0.5f, curY + 4f, 8f, palette.onSurfaceVariant, false, ClientRenderPipeline.WINDOW_TEXT)

        curY += actionH + 4f

        this.height = curY - y
        return this.height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != 0) return false

        val contentW = width
        var curY = y + 2f

        // 1. Target Tabs
        val tabContainerH = 20f
        val tabW = (contentW - 3f) * 0.5f
        val primTabX = x
        val secTabX = x + tabW + 3f

        if (isHovered(mouseX, mouseY, primTabX, curY, tabW, tabContainerH)) {
            activeTab = TargetTab.PRIMARY
            playClickSound()
            return true
        }
        if (isHovered(mouseX, mouseY, secTabX, curY, tabW, tabContainerH)) {
            activeTab = TargetTab.SECONDARY
            playClickSound()
            return true
        }

        curY += tabContainerH + 4f + 3f + 6f

        // 2. SV Box
        if (isHovered(mouseX, mouseY, svBoxX, svBoxY, svBoxW, svBoxH)) {
            drag = Drag.SV
            updateSV(mouseX, mouseY)
            return true
        }

        // 3. Hue Bar
        if (isHovered(mouseX, mouseY, hueBarX - 2f, hueBarY, hueBarW + 4f, svBoxH)) {
            drag = Drag.HUE
            updateHue(mouseY)
            return true
        }

        curY += svBoxH + 6f

        // 4. Copy Hex Button
        val hexCardH = 20f
        val copyW = 32f
        val copyH = 14f
        val copyX = x + contentW - copyW - 3f
        val copyY = curY + (hexCardH - copyH) * 0.5f
        if (isHovered(mouseX, mouseY, copyX, copyY, copyW, copyH)) {
            val activeCol = if (activeTab == TargetTab.PRIMARY) M3Theme.currentPrimary else M3Theme.currentSecondary
            val hex = activeCol.toHex()
            try {
                mc.keyboardHandler.clipboard = hex
            } catch (_: Exception) {}
            copyTimer = 1.5f
            NotificationManager.show("Theme", "Copied $hex to clipboard")
            playClickSound()
            return true
        }

        curY += hexCardH + 6f

        // 5. Background Style buttons
        val styleRowH = 18f
        val styleBtnW = (contentW - 4f) / 3f
        val styles = M3Theme.BackgroundStyle.entries
        for (i in styles.indices) {
            val bx = x + 2f + i * styleBtnW
            val by = curY + 1.5f
            val bh = styleRowH - 3f
            if (isHovered(mouseX, mouseY, bx, by, styleBtnW, bh)) {
                M3Theme.backgroundStyle = styles[i]
                playClickSound()
                return true
            }
        }

        curY += styleRowH + 6f

        // 6. Chroma / Rainbow Toggle
        val chromaRowH = 18f
        if (isHovered(mouseX, mouseY, x, curY, contentW, chromaRowH)) {
            M3Theme.isRainbow = !M3Theme.isRainbow
            playClickSound()
            return true
        }

        curY += chromaRowH + 6f + 1f + 6f

        // 7. Presets Header
        val presetsHeaderH = 16f
        if (isHovered(mouseX, mouseY, x, curY, contentW, presetsHeaderH)) {
            presetsExpanded = !presetsExpanded
            playClickSound()
            return true
        }

        curY += presetsHeaderH + 2f

        // 8. Presets Cards
        if (presetsExpanded) {
            val cardH = 21f
            val cardGap = 3f
            val themesList = M3Theme.themes

            for (theme in themesList) {
                if (isHovered(mouseX, mouseY, x, curY, contentW, cardH)) {
                    M3Theme.setPreset(theme.name)
                    syncFromTheme()
                    playClickSound()
                    return true
                }
                curY += cardH + cardGap
            }
            curY += 2f
        }

        // 9. Quick Actions: Random & Reset
        val actionH = 18f
        val actionW = (contentW - 3f) * 0.5f
        val randX = x
        val resetX = x + actionW + 3f

        if (isHovered(mouseX, mouseY, randX, curY, actionW, actionH)) {
            val newHue = Random.nextFloat()
            val newSat = 0.70f + Random.nextFloat() * 0.30f
            val newBri = 0.85f + Random.nextFloat() * 0.15f
            val newPrimary = Color4b.ofHSB(newHue, newSat, newBri)
            val newSec = Color4b.ofHSB((newHue + 0.1f + Random.nextFloat() * 0.25f) % 1.0f, newSat * 0.85f, newBri)
            M3Theme.setCustomColors(newPrimary, newSec)
            syncFromTheme()
            playClickSound()
            return true
        }

        if (isHovered(mouseX, mouseY, resetX, curY, actionW, actionH)) {
            M3Theme.backgroundStyle = M3Theme.BackgroundStyle.DARK
            M3Theme.isRainbow = false
            M3Theme.setPreset("Amethyst")
            syncFromTheme()
            playClickSound()
            return true
        }

        return false
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double) {
        if (button != 0 || drag == Drag.NONE) return
        when (drag) {
            Drag.SV -> updateSV(mouseX, mouseY)
            Drag.HUE -> updateHue(mouseY)
            Drag.NONE -> {}
        }
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) {
        if (button == 0) {
            drag = Drag.NONE
        }
    }

    private fun updateSV(mouseX: Double, mouseY: Double) {
        if (svBoxW <= 0f || svBoxH <= 0f) return
        val sat = ((mouseX - svBoxX) / svBoxW).toFloat().coerceIn(0f, 1f)
        val bri = (1f - (mouseY - svBoxY) / svBoxH).toFloat().coerceIn(0f, 1f)

        if (activeTab == TargetTab.PRIMARY) {
            primSat = sat
            primBri = bri
        } else {
            secSat = sat
            secBri = bri
        }
        applyPickedColor()
    }

    private fun updateHue(mouseY: Double) {
        if (svBoxH <= 0f) return
        val hue = ((mouseY - hueBarY) / svBoxH).toFloat().coerceIn(0f, 1f)

        if (activeTab == TargetTab.PRIMARY) {
            primHue = hue
        } else {
            secHue = hue
        }
        applyPickedColor()
    }

    private fun playClickSound() {
        if (ClickGuiModule.sounds) {
            try {
                Minecraft.getInstance().soundManager.play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15f)
                )
            } catch (_: Exception) {}
        }
    }

    private fun isHovered(mx: Double, my: Double, x: Float, y: Float, w: Float, h: Float): Boolean =
        mx >= x && mx <= x + w && my >= y && my <= y + h
}
