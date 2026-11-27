package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.entity.EntityColorResolver
import com.sixeyes.client.util.render.entity.EntityTargetFilter
import com.sixeyes.client.util.render.entity.FrustumClipper3D
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import sweetie.evaware.flora.api.Commando
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

object ESPModule : Module(
    name = "ESP",
    category = RENDER,
    description = "Visual 2D Corner Boxes, 2D Outlines, Fills and Bars locked on entities",
    subCategory = SubCategory.ESP
) {
    enum class BoxStyle(val displayName: String) {
        CORNER("Corner"),
        FULL_BOX("2D Box"),
        FILLED("Filled Box"),
        BRACKETS("Brackets")
    }

    val style by enum(
        name = "Style",
        defaultValue = BoxStyle.CORNER,
        nameMapper = { it.displayName },
        description = "Visual style of the 2D bounding box"
    )

    val targets by multiMode(
        name = "Targets",
        value = setOf("Players", "Mobs", "Animals"),
        modes = listOf("Players", "Mobs", "Animals", "Invisibles"),
        description = "Which entities to highlight"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = EntityColorResolver.ColorMode.CUSTOM,
        nameMapper = { it.displayName },
        description = "Color scheme for 2D ESP"
    )

    val boxColor by color(
        name = "Color",
        value = Color4b.fromHex("#D0BCFF"),
        description = "Custom color for 2D boxes",
        isVisible = { colorMode == EntityColorResolver.ColorMode.CUSTOM }
    )

    val friendColor by color(
        name = "Friend Color",
        value = Color4b.fromHex("#55FF55"),
        description = "Highlight color for friends in 2D boxes"
    )

    val fillAlpha by number(
        name = "Fill Alpha",
        value = 0.20,
        min = 0.05,
        max = 0.60,
        step = 0.05,
        precision = 2,
        description = "Opacity of fill in Filled Box style",
        isVisible = { style == BoxStyle.FILLED }
    )

    val boxOutline by boolean(
        name = "Shadow Outline",
        value = true,
        description = "High-contrast dark outline around edges"
    )

    val cornerLength by number(
        name = "Corner Length",
        value = 0.30,
        min = 0.10,
        max = 0.50,
        step = 0.05,
        precision = 2,
        description = "Fraction of corner edges",
        isVisible = { style == BoxStyle.CORNER || style == BoxStyle.BRACKETS }
    )

    val boxThickness by number(
        name = "Thickness",
        value = 1.5,
        min = 1.0,
        max = 4.0,
        step = 0.5,
        precision = 1,
        unit = "px",
        description = "Thickness of box lines"
    )

    val healthBar by boolean(
        name = "Health Bar",
        value = true,
        description = "Render vertical health bar on the left"
    )

    val armorBar by boolean(
        name = "Armor Bar",
        value = false,
        description = "Render horizontal armor durability bar on the bottom"
    )

    val occlusionCheck by boolean(
        name = "Occlusion Dimming",
        value = true,
        description = "Dims ESP alpha when entity is behind walls"
    )

    val maxDistance by number(
        name = "Max Distance",
        value = 128.0,
        min = 16.0,
        max = 256.0,
        step = 8.0,
        precision = 0,
        unit = "m",
        description = "Maximum distance to render ESP"
    )

    val self by boolean(
        name = "Self",
        value = false,
        description = "Render ESP on local player in third-person"
    )

    private class SmoothBounds {
        var x = 0f
        var y = 0f
        var w = 0f
        var h = 0f
        var initialized = false

        fun update(targetX: Float, targetY: Float, targetW: Float, targetH: Float, factor: Float) {
            if (!initialized) {
                x = targetX
                y = targetY
                w = targetW
                h = targetH
                initialized = true
            } else {
                x += (targetX - x) * factor
                y += (targetY - y) * factor
                w += (targetW - w) * factor
                h += (targetH - h) * factor
            }
        }
    }

    private val boundsMap = ConcurrentHashMap<UUID, SmoothBounds>()

    fun isValidTarget(entity: Entity): Boolean {
        if (!isEnabled()) return false
        return EntityTargetFilter.isValidTarget(entity, targets, maxDistance, self)
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled()) return
        safeRun {
            val currentLevel = mc.level ?: return@safeRun
            val localPlayer = mc.player ?: return@safeRun
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun

            val camPos = camera.position()
            val forward = camera.forwardVector()
            val partialTicks = event.partialTicks
            val matrix = MatrixControl.matrix4fStack
            val maxDist = maxDistance
            val fadeStart = maxDist * 0.80

            for (entity in currentLevel.entitiesForRendering()) {
                if (entity !is LivingEntity || !isValidTarget(entity)) continue

                val interpX = Mth.lerp(partialTicks.toDouble(), entity.xo, entity.x)
                val interpY = Mth.lerp(partialTicks.toDouble(), entity.yo, entity.y)
                val interpZ = Mth.lerp(partialTicks.toDouble(), entity.zo, entity.z)

                val height = entity.bbHeight.toDouble()
                val halfW = entity.bbWidth.toDouble() * 0.5

                val minX = interpX - halfW
                val maxX = interpX + halfW
                val minY = interpY
                val maxY = interpY + height
                val minZ = interpZ - halfW
                val maxZ = interpZ + halfW

                var sMinX = Float.MAX_VALUE
                var sMinY = Float.MAX_VALUE
                var sMaxX = -Float.MAX_VALUE
                var sMaxY = -Float.MAX_VALUE
                var validCorners = 0

                val corners = arrayOf(
                    Vec3(minX, minY, minZ),
                    Vec3(minX, minY, maxZ),
                    Vec3(minX, maxY, minZ),
                    Vec3(minX, maxY, maxZ),
                    Vec3(maxX, minY, minZ),
                    Vec3(maxX, minY, maxZ),
                    Vec3(maxX, maxY, minZ),
                    Vec3(maxX, maxY, maxZ)
                )

                for (corner in corners) {
                    val screen = ProjectionUtil.worldToScreen(corner.x, corner.y, corner.z) ?: continue
                    sMinX = minOf(sMinX, screen.x)
                    sMaxX = maxOf(sMaxX, screen.x)
                    sMinY = minOf(sMinY, screen.y)
                    sMaxY = maxOf(sMaxY, screen.y)
                    validCorners++
                }

                var boxX: Float
                var boxY: Float
                var boxW: Float
                var boxH: Float

                if (validCorners >= 4) {
                    boxX = sMinX
                    boxY = sMinY
                    boxW = sMaxX - sMinX
                    boxH = sMaxY - sMinY
                } else {
                    // Precision near-plane edge clipping fallback
                    var clipPoints = 0
                    for (edge in com.sixeyes.client.util.render.Box3DUtil.EDGES) {
                        val clipped = FrustumClipper3D.clipAndProjectEdge(
                            corners[edge[0]], corners[edge[1]], camPos, forward
                        ) ?: continue
                        sMinX = minOf(sMinX, clipped.x1, clipped.x2)
                        sMaxX = maxOf(sMaxX, clipped.x1, clipped.x2)
                        sMinY = minOf(sMinY, clipped.y1, clipped.y2)
                        sMaxY = maxOf(sMaxY, clipped.y1, clipped.y2)
                        clipPoints++
                    }

                    if (clipPoints > 0) {
                        boxX = sMinX
                        boxY = sMinY
                        boxW = sMaxX - sMinX
                        boxH = sMaxY - sMinY
                    } else {
                        val botScreen = ProjectionUtil.worldToScreen(interpX, interpY, interpZ) ?: continue
                        val topScreen = ProjectionUtil.worldToScreen(interpX, interpY + height, interpZ) ?: continue
                        val estH = abs(botScreen.y - topScreen.y)
                        val estW = estH * (entity.bbWidth / entity.bbHeight.coerceAtLeast(0.5f)) * 0.95f
                        boxW = estW
                        boxH = estH
                        boxX = botScreen.x - estW * 0.5f
                        boxY = minOf(botScreen.y, topScreen.y)
                    }
                }

                // Add 1.5px padding
                val pad = 1.5f
                boxX -= pad
                boxY -= pad
                boxW += pad * 2f
                boxH += pad * 2f

                if (boxW < 3f || boxH < 3f || !boxW.isFinite() || !boxH.isFinite() || !boxX.isFinite() || !boxY.isFinite()) {
                    continue
                }

                // Exponential smoothing to eliminate screen boundary jitter
                val smooth = boundsMap.computeIfAbsent(entity.uuid) { SmoothBounds() }
                smooth.update(boxX, boxY, boxW, boxH, 0.45f)
                val finalX = smooth.x
                val finalY = smooth.y
                val finalW = smooth.w
                val finalH = smooth.h

                val dist = localPlayer.distanceTo(entity)
                val distFade = ((maxDist - dist) / (maxDist - fadeStart).coerceAtLeast(0.01)).coerceIn(0.2, 1.0)
                val isOccluded = occlusionCheck && EntityTargetFilter.isOccluded(entity)
                val occludeFactor = if (isOccluded) 0.65 else 1.0

                val baseColor = EntityColorResolver.resolve(entity, dist, colorMode, boxColor, friendColor)
                val finalAlpha = (baseColor.a * distFade * occludeFactor).toInt().coerceIn(0, 255)
                val color = baseColor.alpha(finalAlpha)

                val t = boxThickness.toFloat()

                // Render Box Style
                when (style) {
                    BoxStyle.CORNER -> {
                        RenderUtils.cornerBox(
                            matrix = matrix,
                            x = finalX,
                            y = finalY,
                            width = finalW,
                            height = finalH,
                            thickness = t,
                            cornerLength = cornerLength.toFloat(),
                            color = color,
                            outline = boxOutline,
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                    }
                    BoxStyle.FULL_BOX -> {
                        drawFullBox(matrix, finalX, finalY, finalW, finalH, t, color, boxOutline)
                    }
                    BoxStyle.FILLED -> {
                        // Translucent fill inside the box
                        val fAlpha = (fillAlpha * 255 * distFade * occludeFactor).toInt().coerceIn(0, 255)
                        RenderUtils.rect(
                            matrix = matrix,
                            x = finalX,
                            y = finalY,
                            width = finalW,
                            height = finalH,
                            color = color.alpha(fAlpha),
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                        drawFullBox(matrix, finalX, finalY, finalW, finalH, t, color, boxOutline)
                    }
                    BoxStyle.BRACKETS -> {
                        drawBrackets(matrix, finalX, finalY, finalW, finalH, t, cornerLength.toFloat(), color, boxOutline)
                    }
                }

                // Side Health Bar
                if (healthBar && entity !== localPlayer) {
                    drawSideHealthBar(matrix, finalX, finalY, finalH, entity)
                }

                // Bottom Armor Bar
                if (armorBar && entity is Player) {
                    drawBottomArmorBar(matrix, finalX, finalY, finalW, finalH, entity)
                }
            }
        }
    }

    private fun drawFullBox(
        matrix: Matrix4f,
        x: Float, y: Float, w: Float, h: Float,
        t: Float, color: Color4b, outline: Boolean
    ) {
        if (outline) {
            val outCol = Color4b(0, 0, 0, (color.a * 0.82f).toInt().coerceIn(0, 255))
            val ot = t + 1.8f
            // Outer shadow box
            RenderUtils.rect(matrix, x - 1f, y - 1f, w + 2f, ot, outCol) // top
            RenderUtils.rect(matrix, x - 1f, y + h - ot + 1f, w + 2f, ot, outCol) // bottom
            RenderUtils.rect(matrix, x - 1f, y - 1f, ot, h + 2f, outCol) // left
            RenderUtils.rect(matrix, x + w - ot + 1f, y - 1f, ot, h + 2f, outCol) // right
        }

        // Inner main lines
        RenderUtils.rect(matrix, x, y, w, t, color) // top
        RenderUtils.rect(matrix, x, y + h - t, w, t, color) // bottom
        RenderUtils.rect(matrix, x, y, t, h, color) // left
        RenderUtils.rect(matrix, x + w - t, y, t, h, color) // right
    }

    private fun drawBrackets(
        matrix: Matrix4f,
        x: Float, y: Float, w: Float, h: Float,
        t: Float, cornerRatio: Float, color: Color4b, outline: Boolean
    ) {
        val capW = (w * cornerRatio).coerceIn(4f, w * 0.45f)
        if (outline) {
            val outCol = Color4b(0, 0, 0, (color.a * 0.82f).toInt().coerceIn(0, 255))
            val ot = t + 1.8f
            // Left bracket outline
            RenderUtils.rect(matrix, x - 1f, y - 1f, ot, h + 2f, outCol)
            RenderUtils.rect(matrix, x - 1f, y - 1f, capW + 2f, ot, outCol)
            RenderUtils.rect(matrix, x - 1f, y + h - ot + 1f, capW + 2f, ot, outCol)
            // Right bracket outline
            RenderUtils.rect(matrix, x + w - ot + 1f, y - 1f, ot, h + 2f, outCol)
            RenderUtils.rect(matrix, x + w - capW - 1f, y - 1f, capW + 2f, ot, outCol)
            RenderUtils.rect(matrix, x + w - capW - 1f, y + h - ot + 1f, capW + 2f, ot, outCol)
        }

        // Left bracket
        RenderUtils.rect(matrix, x, y, t, h, color)
        RenderUtils.rect(matrix, x, y, capW, t, color)
        RenderUtils.rect(matrix, x, y + h - t, capW, t, color)

        // Right bracket
        RenderUtils.rect(matrix, x + w - t, y, t, h, color)
        RenderUtils.rect(matrix, x + w - capW, y, capW, t, color)
        RenderUtils.rect(matrix, x + w - capW, y + h - t, capW, t, color)
    }

    private fun drawSideHealthBar(matrix: Matrix4f, boxX: Float, boxY: Float, boxH: Float, entity: LivingEntity) {
        if (boxH < 8f) return
        val barW = 2.0f
        val barX = boxX - barW - 3.5f

        val maxHp = entity.maxHealth.coerceAtLeast(1f)
        val hp = entity.health.coerceAtLeast(0f)
        val pct = (hp / maxHp).coerceIn(0f, 1f)

        // Background
        RenderUtils.roundedRect(
            matrix = matrix,
            x = barX - 1f,
            y = boxY - 1f,
            width = barW + 2f,
            height = boxH + 2f,
            color = Color4b(0, 0, 0, 150),
            radius = 1.0f,
            pipeline = ClientRenderPipeline.HUD_RECT
        )

        // Health fill
        val fillH = (boxH * pct).coerceAtLeast(1.5f)
        RenderUtils.roundedRect(
            matrix = matrix,
            x = barX,
            y = boxY + boxH - fillH,
            width = barW,
            height = fillH,
            color = EntityColorResolver.getHealthColor(pct),
            radius = 0.8f,
            pipeline = ClientRenderPipeline.HUD_RECT
        )

        // Golden absorption hearts indicator
        if (entity.absorptionAmount > 0f) {
            val absPct = (entity.absorptionAmount / maxHp).coerceIn(0.1f, 0.5f)
            val absH = (boxH * absPct).coerceAtLeast(2.0f)
            RenderUtils.roundedRect(
                matrix = matrix,
                x = barX,
                y = boxY + boxH - fillH,
                width = barW,
                height = absH,
                color = Color4b(255, 215, 50, 240),
                radius = 0.8f,
                pipeline = ClientRenderPipeline.HUD_RECT
            )
        }
    }

    private fun drawBottomArmorBar(matrix: Matrix4f, boxX: Float, boxY: Float, boxW: Float, boxH: Float, player: Player) {
        if (boxW < 8f) return
        val barH = 2.0f
        val barY = boxY + boxH + 3.0f

        var totalMaxDamage = 0
        var totalDamage = 0
        var pieceCount = 0

        val armorSlots = arrayOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
        for (slot in armorSlots) {
            val item = player.getItemBySlot(slot)
            if (!item.isEmpty && item.isDamageableItem) {
                totalMaxDamage += item.maxDamage
                totalDamage += item.damageValue
                pieceCount++
            }
        }

        if (pieceCount == 0 || totalMaxDamage <= 0) return

        val durabilityPct = (1.0f - totalDamage.toFloat() / totalMaxDamage.toFloat()).coerceIn(0.0f, 1.0f)

        // Background
        RenderUtils.roundedRect(
            matrix = matrix,
            x = boxX - 1f,
            y = barY - 1f,
            width = boxW + 2f,
            height = barH + 2f,
            color = Color4b(0, 0, 0, 150),
            radius = 1.0f,
            pipeline = ClientRenderPipeline.HUD_RECT
        )

        val fillW = (boxW * durabilityPct).coerceAtLeast(1.5f)
        val armorColor = when {
            durabilityPct > 0.6f -> Color4b(75, 180, 255, 230)
            durabilityPct > 0.25f -> Color4b(255, 190, 50, 230)
            else -> Color4b(255, 60, 60, 240)
        }

        RenderUtils.roundedRect(
            matrix = matrix,
            x = boxX,
            y = barY,
            width = fillW,
            height = barH,
            color = armorColor,
            radius = 0.8f,
            pipeline = ClientRenderPipeline.HUD_RECT
        )
    }
}
