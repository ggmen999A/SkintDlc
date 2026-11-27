package com.sixeyes.module.modules.combat.autoswap

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.HudSurface
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Font
import com.sixeyes.client.util.render.font.Fonts
import org.joml.Matrix4f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object AutoSwapOverlayRenderer {
    // Animation state
    private var wheelAlpha = 0f
    private var wheelScale = 0.65f
    private var currentRadialAngle = 0f
    private var currentCarouselOffset = 0f
    private var pulseTimer = 0f

    fun render(
        hudStyle: String,
        activeMode: String,
        wheelStyle: String,
        wheelRadius: Float,
        showCounts: Boolean,
        safetyPulse: Boolean,
        isHealthCritical: Boolean,
        currentType: SwapItemType?,
        targetType: SwapItemType?,
        isModifierHeld: Boolean,
        wheelItems: List<SwapItemType>,
        wheelSelectedIndex: Int
    ) {
        if (hudStyle == "None") return
        val player = mc.player ?: return
        val matrix = MatrixControl.matrix4fStack
        val font = Fonts.google_sans_medium
        val screenW = mc.window.guiScaledWidth.toFloat()
        val screenH = mc.window.guiScaledHeight.toFloat()

        pulseTimer += 0.05f

        // 1. Wheel Mode Overlay (Smooth animated popup when modifier is held)
        val shouldShowWheel = (activeMode == "Wheel" || hudStyle == "Radial Wheel")
        val targetAlpha = if (isModifierHeld && shouldShowWheel) 1f else 0f
        val targetScale = if (isModifierHeld && shouldShowWheel) 1f else 0.65f

        wheelAlpha += (targetAlpha - wheelAlpha) * 0.25f
        wheelScale += (targetScale - wheelScale) * 0.25f

        if (wheelAlpha > 0.02f && wheelItems.isNotEmpty()) {
            if (wheelStyle == "Radial") {
                renderRadialWheel(
                    matrix = matrix,
                    font = font,
                    screenW = screenW,
                    screenH = screenH,
                    items = wheelItems,
                    selectedIndex = wheelSelectedIndex,
                    radius = wheelRadius,
                    alpha = wheelAlpha,
                    scale = wheelScale,
                    showCounts = showCounts
                )
            } else {
                renderCarouselWheel(
                    matrix = matrix,
                    font = font,
                    screenW = screenW,
                    screenH = screenH,
                    items = wheelItems,
                    selectedIndex = wheelSelectedIndex,
                    alpha = wheelAlpha,
                    scale = wheelScale,
                    showCounts = showCounts
                )
            }
        }

        // 2. HUD Modes
        when (hudStyle) {
            "Compact" -> {
                renderModernPill(
                    matrix = matrix,
                    font = font,
                    screenW = screenW,
                    screenH = screenH,
                    activeMode = activeMode,
                    currentType = currentType,
                    targetType = targetType,
                    isHealthCritical = isHealthCritical,
                    safetyPulse = safetyPulse,
                    showCounts = showCounts
                )
            }
            "Crosshair" -> {
                renderCrosshairHud(
                    matrix = matrix,
                    font = font,
                    screenW = screenW,
                    screenH = screenH,
                    currentType = currentType,
                    targetType = targetType,
                    isHealthCritical = isHealthCritical
                )
            }
        }
    }

    /**
     * Circular radial dial rotating around crosshair matching SixEyes HudSurface & bloom style.
     */
    private fun renderRadialWheel(
        matrix: Matrix4f,
        font: Font,
        screenW: Float,
        screenH: Float,
        items: List<SwapItemType>,
        selectedIndex: Int,
        radius: Float,
        alpha: Float,
        scale: Float,
        showCounts: Boolean
    ) {
        val cx = screenW / 2f
        val cy = screenH / 2f
        val count = items.size
        if (count == 0) return

        val stepAngle = (2f * PI.toFloat()) / count
        val targetAngle = -selectedIndex * stepAngle

        // Shortest path angular lerp
        var diff = (targetAngle - currentRadialAngle) % (2f * PI.toFloat())
        if (diff < -PI.toFloat()) diff += 2f * PI.toFloat()
        if (diff > PI.toFloat()) diff -= 2f * PI.toFloat()
        currentRadialAngle += diff * 0.25f

        val effectiveRadius = radius * scale
        val alphaInt = (alpha * 255).toInt().coerceIn(0, 255)

        // Draw cards for each item in circular orbit using signature SixEyes HudSurface
        for (i in 0 until count) {
            val item = items[i]
            val angle = -PI.toFloat() / 2f + i * stepAngle + currentRadialAngle
            val isSelected = (i == selectedIndex)

            val cardW = if (isSelected) 32f * scale else 26f * scale
            val cardH = if (isSelected) 32f * scale else 26f * scale
            val cardX = cx + cos(angle) * effectiveRadius - cardW / 2f
            val cardY = cy + sin(angle) * effectiveRadius - cardH / 2f

            val itemCount = SwapItemResolver.countItem(item)
            val isAvailable = itemCount > 0
            val cardAlpha = if (isSelected) alphaInt else (alphaInt * 0.75f).toInt()

            // SixEyes Frosted Card with pink-cyan bloom
            HudSurface.draw(matrix, cardX, cardY, cardW, cardH, if (isSelected) 6f * scale else 5f * scale, cardAlpha)

            // Render vector Lucide icon or 3D item
            val iconSize = if (isSelected) 14f * scale else 11.5f * scale
            val iconX = cardX + (cardW - iconSize) / 2f
            val iconY = cardY + (cardH - iconSize) / 2f - (if (showCounts) 1.5f * scale else 0f)

            val iconColor = if (isSelected) {
                UIColors.primary(cardAlpha)
            } else if (!isAvailable) {
                Color4b(180, 80, 80, cardAlpha)
            } else {
                UIColors.textColor(cardAlpha)
            }

            renderItemOrIcon(matrix, item, iconX, iconY, iconSize, scale, iconColor)

            // Count badge
            if (showCounts) {
                val badgeText = if (isAvailable) "$itemCount" else "0"
                val badgeFontSize = 5.5f * scale
                val textW = font.getWidth(badgeText, badgeFontSize)
                val badgeW = textW + 4.5f
                val badgeH = 8f * scale
                val badgeX = cardX + cardW - badgeW - 1.5f
                val badgeY = cardY + cardH - badgeH - 1.5f

                val badgeBg = if (isAvailable) Color4b(12, 14, 18, (cardAlpha * 0.85f).toInt()) else Color4b(70, 20, 20, (cardAlpha * 0.9f).toInt())
                val badgeTextColor = if (isAvailable) UIColors.textColor(cardAlpha) else Color4b(255, 110, 110, cardAlpha)

                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = badgeX,
                    y = badgeY,
                    width = badgeW,
                    height = badgeH,
                    color = badgeBg,
                    radius = 2f,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )

                font.drawString(
                    matrix = matrix,
                    text = badgeText,
                    x = badgeX + 2f,
                    y = badgeY + 1f,
                    size = badgeFontSize,
                    color = badgeTextColor,
                    shadow = false,
                    pipeline = ClientRenderPipeline.POPUP_TEXT
                )
            }

            // Top pointer notch above active slot
            if (isSelected) {
                val pointerY = cardY - 4.5f * scale
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = cardX + cardW / 2f - 2f,
                    y = pointerY,
                    width = 4f,
                    height = 2f,
                    color = UIColors.secondary(cardAlpha),
                    radius = 1f,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )
            }
        }

        // Center Info HUD (Below crosshair)
        val selectedItem = items.getOrNull(selectedIndex) ?: return
        val selectedCount = SwapItemResolver.countItem(selectedItem)
        val titleText = selectedItem.displayName
        val countText = if (selectedCount > 0) "$selectedCount in inventory" else "EMPTY (0)"

        val titleSize = 7.5f * scale
        val countSize = 6.0f * scale
        val maxTextW = maxOf(font.getWidth(titleText, titleSize), font.getWidth(countText, countSize))

        val infoW = (maxTextW + 22f) * scale
        val infoH = 22f * scale
        val infoX = cx - infoW / 2f
        val infoY = cy + effectiveRadius + 18f * scale

        // HudSurface card
        HudSurface.draw(matrix, infoX, infoY, infoW, infoH, 5f * scale, alphaInt)

        // Gradient title
        font.drawCenteredGradientString(
            matrix = matrix,
            text = titleText,
            centerX = cx,
            y = infoY + 3.5f * scale,
            size = titleSize,
            color1 = UIColors.primary(alphaInt),
            color2 = UIColors.secondary(alphaInt),
            offset = maxTextW / 4f
        )

        val countX = cx - font.getWidth(countText, countSize) / 2f
        val countY = infoY + 12.5f * scale
        val countColor = if (selectedCount > 0) UIColors.textColor((alphaInt * 0.85f).toInt()) else Color4b(255, 100, 100, alphaInt)
        font.drawString(
            matrix = matrix,
            text = countText,
            x = countX,
            y = countY,
            size = countSize,
            color = countColor,
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )
    }

    /**
     * 3D Depth Carousel Wheel.
     */
    private fun renderCarouselWheel(
        matrix: Matrix4f,
        font: Font,
        screenW: Float,
        screenH: Float,
        items: List<SwapItemType>,
        selectedIndex: Int,
        alpha: Float,
        scale: Float,
        showCounts: Boolean
    ) {
        val cx = screenW / 2f
        val cy = screenH / 2f + 40f
        val count = items.size
        if (count == 0) return

        val slotStep = 46f * scale
        val targetOffset = -selectedIndex * slotStep
        currentCarouselOffset += (targetOffset - currentCarouselOffset) * 0.22f

        val alphaInt = (alpha * 255).toInt().coerceIn(0, 255)

        for (i in 0 until count) {
            val item = items[i]
            val xCenter = cx + currentCarouselOffset + i * slotStep
            val dist = abs(xCenter - cx)
            val depthFactor = (1f - (dist / (slotStep * 3f)).coerceIn(0f, 1f))
            val isSelected = (i == selectedIndex)

            val itemScale = (0.85f + depthFactor * 0.35f) * scale
            val cardW = 32f * itemScale
            val cardH = 32f * itemScale
            val cardX = xCenter - cardW / 2f
            val cardY = cy - cardH / 2f

            val cardAlpha = (alphaInt * (0.5f + depthFactor * 0.5f)).toInt().coerceIn(0, 255)

            // HudSurface background
            HudSurface.draw(matrix, cardX, cardY, cardW, cardH, 5f * itemScale, cardAlpha)

            val iconSize = 13f * itemScale
            val iconX = cardX + (cardW - iconSize) / 2f
            val iconY = cardY + (cardH - iconSize) / 2f - (if (showCounts) 1.5f else 0f)

            val itemCount = SwapItemResolver.countItem(item)
            val iconColor = if (isSelected) UIColors.primary(cardAlpha) else UIColors.textColor(cardAlpha)

            renderItemOrIcon(matrix, item, iconX, iconY, iconSize, itemScale, iconColor)

            if (showCounts) {
                val badgeText = if (itemCount > 0) "$itemCount" else "0"
                val badgeFontSize = 5.5f * itemScale
                val textW = font.getWidth(badgeText, badgeFontSize)
                val badgeW = textW + 4f
                val badgeH = 8f * itemScale
                val badgeX = cardX + cardW - badgeW - 1f
                val badgeY = cardY + cardH - badgeH - 1f

                val badgeBg = if (itemCount > 0) Color4b(12, 14, 18, (cardAlpha * 0.85f).toInt()) else Color4b(70, 20, 20, cardAlpha)
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = badgeX,
                    y = badgeY,
                    width = badgeW,
                    height = badgeH,
                    color = badgeBg,
                    radius = 2f,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )
                font.drawString(
                    matrix = matrix,
                    text = badgeText,
                    x = badgeX + 2f,
                    y = badgeY + 1f,
                    size = badgeFontSize,
                    color = if (itemCount > 0) UIColors.textColor(cardAlpha) else Color4b(255, 110, 110, cardAlpha),
                    shadow = false,
                    pipeline = ClientRenderPipeline.POPUP_TEXT
                )
            }
        }

        // Center item label
        val selItem = items.getOrNull(selectedIndex) ?: return
        val countVal = SwapItemResolver.countItem(selItem)
        val text = "${selItem.displayName} • ${if (countVal > 0) "$countVal in inv" else "EMPTY"}"
        val fontSize = 7.0f * scale
        val textW = font.getWidth(text, fontSize)
        val lblX = cx - textW / 2f
        val lblY = cy + 24f * scale

        RenderUtils.roundedRect(
            matrix = matrix,
            x = lblX - 5f,
            y = lblY - 2f,
            width = textW + 10f,
            height = 13f * scale,
            color = Color4b(14, 16, 22, (alphaInt * 0.8f).toInt()),
            radius = 3f,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        font.drawString(
            matrix = matrix,
            text = text,
            x = lblX,
            y = lblY + 1f,
            size = fontSize,
            color = if (countVal > 0) UIColors.textColor(alphaInt) else Color4b(255, 100, 100, alphaInt),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )
    }

    /**
     * Modern sleek glassmorphism pill with live icons matching SixEyes HUD.
     */
    private fun renderModernPill(
        matrix: Matrix4f,
        font: Font,
        screenW: Float,
        screenH: Float,
        activeMode: String,
        currentType: SwapItemType?,
        targetType: SwapItemType?,
        isHealthCritical: Boolean,
        safetyPulse: Boolean,
        showCounts: Boolean
    ) {
        val curText = currentType?.displayName ?: "Empty"
        val nextText = targetType?.displayName ?: "-"

        val curCount = currentType?.let { SwapItemResolver.countItem(it) } ?: 0
        val nextCount = targetType?.let { SwapItemResolver.countItem(it) } ?: 0

        val modeBadge = when (activeMode) {
            "Double" -> "2X"
            "Triple" -> "3X"
            else -> "WHEEL"
        }

        val pillW = 142f
        val pillH = 19f
        val x = (screenW - pillW) / 2f
        val y = screenH - 62f

        val alphaInt = 255

        // Signature SixEyes HudSurface Card
        HudSurface.draw(matrix, x, y, pillW, pillH, 5f, alphaInt)

        // Safety Alert Pulse Border if low health
        if (isHealthCritical && safetyPulse) {
            val pulse = (sin(pulseTimer.toDouble()) * 0.5 + 0.5).toFloat()
            val pulseColor = Color4b(255, (40 + pulse * 60).toInt(), (40 + pulse * 60).toInt(), (140 + pulse * 115).toInt())
            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = x - 1f,
                y = y - 1f,
                width = pillW + 2f,
                height = pillH + 2f,
                color = Color4b.TRANSPARENT,
                radius = 5.5f,
                borderWidth = 1.2f,
                borderColor = pulseColor,
                pipeline = ClientRenderPipeline.POPUP_RECT
            )
        }

        // Left Mode Badge
        val badgeW = 20f
        val badgeH = 11f
        val badgeX = x + 4f
        val badgeY = y + 4f

        RenderUtils.roundedRect(
            matrix = matrix,
            x = badgeX,
            y = badgeY,
            width = badgeW,
            height = badgeH,
            color = if (isHealthCritical) Color4b(140, 30, 40, 220) else UIColors.primary(160),
            radius = 2.5f,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        val modeFontSize = 5.5f
        val modeTextW = font.getWidth(modeBadge, modeFontSize)
        font.drawString(
            matrix = matrix,
            text = modeBadge,
            x = badgeX + (badgeW - modeTextW) / 2f,
            y = badgeY + 2f,
            size = modeFontSize,
            color = Color4b.WHITE,
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        // Current item icon & name
        val iconY = y + (pillH - 11f) / 2f
        val curIconX = badgeX + badgeW + 6f
        val itemIconSize = 11f

        if (currentType != null) {
            val iconColor = UIColors.primary(255)
            renderItemOrIcon(matrix, currentType, curIconX, iconY, itemIconSize, 1f, iconColor)
        }

        val curLabel = if (showCounts && currentType != null) "$curText ($curCount)" else curText
        val curFontSize = 6.2f
        font.drawString(
            matrix = matrix,
            text = curLabel,
            x = curIconX + itemIconSize + 3f,
            y = y + 5.5f,
            size = curFontSize,
            color = UIColors.textColor(240),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        // Transition arrow
        val arrowX = x + 76f
        font.drawString(
            matrix = matrix,
            text = "→",
            x = arrowX,
            y = y + 5.0f,
            size = 7.5f,
            color = UIColors.secondary(255),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        // Next item icon & name
        val nextIconX = arrowX + 10f
        if (targetType != null) {
            val iconColor = if (nextCount > 0) UIColors.secondary(255) else Color4b(180, 80, 80, 220)
            renderItemOrIcon(matrix, targetType, nextIconX, iconY, itemIconSize, 1f, iconColor)
        }

        val nextLabel = if (showCounts && targetType != null) "$nextText ($nextCount)" else nextText
        font.drawString(
            matrix = matrix,
            text = nextLabel,
            x = nextIconX + itemIconSize + 3f,
            y = y + 5.5f,
            size = curFontSize,
            color = if (nextCount > 0) UIColors.textColor(240) else Color4b(255, 110, 110, 240),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )
    }

    private fun renderCrosshairHud(
        matrix: Matrix4f,
        font: Font,
        screenW: Float,
        screenH: Float,
        currentType: SwapItemType?,
        targetType: SwapItemType?,
        isHealthCritical: Boolean
    ) {
        val cx = screenW / 2f
        val cy = screenH / 2f

        val boxW = 46f
        val boxH = 16f
        val boxX = cx + 12f
        val boxY = cy - 8f

        HudSurface.draw(matrix, boxX, boxY, boxW, boxH, 4f, 220)

        val iconSize = 10f
        if (targetType != null) {
            renderItemOrIcon(matrix, targetType, boxX + 4f, boxY + 3f, iconSize, 1f, UIColors.secondary(240))
        }

        val targetName = targetType?.displayName ?: "-"
        val fontSize = 6.2f
        val textColor = if (isHealthCritical) Color4b(255, 90, 90, 240) else UIColors.textColor(240)

        font.drawString(
            matrix = matrix,
            text = targetName,
            x = boxX + iconSize + 6f,
            y = boxY + 4f,
            size = fontSize,
            color = textColor,
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )
    }

    /**
     * Renders either 3D Minecraft [ItemStack] (if graphics available) or crisp theme-colored [LucideIcons].
     */
    private fun renderItemOrIcon(
        matrix: Matrix4f,
        type: SwapItemType,
        x: Float,
        y: Float,
        size: Float,
        scale: Float,
        tint: Color4b
    ) {
        val gfx = RenderUtils.currentGraphics
        if (gfx != null) {
            val stack = SwapItemResolver.getPreviewStack(type)
            val pose = gfx.pose()
            val needScale = abs(scale - 1f) > 0.01f
            if (needScale) {
                pose.pushMatrix()
                pose.translate(x, y)
                pose.scale(scale, scale)
                gfx.item(stack, 0, 0)
                pose.popMatrix()
            } else {
                gfx.item(stack, x.toInt(), y.toInt())
            }
        } else {
            // Crisp vector LucideIcon perfectly matching SixEyes HUD theme
            val iconCode = getLucideIcon(type)
            LucideIcons.draw(
                matrix = matrix,
                codepoint = iconCode,
                x = x,
                y = y,
                size = size,
                color = tint,
                pipeline = ClientRenderPipeline.GUI_RECT
            )
        }
    }

    private fun getLucideIcon(type: SwapItemType): Int = when (type) {
        SwapItemType.TOTEM -> LucideIcons.CROWN
        SwapItemType.SHIELD -> LucideIcons.SHIELD
        SwapItemType.SPHERE -> LucideIcons.EYE
        SwapItemType.GAPPLE -> LucideIcons.HEART
        SwapItemType.CRYSTAL -> LucideIcons.SPARKLES
        SwapItemType.ANCHOR -> LucideIcons.ACTIVITY
        SwapItemType.CROSSBOW -> LucideIcons.CROSSHAIR
    }
}
