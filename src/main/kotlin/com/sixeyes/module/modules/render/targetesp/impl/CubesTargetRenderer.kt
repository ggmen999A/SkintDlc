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

class CubesTargetRenderer : TargetRenderer {

    private class TrailPoint(val x: Double, val y: Double, val z: Double, val time: Long)
    private val trails = HashMap<Int, ArrayDeque<TrailPoint>>()

    override fun render(ctx: TargetRenderContext) {
        val n = ctx.particleCount.coerceIn(3, 8)
        val now = System.currentTimeMillis()
        val orbitRadius = (ctx.radius * (ctx.width * 0.9 + 0.35)).toDouble()
        val baseH = ctx.centerY + ctx.height * 0.45
        val halfSize = (0.09 * ctx.size).coerceIn(0.04, 0.22)
        val alpha = (230f * ctx.animAlpha).toInt().coerceIn(0, 255)

        for (i in 0 until n) {
            val angle = ctx.time * ctx.speed * 1.5 + (i.toDouble() * 2.0 * PI / n.toDouble())
            val cx = ctx.centerX + cos(angle) * orbitRadius
            val cy = baseH + sin(angle * 2.2 + i) * (ctx.height * 0.32)
            val cz = ctx.centerZ + sin(angle) * orbitRadius

            // Trail
            if (ctx.trails) {
                val trail = trails.getOrPut(i) { ArrayDeque() }
                trail.addLast(TrailPoint(cx, cy, cz, now))
                while (trail.isNotEmpty() && now - trail.first.time > 380L) {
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
                            val trailAlpha = (progress * 150f * ctx.animAlpha).toInt().coerceIn(0, 255)
                            val col = Color4b(
                                ((ctx.primaryColor.r * (1f - progress) + ctx.secondaryColor.r * progress)).toInt(),
                                ((ctx.primaryColor.g * (1f - progress) + ctx.secondaryColor.g * progress)).toInt(),
                                ((ctx.primaryColor.b * (1f - progress) + ctx.secondaryColor.b * progress)).toInt(),
                                trailAlpha
                            )
                            RenderUtils.line(ctx.matrix, prevScreen.x, prevScreen.y, currScreen.x, currScreen.y, 1.6f * progress, col)
                        }
                        prevScreen = currScreen
                        idx++
                    }
                }
            }

            // Local cube rotation
            val spin = ctx.time * 2.8 + i
            val c = cos(spin) * halfSize
            val s = sin(spin) * halfSize

            // 8 cube vertices: 4 bottom (y - halfSize), 4 top (y + halfSize)
            val yB = cy - halfSize
            val yT = cy + halfSize

            val b0 = ProjectionUtil.worldToScreen(cx + c - s, yB, cz + s + c)
            val b1 = ProjectionUtil.worldToScreen(cx - c - s, yB, cz - s + c)
            val b2 = ProjectionUtil.worldToScreen(cx - c + s, yB, cz - s - c)
            val b3 = ProjectionUtil.worldToScreen(cx + c + s, yB, cz + s - c)

            val t0 = ProjectionUtil.worldToScreen(cx + c - s, yT, cz + s + c)
            val t1 = ProjectionUtil.worldToScreen(cx - c - s, yT, cz - s + c)
            val t2 = ProjectionUtil.worldToScreen(cx - c + s, yT, cz - s - c)
            val t3 = ProjectionUtil.worldToScreen(cx + c + s, yT, cz + s - c)

            val col = Color4b(
                ((ctx.primaryColor.r * 0.5f + ctx.secondaryColor.r * 0.5f)).toInt(),
                ((ctx.primaryColor.g * 0.5f + ctx.secondaryColor.g * 0.5f)).toInt(),
                ((ctx.primaryColor.b * 0.5f + ctx.secondaryColor.b * 0.5f)).toInt(),
                alpha
            )
            val edgeW = 1.4f * ctx.size

            // Bottom 4 edges
            drawEdge(ctx.matrix, b0, b1, edgeW, col)
            drawEdge(ctx.matrix, b1, b2, edgeW, col)
            drawEdge(ctx.matrix, b2, b3, edgeW, col)
            drawEdge(ctx.matrix, b3, b0, edgeW, col)

            // Top 4 edges
            drawEdge(ctx.matrix, t0, t1, edgeW, col)
            drawEdge(ctx.matrix, t1, t2, edgeW, col)
            drawEdge(ctx.matrix, t2, t3, edgeW, col)
            drawEdge(ctx.matrix, t3, t0, edgeW, col)

            // 4 Vertical connecting pillars
            drawEdge(ctx.matrix, b0, t0, edgeW, col)
            drawEdge(ctx.matrix, b1, t1, edgeW, col)
            drawEdge(ctx.matrix, b2, t2, edgeW, col)
            drawEdge(ctx.matrix, b3, t3, edgeW, col)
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
