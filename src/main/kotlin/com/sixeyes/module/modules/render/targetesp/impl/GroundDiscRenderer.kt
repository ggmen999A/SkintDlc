package com.sixeyes.module.modules.render.targetesp.impl

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.SpriteTextures
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.module.modules.render.targetesp.TargetRenderContext
import com.sixeyes.module.modules.render.targetesp.TargetRenderer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GroundDiscRenderer : TargetRenderer {

    companion object {
        private const val GLOW_TEX = "targetesp/glow.png"
    }

    override fun render(ctx: TargetRenderContext) {
        val groundY = ctx.centerY + 0.04
        val radius = (ctx.radius * (ctx.width * 0.95 + 0.35)).toDouble()
        val segments = 36
        val alpha = (230f * ctx.animAlpha).toInt().coerceIn(0, 255)
        val step = 2.0 * PI / segments.toDouble()

        // 1. Soft glowing center projected footprint (cross-backend OpenGL & Vulkan)
        val centerScreen = ProjectionUtil.worldToScreen(ctx.centerX, groundY, ctx.centerZ)
        if (centerScreen != null) {
            val camera = mc.gameRenderer.mainCamera()
            val distScale = if (camera.isInitialized) {
                val camPos = camera.position()
                val dx = ctx.centerX - camPos.x
                val dy = groundY - camPos.y
                val dz = ctx.centerZ - camPos.z
                val dist = sqrt(dx * dx + dy * dy + dz * dz).toFloat().coerceAtLeast(1.0f)
                (4.5f / dist).coerceIn(0.4f, 1.8f)
            } else 1f

            val glowSize = (radius * 85.0 * ctx.size * distScale).toFloat().coerceIn(24f, 240f)
            val glowCol = ctx.primaryColor.alpha((alpha * 0.4f).toInt())
            SpriteTextures.drawCentered(
                matrix = ctx.matrix,
                path = GLOW_TEX,
                centerX = centerScreen.x,
                centerY = centerScreen.y,
                width = glowSize,
                height = glowSize,
                tint = glowCol,
                pipeline = ClientRenderPipeline.HUD_RECT
            )
        }

        // 2. Outer Ring
        val spin = ctx.time * ctx.speed * 1.5
        var prevScreen = ProjectionUtil.worldToScreen(
            ctx.centerX + cos(spin) * radius,
            groundY,
            ctx.centerZ + sin(spin) * radius
        )

        for (i in 1..segments) {
            val angle = spin + i.toDouble() * step
            val currScreen = ProjectionUtil.worldToScreen(
                ctx.centerX + cos(angle) * radius,
                groundY,
                ctx.centerZ + sin(angle) * radius
            )

            if (prevScreen != null && currScreen != null) {
                val frac = i.toFloat() / segments.toFloat()
                val col = Color4b(
                    ((ctx.primaryColor.r * (1f - frac) + ctx.secondaryColor.r * frac)).toInt(),
                    ((ctx.primaryColor.g * (1f - frac) + ctx.secondaryColor.g * frac)).toInt(),
                    ((ctx.primaryColor.b * (1f - frac) + ctx.secondaryColor.b * frac)).toInt(),
                    alpha
                )
                RenderUtils.line(ctx.matrix, prevScreen.x, prevScreen.y, currScreen.x, currScreen.y, 2.0f * ctx.size, col, ClientRenderPipeline.HUD_RECT)
            }
            prevScreen = currScreen
        }

        // 3. Inner Ring (Counter-rotating, 70% radius)
        val innerR = radius * 0.7
        val innerSpin = -spin * 0.8
        var prevInner = ProjectionUtil.worldToScreen(
            ctx.centerX + cos(innerSpin) * innerR,
            groundY,
            ctx.centerZ + sin(innerSpin) * innerR
        )

        for (i in 1..segments) {
            val angle = innerSpin + i.toDouble() * step
            val currInner = ProjectionUtil.worldToScreen(
                ctx.centerX + cos(angle) * innerR,
                groundY,
                ctx.centerZ + sin(angle) * innerR
            )

            if (prevInner != null && currInner != null) {
                val frac = i.toFloat() / segments.toFloat()
                val col = Color4b(
                    ((ctx.secondaryColor.r * (1f - frac) + ctx.primaryColor.r * frac)).toInt(),
                    ((ctx.secondaryColor.g * (1f - frac) + ctx.primaryColor.g * frac)).toInt(),
                    ((ctx.secondaryColor.b * (1f - frac) + ctx.primaryColor.b * frac)).toInt(),
                    (alpha * 0.75f).toInt()
                )
                RenderUtils.line(ctx.matrix, prevInner.x, prevInner.y, currInner.x, currInner.y, 1.4f * ctx.size, col, ClientRenderPipeline.HUD_RECT)
            }
            prevInner = currInner
        }

        // 4. Accent cross ticks (4 ticks rotating around perimeter)
        for (k in 0..3) {
            val tickAngle = spin + k.toDouble() * (PI * 0.5)
            val pIn = ProjectionUtil.worldToScreen(
                ctx.centerX + cos(tickAngle) * (radius * 0.85),
                groundY,
                ctx.centerZ + sin(tickAngle) * (radius * 0.85)
            )
            val pOut = ProjectionUtil.worldToScreen(
                ctx.centerX + cos(tickAngle) * (radius * 1.15),
                groundY,
                ctx.centerZ + sin(tickAngle) * (radius * 1.15)
            )
            if (pIn != null && pOut != null) {
                RenderUtils.line(ctx.matrix, pIn.x, pIn.y, pOut.x, pOut.y, 2.4f * ctx.size, ctx.primaryColor.alpha(alpha), ClientRenderPipeline.HUD_RECT)
            }
        }
    }

    override fun reset() {}
}
