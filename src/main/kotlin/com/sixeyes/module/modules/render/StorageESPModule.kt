package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import net.minecraft.util.Mth
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.entity.BarrelBlockEntity
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.block.entity.EnderChestBlockEntity
import net.minecraft.world.level.block.entity.HopperBlockEntity
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity
import net.minecraft.world.level.block.state.properties.ChestType
import net.minecraft.world.phys.shapes.CollisionContext
import sweetie.evaware.flora.api.Commando
import kotlin.math.ceil

object StorageESPModule : Module(
    name = "Storage ESP",
    category = RENDER,
    description = "3D boxes on chests, shulkers, barrels, hoppers and ground loot",
    subCategory = SubCategory.ESP
) {
    private val STORAGE_TARGETS = listOf("Chests", "Ender Chests", "Barrels", "Shulkers", "Hoppers")

    val targets by multiMode(
        name = "Targets",
        value = setOf("Chests", "Shulkers", "Items"),
        modes = listOf("Chests", "Ender Chests", "Barrels", "Shulkers", "Hoppers", "Items"),
        description = "What to highlight"
    )

    val chestColor by color(
        name = "Chest Color",
        value = Color4b.fromHex("#FFB74D"),
        description = "Chests and trapped chests"
    )

    val enderColor by color(
        name = "Ender Color",
        value = Color4b.fromHex("#7C4DFF"),
        description = "Ender chests"
    )

    val shulkerColor by color(
        name = "Shulker Color",
        value = Color4b.fromHex("#F06292"),
        description = "Shulker boxes"
    )

    val barrelColor by color(
        name = "Barrel Color",
        value = Color4b.fromHex("#8D6E63"),
        description = "Barrels"
    )

    val hopperColor by color(
        name = "Hopper Color",
        value = Color4b.fromHex("#78909C"),
        description = "Hoppers"
    )

    val itemColor by color(
        name = "Item Color",
        value = Color4b.fromHex("#FFD54F"),
        description = "Dropped items"
    )

    val fill by boolean(
        name = "Fill",
        value = true,
        description = "Translucent fill on camera-facing faces"
    )

    val fillAlpha by number(
        name = "Fill Alpha",
        value = 0.22,
        min = 0.05,
        max = 0.60,
        step = 0.05,
        precision = 2,
        description = "Opacity of the face fill",
        isVisible = { fill }
    )

    val shading by boolean(
        name = "Shading",
        value = true,
        description = "Brightens faces facing the light for a 3D look",
        isVisible = { fill }
    )

    val outline by boolean(
        name = "Outline",
        value = true,
        description = "Dark outline behind box edges"
    )

    val glow by boolean(
        name = "Glow",
        value = true,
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

    val itemLabels by boolean(
        name = "Item Labels",
        value = true,
        description = "Item name and count above ground loot"
    )

    val maxDistance by number(
        name = "Max Distance",
        value = 64.0,
        min = 16.0,
        max = 128.0,
        step = 8.0,
        precision = 0,
        unit = "m",
        description = "Maximum distance to render boxes"
    )

    private class StorageBox {
        var minX = 0.0
        var minY = 0.0
        var minZ = 0.0
        var maxX = 0.0
        var maxY = 0.0
        var maxZ = 0.0
        var labelX = 0.0
        var labelY = 0.0
        var labelZ = 0.0
        var label: String? = null
        var color: Color4b = Color4b.WHITE
        var distSq = 0.0

        fun reset() {
            label = null
        }
    }

    private val boxPool = ArrayList<StorageBox>()
    private val activeBoxes = ArrayList<StorageBox>(48)
    private val box = ProjectedBox()

    private fun obtain(): StorageBox {
        val pooled = if (boxPool.isNotEmpty()) boxPool.removeAt(boxPool.lastIndex) else StorageBox()
        pooled.reset()
        return pooled
    }

    override fun reset() {
        boxPool.addAll(activeBoxes)
        activeBoxes.clear()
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
            val matrix = MatrixControl.matrix4fStack
            val maxDist = maxDistance
            val maxDistSq = maxDist * maxDist

            boxPool.addAll(activeBoxes)
            activeBoxes.clear()

            collectStorageBoxes(level, localPlayer, maxDist, maxDistSq)
            collectItemBoxes(level, localPlayer, event.partialTicks, maxDistSq)

            if (activeBoxes.isEmpty()) return@safeRun

            // Painter's order: farthest first so near boxes blend on top.
            activeBoxes.sortByDescending { it.distSq }

            val fadeStart = maxDist * 0.78

            for (storage in activeBoxes) {
                if (!Box3DUtil.project(box, storage.minX, storage.minY, storage.minZ, storage.maxX, storage.maxY, storage.maxZ)) continue

                val dist = kotlin.math.sqrt(storage.distSq)
                val fade = ((maxDist - dist) / (maxDist - fadeStart).coerceAtLeast(0.01)).coerceIn(0.35, 1.0)
                val color = storage.color.alpha((storage.color.a * fade).toInt().coerceIn(0, 255))

                Box3DUtil.drawBox(
                    matrix = matrix,
                    box = box,
                    minX = storage.minX, minY = storage.minY, minZ = storage.minZ,
                    maxX = storage.maxX, maxY = storage.maxY, maxZ = storage.maxZ,
                    camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                    color = color,
                    fill = fill,
                    fillAlpha = (fillAlpha * 255 * fade).toInt().coerceIn(0, 255),
                    shading = shading,
                    outline = outline,
                    glow = glow,
                    thickness = thickness.toFloat(),
                    pipeline = ClientRenderPipeline.HUD_RECT
                )

                val label = storage.label
                if (label != null) {
                    val screen = ProjectionUtil.worldToScreen(storage.labelX, storage.labelY, storage.labelZ)
                    if (screen != null) {
                        Fonts.google_sans_medium.drawCenteredString(
                            matrix = matrix,
                            text = label,
                            centerX = screen.x,
                            y = screen.y - 5f,
                            size = 7.5f,
                            color = itemColor,
                            shadow = false,
                            pipeline = ClientRenderPipeline.HUD_TEXT
                        )
                    }
                }
            }
        }
    }

    private fun collectStorageBoxes(
        level: ClientLevel,
        localPlayer: LocalPlayer,
        maxDist: Double,
        maxDistSq: Double
    ) {
        if (STORAGE_TARGETS.none { targets.contains(it) }) return

        val blockPos = localPlayer.blockPosition()
        val chunkRange = ceil(maxDist / 16.0).toInt()
        val centerChunkX = blockPos.x shr 4
        val centerChunkZ = blockPos.z shr 4
        val context = CollisionContext.empty()

        for (cx in centerChunkX - chunkRange..centerChunkX + chunkRange) {
            for (cz in centerChunkZ - chunkRange..centerChunkZ + chunkRange) {
                if (!level.hasChunk(cx, cz)) continue
                val chunk = level.getChunk(cx, cz)

                for ((pos, blockEntity) in chunk.blockEntities) {
                    val dx = pos.x + 0.5 - localPlayer.x
                    val dy = pos.y + 0.5 - localPlayer.y
                    val dz = pos.z + 0.5 - localPlayer.z
                    val distSq = dx * dx + dy * dy + dz * dz
                    if (distSq > maxDistSq) continue

                    val color = storageColor(blockEntity) ?: continue
                    val state = blockEntity.blockState

                    var aabb = state.getShape(level, pos, context).bounds()
                        .move(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble())
                        .inflate(0.02)

                    // Merge double chests into a single box; draw only from the LEFT half.
                    if (state.hasProperty(ChestBlock.TYPE)) {
                        when (state.getValue(ChestBlock.TYPE)) {
                            ChestType.LEFT -> {
                                val direction = ChestBlock.getConnectedDirection(state)
                                val neighbor = pos.relative(direction)
                                val neighborState = level.getBlockState(neighbor)
                                if (neighborState.hasProperty(ChestBlock.TYPE)) {
                                    aabb = aabb.minmax(
                                        neighborState.getShape(level, neighbor, context).bounds()
                                            .move(neighbor.x.toDouble(), neighbor.y.toDouble(), neighbor.z.toDouble())
                                            .inflate(0.02)
                                    )
                                }
                            }
                            ChestType.RIGHT -> continue
                            else -> {}
                        }
                    }

                    if (aabb.maxX - aabb.minX < 0.05 || aabb.maxY - aabb.minY < 0.05) continue

                    val storage = obtain()
                    storage.minX = aabb.minX
                    storage.minY = aabb.minY
                    storage.minZ = aabb.minZ
                    storage.maxX = aabb.maxX
                    storage.maxY = aabb.maxY
                    storage.maxZ = aabb.maxZ
                    storage.labelX = aabb.minX + (aabb.maxX - aabb.minX) * 0.5
                    storage.labelY = aabb.maxY
                    storage.labelZ = aabb.minZ + (aabb.maxZ - aabb.minZ) * 0.5
                    storage.color = color
                    storage.distSq = distSq
                    activeBoxes.add(storage)
                }
            }
        }
    }

    private fun collectItemBoxes(
        level: ClientLevel,
        localPlayer: LocalPlayer,
        partialTicks: Float,
        maxDistSq: Double
    ) {
        if (!targets.contains("Items")) return

        for (entity in level.entitiesForRendering()) {
            if (entity !is ItemEntity) continue
            if (!entity.isAlive || entity.isRemoved) continue

            val distSq = localPlayer.distanceToSqr(entity)
            if (distSq > maxDistSq) continue

            val stack = entity.item
            if (stack.isEmpty) continue

            val interpX = Mth.lerp(partialTicks.toDouble(), entity.xo, entity.x)
            val interpY = Mth.lerp(partialTicks.toDouble(), entity.yo, entity.y)
            val interpZ = Mth.lerp(partialTicks.toDouble(), entity.zo, entity.z)

            val size = 0.16
            val storage = obtain()
            storage.minX = interpX - size
            storage.minY = interpY - 0.05
            storage.minZ = interpZ - size
            storage.maxX = interpX + size
            storage.maxY = interpY + 0.34
            storage.maxZ = interpZ + size
            storage.labelX = interpX
            storage.labelY = interpY + 0.55
            storage.labelZ = interpZ
            storage.color = itemColor
            storage.distSq = distSq

            if (itemLabels) {
                val count = stack.count
                storage.label = if (count > 1) "${stack.hoverName.string} x$count" else stack.hoverName.string
            }

            activeBoxes.add(storage)
        }
    }

    private fun storageColor(blockEntity: BlockEntity): Color4b? = when (blockEntity) {
        is EnderChestBlockEntity -> if (targets.contains("Ender Chests")) enderColor else null
        is ChestBlockEntity -> if (targets.contains("Chests")) chestColor else null
        is ShulkerBoxBlockEntity -> if (targets.contains("Shulkers")) shulkerColor else null
        is BarrelBlockEntity -> if (targets.contains("Barrels")) barrelColor else null
        is HopperBlockEntity -> if (targets.contains("Hoppers")) hopperColor else null
        else -> null
    }
}
