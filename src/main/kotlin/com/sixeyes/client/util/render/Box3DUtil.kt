package com.sixeyes.client.util.render

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.entity.FrustumClipper3D
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.max
import kotlin.math.min

/**
 * Screen-space projection of an axis-aligned world box with camera near-plane
 * frustum clipping, preventing disappearance at close range.
 *
 * Corners are indexed by bit flags: bit0 = X, bit1 = Y, bit2 = Z.
 *  0: (minX, minY, minZ)   1: (maxX, minY, minZ)
 *  2: (minX, maxY, minZ)   3: (maxX, maxY, minZ)
 *  4: (minX, minY, maxZ)   5: (maxX, minY, maxZ)
 *  6: (minX, maxY, maxZ)   7: (maxX, maxY, maxZ)
 */
class ProjectedBox {
    val xs = FloatArray(8)
    val ys = FloatArray(8)

    var minX = 0f
        internal set
    var minY = 0f
        internal set
    var maxX = 0f
        internal set
    var maxY = 0f
        internal set

    var valid = false
        internal set

    internal fun setCorner(index: Int, x: Float, y: Float) {
        xs[index] = x
        ys[index] = y
    }

    internal fun finishBounds(): Boolean {
        var bMinX = Float.MAX_VALUE
        var bMinY = Float.MAX_VALUE
        var bMaxX = -Float.MAX_VALUE
        var bMaxY = -Float.MAX_VALUE
        for (i in 0..7) {
            if (!xs[i].isFinite() || !ys[i].isFinite()) return false
            bMinX = min(bMinX, xs[i])
            bMinY = min(bMinY, ys[i])
            bMaxX = max(bMaxX, xs[i])
            bMaxY = max(bMaxY, ys[i])
        }
        minX = bMinX
        minY = bMinY
        maxX = bMaxX
        maxY = bMaxY
        valid = true
        return true
    }
}

object Box3DUtil {
    /** 12 edges of the box as corner index pairs. */
    val EDGES = arrayOf(
        intArrayOf(0, 1), intArrayOf(4, 5), intArrayOf(0, 4), intArrayOf(1, 5), // bottom ring
        intArrayOf(2, 3), intArrayOf(6, 7), intArrayOf(2, 6), intArrayOf(3, 7), // top ring
        intArrayOf(0, 2), intArrayOf(1, 3), intArrayOf(4, 6), intArrayOf(5, 7)  // verticals
    )

    private class Face(val corners: IntArray, val nx: Float, val ny: Float, val nz: Float)

    private val FACES = arrayOf(
        Face(intArrayOf(2, 3, 7, 6), 0f, 1f, 0f),  // top
        Face(intArrayOf(0, 1, 5, 4), 0f, -1f, 0f), // bottom
        Face(intArrayOf(0, 1, 3, 2), 0f, 0f, -1f), // north
        Face(intArrayOf(4, 5, 7, 6), 0f, 0f, 1f),  // south
        Face(intArrayOf(0, 4, 6, 2), -1f, 0f, 0f), // west
        Face(intArrayOf(1, 5, 7, 3), 1f, 0f, 0f)   // east
    )

    // Fixed diagonal "sun" used for face shading.
    private const val LIGHT_X = 0.46f
    private const val LIGHT_Y = 0.837f
    private const val LIGHT_Z = 0.293f

    /**
     * Projects the 8 corners of a world-space AABB to screen space.
     * Uses FrustumClipper3D to prevent disappearance when close to the camera.
     */
    fun project(
        box: ProjectedBox,
        minX: Double, minY: Double, minZ: Double,
        maxX: Double, maxY: Double, maxZ: Double
    ): Boolean {
        box.valid = false
        val camera = mc.gameRenderer.mainCamera()
        if (!camera.isInitialized) return false
        val camPos = camera.position()
        val forward = camera.forwardVector()

        var validCount = 0
        for (i in 0..7) {
            val x = if (i and 1 != 0) maxX else minX
            val y = if (i and 2 != 0) maxY else minY
            val z = if (i and 4 != 0) maxZ else minZ
            val screen = ProjectionUtil.worldToScreen(x, y, z)
            if (screen != null && screen.x.isFinite() && screen.y.isFinite()) {
                box.setCorner(i, screen.x, screen.y)
                validCount++
            } else {
                box.setCorner(i, Float.NaN, Float.NaN)
            }
        }

        // If all 8 corners are in front of camera, standard bounds computation
        if (validCount == 8) {
            return box.finishBounds()
        }

        // Near-plane clipping fallback: clip all 12 edges to find visible screen bounds
        val corners3D = Array(8) { i ->
            Vec3(
                if (i and 1 != 0) maxX else minX,
                if (i and 2 != 0) maxY else minY,
                if (i and 4 != 0) maxZ else minZ
            )
        }

        var sMinX = Float.MAX_VALUE
        var sMinY = Float.MAX_VALUE
        var sMaxX = -Float.MAX_VALUE
        var sMaxY = -Float.MAX_VALUE
        var visiblePoints = 0

        for (edge in EDGES) {
            val clipped = FrustumClipper3D.clipAndProjectEdge(
                corners3D[edge[0]],
                corners3D[edge[1]],
                camPos,
                forward
            ) ?: continue

            sMinX = minOf(sMinX, clipped.x1, clipped.x2)
            sMaxX = maxOf(sMaxX, clipped.x1, clipped.x2)
            sMinY = minOf(sMinY, clipped.y1, clipped.y2)
            sMaxY = maxOf(sMaxY, clipped.y1, clipped.y2)
            visiblePoints++
        }

        if (visiblePoints == 0) return false

        box.minX = sMinX
        box.minY = sMinY
        box.maxX = sMaxX
        box.maxY = sMaxY

        // Populate missing corners with clamped bounds so wireframe fallbacks don't fail
        for (i in 0..7) {
            if (!box.xs[i].isFinite() || !box.ys[i].isFinite()) {
                val cx = if (i and 1 != 0) sMaxX else sMinX
                val cy = if (i and 2 != 0) sMaxY else sMinY
                box.setCorner(i, cx, cy)
            }
        }

        box.valid = true
        return true
    }

    /**
     * Draws the 3D box wireframe or corners, plus shaded translucent faces.
     */
    fun drawBox(
        matrix: Matrix4f,
        box: ProjectedBox,
        minX: Double, minY: Double, minZ: Double,
        maxX: Double, maxY: Double, maxZ: Double,
        camX: Double, camY: Double, camZ: Double,
        color: Color4b,
        fill: Boolean,
        fillAlpha: Int,
        shading: Boolean,
        outline: Boolean,
        glow: Boolean,
        thickness: Float,
        style: String = "Full 3D",
        pipeline: ClientRenderPipeline = ClientRenderPipeline.HUD_RECT
    ) {
        if (!box.valid) return

        val corners3D = Array(8) { i ->
            Vec3(
                if (i and 1 != 0) maxX else minX,
                if (i and 2 != 0) maxY else minY,
                if (i and 4 != 0) maxZ else minZ
            )
        }

        val camera = mc.gameRenderer.mainCamera()
        val camPos = camera.position()
        val forward = camera.forwardVector()

        val drawFaces = (style == "Full 3D" || style == "Glass Box") && fill && fillAlpha > 2
        if (drawFaces) {
            drawFaces(matrix, box, minX, minY, minZ, maxX, maxY, maxZ, camX, camY, camZ, color, fillAlpha, shading, pipeline)
        }

        when (style) {
            "Corner 3D" -> {
                draw3DCorners(matrix, corners3D, camPos, forward, thickness, color, outline, glow, pipeline)
            }
            "Glass Box" -> {
                // Only translucent faces, no harsh wireframe
            }
            else -> {
                // Full 3D or Wireframe
                drawClippedWireframe(matrix, corners3D, camPos, forward, thickness, color, outline, glow, pipeline)
            }
        }
    }

    fun drawClippedWireframe(
        matrix: Matrix4f,
        corners3D: Array<Vec3>,
        camPos: Vec3,
        forward: org.joml.Vector3fc,
        thickness: Float,
        color: Color4b,
        outline: Boolean,
        glow: Boolean,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.HUD_RECT
    ) {
        val t = thickness.coerceAtLeast(0.75f)

        // Pre-clip all 12 edges
        val clippedEdges = ArrayList<FrustumClipper3D.ClippedEdge>(12)
        for (edge in EDGES) {
            val clipped = FrustumClipper3D.clipAndProjectEdge(
                corners3D[edge[0]],
                corners3D[edge[1]],
                camPos,
                forward
            ) ?: continue
            clippedEdges.add(clipped)
        }

        if (clippedEdges.isEmpty()) return

        if (glow) {
            val glowOuter = color.alpha((color.a * 0.16f).toInt().coerceAtLeast(0))
            val glowInner = color.alpha((color.a * 0.30f).toInt().coerceAtLeast(0))
            for (edge in clippedEdges) {
                RenderUtils.line(matrix, edge.x1, edge.y1, edge.x2, edge.y2, t * 4.0f, glowOuter, pipeline)
            }
            for (edge in clippedEdges) {
                RenderUtils.line(matrix, edge.x1, edge.y1, edge.x2, edge.y2, t * 2.2f, glowInner, pipeline)
            }
        }

        if (outline) {
            val outlineColor = Color4b(0, 0, 0, (color.a * 0.72f).toInt().coerceIn(0, 255))
            val ot = t + 1.6f
            for (edge in clippedEdges) {
                RenderUtils.line(matrix, edge.x1, edge.y1, edge.x2, edge.y2, ot, outlineColor, pipeline)
            }
        }

        for (edge in clippedEdges) {
            RenderUtils.line(matrix, edge.x1, edge.y1, edge.x2, edge.y2, t, color, pipeline)
        }
    }

    /**
     * Draws futuristic 3D corner brackets on the 8 vertices of the bounding box.
     */
    fun draw3DCorners(
        matrix: Matrix4f,
        corners3D: Array<Vec3>,
        camPos: Vec3,
        forward: org.joml.Vector3fc,
        thickness: Float,
        color: Color4b,
        outline: Boolean,
        glow: Boolean,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.HUD_RECT
    ) {
        val t = thickness.coerceAtLeast(1.0f)
        val cornerRatio = 0.28 // Length of each corner bracket arm (28% of edge)

        val armSegments = ArrayList<FrustumClipper3D.ClippedEdge>(24)

        for (i in 0..7) {
            val vOrigin = corners3D[i]

            // 3 incident neighbors differing by bit 0, 1, 2
            val nX = i xor 1
            val nY = i xor 2
            val nZ = i xor 4

            val armX = vOrigin.add(corners3D[nX].subtract(vOrigin).scale(cornerRatio))
            val armY = vOrigin.add(corners3D[nY].subtract(vOrigin).scale(cornerRatio))
            val armZ = vOrigin.add(corners3D[nZ].subtract(vOrigin).scale(cornerRatio))

            FrustumClipper3D.clipAndProjectEdge(vOrigin, armX, camPos, forward)?.let { armSegments.add(it) }
            FrustumClipper3D.clipAndProjectEdge(vOrigin, armY, camPos, forward)?.let { armSegments.add(it) }
            FrustumClipper3D.clipAndProjectEdge(vOrigin, armZ, camPos, forward)?.let { armSegments.add(it) }
        }

        if (armSegments.isEmpty()) return

        if (glow) {
            val glowColor = color.alpha((color.a * 0.22f).toInt().coerceAtLeast(0))
            for (arm in armSegments) {
                RenderUtils.line(matrix, arm.x1, arm.y1, arm.x2, arm.y2, t * 2.5f, glowColor, pipeline)
            }
        }

        if (outline) {
            val outlineColor = Color4b(0, 0, 0, (color.a * 0.80f).toInt().coerceIn(0, 255))
            for (arm in armSegments) {
                RenderUtils.line(matrix, arm.x1, arm.y1, arm.x2, arm.y2, t + 1.6f, outlineColor, pipeline)
            }
        }

        for (arm in armSegments) {
            RenderUtils.line(matrix, arm.x1, arm.y1, arm.x2, arm.y2, t, color, pipeline)
        }
    }

    /**
     * Fills camera-facing faces with translucent shading.
     * Uses optimized adaptive steps to avoid CPU scanline bottlenecks.
     */
    fun drawFaces(
        matrix: Matrix4f,
        box: ProjectedBox,
        minX: Double, minY: Double, minZ: Double,
        maxX: Double, maxY: Double, maxZ: Double,
        camX: Double, camY: Double, camZ: Double,
        color: Color4b,
        alpha: Int,
        shading: Boolean,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.HUD_RECT
    ) {
        if (!box.valid || alpha <= 2) return
        val centerX = (minX + maxX) * 0.5
        val centerY = (minY + maxY) * 0.5
        val centerZ = (minZ + maxZ) * 0.5
        val halfX = (maxX - minX) * 0.5
        val halfY = (maxY - minY) * 0.5
        val halfZ = (maxZ - minZ) * 0.5

        for (face in FACES) {
            val fcX = centerX + face.nx * halfX
            val fcY = centerY + face.ny * halfY
            val fcZ = centerZ + face.nz * halfZ
            if ((fcX - camX) * face.nx + (fcY - camY) * face.ny + (fcZ - camZ) * face.nz <= 0.0) continue

            val shade = if (shading) {
                val l = face.nx * LIGHT_X + face.ny * LIGHT_Y + face.nz * LIGHT_Z
                0.62f + 0.38f * max(0f, l)
            } else 1f

            val faceColor = Color4b(
                (color.r * shade).toInt().coerceIn(0, 255),
                (color.g * shade).toInt().coerceIn(0, 255),
                (color.b * shade).toInt().coerceIn(0, 255),
                alpha
            )
            fillQuad(matrix, box, face.corners, faceColor, pipeline)
        }
    }

    /**
     * Optimized rasterization of a convex quad using adaptive row steps.
     * Bounds number of drawcalls per face to at most ~12-16, avoiding CPU frame drops.
     */
    private fun fillQuad(
        matrix: Matrix4f,
        box: ProjectedBox,
        corners: IntArray,
        color: Color4b,
        pipeline: ClientRenderPipeline
    ) {
        val c0 = corners[0]
        val c1 = corners[1]
        val c2 = corners[2]
        val c3 = corners[3]

        var qMinY = box.ys[c0]
        var qMaxY = box.ys[c0]
        var qMinX = box.xs[c0]
        var qMaxX = box.xs[c0]
        for (i in 1..3) {
            val y = box.ys[corners[i]]
            val x = box.xs[corners[i]]
            if (!y.isFinite() || !x.isFinite()) return
            qMinY = min(qMinY, y)
            qMaxY = max(qMaxY, y)
            qMinX = min(qMinX, x)
            qMaxX = max(qMaxX, x)
        }
        val h = qMaxY - qMinY
        val w = qMaxX - qMinX
        if (h < 1.5f || w < 1.5f || h * w < 10f) return
        if (qMinX < -4096f || qMaxX > 4096f || qMinY < -4096f || qMaxY > 4096f) return

        // Adaptive step: larger faces take coarser steps to cap draw calls
        val rowStep = maxOf(4.0f, h / 16.0f)
        val half = rowStep * 0.5f

        var y = qMinY + half
        while (y < qMaxY) {
            var xl = Float.MAX_VALUE
            var xr = -Float.MAX_VALUE
            for (i in 0..3) {
                val a = corners[i]
                val b = corners[(i + 1) and 3]
                val ay = box.ys[a]
                val by = box.ys[b]
                if (ay == by) continue
                if (y >= min(ay, by) && y <= max(ay, by)) {
                    val t = (y - ay) / (by - ay)
                    val x = box.xs[a] + (box.xs[b] - box.xs[a]) * t
                    if (x < xl) xl = x
                    if (x > xr) xr = x
                }
            }
            if (xr > xl + 0.05f) {
                val rowH = min(rowStep, qMaxY - (y - half))
                if (rowH > 0.1f) {
                    RenderUtils.rect(matrix, xl, y - half, xr - xl, rowH, color, pipeline)
                }
            }
            y += rowStep
        }
    }
}
