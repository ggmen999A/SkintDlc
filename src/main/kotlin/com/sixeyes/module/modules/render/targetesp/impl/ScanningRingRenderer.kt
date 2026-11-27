package com.sixeyes.module.modules.render.targetesp.impl

import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.module.modules.render.targetesp.TargetRenderContext
import com.sixeyes.module.modules.render.targetesp.TargetRenderer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ScanningRingRenderer : TargetRenderer {

    override fun render(ctx: TargetRenderContext) {
        val segments = 32
        val baseRadius = (ctx.radius * (ctx.width * 0.85 + 0.3)).toDouble()
        val lineThickness = (2.2f * ctx.size).coerceIn(1.0f, 6.0f)
        val alpha = (240f * ctx.animAlpha).toInt().coerceIn(0, 255)

        // Primary Scanning Ring
        val progress1 = (0.5 + 0.45 * sin(ctx.time * ctx.speed * 2.5))
        val y1 = ctx.centerY + ctx.height * progress1
        renderCircle(ctx, y1, baseRadius, segments, lineThickness, alpha, 0.0)

        // Secondary Counter-Scanning Ring (slightly smaller, opposite phase)
        val progress2 = (0.5 + 0.45 * sin(ctx.time * ctx.speed * 2.5 + PI))
        val y2 = ctx.centerY + ctx.height * progress2
        renderCircle(ctx, y2, baseRadius * 0.88, segments, lineThickness * 0.75f, (alpha * 0.75f).toInt(), PI * 0.5)
    }

    private fun renderCircle(
        ctx: TargetRenderContext,
        y: Double,
        radius: Double,
        segments: Int,
        thickness: Float,
        alpha: Int,
        phaseOffset: Double
    ) {
        val step = 2.0 * PI / segments.toDouble()
        var prevScreen = ProjectionUtil.worldToScreen(
            ctx.centerX + cos(phaseOffset) * radius,
            y,
            ctx.centerZ + sin(phaseOffset) * radius
        )

        for (i in 1..segments) {
            val angle = phaseOffset + i.toDouble() * step
            val currScreen = ProjectionUtil.worldToScreen(
                ctx.centerX + cos(angle) * radius,
                y,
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
                RenderUtils.line(ctx.matrix, prevScreen.x, prevScreen.y, currScreen.x, currScreen.y, thickness, col)
            }
            prevScreen = currScreen
        }
    }

    override fun reset() {}
}
