package com.sixeyes.module.modules.render.trails

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.sixeyes.client.util.other.color.Color4b
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.LevelRenderState
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class TrailStyle(val displayName: String) {
    RIBBON("Ribbon"),
    BEAM("Beam"),
    DUAL("Dual"),
    ORBS("Orbs")
}

internal enum class TrailHeight(val displayName: String) {
    FEET("Feet"),
    WAIST("Waist"),
    HEAD("Head")
}

internal data class TrailNode(
    val x: Double,
    val y: Double,
    val z: Double,
    val createdNs: Long,
    val cumulativeDist: Double
)

internal data class MovementTrailRenderConfig(
    val style: TrailStyle,
    val height: TrailHeight,
    val colorMode: TrailColorMode,
    val primaryColor: Color4b,
    val secondaryColor: Color4b,
    val durationMs: Float,
    val thicknessScale: Float,
    val smooth: Boolean,
    val glow: Boolean,
    val firstPerson: Boolean,
    val playerBbHeight: Float
)

/**
 * Cross-backend (OpenGL & Vulkan) 3D world-space renderer for Movement Trails using MC 26.3's
 * [SubmitNodeCollector.submitCustomGeometry] and [RenderTypes.debugQuads].
 */
internal object MovementTrailRenderer {
    private const val MAX_SPLINE_POINTS = 360
    private const val ORB_SEGMENTS = 8
    private const val TWO_PI = (PI * 2.0).toFloat()

    private data class TrailVertex(
        val relX: Float,
        val relY: Float,
        val relZ: Float,
        val dist: Float,
        val alpha: Float,
        val widthTaper: Float,
        val ageSec: Float,
        val color: Color4b
    )

    fun render(
        nodes: List<TrailNode>,
        config: MovementTrailRenderConfig,
        renderState: LevelRenderState,
        collector: SubmitNodeCollector,
        poseStack: PoseStack
    ) {
        if (nodes.size < 2) return
        val cam = renderState.cameraRenderState
        if (!config.firstPerson && cam.isFirstPerson) return

        val camPos = cam.pos
        val nowNs = System.nanoTime()
        val timeSec = (nowNs / 1_000_000_000.0).toFloat()

        val smoothed = if (config.smooth && nodes.size >= 4) {
            subdivideCatmullRom(nodes)
        } else {
            nodes
        }
        if (smoothed.size < 2) return

        val vertices = buildRenderVertices(smoothed, camPos.x, camPos.y, camPos.z, cam.isFirstPerson, nowNs, timeSec, config)
        if (vertices.size < 2) return

        poseStack.pushPose()
        collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, vc ->
            when (config.style) {
                TrailStyle.RIBBON -> emitVerticalRibbon(pose, vc, vertices, config)
                TrailStyle.BEAM -> emitBillboardBeam(pose, vc, vertices, halfWidthScale = 1.0f, alphaMult = 1.0f, glow = config.glow, thickness = config.thicknessScale)
                TrailStyle.DUAL -> emitDualHelix(pose, vc, vertices, timeSec, config)
                TrailStyle.ORBS -> emitOrbs(pose, vc, vertices, timeSec, config)
            }
        }
        poseStack.popPose()
    }

    private fun subdivideCatmullRom(nodes: List<TrailNode>): List<TrailNode> {
        val count = nodes.size
        val subSteps = max(1, min(3, MAX_SPLINE_POINTS / count))
        if (subSteps <= 1) return nodes

        val out = ArrayList<TrailNode>(count * subSteps + 1)
        for (i in 0 until count - 1) {
            val p0 = nodes[max(0, i - 1)]
            val p1 = nodes[i]
            val p2 = nodes[i + 1]
            val p3 = nodes[min(count - 1, i + 2)]

            out.add(p1)
            val segLen = hypot3(p2.x - p1.x, p2.y - p1.y, p2.z - p1.z)
            if (segLen < 0.04) continue

            for (s in 1 until subSteps) {
                val t = s.toFloat() / subSteps
                val t2 = t * t
                val t3 = t2 * t

                val x = 0.5 * ((2.0 * p1.x) + (-p0.x + p2.x) * t +
                    (2.0 * p0.x - 5.0 * p1.x + 4.0 * p2.x - p3.x) * t2 +
                    (-p0.x + 3.0 * p1.x - 3.0 * p2.x + p3.x) * t3)
                val y = 0.5 * ((2.0 * p1.y) + (-p0.y + p2.y) * t +
                    (2.0 * p0.y - 5.0 * p1.y + 4.0 * p2.y - p3.y) * t2 +
                    (-p0.y + 3.0 * p1.y - 3.0 * p2.y + p3.y) * t3)
                val z = 0.5 * ((2.0 * p1.z) + (-p0.z + p2.z) * t +
                    (2.0 * p0.z - 5.0 * p1.z + 4.0 * p2.z - p3.z) * t2 +
                    (-p0.z + 3.0 * p1.z - 3.0 * p2.z + p3.z) * t3)

                val createdNs = p1.createdNs + ((p2.createdNs - p1.createdNs) * t).toLong()
                val cumDist = p1.cumulativeDist + (p2.cumulativeDist - p1.cumulativeDist) * t
                out.add(TrailNode(x, y, z, createdNs, cumDist))
            }
        }
        out.add(nodes.last())
        return out
    }

    private fun buildRenderVertices(
        nodes: List<TrailNode>,
        camX: Double,
        camY: Double,
        camZ: Double,
        isFirstPerson: Boolean,
        nowNs: Long,
        timeSec: Float,
        config: MovementTrailRenderConfig
    ): List<TrailVertex> {
        val result = ArrayList<TrailVertex>(nodes.size)
        val n = nodes.size
        val anchorOffsetY = computeAnchorYOffset(config)
        val durationMs = config.durationMs.coerceAtLeast(100f)

        for (i in nodes.indices) {
            val node = nodes[i]
            val ageMs = ((nowNs - node.createdNs).coerceAtLeast(0L) / 1_000_000.0).toFloat()
            val lifeFrac = (1f - ageMs / durationMs).coerceIn(0f, 1f)
            val timeAlpha = lifeFrac.pow(1.35f)

            val pathFrac = if (n > 1) i.toFloat() / (n - 1).toFloat() else 1f
            val tailFade = TrailRenderSupport.smoothstep(0f, 0.22f, pathFrac)
            val noseFade = 0.40f + 0.60f * TrailRenderSupport.smoothstep(1.0f, 0.92f, pathFrac)

            val rx = (node.x - camX).toFloat()
            val ry = (node.y + anchorOffsetY - camY).toFloat()
            val rz = (node.z - camZ).toFloat()
            if (!rx.isFinite() || !ry.isFinite() || !rz.isFinite()) continue

            val camFade = if (isFirstPerson) {
                val distToCam = sqrt(rx * rx + ry * ry + rz * rz)
                TrailRenderSupport.smoothstep(0.35f, 1.05f, distToCam)
            } else {
                1f
            }

            val alpha = (timeAlpha * tailFade * noseFade * camFade).coerceIn(0f, 1f)
            val widthTaper = (0.20f + 0.80f * min(timeAlpha, TrailRenderSupport.smoothstep(0f, 0.28f, pathFrac))).coerceIn(0f, 1f)

            val phaseAngle = (node.cumulativeDist * 1.35).toFloat() - timeSec * 3.0f
            val color = TrailRenderSupport.resolveColor(
                mode = config.colorMode,
                primaryColor = config.primaryColor,
                secondaryColor = config.secondaryColor,
                phaseAngle = phaseAngle,
                timeSec = timeSec
            )

            result.add(
                TrailVertex(
                    relX = rx,
                    relY = ry,
                    relZ = rz,
                    dist = node.cumulativeDist.toFloat(),
                    alpha = alpha,
                    widthTaper = widthTaper,
                    ageSec = ageMs * 0.001f,
                    color = color
                )
            )
        }
        return result
    }

    private fun emitVerticalRibbon(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        pts: List<TrailVertex>,
        config: MovementTrailRenderConfig
    ) {
        val baseHalfSpan = (config.playerBbHeight * 0.34f) * (0.45f + 0.42f * config.thicknessScale)
        val clampedHalfSpan = baseHalfSpan.coerceIn(0.14f, 0.95f)

        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            if (a.alpha <= 0.005f && b.alpha <= 0.005f) continue

            val ha = clampedHalfSpan * a.widthTaper
            val hb = clampedHalfSpan * b.widthTaper

            val cA = a.color
            val cB = b.color
            val aAlpha = a.alpha
            val bAlpha = b.alpha

            if (config.glow) {
                val coreA = ha * 0.24f
                val coreB = hb * 0.24f
                // 4 vertical feathered bands: lower aura -> core ridge -> upper aura
                emitRibbonSlice(pose, vc, a, b, -ha, -coreA, -hb, -coreB, cA.fade(0f), cA.fade(aAlpha * 0.46f), cB.fade(bAlpha * 0.46f), cB.fade(0f))
                emitRibbonSlice(pose, vc, a, b, -coreA, 0f, -coreB, 0f, cA.fade(aAlpha * 0.46f), cA.fade(aAlpha * 0.92f), cB.fade(bAlpha * 0.92f), cB.fade(bAlpha * 0.46f))
                emitRibbonSlice(pose, vc, a, b, 0f, +coreA, 0f, +coreB, cA.fade(aAlpha * 0.92f), cA.fade(aAlpha * 0.46f), cB.fade(bAlpha * 0.46f), cB.fade(bAlpha * 0.92f))
                emitRibbonSlice(pose, vc, a, b, +coreA, +ha, +coreB, +hb, cA.fade(aAlpha * 0.46f), cA.fade(0f), cB.fade(0f), cB.fade(bAlpha * 0.46f))
            } else {
                emitRibbonSlice(pose, vc, a, b, -ha, 0f, -hb, 0f, cA.fade(aAlpha * 0.42f), cA.fade(aAlpha * 0.80f), cB.fade(bAlpha * 0.80f), cB.fade(bAlpha * 0.42f))
                emitRibbonSlice(pose, vc, a, b, 0f, +ha, 0f, +hb, cA.fade(aAlpha * 0.80f), cA.fade(aAlpha * 0.42f), cB.fade(bAlpha * 0.42f), cB.fade(bAlpha * 0.80f))
            }
        }
    }

    private fun emitRibbonSlice(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        a: TrailVertex,
        b: TrailVertex,
        yOffA0: Float,
        yOffA1: Float,
        yOffB0: Float,
        yOffB1: Float,
        ca0: Color4b,
        ca1: Color4b,
        cb1: Color4b,
        cb0: Color4b
    ) {
        TrailRenderSupport.emitQuad(
            pose, vc,
            a.relX, a.relY + yOffA0, a.relZ, ca0,
            a.relX, a.relY + yOffA1, a.relZ, ca1,
            b.relX, b.relY + yOffB1, b.relZ, cb1,
            b.relX, b.relY + yOffB0, b.relZ, cb0
        )
    }

    private fun emitBillboardBeam(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        pts: List<TrailVertex>,
        halfWidthScale: Float,
        alphaMult: Float,
        glow: Boolean,
        thickness: Float
    ) {
        val n = pts.size
        val sideX = FloatArray(n)
        val sideY = FloatArray(n)
        val sideZ = FloatArray(n)

        var prevSx = 0f
        var prevSy = 0f
        var prevSz = 0f

        for (i in 0 until n) {
            val prev = pts[max(0, i - 1)]
            val next = pts[min(n - 1, i + 1)]
            var tx = next.relX - prev.relX
            var ty = next.relY - prev.relY
            var tz = next.relZ - prev.relZ
            val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
            tx /= tLen; ty /= tLen; tz /= tLen

            // Vector toward camera (cam is at (0,0,0) in relative coordinates)
            val cur = pts[i]
            var vx = -cur.relX
            var vy = -cur.relY
            var vz = -cur.relZ
            val vLen = sqrt(vx * vx + vy * vy + vz * vz)
            if (vLen < 1e-4f) {
                vx = 0f; vy = 1f; vz = 0f
            } else {
                vx /= vLen; vy /= vLen; vz /= vLen
            }

            // side = cross(T, V)
            var sx = ty * vz - tz * vy
            var sy = tz * vx - tx * vz
            var sz = tx * vy - ty * vx
            var sLen = sqrt(sx * sx + sy * sy + sz * sz)

            if (sLen < 1e-4f) {
                val ux = if (abs(ty) < 0.9f) 0f else 1f
                val uy = if (abs(ty) < 0.9f) 1f else 0f
                val uz = 0f
                sx = ty * uz - tz * uy
                sy = tz * ux - tx * uz
                sz = tx * uy - ty * ux
                sLen = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-5f)
            }
            sx /= sLen; sy /= sLen; sz /= sLen

            if (i > 0 && (sx * prevSx + sy * prevSy + sz * prevSz) < 0f) {
                sx = -sx; sy = -sy; sz = -sz
            }
            sideX[i] = sx; sideY[i] = sy; sideZ[i] = sz
            prevSx = sx; prevSy = sy; prevSz = sz
        }

        val coreBaseHalf = (0.045f * thickness * halfWidthScale).coerceIn(0.015f, 0.28f)
        val glowHalf = if (glow) coreBaseHalf * 2.6f else coreBaseHalf * 1.15f

        for (i in 0 until n - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            val alphaA = (a.alpha * alphaMult).coerceIn(0f, 1f)
            val alphaB = (b.alpha * alphaMult).coerceIn(0f, 1f)
            if (alphaA <= 0.005f && alphaB <= 0.005f) continue

            val ca = a.color
            val cb = b.color
            val wA = a.widthTaper
            val wB = b.widthTaper

            val cHalfA = coreBaseHalf * wA
            val cHalfB = coreBaseHalf * wB
            val gHalfA = glowHalf * wA
            val gHalfB = glowHalf * wB

            if (glow) {
                emitBeamBand(pose, vc, a, b, sideX[i], sideY[i], sideZ[i], sideX[i + 1], sideY[i + 1], sideZ[i + 1], -gHalfA, -cHalfA, -gHalfB, -cHalfB, ca.fade(0f), ca.fade(alphaA * 0.42f), cb.fade(alphaB * 0.42f), cb.fade(0f))
                emitBeamBand(pose, vc, a, b, sideX[i], sideY[i], sideZ[i], sideX[i + 1], sideY[i + 1], sideZ[i + 1], -cHalfA, 0f, -cHalfB, 0f, ca.fade(alphaA * 0.42f), ca.fade(alphaA * 0.96f), cb.fade(alphaB * 0.96f), cb.fade(alphaB * 0.42f))
                emitBeamBand(pose, vc, a, b, sideX[i], sideY[i], sideZ[i], sideX[i + 1], sideY[i + 1], sideZ[i + 1], 0f, +cHalfA, 0f, +cHalfB, ca.fade(alphaA * 0.96f), ca.fade(alphaA * 0.42f), cb.fade(alphaB * 0.42f), cb.fade(alphaB * 0.96f))
                emitBeamBand(pose, vc, a, b, sideX[i], sideY[i], sideZ[i], sideX[i + 1], sideY[i + 1], sideZ[i + 1], +cHalfA, +gHalfA, +cHalfB, +gHalfB, ca.fade(alphaA * 0.42f), ca.fade(0f), cb.fade(0f), cb.fade(alphaB * 0.42f))
            } else {
                emitBeamBand(pose, vc, a, b, sideX[i], sideY[i], sideZ[i], sideX[i + 1], sideY[i + 1], sideZ[i + 1], -cHalfA, 0f, -cHalfB, 0f, ca.fade(alphaA * 0.35f), ca.fade(alphaA * 0.95f), cb.fade(alphaB * 0.95f), cb.fade(alphaB * 0.35f))
                emitBeamBand(pose, vc, a, b, sideX[i], sideY[i], sideZ[i], sideX[i + 1], sideY[i + 1], sideZ[i + 1], 0f, +cHalfA, 0f, +cHalfB, ca.fade(alphaA * 0.95f), ca.fade(alphaA * 0.35f), cb.fade(alphaB * 0.35f), cb.fade(alphaB * 0.95f))
            }
        }
    }

    private fun emitBeamBand(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        a: TrailVertex,
        b: TrailVertex,
        sax: Float, say: Float, saz: Float,
        sbx: Float, sby: Float, sbz: Float,
        offA0: Float, offA1: Float,
        offB0: Float, offB1: Float,
        ca0: Color4b, ca1: Color4b,
        cb1: Color4b, cb0: Color4b
    ) {
        TrailRenderSupport.emitQuad(
            pose, vc,
            a.relX + sax * offA0, a.relY + say * offA0, a.relZ + saz * offA0, ca0,
            a.relX + sax * offA1, a.relY + say * offA1, a.relZ + saz * offA1, ca1,
            b.relX + sbx * offB1, b.relY + sby * offB1, b.relZ + sbz * offB1, cb1,
            b.relX + sbx * offB0, b.relY + sby * offB0, b.relZ + sbz * offB0, cb0
        )
    }

    private fun emitDualHelix(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        pts: List<TrailVertex>,
        timeSec: Float,
        config: MovementTrailRenderConfig
    ) {
        val n = pts.size
        val strandA = ArrayList<TrailVertex>(n)
        val strandB = ArrayList<TrailVertex>(n)

        var normX = 0f; var normY = 0f; var normZ = 0f
        val orbitRadiusBase = (0.13f + 0.06f * config.thicknessScale).coerceIn(0.12f, 0.38f)

        for (i in 0 until n) {
            val prev = pts[max(0, i - 1)]
            val next = pts[min(n - 1, i + 1)]
            var tx = next.relX - prev.relX
            var ty = next.relY - prev.relY
            var tz = next.relZ - prev.relZ
            val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
            tx /= tLen; ty /= tLen; tz /= tLen

            // Parallel-transport frame around curve tangent
            if (i == 0) {
                val refX = if (abs(ty) < 0.9f) 0f else 1f
                val refY = if (abs(ty) < 0.9f) 1f else 0f
                val refZ = 0f
                val cx = ty * refZ - tz * refY
                val cy = tz * refX - tx * refZ
                val cz = tx * refY - ty * refX
                val cLen = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-5f)
                normX = cx / cLen; normY = cy / cLen; normZ = cz / cLen
            } else {
                val dot = normX * tx + normY * ty + normZ * tz
                var px = normX - tx * dot
                var py = normY - ty * dot
                var pz = normZ - tz * dot
                val pLen = sqrt(px * px + py * py + pz * pz)
                if (pLen > 1e-4f) {
                    normX = px / pLen; normY = py / pLen; normZ = pz / pLen
                }
            }

            // Binormal B = T x N
            val binX = ty * normZ - tz * normY
            val binY = tz * normX - tx * normZ
            val binZ = tx * normY - ty * normX

            val v = pts[i]
            val theta = v.dist * 3.1f - timeSec * 4.4f
            val cTheta = cos(theta.toDouble()).toFloat()
            val sTheta = sin(theta.toDouble()).toFloat()

            val r = orbitRadiusBase * (0.35f + 0.65f * v.widthTaper)
            val offX = (normX * cTheta + binX * sTheta) * r
            val offY = (normY * cTheta + binY * sTheta) * r
            val offZ = (normZ * cTheta + binZ * sTheta) * r

            val phaseB = (v.dist * 1.35f) - timeSec * 3.0f + PI.toFloat() * 0.75f
            val colorB = TrailRenderSupport.resolveColor(
                mode = config.colorMode,
                primaryColor = config.primaryColor,
                secondaryColor = config.secondaryColor,
                phaseAngle = phaseB,
                timeSec = timeSec
            )

            strandA.add(v.copy(relX = v.relX + offX, relY = v.relY + offY, relZ = v.relZ + offZ))
            strandB.add(v.copy(relX = v.relX - offX, relY = v.relY - offY, relZ = v.relZ - offZ, color = colorB))
        }

        // Subtle core guide line + dual helical strands
        if (config.glow) {
            emitBillboardBeam(pose, vc, pts, halfWidthScale = 0.55f, alphaMult = 0.34f, glow = true, thickness = config.thicknessScale)
        }
        emitBillboardBeam(pose, vc, strandA, halfWidthScale = 0.78f, alphaMult = 0.95f, glow = config.glow, thickness = config.thicknessScale)
        emitBillboardBeam(pose, vc, strandB, halfWidthScale = 0.78f, alphaMult = 0.95f, glow = config.glow, thickness = config.thicknessScale)
    }

    private fun emitOrbs(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        pts: List<TrailVertex>,
        timeSec: Float,
        config: MovementTrailRenderConfig
    ) {
        val spacing = (0.28f + 0.08f * config.thicknessScale).coerceIn(0.24f, 0.55f)
        val startDist = pts.first().dist
        val endDist = pts.last().dist
        if (endDist - startDist < 0.05f) return

        val firstMilestone = ceil((startDist / spacing).toDouble()).toInt()
        val lastMilestone = floor((endDist / spacing).toDouble()).toInt()
        val orbBaseRadius = (0.048f + 0.028f * config.thicknessScale).coerceIn(0.045f, 0.16f)

        var segIdx = 0
        for (m in firstMilestone..lastMilestone) {
            val targetDist = m * spacing
            while (segIdx < pts.size - 2 && pts[segIdx + 1].dist < targetDist) {
                segIdx++
            }
            val a = pts[segIdx]
            val b = pts[segIdx + 1]
            val span = (b.dist - a.dist).coerceAtLeast(1e-5f)
            val t = ((targetDist - a.dist) / span).coerceIn(0f, 1f)

            val alpha = lerp(a.alpha, b.alpha, t)
            if (alpha <= 0.01f) continue

            val ageSec = lerp(a.ageSec, b.ageSec, t)
            val driftY = ageSec * 0.22f + sin(m * 1.7 + timeSec * 4.0).toFloat() * 0.03f
            val driftX = cos(m * 2.3 + ageSec * 2.5).toFloat() * 0.055f * min(1f, ageSec * 1.5f)
            val driftZ = sin(m * 2.9 + ageSec * 2.5).toFloat() * 0.055f * min(1f, ageSec * 1.5f)

            val cx = lerp(a.relX, b.relX, t) + driftX
            val cy = lerp(a.relY, b.relY, t) + driftY
            val cz = lerp(a.relZ, b.relZ, t) + driftZ

            val taper = lerp(a.widthTaper, b.widthTaper, t)
            val radius = orbBaseRadius * (0.45f + 0.55f * taper)
            val color = a.color.interpolateTo(b.color, t.toDouble())

            emitBillboardOrb(pose, vc, cx, cy, cz, radius, alpha, color, config.glow)
        }
    }

    private fun emitBillboardOrb(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        cx: Float,
        cy: Float,
        cz: Float,
        radius: Float,
        alpha: Float,
        color: Color4b,
        glow: Boolean
    ) {
        val vLen = sqrt(cx * cx + cy * cy + cz * cz)
        if (vLen < 1e-4f) return
        val vx = -cx / vLen; val vy = -cy / vLen; val vz = -cz / vLen

        val upRefX = if (abs(vy) < 0.96f) 0f else 1f
        val upRefY = if (abs(vy) < 0.96f) 1f else 0f
        val upRefZ = 0f

        var rx = upRefY * vz - upRefZ * vy
        var ry = upRefZ * vx - upRefX * vz
        var rz = upRefX * vy - upRefY * vx
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-5f)
        rx /= rLen; ry /= rLen; rz /= rLen

        val ux = vy * rz - vz * ry
        val uy = vz * rx - vx * rz
        val uz = vx * ry - vy * rx

        val centerColor = color.fade(alpha)
        val innerEdge = color.fade(alpha * 0.55f)
        val step = TWO_PI / ORB_SEGMENTS

        for (i in 0 until ORB_SEGMENTS) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0.toDouble()).toFloat(); val s0 = sin(a0.toDouble()).toFloat()
            val c1 = cos(a1.toDouble()).toFloat(); val s1 = sin(a1.toDouble()).toFloat()

            val p0x = cx + (rx * c0 + ux * s0) * radius
            val p0y = cy + (ry * c0 + uy * s0) * radius
            val p0z = cz + (rz * c0 + uz * s0) * radius

            val p1x = cx + (rx * c1 + ux * s1) * radius
            val p1y = cy + (ry * c1 + uy * s1) * radius
            val p1z = cz + (rz * c1 + uz * s1) * radius

            TrailRenderSupport.emitQuad(
                pose, vc,
                cx, cy, cz, centerColor,
                p0x, p0y, p0z, innerEdge,
                p1x, p1y, p1z, innerEdge,
                cx, cy, cz, centerColor
            )

            if (glow) {
                val outerR = radius * 2.15f
                val o0x = cx + (rx * c0 + ux * s0) * outerR
                val o0y = cy + (ry * c0 + uy * s0) * outerR
                val o0z = cz + (rz * c0 + uz * s0) * outerR

                val o1x = cx + (rx * c1 + ux * s1) * outerR
                val o1y = cy + (ry * c1 + uy * s1) * outerR
                val o1z = cz + (rz * c1 + uz * s1) * outerR

                val outerZero = color.fade(0f)
                TrailRenderSupport.emitQuad(
                    pose, vc,
                    p0x, p0y, p0z, innerEdge,
                    o0x, o0y, o0z, outerZero,
                    o1x, o1y, o1z, outerZero,
                    p1x, p1y, p1z, innerEdge
                )
            }
        }
    }

    private fun computeAnchorYOffset(config: MovementTrailRenderConfig): Double {
        val h = config.playerBbHeight.toDouble().coerceAtLeast(0.5)
        return when (config.height) {
            TrailHeight.FEET -> if (config.style == TrailStyle.RIBBON) 0.36 else 0.08
            TrailHeight.WAIST -> h * 0.45
            TrailHeight.HEAD -> if (config.style == TrailStyle.RIBBON) h * 0.72 else h * 0.85
        }
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun hypot3(x: Double, y: Double, z: Double): Double = sqrt(x * x + y * y + z * z)
}
