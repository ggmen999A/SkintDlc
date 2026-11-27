package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.AntiBotModule
import com.sixeyes.module.modules.other.HealthResolverModule
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ambient.AmbientCreature
import net.minecraft.world.entity.animal.Animal
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.Vec3
import org.joml.Vector2f
import sweetie.evaware.flora.api.Commando
import kotlin.math.abs
import kotlin.math.hypot

object TracersModule : Module(
    name = "Tracers",
    category = RENDER,
    description = "Draws lines from your screen directly to target entities",
    subCategory = SubCategory.ESP
) {
    enum class OriginMode(val displayName: String) {
        CROSSHAIR("Crosshair"),
        BOTTOM("Bottom")
    }

    enum class ColorMode(val displayName: String) {
        CUSTOM("Custom"),
        DISTANCE("Distance"),
        HEALTH("Health")
    }

    val origin by enum(
        name = "Origin",
        defaultValue = OriginMode.CROSSHAIR,
        nameMapper = { it.displayName },
        description = "Start point of the line on screen"
    )

    val targets by multiMode(
        name = "Targets",
        value = setOf("Players"),
        modes = listOf("Players", "Mobs", "Animals", "Invisibles"),
        description = "Which entities to trace"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = ColorMode.CUSTOM,
        nameMapper = { it.displayName },
        description = "Coloring: Custom static, Distance gradient, or Health percentage"
    )

    val tracerColor by color(
        name = "Color",
        value = Color4b(255, 80, 80, 220),
        description = "Custom line color",
        isVisible = { colorMode == ColorMode.CUSTOM }
    )

    val friendColor by color(
        name = "Friend Color",
        value = Color4b(85, 255, 85, 230),
        description = "Highlight color for friends"
    )

    val lineWidth by number(
        name = "Line Width",
        value = 1.5,
        min = 0.5,
        max = 4.0,
        step = 0.25,
        precision = 2,
        description = "Thickness of tracer lines"
    )

    val maxDistance by number(
        name = "Max Distance",
        value = 96.0,
        min = 16.0,
        max = 256.0,
        step = 8.0,
        precision = 0,
        description = "Maximum tracking distance in blocks"
    )

    private fun isValidTarget(entity: Entity): Boolean {
        val local = mc.player ?: return false
        if (entity === local || entity !is LivingEntity) return false
        if (!entity.isAlive || entity.isRemoved) return false
        if (entity.isSpectator) return false
        if (entity is Player && AntiBotModule.isBot(entity)) return false
        if (entity.isInvisible && !targets.contains("Invisibles")) return false

        return when (entity) {
            is Player -> targets.contains("Players")
            is Enemy -> targets.contains("Mobs")
            is Animal, is AmbientCreature -> targets.contains("Animals")
            is Mob -> targets.contains("Mobs")
            else -> false
        }
    }

    private fun resolveColor(entity: LivingEntity, dist: Float): Color4b {
        if (entity is Player && FriendManager.isFriend(entity)) {
            return friendColor
        }
        return when (colorMode) {
            ColorMode.CUSTOM -> tracerColor
            ColorMode.DISTANCE -> {
                val ratio = (dist / 40.0f).coerceIn(0f, 1f)
                val r = ((1f - ratio) * 255f).toInt().coerceIn(0, 255)
                val g = (ratio * 255f).toInt().coerceIn(0, 255)
                Color4b(r, g, 40, 220)
            }
            ColorMode.HEALTH -> {
                val healthRatio = HealthResolverModule.getHealthProgress(entity)
                val r = ((1f - healthRatio) * 255f).toInt().coerceIn(0, 255)
                val g = (healthRatio * 255f).toInt().coerceIn(0, 255)
                Color4b(r, g, 40, 220)
            }
        }
    }

    /**
     * Projects any world coordinate to GUI screen space. When the point lies outside
     * the frustum, beside the near plane, or behind the camera, returns a continuous
     * screen-border point indicating the real direction toward the target.
     */
    private fun projectTracerEndpoint(
        worldX: Double,
        worldY: Double,
        worldZ: Double,
        guiW: Float,
        guiH: Float
    ): Vector2f? {
        val gameRenderer = mc.gameRenderer
        val camera = gameRenderer.mainCamera()
        if (!camera.isInitialized) return null

        val camPos = camera.position()
        val dx = worldX - camPos.x
        val dy = worldY - camPos.y
        val dz = worldZ - camPos.z

        val forward = camera.forwardVector()
        val left = camera.leftVector()
        val up = camera.upVector()

        val viewZ = dx * forward.x() + dy * forward.y() + dz * forward.z()
        val viewX = -(dx * left.x() + dy * left.y() + dz * left.z())
        val viewY = -(dx * up.x() + dy * up.y() + dz * up.z())

        val cx = guiW * 0.5f
        val cy = guiH * 0.5f
        val margin = 4f
        val maxHalfW = (cx - margin).coerceAtLeast(1f)
        val maxHalfH = (cy - margin).coerceAtLeast(1f)

        if (viewZ > 0.15) {
            val projected = gameRenderer.projectPointToScreen(Vec3(worldX, worldY, worldZ))
            val px = ((projected.x + 1.0) * 0.5 * guiW).toFloat()
            val py = ((1.0 - projected.y) * 0.5 * guiH).toFloat()

            if (px.isFinite() && py.isFinite()) {
                if (px in margin..(guiW - margin) && py in margin..(guiH - margin)) {
                    return Vector2f(px, py)
                }
                return clampRayToBorder(cx, cy, px - cx, py - cy, maxHalfW, maxHalfH, guiW, guiH, margin)
            }
        }

        return clampRayToBorder(cx, cy, viewX.toFloat(), viewY.toFloat(), maxHalfW, maxHalfH, guiW, guiH, margin)
    }

    private fun clampRayToBorder(
        cx: Float,
        cy: Float,
        dirX: Float,
        dirY: Float,
        maxHalfW: Float,
        maxHalfH: Float,
        guiW: Float,
        guiH: Float,
        margin: Float
    ): Vector2f {
        if (!dirX.isFinite() || !dirY.isFinite() || hypot(dirX, dirY) < 1e-4f) {
            return Vector2f(cx, (guiH - margin).coerceAtLeast(margin))
        }
        val scaleX = if (abs(dirX) > 1e-5f) maxHalfW / abs(dirX) else Float.POSITIVE_INFINITY
        val scaleY = if (abs(dirY) > 1e-5f) maxHalfH / abs(dirY) else Float.POSITIVE_INFINITY
        val t = minOf(scaleX, scaleY)
        val ex = (cx + dirX * t).coerceIn(margin, guiW - margin)
        val ey = (cy + dirY * t).coerceIn(margin, guiH - margin)
        return Vector2f(ex, ey)
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!inGame) return
        safeRun {
            val local = mc.player ?: return@safeRun
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun

            val partialTicks = event.partialTicks
            val guiW = mc.window.guiScaledWidth.toFloat()
            val guiH = mc.window.guiScaledHeight.toFloat()

            val startX = guiW * 0.5f
            val startY = when (origin) {
                OriginMode.CROSSHAIR -> guiH * 0.5f
                OriginMode.BOTTOM -> guiH
            }

            val matrix = MatrixControl.matrix4fStack
            val maxDistSq = maxDistance * maxDistance
            val width = lineWidth.toFloat()

            for (entity in level.entitiesForRendering()) {
                if (!isValidTarget(entity)) continue
                val living = entity as LivingEntity

                val distSq = local.distanceToSqr(living)
                if (distSq > maxDistSq) continue

                val interpX = Mth.lerp(partialTicks.toDouble(), living.xo, living.x)
                val interpY = Mth.lerp(partialTicks.toDouble(), living.yo, living.y) + living.bbHeight * 0.5
                val interpZ = Mth.lerp(partialTicks.toDouble(), living.zo, living.z)

                val endpoint = projectTracerEndpoint(interpX, interpY, interpZ, guiW, guiH) ?: continue
                val dist = kotlin.math.sqrt(distSq).toFloat()
                val col = resolveColor(living, dist)

                RenderUtils.line(
                    matrix = matrix,
                    x1 = startX,
                    y1 = startY,
                    x2 = endpoint.x,
                    y2 = endpoint.y,
                    thickness = width,
                    color = col,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )
            }
        }
    }
}
