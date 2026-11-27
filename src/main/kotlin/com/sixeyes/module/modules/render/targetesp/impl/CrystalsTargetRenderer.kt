package com.sixeyes.module.modules.render.targetesp.impl

import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.module.modules.render.targetesp.TargetRenderContext
import com.sixeyes.module.modules.render.targetesp.TargetRenderer
import org.joml.Vector3f
import java.util.ArrayDeque
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class CrystalsTargetRenderer : TargetRenderer {

    private class TrailPoint(val x: Double, val y: Double, val z: Double, val time: Long)
    private val trails = HashMap<Int, ArrayDeque<TrailPoint>>()

    override fun render(ctx: TargetRenderContext) {
        val n = ctx.particleCount.coerceIn(3, 8)
        val now = System.currentTimeMillis()
        val orbitRadius = (ctx.radius * (ctx.width * 0.9 + 0.35)).toDouble()
        val baseH = ctx.centerY + ctx.height * 0.45
        val crystalSize = (0.16 * ctx.size).coerceIn(0.08, 0.35)

        for (i in 0 until n) {
            val angle = ctx.time * ctx.speed * 1.6 + (i.toDouble() * 2.0 * PI / n.toDouble())
            val cx = ctx.centerX + cos(angle) * orbitRadius
            val cy = baseH + sin(angle * 1.8 + i) * (ctx.height * 0.28)
            val cz = ctx.centerZ + sin(angle) * orbitRadius

            // Trail
            if (ctx.trails) {
                val trail = trails.getOrPut(i) { ArrayDeque() }
                trail.addLast(TrailPoint(cx, cy, cz, now))
                while (trail.isNotEmpty() && now - trail.first.time > 400L) {
                    trail.removeFirst()
                }

                if (trail.size >= 2) {
                    var prevScreen = ProjectionUtil.worldToScreen(trail.first.x, trail.first.y, trail.first.z)
                    var idx = 0
                    val total = trail.size
                    for (pt in trail) {
                        val currScreen = ProjectionUtil.worldToScreen(pt.x, pt.y, pt.z)
                        if (prevScreen != null && currScreen != null) {
                            val progress = idx.toFloat() / total.toFloat()
                            val alpha = (progress * 160f * ctx.animAlpha).toInt().coerceIn(0, 255)
                            val col = Color4b(
                                ((ctx.primaryColor.r * (1f - progress) + ctx.secondaryColor.r * progress)).toInt(),
                                ((ctx.primaryColor.g * (1f - progress) + ctx.secondaryColor.g * progress)).toInt(),
                                ((ctx.primaryColor.b * (1f - progress) + ctx.secondaryColor.b * progress)).toInt(),
                                alpha
                            )
                            RenderUtils.line(ctx.matrix, prevScreen.x, prevScreen.y, currScreen.x, currScreen.y, 1.8f * progress, col)
                        }
                        prevScreen = currScreen
                        idx++
                    }
                }
            }

            // Local rotation of the crystal around its vertical axis
            val localSpin = ctx.time * 3.5 + i * 1.2
            val cCos = cos(localSpin) * crystalSize
            val cSin = sin(localSpin) * crystalSize

            // 6 Octahedron vertices in 3D world space
            val top = ProjectionUtil.worldToScreen(cx, cy + crystalSize * 1.4, cz)
            val bottom = ProjectionUtil.worldToScreen(cx, cy - crystalSize * 1.4, cz)
            val p0 = ProjectionUtil.worldToScreen(cx + cCos, cy, cz + cSin)
            val p1 = ProjectionUtil.worldToScreen(cx - cSin, cy, cz + cCos)
            val p2 = ProjectionUtil.worldToScreen(cx - cCos, cy, cz - cSin)
            val p3 = ProjectionUtil.worldToScreen(cx + cSin, cy, cz - cCos)

            val alpha = (240f * ctx.animAlpha).toInt().coerceIn(0, 255)
            val edgeCol = Color4b(
                ((ctx.primaryColor.r * 0.5f + ctx.secondaryColor.r * 0.5f)).toInt(),
                ((ctx.primaryColor.g * 0.5f + ctx.secondaryColor.g * 0.5f)).toInt(),
                ((ctx.primaryColor.b * 0.5f + ctx.secondaryColor.b * 0.5f)).toInt(),
                alpha
            )
            val edgeW = 1.5f * ctx.size

            // Render any edge whose endpoints both project cleanly
            drawEdge(ctx.matrix, top, p0, edgeW, edgeCol)
            drawEdge(ctx.matrix, top, p1, edgeW, edgeCol)
            drawEdge(ctx.matrix, top, p2, edgeW, edgeCol)
            drawEdge(ctx.matrix, top, p3, edgeW, edgeCol)

            drawEdge(ctx.matrix, bottom, p0, edgeW, edgeCol)
            drawEdge(ctx.matrix, bottom, p1, edgeW, edgeCol)
            drawEdge(ctx.matrix, bottom, p2, edgeW, edgeCol)
            drawEdge(ctx.matrix, bottom, p3, edgeW, edgeCol)

            drawEdge(ctx.matrix, p0, p1, edgeW, edgeCol)
            drawEdge(ctx.matrix, p1, p2, edgeW, edgeCol)
            drawEdge(ctx.matrix, p2, p3, edgeW, edgeCol)
            drawEdge(ctx.matrix, p3, p0, edgeW, edgeCol)
        }
    }

    private fun drawEdge(matrix: org.joml.Matrix4f, a: Vector3f?, b: Vector3f?, width: Float, color: Color4b) {
        if (a != null && b != null) {
            RenderUtils.line(matrix, a.x, a.y, b.x, b.y, width, color, ClientRenderPipeline.HUD_RECT)
        }
    }

    override fun reset() {
        trails.clear()
    }
}
