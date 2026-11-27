package com.sixeyes.client.ui.widget

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.interfaces.IRenderable
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.InterfaceModule
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import org.joml.Matrix4f
import kotlin.math.abs

/**
 * Visual interactive HUD Editor with magnetic snapping guides, alignment tools,
 * layout presets, widget inspector, anchor points, and Undo / Redo history.
 */
class HudEditorScreen(var parentScreen: Screen? = null) : Screen(Component.literal("HUD Editor")), IRenderable {

    companion object {
        var isDummyActive: Boolean = true
    }

    private val history = HudHistory()
    private var selectedDraggable: Draggable? = null
    private var inspectorDraggable: Draggable? = null
    private var isDraggingWidget = false

    private val fontBold = Fonts.google_sans_bold
    private val fontMedium = Fonts.google_sans_medium

    override fun init() {
        super.init()
        isDummyActive = true
        DraggableManager.resetDragging()
    }

    override fun removed() {
        super.removed()
        isDummyActive = false
        DraggableManager.resetDragging()
        DraggableManager.save()
    }

    override fun render(mouseX: Int, mouseY: Int) {
        val matrix = MatrixControl.matrix4fStack
        val window = mc.window
        val screenW = window.guiScaledWidth.toFloat()
        val screenH = window.guiScaledHeight.toFloat()

        // 1. Dark ambient background tint
        val cTop = Color4b(5, 7, 12, 110)
        val cBottom = Color4b(2, 4, 8, 140)
        RenderUtils.gradientRect(
            matrix,
            0f, 0f, screenW, screenH,
            cTop, cTop, cBottom, cBottom,
            ClientRenderPipeline.GUI_RECT
        )

        // 2. Draw smart alignment guides and bounding boxes around widgets
        renderWidgetBoxesAndGuides(matrix, screenW, screenH, mouseX.toDouble(), mouseY.toDouble())

        // 3. Render Widgets (via WidgetManager)
        WidgetManager.render(matrix)

        // 4. Render Inspector panel if a widget is inspected
        renderInspector(matrix, screenW, screenH, mouseX.toDouble(), mouseY.toDouble())

        // 5. Render Top Toolbar
        renderToolbar(matrix, screenW, mouseX.toDouble(), mouseY.toDouble())

        // 6. Render Bottom Status / Shortcut Hint Bar
        renderBottomHintBar(matrix, screenW, screenH)
    }

    private fun renderWidgetBoxesAndGuides(
        matrix: Matrix4f,
        screenW: Float,
        screenH: Float,
        mouseX: Double,
        mouseY: Double
    ) {
        val primColor = UIColors.primary(220)
        val secColor = UIColors.secondary(180)
        val guideColor = Color4b(80, 200, 255, 160)

        // Draw screen center crosshair guides if snap is active
        if (InterfaceModule.gridSnap) {
            val cx = screenW / 2f
            val cy = screenH / 2f
            RenderUtils.rect(matrix, cx - 0.5f, 0f, 1f, screenH, Color4b(120, 210, 255, 35))
            RenderUtils.rect(matrix, 0f, cy - 0.5f, screenW, 1f, Color4b(120, 210, 255, 35))
        }

        // Active magnetic guides from GridRenderer
        if (GridRenderer.activeSnapX != null) {
            val sx = GridRenderer.activeSnapX!!
            RenderUtils.rect(matrix, sx - 0.5f, 0f, 1f, screenH, guideColor)
        }
        if (GridRenderer.activeSnapY != null) {
            val sy = GridRenderer.activeSnapY!!
            RenderUtils.rect(matrix, 0f, sy - 0.5f, screenW, 1f, guideColor)
        }

        // Draw bounding boxes around all active draggable widgets
        for (drag in DraggableManager.draggables.values) {
            if (drag.width <= 0f || drag.height <= 0f) continue
            val isHover = drag.isHovering()
            val isSelected = drag === selectedDraggable
            val isInspected = drag === inspectorDraggable

            val borderColor = when {
                drag.dragging -> Color4b(255, 215, 64, 240)
                isInspected -> Color4b(245, 130, 255, 230)
                isSelected -> primColor
                isHover -> secColor
                else -> Color4b(255, 255, 255, 45)
            }

            val fillColor = when {
                drag.dragging -> Color4b(255, 215, 64, 25)
                isInspected -> Color4b(245, 130, 255, 20)
                isSelected -> Color4b(primColor.r, primColor.g, primColor.b, 25)
                isHover -> Color4b(secColor.r, secColor.g, secColor.b, 18)
                else -> Color4b(0, 0, 0, 0)
            }

            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = drag.x - 2f,
                y = drag.y - 2f,
                width = drag.width + 4f,
                height = drag.height + 4f,
                color = fillColor,
                radius = 4f,
                borderWidth = 1f,
                borderColor = borderColor
            )

            // Small badge with widget name & anchor
            if (isHover || isSelected || isInspected || drag.dragging) {
                val badgeText = "${drag.name} [${drag.anchor.displayName}]"
                val badgeW = fontMedium.getWidth(badgeText, 5.5f) + 6f
                val badgeH = 9f
                val badgeX = drag.x
                val badgeY = (drag.y - badgeH - 3f).coerceAtLeast(30f)

                RenderUtils.roundedRectWithBorder(
                    matrix = matrix,
                    x = badgeX,
                    y = badgeY,
                    width = badgeW,
                    height = badgeH,
                    color = Color4b(15, 20, 30, 210),
                    radius = 2.5f,
                    borderWidth = 0.75f,
                    borderColor = borderColor
                )
                fontMedium.drawString(matrix, badgeText, badgeX + 3f, badgeY + 2f, 5.5f, UIColors.textColor(240))
            }
        }
    }

    private fun renderToolbar(matrix: Matrix4f, screenW: Float, mouseX: Double, mouseY: Double) {
        val barH = 24f
        val barY = 5f
        val barW = (screenW - 24f).coerceAtMost(560f)
        val barX = (screenW - barW) * 0.5f

        // Frosted toolbar container
        HudSurface.draw(matrix, barX, barY, barW, barH, 6f, 235)

        var curX = barX + 6f
        val itemY = barY + 3f
        val itemH = barH - 6f

        // 1. Back button
        val backW = 38f
        val backHover = isMouseOver(mouseX, mouseY, curX, itemY, backW, itemH)
        drawButton(matrix, curX, itemY, backW, itemH, "✕ Exit", backHover, isAccent = false)
        curX += backW + 5f

        // Divider
        RenderUtils.rect(matrix, curX, itemY + 2f, 1f, itemH - 4f, Color4b(255, 255, 255, 35))
        curX += 6f

        // 2. Presets: PvP, Clean, Default
        val pvpW = 30f
        val pvpHover = isMouseOver(mouseX, mouseY, curX, itemY, pvpW, itemH)
        drawButton(matrix, curX, itemY, pvpW, itemH, "PvP", pvpHover)
        curX += pvpW + 3f

        val cleanW = 34f
        val cleanHover = isMouseOver(mouseX, mouseY, curX, itemY, cleanW, itemH)
        drawButton(matrix, curX, itemY, cleanW, itemH, "Clean", cleanHover)
        curX += cleanW + 3f

        val defW = 34f
        val defHover = isMouseOver(mouseX, mouseY, curX, itemY, defW, itemH)
        drawButton(matrix, curX, itemY, defW, itemH, "Reset", defHover)
        curX += defW + 5f

        // Divider
        RenderUtils.rect(matrix, curX, itemY + 2f, 1f, itemH - 4f, Color4b(255, 255, 255, 35))
        curX += 6f

        // 3. Alignment Tools (Align selected or all)
        val cXW = 44f
        val cXHover = isMouseOver(mouseX, mouseY, curX, itemY, cXW, itemH)
        drawButton(matrix, curX, itemY, cXW, itemH, "Center X", cXHover)
        curX += cXW + 3f

        // 4. Snap Toggle
        val snapW = 40f
        val snapHover = isMouseOver(mouseX, mouseY, curX, itemY, snapW, itemH)
        val snapText = if (InterfaceModule.gridSnap) "Snap: ON" else "Snap: OFF"
        drawButton(matrix, curX, itemY, snapW, itemH, snapText, snapHover, isAccent = InterfaceModule.gridSnap)
        curX += snapW + 3f

        // 5. Grid Toggle
        val gridW = 36f
        val gridHover = isMouseOver(mouseX, mouseY, curX, itemY, gridW, itemH)
        val gridText = if (InterfaceModule.grid) "Grid: ON" else "Grid: OFF"
        drawButton(matrix, curX, itemY, gridW, itemH, gridText, gridHover, isAccent = InterfaceModule.grid)
        curX += gridW + 3f

        // 6. Dummy Preview Toggle
        val dummyW = 44f
        val dummyHover = isMouseOver(mouseX, mouseY, curX, itemY, dummyW, itemH)
        val dummyText = if (isDummyActive) "Dummy: ON" else "Dummy: OFF"
        drawButton(matrix, curX, itemY, dummyW, itemH, dummyText, dummyHover, isAccent = isDummyActive)
        curX += dummyW + 5f

        // Divider
        RenderUtils.rect(matrix, curX, itemY + 2f, 1f, itemH - 4f, Color4b(255, 255, 255, 35))
        curX += 6f

        // 7. Undo / Redo
        val undoW = 32f
        val undoHover = isMouseOver(mouseX, mouseY, curX, itemY, undoW, itemH)
        val canUndo = history.canUndo()
        drawButton(matrix, curX, itemY, undoW, itemH, "⟲ Undo", undoHover && canUndo, isMuted = !canUndo)
        curX += undoW + 3f

        val redoW = 32f
        val redoHover = isMouseOver(mouseX, mouseY, curX, itemY, redoW, itemH)
        val canRedo = history.canRedo()
        drawButton(matrix, curX, itemY, redoW, itemH, "⟳ Redo", redoHover && canRedo, isMuted = !canRedo)
    }

    private fun drawButton(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        text: String,
        isHovered: Boolean,
        isAccent: Boolean = false,
        isMuted: Boolean = false
    ) {
        val bgAlpha = when {
            isMuted -> 25
            isAccent && isHovered -> 160
            isAccent -> 120
            isHovered -> 80
            else -> 40
        }
        val bgColor = if (isAccent) {
            val prim = UIColors.primary(255)
            Color4b(prim.r, prim.g, prim.b, bgAlpha)
        } else {
            Color4b(255, 255, 255, bgAlpha)
        }

        val borderAlpha = if (isHovered && !isMuted) 140 else 40
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = x,
            y = y,
            width = w,
            height = h,
            color = bgColor,
            radius = 3.5f,
            borderWidth = 0.75f,
            borderColor = Color4b(255, 255, 255, borderAlpha)
        )

        val font = fontMedium
        val fontSize = 6f
        val textW = font.getWidth(text, fontSize)
        val textX = x + (w - textW) * 0.5f
        val textY = y + (h - fontSize) * 0.5f + 0.5f

        val textColor = when {
            isMuted -> Color4b(140, 140, 150, 120)
            isAccent -> UIColors.primary(255)
            isHovered -> UIColors.textColor(255)
            else -> UIColors.textColor(210)
        }
        font.drawString(matrix, text, textX, textY, fontSize, textColor)
    }

    private fun renderInspector(
        matrix: Matrix4f,
        screenW: Float,
        screenH: Float,
        mouseX: Double,
        mouseY: Double
    ) {
        val drag = inspectorDraggable ?: return
        val panelW = 120f
        val panelH = 105f

        // Position inspector near widget without clipping off screen
        var panelX = drag.x + drag.width + 8f
        if (panelX + panelW > screenW - 6f) {
            panelX = (drag.x - panelW - 8f).coerceAtLeast(6f)
        }
        var panelY = drag.y
        if (panelY + panelH > screenH - 24f) {
            panelY = (screenH - panelH - 24f).coerceAtLeast(34f)
        }

        HudSurface.draw(matrix, panelX, panelY, panelW, panelH, 6f, 240)

        // Title: Widget Name
        fontBold.drawString(matrix, drag.name, panelX + 7f, panelY + 6f, 7f, UIColors.textColor(255))
        RenderUtils.rect(matrix, panelX + 7f, panelY + 16f, panelW - 14f, 1f, Color4b(255, 255, 255, 25))

        // Coordinates & Anchor info
        val posText = "Pos: ${drag.x.toInt()}x${drag.y.toInt()}"
        fontMedium.drawString(matrix, posText, panelX + 7f, panelY + 20f, 5.5f, UIColors.textColor(180))

        fontMedium.drawString(matrix, "Anchor: ${drag.anchor.displayName}", panelX + 7f, panelY + 28f, 5.5f, UIColors.primary(230))

        // 3x3 Anchor selection grid
        val gridStartX = panelX + 7f
        val gridStartY = panelY + 38f
        val btnSize = 13f
        val gap = 2.5f

        val anchors = arrayOf(
            Anchor.TOP_LEFT, Anchor.TOP_CENTER, Anchor.TOP_RIGHT,
            Anchor.CENTER_LEFT, Anchor.CENTER, Anchor.CENTER_RIGHT,
            Anchor.BOTTOM_LEFT, Anchor.BOTTOM_CENTER, Anchor.BOTTOM_RIGHT
        )

        for (row in 0..2) {
            for (col in 0..2) {
                val idx = row * 3 + col
                val anc = anchors[idx]
                val bx = gridStartX + col * (btnSize + gap)
                val by = gridStartY + row * (btnSize + gap)
                val isCurrent = drag.anchor == anc
                val isBtnHover = isMouseOver(mouseX, mouseY, bx, by, btnSize, btnSize)

                val btnBg = when {
                    isCurrent -> UIColors.primary(200)
                    isBtnHover -> Color4b(255, 255, 255, 80)
                    else -> Color4b(255, 255, 255, 30)
                }
                RenderUtils.roundedRectWithBorder(
                    matrix = matrix,
                    x = bx,
                    y = by,
                    width = btnSize,
                    height = btnSize,
                    color = btnBg,
                    radius = 2.5f,
                    borderWidth = 0.5f,
                    borderColor = Color4b(255, 255, 255, 50)
                )

                val label = when (anc) {
                    Anchor.TOP_LEFT -> "TL"; Anchor.TOP_CENTER -> "TC"; Anchor.TOP_RIGHT -> "TR"
                    Anchor.CENTER_LEFT -> "CL"; Anchor.CENTER -> "C"; Anchor.CENTER_RIGHT -> "CR"
                    Anchor.BOTTOM_LEFT -> "BL"; Anchor.BOTTOM_CENTER -> "BC"; else -> "BR"
                }
                val labelW = fontMedium.getWidth(label, 4.5f)
                val textCol = if (isCurrent) Color4b(15, 20, 30, 255) else UIColors.textColor(220)
                fontMedium.drawString(matrix, label, bx + (btnSize - labelW) * 0.5f, by + 3.5f, 4.5f, textCol)
            }
        }

        // Close button for inspector
        val closeW = 46f
        val closeH = 14f
        val closeX = panelX + (panelW - closeW) * 0.5f
        val closeY = panelY + panelH - closeH - 5f
        val closeHover = isMouseOver(mouseX, mouseY, closeX, closeY, closeW, closeH)
        drawButton(matrix, closeX, closeY, closeW, closeH, "Close", closeHover)
    }

    private fun renderBottomHintBar(matrix: Matrix4f, screenW: Float, screenH: Float) {
        val hintText = "[LMB] Drag Widget  •  [RMB] Widget Anchor Inspector  •  [Ctrl+Z] Undo  •  [Ctrl+Y] Redo  •  [Esc] Exit"
        val font = fontMedium
        val fontSize = 6f
        val textW = font.getWidth(hintText, fontSize)
        val textX = (screenW - textW) * 0.5f
        val textY = screenH - 14f

        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = textX - 8f,
            y = textY - 3f,
            width = textW + 16f,
            height = 13f,
            color = Color4b(10, 14, 22, 180),
            radius = 3.5f,
            borderWidth = 0.5f,
            borderColor = Color4b(255, 255, 255, 30)
        )
        font.drawString(matrix, hintText, textX, textY, fontSize, UIColors.textColor(200))
    }

    override fun mouseClicked(event: MouseButtonEvent, bl: Boolean): Boolean {
        val mouseX = event.x()
        val mouseY = event.y()
        val button = event.button()
        val window = mc.window
        val screenW = window.guiScaledWidth.toFloat()

        // 1. Check Top Toolbar clicks
        val barH = 24f
        val barY = 5f
        val barW = (screenW - 24f).coerceAtMost(560f)
        val barX = (screenW - barW) * 0.5f

        if (mouseY in barY..(barY + barH) && mouseX in barX..(barX + barW)) {
            handleToolbarClick(mouseX, mouseY, barX, barY, barH)
            return true
        }

        // 2. Check Inspector clicks
        val insp = inspectorDraggable
        if (insp != null) {
            val panelW = 120f
            val panelH = 105f
            var panelX = insp.x + insp.width + 8f
            if (panelX + panelW > screenW - 6f) panelX = (insp.x - panelW - 8f).coerceAtLeast(6f)
            var panelY = insp.y
            val screenH = window.guiScaledHeight.toFloat()
            if (panelY + panelH > screenH - 24f) panelY = (screenH - panelH - 24f).coerceAtLeast(34f)

            if (mouseX in panelX..(panelX + panelW) && mouseY in panelY..(panelY + panelH)) {
                handleInspectorClick(insp, mouseX, mouseY, panelX, panelY, panelW, panelH)
                return true
            } else {
                inspectorDraggable = null
            }
        }

        // 3. Right Click on Widget -> Open Inspector
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            val clicked = DraggableManager.draggables.values.findLast { it.isHovering() }
            if (clicked != null) {
                inspectorDraggable = clicked
                selectedDraggable = clicked
                return true
            }
        }

        // 4. Left Click on Widget -> Start dragging
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            val clicked = DraggableManager.draggables.values.findLast { it.isHovering() }
            if (clicked != null) {
                history.begin()
                selectedDraggable = clicked
                isDraggingWidget = true
                DraggableManager.onClick(button)
                return true
            }
        }

        return super.mouseClicked(event, bl)
    }

    private fun handleToolbarClick(mouseX: Double, mouseY: Double, barX: Float, barY: Float, barH: Float) {
        var curX = barX + 6f
        val itemY = barY + 3f
        val itemH = barH - 6f

        // Exit
        val backW = 38f
        if (isMouseOver(mouseX, mouseY, curX, itemY, backW, itemH)) {
            exitScreen()
            return
        }
        curX += backW + 11f

        // Presets
        val pvpW = 30f
        if (isMouseOver(mouseX, mouseY, curX, itemY, pvpW, itemH)) {
            history.begin()
            DraggableManager.applyPreset("competitive pvp")
            history.end()
            return
        }
        curX += pvpW + 3f

        val cleanW = 34f
        if (isMouseOver(mouseX, mouseY, curX, itemY, cleanW, itemH)) {
            history.begin()
            DraggableManager.applyPreset("clean minimal")
            history.end()
            return
        }
        curX += cleanW + 3f

        val defW = 34f
        if (isMouseOver(mouseX, mouseY, curX, itemY, defW, itemH)) {
            history.begin()
            DraggableManager.applyPreset("default")
            history.end()
            return
        }
        curX += defW + 11f

        // Center X
        val cXW = 44f
        if (isMouseOver(mouseX, mouseY, curX, itemY, cXW, itemH)) {
            history.begin()
            val target = selectedDraggable
            val screenW = mc.window.guiScaledWidth.toFloat()
            if (target != null) {
                target.applyPosition((screenW - target.width) / 2f, target.y)
            } else {
                DraggableManager.draggables["Dynamic Island"]?.let { it.applyPosition((screenW - it.width) / 2f, it.y) }
                DraggableManager.draggables["Target info"]?.let { it.applyPosition((screenW - it.width) / 2f, it.y) }
            }
            history.end()
            return
        }
        curX += cXW + 3f

        // Snap toggle
        val snapW = 40f
        if (isMouseOver(mouseX, mouseY, curX, itemY, snapW, itemH)) {
            InterfaceModule.gridSnap = !InterfaceModule.gridSnap
            return
        }
        curX += snapW + 3f

        // Grid toggle
        val gridW = 36f
        if (isMouseOver(mouseX, mouseY, curX, itemY, gridW, itemH)) {
            InterfaceModule.grid = !InterfaceModule.grid
            return
        }
        curX += gridW + 3f

        // Dummy toggle
        val dummyW = 44f
        if (isMouseOver(mouseX, mouseY, curX, itemY, dummyW, itemH)) {
            isDummyActive = !isDummyActive
            return
        }
        curX += dummyW + 11f

        // Undo
        val undoW = 32f
        if (isMouseOver(mouseX, mouseY, curX, itemY, undoW, itemH)) {
            history.undo()
            return
        }
        curX += undoW + 3f

        // Redo
        val redoW = 32f
        if (isMouseOver(mouseX, mouseY, curX, itemY, redoW, itemH)) {
            history.redo()
            return
        }
    }

    private fun handleInspectorClick(
        drag: Draggable,
        mouseX: Double,
        mouseY: Double,
        panelX: Float,
        panelY: Float,
        panelW: Float,
        panelH: Float
    ) {
        val gridStartX = panelX + 7f
        val gridStartY = panelY + 38f
        val btnSize = 13f
        val gap = 2.5f

        val anchors = arrayOf(
            Anchor.TOP_LEFT, Anchor.TOP_CENTER, Anchor.TOP_RIGHT,
            Anchor.CENTER_LEFT, Anchor.CENTER, Anchor.CENTER_RIGHT,
            Anchor.BOTTOM_LEFT, Anchor.BOTTOM_CENTER, Anchor.BOTTOM_RIGHT
        )

        for (row in 0..2) {
            for (col in 0..2) {
                val idx = row * 3 + col
                val anc = anchors[idx]
                val bx = gridStartX + col * (btnSize + gap)
                val by = gridStartY + row * (btnSize + gap)

                if (isMouseOver(mouseX, mouseY, bx, by, btnSize, btnSize)) {
                    history.begin()
                    drag.setAnchor(anc)
                    history.end()
                    return
                }
            }
        }

        // Close button
        val closeW = 46f
        val closeH = 14f
        val closeX = panelX + (panelW - closeW) * 0.5f
        val closeY = panelY + panelH - closeH - 5f
        if (isMouseOver(mouseX, mouseY, closeX, closeY, closeW, closeH)) {
            inspectorDraggable = null
        }
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        val button = event.button()
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            DraggableManager.onRelease(button)
            if (isDraggingWidget) {
                isDraggingWidget = false
                history.end()
            }
        }
        return super.mouseReleased(event)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val keyCode = event.key()
        val isCtrl = event.hasControlDown() || InputConstants.isKeyDown(341) || InputConstants.isKeyDown(345)
        val isShift = event.hasShiftDown()

        // Ctrl + Z = Undo
        if (isCtrl && !isShift && keyCode == InputConstants.KEY_Z) {
            history.undo()
            return true
        }

        // Ctrl + Y or Ctrl + Shift + Z = Redo
        if ((isCtrl && keyCode == InputConstants.KEY_Y) || (isCtrl && isShift && keyCode == InputConstants.KEY_Z)) {
            history.redo()
            return true
        }

        if (keyCode == InputConstants.KEY_ESCAPE) {
            exitScreen()
            return true
        }

        return super.keyPressed(event)
    }

    private fun exitScreen() {
        if (parentScreen != null) {
            mc.gui.setScreen(parentScreen)
        } else {
            mc.gui.setScreen(null)
        }
    }

    private fun isMouseOver(mx: Double, my: Double, x: Float, y: Float, w: Float, h: Float): Boolean =
        mx >= x && mx <= x + w && my >= y && my <= y + h
}
