package com.sixeyes.client.ui.widget

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.module.modules.render.InterfaceModule
import org.joml.Matrix4f

object GridRenderer {
    private val alphaAnim = AnimationUtil()

    var activeSnapX: Float? = null
    var activeSnapY: Float? = null

    fun render(matrix: Matrix4f) {
        val isAllowed = DraggableManager.isDragAllowed()
        val isDraggingAny = DraggableManager.draggables.values.any { it.dragging }
        val shouldShow = InterfaceModule.isEnabled() && InterfaceModule.grid && isAllowed && isDraggingAny

        alphaAnim.update()
        alphaAnim.run(if (shouldShow) 1.0 else 0.0, 250L, Easing.CUBIC_OUT)

        if (alphaAnim.value <= 0.01) {
            activeSnapX = null
            activeSnapY = null
            return
        }

        val anim = alphaAnim.value.toFloat()
        val window = mc.window
        val screenW = window.guiScaledWidth.toFloat()
        val screenH = window.guiScaledHeight.toFloat()

        // Fine grid lines
        val step = InterfaceModule.gridSize.coerceAtLeast(6f)
        val lineAlpha = (anim * (if (isDraggingAny) 0.12f else 0.06f) * 255f).toInt().coerceIn(0, 255)
        val lineColor = Color4b(255, 255, 255, lineAlpha)

        // Vertical grid lines
        var gx = step
        while (gx < screenW) {
            RenderUtils.rect(matrix, gx, 0f, 1f, screenH, lineColor)
            gx += step
        }

        // Horizontal grid lines
        var gy = step
        while (gy < screenH) {
            RenderUtils.rect(matrix, 0f, gy, screenW, 1f, lineColor)
            gy += step
        }

        // Center screen lines
        val midX = screenW / 2f
        val midY = screenH / 2f
        val centerAlpha = (anim * (if (isDraggingAny) 0.35f else 0.18f) * 255f).toInt().coerceIn(0, 255)
        val centerColor = UIColors.primary(centerAlpha)
        RenderUtils.rect(matrix, midX - 0.5f, 0f, 1f, screenH, centerColor)
        RenderUtils.rect(matrix, 0f, midY - 0.5f, screenW, 1f, centerColor)

        // Margin safe border (3px)
        val margin = 3f
        val marginAlpha = (anim * 0.15f * 255f).toInt().coerceIn(0, 255)
        val marginColor = Color4b(255, 255, 255, marginAlpha)
        RenderUtils.rect(matrix, margin, margin, screenW - margin * 2f, 1f, marginColor)
        RenderUtils.rect(matrix, margin, screenH - margin, screenW - margin * 2f, 1f, marginColor)
        RenderUtils.rect(matrix, margin, margin, 1f, screenH - margin * 2f, marginColor)
        RenderUtils.rect(matrix, screenW - margin, margin, 1f, screenH - margin * 2f, marginColor)

        // Active snap lines (magnetic guides)
        val snapAlpha = (anim * 220f).toInt().coerceIn(0, 255)
        val snapColor = UIColors.primary(snapAlpha)

        activeSnapX?.let { sx ->
            RenderUtils.rect(matrix, sx - 0.5f, 0f, 1f, screenH, snapColor)
        }
        activeSnapY?.let { sy ->
            RenderUtils.rect(matrix, 0f, sy - 0.5f, screenW, 1f, snapColor)
        }

        // Reset snap indicators for next frame
        activeSnapX = null
        activeSnapY = null
    }
}
