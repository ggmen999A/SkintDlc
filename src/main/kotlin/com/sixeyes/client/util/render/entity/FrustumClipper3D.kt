package com.sixeyes.client.util.render.entity

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.render.ProjectionUtil
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * Robust 3D camera near-plane frustum clipping for projected geometry.
 *
 * Prevents 3D boxes and lines from violently disappearing when an entity
 * is close to or partially behind the camera near plane.
 */
object FrustumClipper3D {
    private const val NEAR_PLANE_DISTANCE = 0.12

    class ClippedEdge(
        val x1: Float, val y1: Float,
        val x2: Float, val y2: Float
    )

    /**
     * Clips a 3D line segment against the camera near-plane (dot > NEAR_PLANE_DISTANCE)
     * and projects the visible segment to 2D screen coordinates.
     *
     * Returns null only if the entire segment is completely behind the camera.
     */
    fun clipAndProjectEdge(
        p1: Vec3,
        p2: Vec3,
        camPos: Vec3,
        forward: Vector3fc
    ): ClippedEdge? {
        val dx1 = p1.x - camPos.x
        val dy1 = p1.y - camPos.y
        val dz1 = p1.z - camPos.z
        val dot1 = dx1 * forward.x() + dy1 * forward.y() + dz1 * forward.z()

        val dx2 = p2.x - camPos.x
        val dy2 = p2.y - camPos.y
        val dz2 = p2.z - camPos.z
        val dot2 = dx2 * forward.x() + dy2 * forward.y() + dz2 * forward.z()

        // Both vertices are behind camera near plane
        if (dot1 <= NEAR_PLANE_DISTANCE && dot2 <= NEAR_PLANE_DISTANCE) {
            return null
        }

        var visibleP1 = p1
        var visibleP2 = p2

        if (dot1 <= NEAR_PLANE_DISTANCE) {
            // Clip p1 against the near plane
            val t = ((NEAR_PLANE_DISTANCE - dot1) / (dot2 - dot1)).coerceIn(0.0, 1.0)
            visibleP1 = Vec3(
                p1.x + t * (p2.x - p1.x),
                p1.y + t * (p2.y - p1.y),
                p1.z + t * (p2.z - p1.z)
            )
        } else if (dot2 <= NEAR_PLANE_DISTANCE) {
            // Clip p2 against the near plane
            val t = ((NEAR_PLANE_DISTANCE - dot2) / (dot1 - dot2)).coerceIn(0.0, 1.0)
            visibleP2 = Vec3(
                p2.x + t * (p1.x - p2.x),
                p2.y + t * (p1.y - p2.y),
                p2.z + t * (p1.z - p2.z)
            )
        }

        val s1 = ProjectionUtil.worldToScreen(visibleP1.x, visibleP1.y, visibleP1.z) ?: return null
        val s2 = ProjectionUtil.worldToScreen(visibleP2.x, visibleP2.y, visibleP2.z) ?: return null

        if (!s1.x.isFinite() || !s1.y.isFinite() || !s2.x.isFinite() || !s2.y.isFinite()) return null

        return ClippedEdge(s1.x, s1.y, s2.x, s2.y)
    }

    /**
     * Clips a convex 3D polygon (e.g. quad face) against the camera near plane
     * using Sutherland-Hodgman clipping, then projects the resulting vertices to screen space.
     */
    fun clipAndProjectPolygon(
        vertices: Array<Vec3>,
        camPos: Vec3,
        forward: Vector3fc
    ): List<Vector3f>? {
        if (vertices.size < 3) return null

        val input = vertices.toList()
        val output = ArrayList<Vec3>(vertices.size + 2)

        for (i in input.indices) {
            val cur = input[i]
            val prev = input[(i + input.size - 1) % input.size]

            val curDot = (cur.x - camPos.x) * forward.x() +
                    (cur.y - camPos.y) * forward.y() +
                    (cur.z - camPos.z) * forward.z()

            val prevDot = (prev.x - camPos.x) * forward.x() +
                    (prev.y - camPos.y) * forward.y() +
                    (prev.z - camPos.z) * forward.z()

            val curInside = curDot > NEAR_PLANE_DISTANCE
            val prevInside = prevDot > NEAR_PLANE_DISTANCE

            if (curInside) {
                if (!prevInside) {
                    val t = ((NEAR_PLANE_DISTANCE - prevDot) / (curDot - prevDot)).coerceIn(0.0, 1.0)
                    output.add(
                        Vec3(
                            prev.x + t * (cur.x - prev.x),
                            prev.y + t * (cur.y - prev.y),
                            prev.z + t * (cur.z - prev.z)
                        )
                    )
                }
                output.add(cur)
            } else if (prevInside) {
                val t = ((NEAR_PLANE_DISTANCE - prevDot) / (curDot - prevDot)).coerceIn(0.0, 1.0)
                output.add(
                    Vec3(
                        prev.x + t * (cur.x - prev.x),
                        prev.y + t * (cur.y - prev.y),
                        prev.z + t * (cur.z - prev.z)
                    )
                )
            }
        }

        if (output.size < 3) return null

        val projected = ArrayList<Vector3f>(output.size)
        for (v in output) {
            val screen = ProjectionUtil.worldToScreen(v.x, v.y, v.z) ?: return null
            if (!screen.x.isFinite() || !screen.y.isFinite()) return null
            projected.add(screen)
        }

        return projected
    }
}
