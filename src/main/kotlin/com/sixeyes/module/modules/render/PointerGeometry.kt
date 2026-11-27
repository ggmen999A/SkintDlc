package com.sixeyes.module.modules.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure geometry, 2D SDF arrow sprite rasterizer, and angular smoothing helpers for [PointersModule].
 */
object PointerGeometry {
    enum class ArrowStyle(val displayName: String) {
        DELTA("Delta"),
        CHEVRON("Chevron"),
        SLEEK("Sleek"),
        ORBIT("Orbit");

        override fun toString(): String = displayName
    }

    enum class SpriteLayer {
        FILL,
        OUTLINE,
        GLOW
    }

    data class SdfSample(
        val distance: Float,
        val shade: Float
    )

    data class BadgePlacement(
        val x: Float,
        val y: Float
    )

    const val DEFAULT_TEXTURE_SIZE = 128

    fun wrapDegrees(degrees: Float): Float {
        var wrapped = degrees % 360f
        if (wrapped >= 180f) wrapped -= 360f
        if (wrapped < -180f) wrapped += 360f
        return wrapped
    }

    fun damp(current: Float, target: Float, dt: Float, speed: Float): Float {
        if (dt <= 0f) return current
        val alpha = 1f - exp(-speed * dt)
        return current + (target - current) * alpha.coerceIn(0f, 1f)
    }

    fun stepAngleDeg(currentDeg: Float, targetDeg: Float, dt: Float, speed: Float = 18f): Float {
        if (dt <= 0f) return wrapDegrees(targetDeg)
        val delta = wrapDegrees(targetDeg - currentDeg)
        val factor = (1f - exp(-speed * dt)).coerceIn(0f, 1f)
        return wrapDegrees(currentDeg + delta * factor)
    }

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge0 == edge1) return if (x < edge0) 0f else 1f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

    /**
     * Exact signed distance to a triangle (negative inside, positive outside).
     */
    fun sdTriangle(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
        cx: Float,
        cy: Float
    ): Float {
        val e0x = bx - ax
        val e0y = by - ay
        val e1x = cx - bx
        val e1y = cy - by
        val e2x = ax - cx
        val e2y = ay - cy

        val v0x = px - ax
        val v0y = py - ay
        val v1x = px - bx
        val v1y = py - by
        val v2x = px - cx
        val v2y = py - cy

        val t0 = ((v0x * e0x + v0y * e0y) / max(1e-8f, e0x * e0x + e0y * e0y)).coerceIn(0f, 1f)
        val pq0x = v0x - e0x * t0
        val pq0y = v0y - e0y * t0

        val t1 = ((v1x * e1x + v1y * e1y) / max(1e-8f, e1x * e1x + e1y * e1y)).coerceIn(0f, 1f)
        val pq1x = v1x - e1x * t1
        val pq1y = v1y - e1y * t1

        val t2 = ((v2x * e2x + v2y * e2y) / max(1e-8f, e2x * e2x + e2y * e2y)).coerceIn(0f, 1f)
        val pq2x = v2x - e2x * t2
        val pq2y = v2y - e2y * t2

        val s = sign(e0x * e2y - e0y * e2x).let { if (it == 0f) 1f else it }

        val d0sq = pq0x * pq0x + pq0y * pq0y
        val d1sq = pq1x * pq1x + pq1y * pq1y
        val d2sq = pq2x * pq2x + pq2y * pq2y

        val w0 = s * (v0x * e0y - v0y * e0x)
        val w1 = s * (v1x * e1y - v1y * e1x)
        val w2 = s * (v2x * e2y - v2y * e2x)

        var minDsq = d0sq
        var minW = w0
        if (d1sq < minDsq) {
            minDsq = d1sq
        }
        if (w1 < minW) {
            minW = w1
        }
        if (d2sq < minDsq) {
            minDsq = d2sq
        }
        if (w2 < minW) {
            minW = w2
        }

        return -sqrt(minDsq) * sign(minW).let { if (it == 0f) -1f else it }
    }

    fun evaluateStyle(style: ArrowStyle, nx: Float, ny: Float): SdfSample {
        return when (style) {
            ArrowStyle.DELTA -> {
                // Classic sharp delta arrowhead formed by two wings meeting on the central spine.
                val dLeft = sdTriangle(nx, ny, 0f, -0.68f, -0.56f, 0.56f, 0f, 0.20f)
                val dRight = sdTriangle(nx, ny, 0f, -0.68f, 0f, 0.20f, 0.56f, 0.56f)
                val d = min(dLeft, dRight) - 0.032f
                val spineShade = mix(0.84f, 1.0f, smoothstep(-0.035f, 0.035f, -nx))
                val noseSheen = 0.05f * smoothstep(0.50f, -0.65f, ny)
                SdfSample(d, (spineShade + noseSheen).coerceIn(0.75f, 1f))
            }

            ArrowStyle.CHEVRON -> {
                // Open swept aerodynamic boomerang V-wing.
                val dL1 = sdTriangle(nx, ny, 0f, -0.62f, -0.62f, 0.44f, -0.41f, 0.54f)
                val dL2 = sdTriangle(nx, ny, 0f, -0.62f, -0.41f, 0.54f, 0f, -0.15f)
                val dR1 = sdTriangle(nx, ny, 0f, -0.62f, 0.41f, 0.54f, 0.62f, 0.44f)
                val dR2 = sdTriangle(nx, ny, 0f, -0.62f, 0f, -0.15f, 0.41f, 0.54f)
                val d = min(min(dL1, dL2), min(dR1, dR2)) - 0.026f
                val spineShade = mix(0.86f, 1.0f, smoothstep(-0.035f, 0.035f, -nx))
                val wingSheen = 0.04f * smoothstep(0.5f, -0.6f, ny)
                SdfSample(d, (spineShade + wingSheen).coerceIn(0.78f, 1f))
            }

            ArrowStyle.SLEEK -> {
                // Narrow elongated stealth dart with deep V notch.
                val dLeft = sdTriangle(nx, ny, 0f, -0.78f, -0.43f, 0.62f, 0f, 0.10f)
                val dRight = sdTriangle(nx, ny, 0f, -0.78f, 0f, 0.10f, 0.43f, 0.62f)
                val d = min(dLeft, dRight) - 0.024f
                val spineShade = mix(0.82f, 1.0f, smoothstep(-0.03f, 0.03f, -nx))
                val coreLen = sqrt(nx * nx + (ny + 0.14f) * (ny + 0.14f))
                val coreGlow = 0.06f * (1f - smoothstep(0f, 0.24f, coreLen))
                SdfSample(d, (spineShade + coreGlow).coerceIn(0.78f, 1f))
            }

            ArrowStyle.ORBIT -> {
                // 4-facet tactical diamond prism centered cleanly on the orbit ring.
                val dTL = sdTriangle(nx, ny, 0f, -0.74f, -0.48f, 0.04f, 0f, 0.04f)
                val dTR = sdTriangle(nx, ny, 0f, -0.74f, 0f, 0.04f, 0.48f, 0.04f)
                val dBL = sdTriangle(nx, ny, -0.48f, 0.04f, 0f, 0.56f, 0f, 0.04f)
                val dBR = sdTriangle(nx, ny, 0f, 0.04f, 0f, 0.56f, 0.48f, 0.04f)
                val d = min(min(dTL, dTR), min(dBL, dBR)) - 0.028f
                val horiz = smoothstep(-0.03f, 0.03f, -nx)
                val vert = smoothstep(0.01f, 0.07f, ny)
                val topShade = mix(0.90f, 1.0f, horiz)
                val botShade = mix(0.73f, 0.81f, horiz)
                SdfSample(d, mix(topShade, botShade, vert))
            }
        }
    }

    /**
     * Rasterizes an SDF arrow sprite layer into packed ABGR pixels (compatible with `NativeImage.setPixelABGR`).
     * RGB is preserved outside alpha=0 so hardware linear filtering never introduces dark fringe artifacts.
     */
    fun rasterizeAbgr(
        style: ArrowStyle,
        layer: SpriteLayer,
        sizePx: Int = DEFAULT_TEXTURE_SIZE
    ): IntArray {
        val pixels = IntArray(sizePx * sizePx)
        val pxUnit = 2f / sizePx
        val aa = 1.35f * pxUnit

        for (y in 0 until sizePx) {
            val ny = ((y + 0.5f) / sizePx) * 2f - 1f
            val rowOff = y * sizePx
            for (x in 0 until sizePx) {
                val nx = ((x + 0.5f) / sizePx) * 2f - 1f
                pixels[rowOff + x] = when (layer) {
                    SpriteLayer.FILL -> {
                        val sample = evaluateStyle(style, nx, ny)
                        val alpha = 1f - smoothstep(-aa * 0.55f, aa * 0.55f, sample.distance)
                        // Subtle crisp leading-edge highlight rim right inside the silhouette edge.
                        val rimBand = smoothstep(-3.2f * pxUnit, -1.0f * pxUnit, sample.distance) *
                            (1f - smoothstep(-0.5f * pxUnit, 1.2f * pxUnit, sample.distance))
                        val shaded = mix(sample.shade, 1.0f, rimBand * 0.65f).coerceIn(0f, 1f)
                        val rgb = (shaded * 255f).roundToInt().coerceIn(0, 255)
                        val a = (alpha * 255f).roundToInt().coerceIn(0, 255)
                        packAbgr(rgb, rgb, rgb, a)
                    }

                    SpriteLayer.OUTLINE -> {
                        val sample = evaluateStyle(style, nx, ny)
                        val strokeRadius = 4.6f * pxUnit
                        val alpha = 1f - smoothstep(strokeRadius - aa * 0.65f, strokeRadius + aa * 0.65f, sample.distance)
                        val a = (alpha * 255f).roundToInt().coerceIn(0, 255)
                        packAbgr(255, 255, 255, a)
                    }

                    SpriteLayer.GLOW -> {
                        val dy = ny + 0.03f
                        val r = sqrt(nx * nx + dy * dy)
                        val falloff = (1f - (r / 0.90f)).coerceIn(0f, 1f)
                        val alpha = (falloff * falloff * exp(-2.4f * r * r)).coerceIn(0f, 1f)
                        val a = (alpha * 255f).roundToInt().coerceIn(0, 255)
                        packAbgr(255, 255, 255, a)
                    }
                }
            }
        }
        return pixels
    }

    fun packAbgr(r: Int, g: Int, b: Int, a: Int): Int {
        return ((a and 0xFF) shl 24) or
            ((b and 0xFF) shl 16) or
            ((g and 0xFF) shl 8) or
            (r and 0xFF)
    }

    /**
     * Computes clean pill coordinates anchored behind the arrow tail (or pushed outward when radius is tight)
     * so info badges never overlap the arrow silhouette, crosshair, or screen borders.
     */
    fun computeBadgePlacement(
        centerX: Float,
        centerY: Float,
        arrowX: Float,
        arrowY: Float,
        dirX: Float,
        dirY: Float,
        effectiveRadius: Float,
        arrowVisualHalf: Float,
        badgeWidth: Float,
        badgeHeight: Float,
        screenWidth: Float,
        screenHeight: Float,
        margin: Float = 4f
    ): BadgePlacement {
        val radialProjection = badgeWidth * 0.5f * abs(dirX) + badgeHeight * 0.5f * abs(dirY)
        val clearance = arrowVisualHalf * 0.85f + 5f + radialProjection

        // Prefer behind the tail (inward), flip outward if tight against center crosshair.
        val inwardDistFromCenter = effectiveRadius - clearance
        val placeInward = inwardDistFromCenter >= max(16f, radialProjection + 8f)
        val sign = if (placeInward) -1f else 1f

        val cx = arrowX + dirX * clearance * sign
        val cy = arrowY + dirY * clearance * sign

        // Keep clear of exact screen center if needed while clamping nicely inside the viewport.
        val maxX = max(margin, screenWidth - badgeWidth - margin)
        val maxY = max(margin, screenHeight - badgeHeight - margin)
        val x = (cx - badgeWidth * 0.5f).coerceIn(margin, maxX)
        val y = (cy - badgeHeight * 0.5f).coerceIn(margin, maxY)
        return BadgePlacement(x, y)
    }

    fun directionForYawDeg(yawDeg: Float): Pair<Float, Float> {
        val rad = yawDeg * (PI.toFloat() / 180f)
        return sin(rad) to -cos(rad)
    }
}
