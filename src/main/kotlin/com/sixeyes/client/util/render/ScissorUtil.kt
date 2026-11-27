package com.sixeyes.client.util.render

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.render.main.ChromaRenderer
import org.joml.Vector4f
import kotlin.math.ceil
import kotlin.math.floor

object ScissorUtil {
    private val NO_SCISSOR = Vector4f(-100000f, 0f, 0f, 0f)
    private val EMPTY_SCISSOR = Vector4f(0f, 0f, 0f, 0f)
    private val CACHE_SCISSOR = Vector4f(-1f)

    // How many rects this utility has actually pushed onto the vanilla
    // graphics scissor stack. start() may skip pushing a degenerate rect,
    // so end() must only pop what was really pushed to keep the stack balanced.
    private var gfxScissorPushes = 0

    fun start(x: Float, y: Float, width: Float, height: Float) {
        ChromaRenderer.scissorStack.push(x, y, width, height)
        val gfx = RenderUtils.currentGraphics ?: return
        val cur = ChromaRenderer.scissorStack.current ?: return

        val minX = floor(cur.x()).toInt()
        val minY = floor(cur.y()).toInt()
        val maxX = ceil(cur.x() + cur.width()).toInt()
        val maxY = ceil(cur.y() + cur.height()).toInt()

        // A degenerate scissor (empty intersection of nested areas) must never
        // be enabled: GuiRenderer.enableScissor crashes the frame later with
        // "Scissor size must be >0, was 0x0". Nothing inside is visible anyway -
        // the outer scissor / the shader scissor already clips it away.
        if (maxX - minX <= 0 || maxY - minY <= 0) return

        gfx.enableScissor(minX, minY, maxX, maxY)

        // The vanilla scissor stack intersects the pushed rect with the previous
        // scissor (or the screen size). That can turn it into an empty 0x0
        // rectangle, which would crash the renderer at flush time - undo the push.
        // The content is fully clipped either way.
        val pushed = gfx.scissorStack.peek()
        if (pushed != null && (pushed.right() - pushed.left() <= 0 || pushed.bottom() - pushed.top() <= 0)) {
            gfx.disableScissor()
            return
        }
        gfxScissorPushes++
    }

    fun end() {
        ChromaRenderer.scissorStack.pop()
        if (gfxScissorPushes > 0) {
            gfxScissorPushes--
            RenderUtils.currentGraphics?.disableScissor()
        }
    }

    inline fun <T> withScissor(x: Float, y: Float, width: Float, height: Float, block: () -> T): T {
        start(x, y, width, height)
        try {
            return block()
        } finally {
            end()
        }
    }

    fun getCurrentScissorValues(): Vector4f {
        val rect = ChromaRenderer.scissorStack.current ?: return NO_SCISSOR
        if (rect.width() <= 0f || rect.height() <= 0f) {
            return EMPTY_SCISSOR
        }

        val scale = mc.window.guiScale.toFloat()
        val windowHeight = mc.window.height.toFloat()

        val realX = rect.x() * scale
        val realY = rect.y() * scale
        val realW = rect.width() * scale
        val realH = rect.height() * scale

        val glMinY = windowHeight - (realY + realH)
        val glMaxY = windowHeight - realY
        val glMinX = realX
        val glMaxX = realX + realW

        return CACHE_SCISSOR.set(glMinX, glMinY, glMaxX, glMaxY)
    }
}
