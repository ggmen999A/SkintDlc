package com.sixeyes.module.modules.render.targetesp.impl

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.SpriteTextures
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.module.modules.render.targetesp.TargetRenderContext
import com.sixeyes.module.modules.render.targetesp.TargetRenderer
import java.util.ArrayDeque
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GhostsTargetRenderer : TargetRenderer {

    private class TrailPoint(val x: Double, val y: Double, val z: Double, val time: Long)

    private val trails = HashMap<Int, ArrayDeque<TrailPoint>>()

    companion object {
        private const val GHOST_TEX = "targetesp/ghost.png"
        private const val GLOW_TEX = "targetesp/glow.png"
    }

    override fun render(ctx: TargetRenderContext) {
        val camera = mc.gameRenderer.mainCamera()
        val camPos = if (camera.isInitialized) camera.position() else null

        val n = ctx.particleCount.coerceIn(2, 8)
        val now = System.currentTimeMillis()
        val orbitRadius = (ctx.radius * (ctx.width * 0.9 + 0.35)).toDouble()
        val baseH = ctx.centerY + ctx.height * 0.45

        for (i in 0 until n) {
            val angle = ctx.time * ctx.speed * 2.0 + (i.toDouble() * 2.0 * PI / n.toDouble())
            val gx = ctx.centerX + cos(angle) * orbitRadius
            val gy = baseH + sin(angle * 2.0 + i) * (ctx.height * 0.35)
            val gz = ctx.centerZ + sin(angle) * orbitRadius

            val ghostTrail = trails.getOrPut(i) { ArrayDeque() }
            ghostTrail.addLast(TrailPoint(gx, gy, gz, now))

            // Prune old trail points (> 450ms)
            while (ghostTrail.isNotEmpty() && now - ghostTrail.first.time > 450L) {
                ghostTrail.removeFirst()
            }

            // Draw Ribbon Trails
            if (ctx.trails && ghostTrail.size >= 2) {
                var prevScreen = ProjectionUtil.worldToScreen(ghostTrail.first.x, ghostTrail.first.y, ghostTrail.first.z)
                var idx = 0
                val total = ghostTrail.size
                for (pt in ghostTrail) {
                    val currScreen = ProjectionUtil.worldToScreen(pt.x, pt.y, pt.z)
                    if (prevScreen != null && currScreen != null) {
                        val progress = idx.toFloat() / total.toFloat()
                        val alpha = (progress * 190f * ctx.animAlpha).toInt().coerceIn(0, 255)
                        val trailCol = Color4b(
                            ((ctx.primaryColor.r * (1f - progress) + ctx.secondaryColor.r * progress)).toInt(),
                            ((ctx.primaryColor.g * (1f - progress) + ctx.secondaryColor.g * progress)).toInt(),
                            ((ctx.primaryColor.b * (1f - progress) + ctx.secondaryColor.b * progress)).toInt(),
                            alpha
                        )
                        val w = (2.2f * progress * ctx.size).coerceAtLeast(0.8f)
                        RenderUtils.line(ctx.matrix, prevScreen.x, prevScreen.y, currScreen.x, currScreen.y, w, trailCol, ClientRenderPipeline.HUD_RECT)
                    }
                    prevScreen = currScreen
                    idx++
                }
            }

            // Draw Ghost Sprite
            val screen = ProjectionUtil.worldToScreen(gx, gy, gz)
            if (screen != null) {
                val alpha = (255f * ctx.animAlpha).toInt().coerceIn(0, 255)
                val ghostCol = Color4b(
                    ((ctx.primaryColor.r * (i.toFloat() / n) + ctx.secondaryColor.r * (1f - i.toFloat() / n))).toInt(),
                    ((ctx.primaryColor.g * (i.toFloat() / n) + ctx.secondaryColor.g * (1f - i.toFloat() / n))).toInt(),
                    ((ctx.primaryColor.b * (i.toFloat() / n) + ctx.secondaryColor.b * (1f - i.toFloat() / n))).toInt(),
                    alpha
                )

                val distScale = if (camPos != null) {
                    val dx = gx - camPos.x
                    val dy = gy - camPos.y
                    val dz = gz - camPos.z
                    val dist = sqrt(dx * dx + dy * dy + dz * dz).toFloat().coerceAtLeast(0.75f)
                    (4.5f / dist).coerceIn(0.45f, 1.8f)
                } else 1f
                val spriteSize = (22f * ctx.size * distScale).coerceIn(8f, 72f)
                val glowSize = spriteSize * 1.8f

                // Soft glow bloom behind ghost (cross-backend OpenGL & Vulkan)
                SpriteTextures.drawCentered(
                    matrix = ctx.matrix,
                    path = GLOW_TEX,
                    centerX = screen.x,
                    centerY = screen.y,
                    width = glowSize,
                    height = glowSize,
                    tint = ghostCol.alpha((alpha * 0.45f).toInt()),
                    pipeline = ClientRenderPipeline.HUD_RECT
                )

                // Core ghost sprite with rounded fallback if missing
                val drawnGhost = SpriteTextures.drawCentered(
                    matrix = ctx.matrix,
                    path = GHOST_TEX,
                    centerX = screen.x,
                    centerY = screen.y,
                    width = spriteSize,
                    height = spriteSize,
                    tint = ghostCol,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )
                if (!drawnGhost) {
                    val r = spriteSize * 0.4f
                    RenderUtils.roundedRect(ctx.matrix, screen.x - r, screen.y - r, r * 2f, r * 2f, ghostCol, r, ClientRenderPipeline.HUD_RECT)
                }
            }
        }
    }

    override fun reset() {
        trails.clear()
    }
}
