package com.sixeyes.module.modules.render.trails

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import kotlin.math.sin

internal enum class TrailColorMode(val displayName: String) {
    CUSTOM("Custom"),
    GRADIENT("Gradient"),
    THEME("Theme"),
    RAINBOW("Rainbow")
}

internal object TrailRenderSupport {
    private const val TWO_PI = (Math.PI * 2.0).toFloat()

    fun emitQuad(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        x0: Float, y0: Float, z0: Float, c0: Color4b,
        x1: Float, y1: Float, z1: Float, c1: Color4b,
        x2: Float, y2: Float, z2: Float, c2: Color4b,
        x3: Float, y3: Float, z3: Float, c3: Color4b
    ) {
        vc.addVertex(pose, x0, y0, z0).setColor(c0.r, c0.g, c0.b, c0.a)
        vc.addVertex(pose, x1, y1, z1).setColor(c1.r, c1.g, c1.b, c1.a)
        vc.addVertex(pose, x2, y2, z2).setColor(c2.r, c2.g, c2.b, c2.a)
        vc.addVertex(pose, x3, y3, z3).setColor(c3.r, c3.g, c3.b, c3.a)
    }

    fun resolveColor(
        mode: TrailColorMode,
        primaryColor: Color4b,
        secondaryColor: Color4b,
        phaseAngle: Float,
        timeSec: Float,
        saturation: Float = 0.85f
    ): Color4b = when (mode) {
        TrailColorMode.CUSTOM -> primaryColor

        TrailColorMode.GRADIENT -> {
            val blend = (0.5f + 0.5f * sin(phaseAngle)).coerceIn(0f, 1f)
            primaryColor.interpolateTo(secondaryColor, blend.toDouble())
        }

        TrailColorMode.THEME -> {
            val blend = (0.5f + 0.5f * sin(phaseAngle)).coerceIn(0f, 1f)
            M3Theme.currentPrimary.interpolateTo(M3Theme.currentSecondary, blend.toDouble())
        }

        TrailColorMode.RAINBOW -> {
            val wrapped = ((phaseAngle / TWO_PI) + timeSec * 0.25f) % 1f
            val hue = if (wrapped < 0f) wrapped + 1f else wrapped
            Color4b.ofHSB(hue, saturation, 1.0f)
        }
    }

    fun resolveCenterColor(
        mode: TrailColorMode,
        primaryColor: Color4b,
        secondaryColor: Color4b,
        phase: Float,
        timeSec: Float
    ): Color4b = when (mode) {
        TrailColorMode.CUSTOM -> primaryColor
        TrailColorMode.GRADIENT -> primaryColor.interpolateTo(secondaryColor, 0.5)
        TrailColorMode.THEME -> M3Theme.currentPrimary.interpolateTo(M3Theme.currentSecondary, 0.5)
        TrailColorMode.RAINBOW -> {
            val hue = ((timeSec * 0.25f + phase * 0.05f) % 1f + 1f) % 1f
            Color4b.ofHSB(hue, 0.78f, 1.0f)
        }
    }

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge0 == edge1) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
