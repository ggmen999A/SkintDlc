package com.sixeyes.module.modules.render.targetesp.impl

import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.other.HealthResolverModule
import com.sixeyes.module.modules.other.NameProtectModule
import com.sixeyes.module.modules.render.targetesp.TargetRenderContext
import com.sixeyes.module.modules.render.targetesp.TargetRenderer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ReticleTargetRenderer : TargetRenderer {

    override fun render(ctx: TargetRenderContext) {
        val midY = ctx.centerY + ctx.height * 0.5
        val screen = ProjectionUtil.worldToScreen(ctx.centerX, midY, ctx.centerZ) ?: return

        val alpha = (245f * ctx.animAlpha).toInt().coerceIn(0, 255)
        val pulse = 1.0f + 0.06f * sin(ctx.time * 4.0f)
        val baseSize = (42f * ctx.size * pulse).coerceIn(20f, 160f)
        val half = baseSize * 0.5f

        val col = ctx.primaryColor.alpha(alpha)
        val accentCol = ctx.secondaryColor.alpha(alpha)

        // 1. Four corner brackets
        val cornerLen = baseSize * 0.28f
        val thick = (2.0f * ctx.size).coerceIn(1.2f, 4.0f)

        // Top-left
        RenderUtils.line(ctx.matrix, screen.x - half, screen.y - half, screen.x - half + cornerLen, screen.y - half, thick, col, ClientRenderPipeline.HUD_RECT)
        RenderUtils.line(ctx.matrix, screen.x - half, screen.y - half, screen.x - half, screen.y - half + cornerLen, thick, col, ClientRenderPipeline.HUD_RECT)
        // Top-right
        RenderUtils.line(ctx.matrix, screen.x + half, screen.y - half, screen.x + half - cornerLen, screen.y - half, thick, col, ClientRenderPipeline.HUD_RECT)
        RenderUtils.line(ctx.matrix, screen.x + half, screen.y - half, screen.x + half, screen.y - half + cornerLen, thick, col, ClientRenderPipeline.HUD_RECT)
        // Bottom-left
        RenderUtils.line(ctx.matrix, screen.x - half, screen.y + half, screen.x - half + cornerLen, screen.y + half, thick, col, ClientRenderPipeline.HUD_RECT)
        RenderUtils.line(ctx.matrix, screen.x - half, screen.y + half, screen.x - half, screen.y + half - cornerLen, thick, col, ClientRenderPipeline.HUD_RECT)
        // Bottom-right
        RenderUtils.line(ctx.matrix, screen.x + half, screen.y + half, screen.x + half - cornerLen, screen.y + half, thick, col, ClientRenderPipeline.HUD_RECT)
        RenderUtils.line(ctx.matrix, screen.x + half, screen.y + half, screen.x + half, screen.y + half - cornerLen, thick, col, ClientRenderPipeline.HUD_RECT)

        // 2. Rotating inner accent ring (dashed)
        val innerR = half * 0.62f
        val spin = ctx.time * ctx.speed * 1.8
        for (i in 0 until 4) {
            val a1 = spin + i * (PI * 0.5)
            val a2 = a1 + PI * 0.22
            val x1 = screen.x + cos(a1).toFloat() * innerR
            val y1 = screen.y + sin(a1).toFloat() * innerR
            val x2 = screen.x + cos(a2).toFloat() * innerR
            val y2 = screen.y + sin(a2).toFloat() * innerR
            RenderUtils.line(ctx.matrix, x1, y1, x2, y2, thick * 0.8f, accentCol, ClientRenderPipeline.HUD_RECT)
        }

        // 3. Target Info Pill below reticle
        val pillY = screen.y + half + 8f
        val hp = HealthResolverModule.getTotalHealth(ctx.target).coerceAtLeast(0f)
        val rawName = ctx.target.name.string
        val nameText = if (NameProtectModule.isEnabled() && NameProtectModule.hideInTags) {
            NameProtectModule.protectName(rawName)
        } else {
            rawName
        }
        val text = "%s • %.1f HP".format(nameText, hp)
        val font = Fonts.product_sans_medium
        val fontSize = 7.5f * ctx.size
        val textW = font.width(text, fontSize)
        val padX = 6f
        val pillW = textW + padX * 2f
        val pillH = fontSize + 6f
        val pillX = screen.x - pillW * 0.5f

        RenderUtils.roundedRectWithBorder(
            matrix = ctx.matrix,
            x = pillX,
            y = pillY,
            width = pillW,
            height = pillH,
            color = Color4b(15, 15, 20, (alpha * 0.82f).toInt()),
            radius = 3.5f,
            borderWidth = 1.0f,
            borderColor = col.alpha((alpha * 0.65f).toInt()),
            pipeline = ClientRenderPipeline.HUD_RECT
        )
        font.drawString(
            matrix = ctx.matrix,
            text = text,
            x = pillX + padX,
            y = pillY + 3.0f,
            size = fontSize,
            color = Color4b(255, 255, 255, alpha),
            pipeline = ClientRenderPipeline.HUD_TEXT
        )
    }

    override fun reset() {}
}
