package com.sixeyes.client.ui.widget

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.HudBlurRenderer
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.VulkanShapes
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.rect.RectRenderer
import com.sixeyes.module.modules.other.OptimizerModule
import com.sixeyes.module.modules.render.InterfaceModule
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Shared HUD card background renderer combining soft theme-tinted outer bloom,
 * rounded-SDF backdrop blur (both the direct OpenGL path and the deferred GUI
 * render path), and frosted glass translucency with a rim border.
 *
 * Draw budget per card: 1 bloom (SDF glow) + 1 blur + 1 fill/rim + 1 specular.
 * The deferred GUI path samples the blur texture captured in the previous
 * frame, so no extra capture pass is introduced for it.
 */
object HudSurface {
    private val BLOOM_SHELLS = arrayOf(
        11.0f to 0.08f,
        8.5f to 0.14f,
        6.0f to 0.24f,
        3.8f to 0.40f,
        2.0f to 0.62f,
        0.9f to 0.85f
    )

    private val tmpPos0 = Vector3f()
    private val tmpPos1 = Vector3f()

    data class ScreenUv(val u0: Float, val v0: Float, val u1: Float, val v1: Float)

    fun computeScreenUv(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        screenW: Float,
        screenH: Float
    ): ScreenUv {
        val safeW = screenW.coerceAtLeast(1f)
        val safeH = screenH.coerceAtLeast(1f)
        matrix.transformPosition(x, y, 0f, tmpPos0)
        matrix.transformPosition(x + width, y + height, 0f, tmpPos1)
        return ScreenUv(
            u0 = tmpPos0.x / safeW,
            v0 = 1f - tmpPos0.y / safeH,
            u1 = tmpPos1.x / safeW,
            v1 = 1f - tmpPos1.y / safeH
        )
    }

    fun draw(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        alpha: Int = 255,
        blurStrength: Float = 1f
    ) {
        if (width <= 0f || height <= 0f) return
        val clampedAlpha = alpha.coerceIn(0, 255)
        if (clampedAlpha <= 0) return

        val gfx = RenderUtils.currentGraphics
        val fastHud = OptimizerModule.shouldFastHudSurface()

        // 1. Soft outer neon bloom. In the deferred GUI path the stacked shells
        //    collapse into a single exponential-falloff SDF draw; the direct
        //    OpenGL path keeps the legacy shells.
        if (InterfaceModule.bloom && InterfaceModule.bloomStrength > 0.01) {
            val strength = InterfaceModule.bloomStrength.toFloat().coerceIn(0f, 1.5f)
            val baseGlowAlpha = (clampedAlpha * 0.24f * strength).toInt().coerceIn(0, 140)
            if (baseGlowAlpha > 0) {
                val prim = UIColors.primary(255)
                val sec = UIColors.secondary(255)
                if (gfx != null) {
                    val spread = if (fastHud) 4.5f else 8.5f
                    val a1 = (baseGlowAlpha * 0.92f).toInt().coerceIn(0, 255)
                    val a2 = (baseGlowAlpha * 0.78f).toInt().coerceIn(0, 255)
                    if (a1 > 0) {
                        VulkanShapes.drawSoftGlow(
                            gfx = gfx,
                            x = x,
                            y = y,
                            width = width,
                            height = height,
                            radius = radius + spread * 0.3f,
                            spread = spread,
                            cTL = prim.alpha(a1).argb,
                            cTR = sec.alpha(a2).argb,
                            cBR = sec.alpha(a2).argb,
                            cBL = prim.alpha(a1).argb
                        )
                    }
                } else {
                    if (fastHud) {
                        val spread = 5.5f
                        val a1 = (baseGlowAlpha * 0.45f).toInt().coerceIn(0, 255)
                        val a2 = (baseGlowAlpha * 0.38f).toInt().coerceIn(0, 255)
                        if (a1 > 0) {
                            RenderUtils.roundedGradientRect(
                                matrix = matrix,
                                x = x - spread,
                                y = y - spread,
                                width = width + spread * 2f,
                                height = height + spread * 2f,
                                radius = radius + spread * 0.7f,
                                topLeft = prim.alpha(a1),
                                topRight = sec.alpha(a2),
                                bottomRight = sec.alpha(a2),
                                bottomLeft = prim.alpha(a1),
                                pipeline = ClientRenderPipeline.HUD_RECT
                            )
                        }
                    } else {
                        for ((spread, factor) in BLOOM_SHELLS) {
                            val a1 = (baseGlowAlpha * factor).toInt().coerceIn(0, 255)
                            val a2 = (baseGlowAlpha * factor * 0.85f).toInt().coerceIn(0, 255)
                            if (a1 <= 0) continue
                            RenderUtils.roundedGradientRect(
                                matrix = matrix,
                                x = x - spread,
                                y = y - spread,
                                width = width + spread * 2f,
                                height = height + spread * 2f,
                                radius = radius + spread * 0.7f,
                                topLeft = prim.alpha(a1),
                                topRight = sec.alpha(a2),
                                bottomRight = sec.alpha(a2),
                                bottomLeft = prim.alpha(a1),
                                pipeline = ClientRenderPipeline.HUD_RECT
                            )
                        }
                    }
                }
            }
        }

        // 2. Real backdrop blur clipped inside the rounded widget card. The GUI
        //    path samples the previous frame's blur texture through a textured
        //    SDF render state (one frame of latency, imperceptible for a
        //    frosted background); the direct path blits it immediately.
        val blurSetup = if (gfx != null) HudBlurRenderer.blurTextureSetup() else null
        val blurReady = InterfaceModule.blur && HudBlurRenderer.isReady() &&
            (gfx == null || blurSetup != null)
        if (blurReady) {
            val strength = blurStrength.coerceIn(0f, 1f)
            if (gfx != null && blurSetup != null) {
                val aNorm = (clampedAlpha / 255f * strength)
                VulkanShapes.drawBlurredRoundedRect(
                    gfx = gfx,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    radius = radius,
                    alpha = (aNorm * 255f).toInt(),
                    textureSetup = blurSetup
                )
            } else {
                val guiW = mc.window.guiScaledWidth.toFloat()
                val guiH = mc.window.guiScaledHeight.toFloat()
                val uv = computeScreenUv(matrix, x, y, width, height, guiW, guiH)
                val aNorm = clampedAlpha / 255f * strength
                RectRenderer.emitDirect(
                    matrix = matrix,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    trR = 1f, trG = 1f, trB = 1f, trA = aNorm,
                    tlR = 1f, tlG = 1f, tlB = 1f, tlA = aNorm,
                    brR = 1f, brG = 1f, brB = 1f, brA = aNorm,
                    blR = 1f, blG = 1f, blB = 1f, blA = aNorm,
                    radiusTl = radius, radiusTr = radius, radiusBr = radius, radiusBl = radius,
                    alpha = 1f,
                    typeId = 1f,
                    textureId = HudBlurRenderer.blurredTextureId,
                    u0 = uv.u0, v0 = uv.v0, u1 = uv.u1, v1 = uv.v1,
                    pipeline = ClientRenderPipeline.GUI_RECT
                )
            }
        }

        // 3. Frosted glass translucent body + crisp rim border
        val glass = InterfaceModule.glassySetting.toFloat().coerceIn(0f, 1f)
        val fillColor = if (blurReady) {
            UIColors.blur(clampedAlpha)
        } else {
            UIColors.widgetBlur(clampedAlpha)
        }
        val borderAlpha = (clampedAlpha * (0.10f + glass * 0.22f)).toInt().coerceIn(0, 120)
        val borderColor = UIColors.textColor(borderAlpha)

        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            color = fillColor,
            radius = radius,
            borderWidth = 0.75f,
            borderColor = borderColor,
            pipeline = ClientRenderPipeline.GUI_RECT
        )

        // 4. Subtle top glass specular highlight when glass translucency is active (skipped in Fast HUD)
        if (!fastHud && glass > 0.05f && height >= 8f) {
            val topHighlightAlpha = (clampedAlpha * (0.04f + glass * 0.08f)).toInt().coerceIn(0, 60)
            if (topHighlightAlpha > 0) {
                val topHighlight = Color4b(255, 255, 255, topHighlightAlpha)
                val transparent = Color4b(255, 255, 255, 0)
                RenderUtils.roundedGradientRect(
                    matrix = matrix,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    radius = radius,
                    topLeft = topHighlight,
                    topRight = topHighlight,
                    bottomRight = transparent,
                    bottomLeft = transparent,
                    pipeline = ClientRenderPipeline.GUI_RECT
                )
            }
        }
    }
}
