package com.sixeyes.module.modules.render.jumpcircle

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.module.modules.render.trails.TrailColorMode
import com.sixeyes.module.modules.render.trails.TrailRenderSupport
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.LevelRenderState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

internal enum class CircleStyle(val displayName: String) {
    RING("Ring"),
    DOUBLE("Double"),
    RIPPLES("Ripples"),
    DASHED("Dashed"),
    HEXAGON("Hexagon"),
    STAR("Star")
}

internal enum class CircleTrigger(val displayName: String) {
    JUMP("Jump"),
    LANDING("Landing"),
    BOTH("Both")
}

internal data class JumpCircleInstance(
    val x: Double,
    val y: Double,
    val z: Double,
    val startTimeNs: Long,
    val maxRadius: Float,
    val durationMs: Float,
    val isLanding: Boolean,
    val initialSpinRad: Float
) {
    fun progress(nowNs: Long): Float {
        val elapsedMs = (nowNs - startTimeNs).toDouble() / 1_000_000.0
        return (elapsedMs / durationMs).toFloat().coerceIn(0f, 1f)
    }

    fun isExpired(nowNs: Long): Boolean {
        val elapsedMs = (nowNs - startTimeNs).toDouble() / 1_000_000.0
        return elapsedMs >= durationMs
    }
}

internal data class JumpCircleRenderConfig(
    val style: CircleStyle,
    val colorMode: TrailColorMode,
    val primaryColor: Color4b,
    val secondaryColor: Color4b,
    val thickness: Float,
    val spinSpeed: Float,
    val glow: Boolean,
    val innerFill: Boolean
)

/**
 * Cross-backend (OpenGL & Vulkan) 3D world-space renderer for JumpCircles via MC 26.3's
 * [SubmitNodeCollector.submitCustomGeometry] and [RenderTypes.debugQuads].
 */
internal object JumpCircleRenderer {
    private const val TWO_PI = (PI * 2.0).toFloat()
    private const val CIRCLE_SEGMENTS = 56
    private const val HEX_SEGMENTS = 6
    private const val STAR_POINTS = 5
    private const val DASH_COUNT = 10
    private const val DASH_SUB_SEGMENTS = 7

    private data class LoopVertex(
        val x: Float,
        val z: Float,
        val nx: Float,
        val nz: Float,
        val angle: Float
    )

    fun render(
        circles: List<JumpCircleInstance>,
        config: JumpCircleRenderConfig,
        renderState: LevelRenderState,
        collector: SubmitNodeCollector,
        poseStack: PoseStack
    ) {
        if (circles.isEmpty()) return
        val camPos = renderState.cameraRenderState.pos
        val nowNs = System.nanoTime()
        val timeSec = (nowNs / 1_000_000_000.0).toFloat()

        for (circle in circles) {
            val t = circle.progress(nowNs)
            if (t >= 1f) continue

            val relX = (circle.x - camPos.x).toFloat()
            val relY = (circle.y - camPos.y).toFloat()
            val relZ = (circle.z - camPos.z).toFloat()
            if (!relX.isFinite() || !relY.isFinite() || !relZ.isFinite()) continue

            val spinDir = if (circle.isLanding) -1f else 1f
            val spinRad = if (config.spinSpeed <= 0.001f) {
                0f
            } else {
                circle.initialSpinRad + (t * 1.4f + timeSec * 0.45f) * config.spinSpeed * spinDir
            }
            val colorPhase = if (config.spinSpeed <= 0.001f) {
                t * 1.8f
            } else {
                timeSec * (0.9f + 0.55f * config.spinSpeed) + t * 1.6f
            }

            poseStack.pushPose()
            poseStack.translate(relX, relY, relZ)
            collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, vc ->
                renderCircleGeometry(pose, vc, circle, t, spinRad, colorPhase, timeSec, config)
            }
            poseStack.popPose()
        }
    }

    private fun renderCircleGeometry(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        circle: JumpCircleInstance,
        t: Float,
        spinRad: Float,
        colorPhase: Float,
        timeSec: Float,
        config: JumpCircleRenderConfig
    ) {
        val baseFade = computeFadeAlpha(t)
        if (baseFade <= 0.008f && config.style != CircleStyle.RIPPLES) return

        val expand = easeOutCubic(t)
        val radius = circle.maxRadius * (0.14f + 0.86f * expand)
        val baseHalfW = config.thickness * 0.5f * (1.12f - 0.32f * t)
        val baseGlowW = if (config.glow) config.thickness * 1.35f else 0f

        when (config.style) {
            CircleStyle.RING -> {
                val halfW = min(baseHalfW, radius * 0.42f)
                val loop = buildCircleLoop(radius, CIRCLE_SEGMENTS, 0f)
                renderClosedStyle(pose, vc, loop, halfW, baseGlowW, 0.004f, baseFade, colorPhase, timeSec, config, true)
            }

            CircleStyle.DOUBLE -> {
                val outerHalfW = min(baseHalfW, radius * 0.38f)
                val outerLoop = buildCircleLoop(radius, CIRCLE_SEGMENTS, 0f)
                renderClosedStyle(pose, vc, outerLoop, outerHalfW, baseGlowW, 0.004f, baseFade, colorPhase, timeSec, config, true)

                val delayedT = ((t - 0.07f) / 0.93f).coerceIn(0f, 1f)
                val innerFade = computeFadeAlpha(delayedT) * 0.80f
                if (innerFade > 0.01f) {
                    val innerR = radius * (0.56f + 0.12f * easeOutCubic(delayedT))
                    val innerHalfW = min(baseHalfW * 0.72f, innerR * 0.36f)
                    val innerLoop = buildCircleLoop(innerR, CIRCLE_SEGMENTS, 0f)
                    renderClosedStyle(
                        pose, vc, innerLoop, innerHalfW, baseGlowW * 0.65f,
                        0.014f, innerFade, colorPhase + (PI * 0.65).toFloat(), timeSec, config, allowInnerFill = false
                    )
                }
            }

            CircleStyle.RIPPLES -> {
                val waveCount = 3
                val waveSpan = 0.72f
                val stepDelay = (1f - waveSpan) / (waveCount - 1)
                for (i in 0 until waveCount) {
                    val waveT = ((t - i * stepDelay) / waveSpan).coerceIn(0f, 1f)
                    if (waveT <= 0.001f || waveT >= 0.999f) continue
                    val waveFade = computeFadeAlpha(waveT) * (1f - i * 0.18f)
                    if (waveFade <= 0.01f) continue

                    val waveRadius = circle.maxRadius * (0.10f + 0.90f * easeOutCubic(waveT)) * (1f - i * 0.08f)
                    val waveHalfW = min(baseHalfW * (0.95f - i * 0.18f), waveRadius * 0.38f)
                    val waveGlowW = baseGlowW * (0.90f - i * 0.16f)
                    val waveY = 0.003f + i * 0.006f + sin(waveT * PI).toFloat() * 0.014f
                    val loop = buildCircleLoop(waveRadius, CIRCLE_SEGMENTS, 0f)
                    renderClosedStyle(
                        pose, vc, loop, waveHalfW, waveGlowW, waveY,
                        waveFade, colorPhase + i * 0.75f, timeSec, config,
                        allowInnerFill = (i == 0)
                    )
                }
            }

            CircleStyle.DASHED -> {
                val halfW = min(baseHalfW, radius * 0.40f)
                renderDashedStyle(pose, vc, radius, halfW, baseGlowW, baseFade, spinRad, colorPhase, timeSec, config)
            }

            CircleStyle.HEXAGON -> {
                val halfW = min(baseHalfW, radius * 0.36f)
                val loop = buildPolygonWithMiters(buildRegularPolygonPoints(radius, HEX_SEGMENTS, spinRad))
                renderClosedStyle(pose, vc, loop, halfW, baseGlowW, 0.004f, baseFade, colorPhase, timeSec, config, true)
            }

            CircleStyle.STAR -> {
                val halfW = min(baseHalfW, radius * 0.24f)
                val loop = buildPolygonWithMiters(buildStarPolygonPoints(radius, radius * 0.45f, STAR_POINTS, spinRad))
                renderClosedStyle(pose, vc, loop, halfW, baseGlowW, 0.005f, baseFade, colorPhase, timeSec, config, true)
                if (config.glow) {
                    val haloLoop = buildCircleLoop(radius * 0.78f, CIRCLE_SEGMENTS, 0f)
                    emitFeatherRingBand(
                        pose, vc, haloLoop,
                        -halfW * 0.45f, +halfW * 0.45f + baseGlowW * 0.75f,
                        0.001f, baseFade * 0.22f, baseFade * 0.0f,
                        colorPhase + 1.0f, timeSec, config
                    )
                }
            }
        }
    }

    private fun renderClosedStyle(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        loop: List<LoopVertex>,
        halfW: Float,
        glowW: Float,
        yBase: Float,
        alphaScale: Float,
        colorPhase: Float,
        timeSec: Float,
        config: JumpCircleRenderConfig,
        allowInnerFill: Boolean
    ) {
        if (loop.size < 3 || halfW <= 0.001f) return

        // 1. Optional translucent ground fill inside boundary
        if (allowInnerFill && config.innerFill) {
            emitInnerFill(pose, vc, loop, -halfW * 0.25f, yBase - 0.004f, alphaScale, colorPhase, timeSec, config)
        }

        // 2. Soft inner + outer bloom halo bands
        val plateauRatio = if (halfW > 0.02f) 0.42f else 0.25f
        val plateauEdge = halfW * plateauRatio
        if (config.glow && glowW > 0.004f) {
            val innerBloomLimit = -plateauEdge - glowW * 0.72f
            emitFeatherRingBand(
                pose, vc, loop, innerBloomLimit, -plateauEdge,
                yBase - 0.002f, 0f, alphaScale * 0.42f, colorPhase, timeSec, config
            )
            emitFeatherRingBand(
                pose, vc, loop, +plateauEdge, +plateauEdge + glowW,
                yBase - 0.002f, alphaScale * 0.42f, 0f, colorPhase, timeSec, config
            )
        }

        // 3. Anti-aliased core ring (inner feather -> bright plateau -> outer feather)
        emitFeatherRingBand(
            pose, vc, loop, -halfW, -plateauEdge,
            yBase, 0f, alphaScale, colorPhase, timeSec, config
        )
        emitFeatherRingBand(
            pose, vc, loop, -plateauEdge, +plateauEdge,
            yBase + 0.001f, alphaScale, alphaScale, colorPhase, timeSec, config
        )
        emitFeatherRingBand(
            pose, vc, loop, +plateauEdge, +halfW,
            yBase, alphaScale, 0f, colorPhase, timeSec, config
        )
    }

    private fun renderDashedStyle(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        radius: Float,
        halfW: Float,
        glowW: Float,
        alphaScale: Float,
        spinRad: Float,
        colorPhase: Float,
        timeSec: Float,
        config: JumpCircleRenderConfig
    ) {
        if (config.innerFill) {
            val fillLoop = buildCircleLoop(radius, CIRCLE_SEGMENTS, 0f)
            emitInnerFill(pose, vc, fillLoop, -halfW * 0.25f, 0.0f, alphaScale * 0.85f, colorPhase, timeSec, config)
        }

        if (config.glow) {
            val guideLoop = buildCircleLoop(radius, CIRCLE_SEGMENTS, 0f)
            val guideHalf = halfW * 0.65f + glowW * 0.5f
            emitFeatherRingBand(
                pose, vc, guideLoop, -guideHalf, 0f,
                0.002f, 0f, alphaScale * 0.22f, colorPhase, timeSec, config
            )
            emitFeatherRingBand(
                pose, vc, guideLoop, 0f, +guideHalf,
                0.002f, alphaScale * 0.22f, 0f, colorPhase, timeSec, config
            )
        }

        val pitch = TWO_PI / DASH_COUNT
        val arcSpan = pitch * 0.66f
        val plateau = halfW * 0.38f

        for (d in 0 until DASH_COUNT) {
            val startAngle = spinRad + d * pitch
            for (s in 0 until DASH_SUB_SEGMENTS) {
                val u0 = s.toFloat() / DASH_SUB_SEGMENTS
                val u1 = (s + 1).toFloat() / DASH_SUB_SEGMENTS
                val a0 = startAngle + u0 * arcSpan
                val a1 = startAngle + u1 * arcSpan

                val env0 = sin(u0 * PI).toFloat().coerceIn(0f, 1f).pow(0.45f)
                val env1 = sin(u1 * PI).toFloat().coerceIn(0f, 1f).pow(0.45f)
                val wScale0 = 0.65f + 0.35f * env0
                val wScale1 = 0.65f + 0.35f * env1

                val c0 = resolveColorAtAngle(a0, colorPhase, timeSec, config)
                val c1 = resolveColorAtAngle(a1, colorPhase, timeSec, config)

                if (config.glow && glowW > 0.004f) {
                    emitArcBandSegment(
                        pose, vc, radius, a0, a1,
                        -(plateau + glowW * 0.65f) * wScale0, -plateau * wScale0,
                        -(plateau + glowW * 0.65f) * wScale1, -plateau * wScale1,
                        0.003f, 0f, alphaScale * 0.36f * env0, 0f, alphaScale * 0.36f * env1, c0, c1
                    )
                    emitArcBandSegment(
                        pose, vc, radius, a0, a1,
                        +plateau * wScale0, +(plateau + glowW * 0.85f) * wScale0,
                        +plateau * wScale1, +(plateau + glowW * 0.85f) * wScale1,
                        0.003f, alphaScale * 0.36f * env0, 0f, alphaScale * 0.36f * env1, 0f, c0, c1
                    )
                }

                emitArcBandSegment(
                    pose, vc, radius, a0, a1,
                    -halfW * wScale0, -plateau * wScale0,
                    -halfW * wScale1, -plateau * wScale1,
                    0.005f, 0f, alphaScale * env0, 0f, alphaScale * env1, c0, c1
                )
                emitArcBandSegment(
                    pose, vc, radius, a0, a1,
                    -plateau * wScale0, +plateau * wScale0,
                    -plateau * wScale1, +plateau * wScale1,
                    0.006f, alphaScale * env0, alphaScale * env0, alphaScale * env1, alphaScale * env1, c0, c1
                )
                emitArcBandSegment(
                    pose, vc, radius, a0, a1,
                    +plateau * wScale0, +halfW * wScale0,
                    +plateau * wScale1, +halfW * wScale1,
                    0.005f, alphaScale * env0, 0f, alphaScale * env1, 0f, c0, c1
                )
            }
        }
    }

    private fun buildCircleLoop(radius: Float, segments: Int, phaseAngle: Float): List<LoopVertex> {
        val list = ArrayList<LoopVertex>(segments)
        val step = TWO_PI / segments
        for (i in 0 until segments) {
            val angle = phaseAngle + i * step
            val c = cos(angle.toDouble()).toFloat()
            val s = sin(angle.toDouble()).toFloat()
            list.add(LoopVertex(c * radius, s * radius, c, s, angle))
        }
        return list
    }

    private fun buildRegularPolygonPoints(radius: Float, sides: Int, rotation: Float): List<Pair<Float, Float>> {
        val pts = ArrayList<Pair<Float, Float>>(sides)
        val step = TWO_PI / sides
        for (i in 0 until sides) {
            val angle = rotation + i * step
            pts.add(cos(angle.toDouble()).toFloat() * radius to sin(angle.toDouble()).toFloat() * radius)
        }
        return pts
    }

    private fun buildStarPolygonPoints(
        outerRadius: Float,
        innerRadius: Float,
        points: Int,
        rotation: Float
    ): List<Pair<Float, Float>> {
        val total = points * 2
        val pts = ArrayList<Pair<Float, Float>>(total)
        val step = TWO_PI / total
        for (i in 0 until total) {
            val angle = rotation + i * step
            val r = if (i % 2 == 0) outerRadius else innerRadius
            pts.add(cos(angle.toDouble()).toFloat() * r to sin(angle.toDouble()).toFloat() * r)
        }
        return pts
    }

    private fun buildPolygonWithMiters(points: List<Pair<Float, Float>>): List<LoopVertex> {
        val n = points.size
        val result = ArrayList<LoopVertex>(n)
        for (i in 0 until n) {
            val (px, pz) = points[(i - 1 + n) % n]
            val (cx, cz) = points[i]
            val (nx, nz) = points[(i + 1) % n]

            val n1 = edgeOutwardNormal(px, pz, cx, cz)
            val n2 = edgeOutwardNormal(cx, cz, nx, nz)

            val bx = n1.first + n2.first
            val bz = n1.second + n2.second
            val bLen = hypot(bx, bz).coerceAtLeast(1e-5f)
            val ux = bx / bLen
            val uz = bz / bLen

            val dot = (ux * n1.first + uz * n1.second).coerceAtLeast(0.34f)
            val miterScale = (1f / dot).coerceAtMost(2.8f)
            val angle = kotlin.math.atan2(cz, cx)

            result.add(LoopVertex(cx, cz, ux * miterScale, uz * miterScale, angle))
        }
        return result
    }

    private fun edgeOutwardNormal(x0: Float, z0: Float, x1: Float, z1: Float): Pair<Float, Float> {
        val dx = x1 - x0
        val dz = z1 - z0
        val len = hypot(dx, dz).coerceAtLeast(1e-5f)
        // Vertices wind with increasing theta around +Y, so (dz, -dx) points radially outward.
        return (dz / len) to (-dx / len)
    }

    private fun emitFeatherRingBand(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        loop: List<LoopVertex>,
        innerOffset: Float,
        outerOffset: Float,
        y: Float,
        innerAlpha: Float,
        outerAlpha: Float,
        colorPhase: Float,
        timeSec: Float,
        config: JumpCircleRenderConfig
    ) {
        if (innerAlpha <= 0.002f && outerAlpha <= 0.002f) return
        val n = loop.size
        for (i in 0 until n) {
            val v0 = loop[i]
            val v1 = loop[(i + 1) % n]

            val c0 = resolveColorAtAngle(v0.angle, colorPhase, timeSec, config)
            val c1 = resolveColorAtAngle(v1.angle, colorPhase, timeSec, config)

            val ix0 = v0.x + v0.nx * innerOffset
            val iz0 = v0.z + v0.nz * innerOffset
            val ox0 = v0.x + v0.nx * outerOffset
            val oz0 = v0.z + v0.nz * outerOffset

            val ix1 = v1.x + v1.nx * innerOffset
            val iz1 = v1.z + v1.nz * innerOffset
            val ox1 = v1.x + v1.nx * outerOffset
            val oz1 = v1.z + v1.nz * outerOffset

            TrailRenderSupport.emitQuad(
                pose, vc,
                ix0, y, iz0, c0.fade(innerAlpha),
                ox0, y, oz0, c0.fade(outerAlpha),
                ox1, y, oz1, c1.fade(outerAlpha),
                ix1, y, iz1, c1.fade(innerAlpha)
            )
        }
    }

    private fun emitInnerFill(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        loop: List<LoopVertex>,
        edgeOffset: Float,
        y: Float,
        alphaScale: Float,
        colorPhase: Float,
        timeSec: Float,
        config: JumpCircleRenderConfig
    ) {
        val centerAlpha = (alphaScale * 0.12f).coerceIn(0f, 1f)
        val rimAlpha = (alphaScale * 0.24f).coerceIn(0f, 1f)
        if (rimAlpha <= 0.003f) return

        val centerColor = resolveCenterColor(colorPhase, timeSec, config).fade(centerAlpha)
        val n = loop.size
        for (i in 0 until n) {
            val v0 = loop[i]
            val v1 = loop[(i + 1) % n]

            val c0 = resolveColorAtAngle(v0.angle, colorPhase, timeSec, config).fade(rimAlpha)
            val c1 = resolveColorAtAngle(v1.angle, colorPhase, timeSec, config).fade(rimAlpha)

            val rx0 = v0.x + v0.nx * edgeOffset
            val rz0 = v0.z + v0.nz * edgeOffset
            val rx1 = v1.x + v1.nx * edgeOffset
            val rz1 = v1.z + v1.nz * edgeOffset

            TrailRenderSupport.emitQuad(
                pose, vc,
                0f, y, 0f, centerColor,
                rx0, y, rz0, c0,
                rx1, y, rz1, c1,
                0f, y, 0f, centerColor
            )
        }
    }

    private fun emitArcBandSegment(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        radius: Float,
        a0: Float,
        a1: Float,
        inOff0: Float,
        outOff0: Float,
        inOff1: Float,
        outOff1: Float,
        y: Float,
        inAlpha0: Float,
        outAlpha0: Float,
        inAlpha1: Float,
        outAlpha1: Float,
        c0: Color4b,
        c1: Color4b
    ) {
        val cos0 = cos(a0.toDouble()).toFloat()
        val sin0 = sin(a0.toDouble()).toFloat()
        val cos1 = cos(a1.toDouble()).toFloat()
        val sin1 = sin(a1.toDouble()).toFloat()

        val rIn0 = max(0.01f, radius + inOff0)
        val rOut0 = max(0.01f, radius + outOff0)
        val rIn1 = max(0.01f, radius + inOff1)
        val rOut1 = max(0.01f, radius + outOff1)

        TrailRenderSupport.emitQuad(
            pose, vc,
            cos0 * rIn0, y, sin0 * rIn0, c0.fade(inAlpha0),
            cos0 * rOut0, y, sin0 * rOut0, c0.fade(outAlpha0),
            cos1 * rOut1, y, sin1 * rOut1, c1.fade(outAlpha1),
            cos1 * rIn1, y, sin1 * rIn1, c1.fade(inAlpha1)
        )
    }

    private fun resolveColorAtAngle(
        angle: Float,
        phase: Float,
        timeSec: Float,
        config: JumpCircleRenderConfig
    ): Color4b = TrailRenderSupport.resolveColor(
        mode = config.colorMode,
        primaryColor = config.primaryColor,
        secondaryColor = config.secondaryColor,
        phaseAngle = if (config.colorMode == TrailColorMode.RAINBOW) angle else angle + phase,
        timeSec = timeSec
    )

    private fun resolveCenterColor(
        phase: Float,
        timeSec: Float,
        config: JumpCircleRenderConfig
    ): Color4b = TrailRenderSupport.resolveCenterColor(
        mode = config.colorMode,
        primaryColor = config.primaryColor,
        secondaryColor = config.secondaryColor,
        phase = phase,
        timeSec = timeSec
    )

    private fun easeOutCubic(t: Float): Float {
        val inv = (1f - t).coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun computeFadeAlpha(t: Float): Float {
        if (t <= 0f || t >= 1f) return 0f
        val fadeIn = (t / 0.08f).coerceIn(0f, 1f)
        val decayT = ((t - 0.16f) / 0.84f).coerceIn(0f, 1f)
        val fadeOut = (1f - decayT).pow(1.75f)
        return (fadeIn * fadeOut).coerceIn(0f, 1f)
    }
}
