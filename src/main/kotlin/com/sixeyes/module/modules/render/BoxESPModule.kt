package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.entity.EntityColorResolver
import com.sixeyes.client.util.render.entity.EntityTargetFilter
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import org.joml.Matrix4f
import sweetie.evaware.flora.api.Commando
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object BoxESPModule : Module(
    name = "3D Boxes",
    category = RENDER,
    description = "True 3D boxes around entities with near-plane clipping, shaded fill, corner 3D and health bar",
    subCategory = SubCategory.ESP
) {
    enum class Box3DStyle(val displayName: String) {
        FULL("Full 3D"),
        CORNER_3D("Corner 3D"),
        WIREFRAME("Wireframe"),
        GLASS_BOX("Glass Box")
    }

    val style by enum(
        name = "Style",
        defaultValue = Box3DStyle.FULL,
        nameMapper = { it.displayName },
        description = "Rendering style of the 3D box"
    )

    val targets by multiMode(
        name = "Targets",
        value = setOf("Players", "Mobs", "Animals"),
        modes = listOf("Players", "Mobs", "Animals", "Invisibles"),
        description = "Which entities to box"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = EntityColorResolver.ColorMode.CUSTOM,
        nameMapper = { it.displayName },
        description = "Custom color, distance gradient, health, theme or rainbow"
    )

    val color by color(
        name = "Color",
        value = Color4b.fromHex("#D0BCFF"),
        description = "Box color in Custom mode"
    )

    val friendColor by color(
        name = "Friend Color",
        value = Color4b.fromHex("#55FF55"),
        description = "Box color for friends"
    )

    val fill by boolean(
        name = "Fill",
        value = true,
        isVisible = { style == Box3DStyle.FULL || style == Box3DStyle.GLASS_BOX },
        description = "Translucent fill on camera-facing faces"
    )

    val fillAlpha by number(
        name = "Fill Alpha",
        value = 0.25,
        min = 0.05,
        max = 0.60,
        step = 0.05,
        precision = 2,
        description = "Opacity of the face fill",
        isVisible = { (style == Box3DStyle.FULL || style == Box3DStyle.GLASS_BOX) && fill }
    )

    val shading by boolean(
        name = "Shading",
        value = true,
        description = "Brightens faces facing the light for a 3D look",
        isVisible = { (style == Box3DStyle.FULL || style == Box3DStyle.GLASS_BOX) && fill }
    )

    val outline by boolean(
        name = "Outline",
        value = true,
        isVisible = { style != Box3DStyle.GLASS_BOX },
        description = "Dark outline behind box edges"
    )

    val glow by boolean(
        name = "Glow",
        value = true,
        isVisible = { style != Box3DStyle.GLASS_BOX },
        description = "Soft glow around box edges"
    )

    val thickness by number(
        name = "Thickness",
        value = 1.5,
        min = 1.0,
        max = 4.0,
        step = 0.5,
        precision = 1,
        unit = "px",
        description = "Edge thickness"
    )

    val healthBar by boolean(
        name = "Health Bar",
        value = true,
        description = "Gradient health bar on the left side of the box"
    )

    val self by boolean(
        name = "Self",
        value = false,
        description = "Render box on local player in third-person"
    )

    val maxDistance by number(
        name = "Max Distance",
        value = 128.0,
        min = 16.0,
        max = 256.0,
        step = 8.0,
        precision = 0,
        unit = "m",
        description = "Maximum distance to render boxes"
    )

    private val box = ProjectedBox()
    private val renderQueue = ArrayList<LivingEntity>(48)

    // Damage ghost bar tracking: UUID -> animated display health fraction
    private val ghostHpMap = ConcurrentHashMap<UUID, Float>()

    fun isValidTarget(entity: Entity): Boolean {
        if (!isEnabled()) return false
        return EntityTargetFilter.isValidTarget(entity, targets, maxDistance, self)
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled()) return
        safeRun {
            val level = mc.level ?: return@safeRun
            val localPlayer = mc.player ?: return@safeRun
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun

            val camPos = camera.position()
            val partialTicks = event.partialTicks
            val matrix = MatrixControl.matrix4fStack

            renderQueue.clear()
            for (entity in level.entitiesForRendering()) {
                if (entity is LivingEntity && isValidTarget(entity)) renderQueue.add(entity)
            }
            if (renderQueue.isEmpty()) return@safeRun

            // Painter's order: draw far entities first so near boxes blend on top.
            renderQueue.sortByDescending { localPlayer.distanceToSqr(it) }

            val maxDist = maxDistance
            val fadeStart = maxDist * 0.78

            for (entity in renderQueue) {
                val interpX = Mth.lerp(partialTicks.toDouble(), entity.xo, entity.x)
                val interpY = Mth.lerp(partialTicks.toDouble(), entity.yo, entity.y)
                val interpZ = Mth.lerp(partialTicks.toDouble(), entity.zo, entity.z)

                val halfW = entity.bbWidth.toDouble() * 0.5
                val minX = interpX - halfW
                val maxX = interpX + halfW
                val minY = interpY
                val maxY = interpY + entity.bbHeight.toDouble()
                val minZ = interpZ - halfW
                val maxZ = interpZ + halfW

                if (!Box3DUtil.project(box, minX, minY, minZ, maxX, maxY, maxZ)) continue

                val dist = localPlayer.distanceTo(entity)
                val fade = ((maxDist - dist) / (maxDist - fadeStart).coerceAtLeast(0.01)).coerceIn(0.35, 1.0)
                val baseColor = EntityColorResolver.resolve(entity, dist, colorMode, color, friendColor)
                val finalColor = baseColor.alpha((baseColor.a * fade).toInt().coerceIn(0, 255))

                Box3DUtil.drawBox(
                    matrix = matrix,
                    box = box,
                    minX = minX, minY = minY, minZ = minZ,
                    maxX = maxX, maxY = maxY, maxZ = maxZ,
                    camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                    color = finalColor,
                    fill = fill,
                    fillAlpha = (fillAlpha * 255 * fade).toInt().coerceIn(0, 255),
                    shading = shading,
                    outline = outline,
                    glow = glow,
                    thickness = thickness.toFloat(),
                    style = style.displayName,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )

                if (healthBar && entity !== localPlayer) {
                    drawHealthBar(matrix, box, entity)
                }
            }
        }
    }

    private fun drawHealthBar(matrix: Matrix4f, box: ProjectedBox, entity: LivingEntity) {
        if (!box.valid) return
        val barH = (box.maxY - box.minY).coerceAtLeast(6f)
        if (barH < 8f) return

        val barX = box.minX - 5.5f
        val barY = box.minY
        val barW = 2.5f

        val maxHp = entity.maxHealth.coerceAtLeast(1f)
        val targetHpFraction = (entity.health.coerceAtLeast(0f) / maxHp).coerceIn(0f, 1f)

        // Damage ghost bar animation
        val prevGhost = ghostHpMap[entity.uuid] ?: targetHpFraction
        val ghost = if (prevGhost > targetHpFraction) {
            (prevGhost - 0.015f).coerceAtLeast(targetHpFraction)
        } else {
            targetHpFraction
        }
        ghostHpMap[entity.uuid] = ghost

        // Background pod
        RenderUtils.roundedRect(
            matrix = matrix,
            x = barX - 1f,
            y = barY - 1f,
            width = barW + 2f,
            height = barH + 2f,
            color = Color4b(0, 0, 0, 140),
            radius = 1.5f,
            pipeline = ClientRenderPipeline.HUD_RECT
        )

        // Ghost bar (damage decay in white/red)
        if (ghost > targetHpFraction) {
            val ghostH = (barH * ghost).coerceAtLeast(1.5f)
            RenderUtils.roundedRect(
                matrix = matrix,
                x = barX,
                y = barY + barH - ghostH,
                width = barW,
                height = ghostH,
                color = Color4b(255, 255, 255, 180),
                radius = 1f,
                pipeline = ClientRenderPipeline.HUD_RECT
            )
        }

        // Active health bar
        val fillH = (barH * targetHpFraction).coerceAtLeast(1.5f)
        RenderUtils.roundedRect(
            matrix = matrix,
            x = barX,
            y = barY + barH - fillH,
            width = barW,
            height = fillH,
            color = EntityColorResolver.getHealthColor(targetHpFraction),
            radius = 1f,
            pipeline = ClientRenderPipeline.HUD_RECT
        )
    }
}
