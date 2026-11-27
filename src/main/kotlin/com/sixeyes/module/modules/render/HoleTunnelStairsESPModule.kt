package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.CopyOnWriteArrayList

object HoleTunnelStairsESPModule : Module(
    name = "HoleTunnelStairsESP",
    category = RENDER,
    description = "3D ESP for player-mined tunnels, staircases, and CPvP bedrock/obsidian holes",
    subCategory = SubCategory.ESP
) {
    val tunnels by boolean("Tunnels", true, "Highlight straight player-mined 1x2 corridors")
    val stairs by boolean("Stairs", true, "Highlight excavated stairways")
    val cpvpHoles by boolean("CPvP Holes", true, "Highlight 1x1 bedrock and obsidian combat holes")

    val scanRadius by number(
        name = "Radius",
        value = 16.0,
        min = 6.0,
        max = 32.0,
        step = 2.0,
        precision = 0,
        unit = "m",
        description = "Horizontal detection radius around player"
    )

    val verticalRadius by number(
        name = "Vertical Radius",
        value = 6.0,
        min = 2.0,
        max = 16.0,
        step = 1.0,
        precision = 0,
        unit = "m",
        description = "Vertical detection radius around player"
    )

    val minTunnelLength by number(
        name = "Min Tunnel Length",
        value = 3.0,
        min = 2.0,
        max = 8.0,
        step = 1.0,
        precision = 0,
        unit = "blocks",
        description = "Minimum consecutive air blocks to form a tunnel"
    )

    val tunnelColor by color(
        name = "Tunnel Color",
        value = Color4b.fromHex("#00E5FF"),
        description = "Cyan highlight for mined tunnels"
    )

    val stairsColor by color(
        name = "Stairs Color",
        value = Color4b.fromHex("#FFB300"),
        description = "Amber highlight for stairways"
    )

    val bedrockHoleColor by color(
        name = "Bedrock Hole Color",
        value = Color4b.fromHex("#00E676"),
        description = "Green highlight for bedrock holes"
    )

    val obsidianHoleColor by color(
        name = "Obsidian Hole Color",
        value = Color4b.fromHex("#E040FB"),
        description = "Magenta highlight for obsidian holes"
    )

    val fill by boolean("Fill", true, "Render translucent box fill")
    val fillAlpha by number("Fill Alpha", 0.22, 0.0, 1.0, 0.05, 2, "", "Fill opacity")
    val outline by boolean("Outline", true, "Render wireframe box outline")
    val glow by boolean("Glow", false, "Render outer edge glow")
    val thickness by number("Thickness", 1.5, 0.5, 4.0, 0.5, 1, "px", "Outline thickness")

    enum class HoleType { BEDROCK, OBSIDIAN }
    data class Hole(val pos: BlockPos, val type: HoleType)

    private val detectedHoles = CopyOnWriteArrayList<Hole>()
    private val detectedTunnels = CopyOnWriteArrayList<BlockPos>()
    private val detectedStairs = CopyOnWriteArrayList<BlockPos>()

    private var scanTick = 0
    private val cachedBox = ProjectedBox()

    override fun onEnable() {
        super.onEnable()
        detectedHoles.clear()
        detectedTunnels.clear()
        detectedStairs.clear()
        scanTick = 0
    }

    override fun onDisable() {
        super.onDisable()
        detectedHoles.clear()
        detectedTunnels.clear()
        detectedStairs.clear()
    }

    override fun reset() {
        detectedHoles.clear()
        detectedTunnels.clear()
        detectedStairs.clear()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (++scanTick < 8) return@safeRun
            scanTick = 0

            val player = mc.player ?: return@safeRun
            val level = mc.level ?: return@safeRun
            val playerPos = player.blockPosition()
            val r = scanRadius.toInt()
            val vr = verticalRadius.toInt()

            val newHoles = mutableListOf<Hole>()
            val newTunnels = mutableSetOf<BlockPos>()
            val newStairs = mutableSetOf<BlockPos>()

            val minX = playerPos.x - r
            val maxX = playerPos.x + r
            val minY = (playerPos.y - vr).coerceAtLeast(level.minY + 1)
            val maxY = (playerPos.y + vr).coerceAtMost(level.maxY - 2)
            val minZ = playerPos.z - r
            val maxZ = playerPos.z + r

            // 1. CPvP Holes
            if (cpvpHoles) {
                for (x in minX..maxX) {
                    for (z in minZ..maxZ) {
                        for (y in minY..maxY) {
                            val pos = BlockPos(x, y, z)
                            val holeType = checkHole(pos)
                            if (holeType != null) {
                                newHoles.add(Hole(pos, holeType))
                            }
                        }
                    }
                }
            }

            // 2. Tunnels (1x2 corridors)
            if (tunnels) {
                val minLen = minTunnelLength.toInt()

                // Scan along X axis
                for (y in minY..maxY) {
                    for (z in minZ..maxZ) {
                        var runStart = Int.MIN_VALUE
                        var currentLen = 0
                        for (x in minX..maxX) {
                            val pos = BlockPos(x, y, z)
                            if (isTunnelSliceX(pos)) {
                                if (currentLen == 0) runStart = x
                                currentLen++
                            } else {
                                if (currentLen >= minLen) {
                                    for (tx in runStart until (runStart + currentLen)) {
                                        newTunnels.add(BlockPos(tx, y, z))
                                    }
                                }
                                currentLen = 0
                            }
                        }
                        if (currentLen >= minLen) {
                            for (tx in runStart until (runStart + currentLen)) {
                                newTunnels.add(BlockPos(tx, y, z))
                            }
                        }
                    }
                }

                // Scan along Z axis
                for (y in minY..maxY) {
                    for (x in minX..maxX) {
                        var runStart = Int.MIN_VALUE
                        var currentLen = 0
                        for (z in minZ..maxZ) {
                            val pos = BlockPos(x, y, z)
                            if (isTunnelSliceZ(pos)) {
                                if (currentLen == 0) runStart = z
                                currentLen++
                            } else {
                                if (currentLen >= minLen) {
                                    for (tz in runStart until (runStart + currentLen)) {
                                        newTunnels.add(BlockPos(x, y, tz))
                                    }
                                }
                                currentLen = 0
                            }
                        }
                        if (currentLen >= minLen) {
                            for (tz in runStart until (runStart + currentLen)) {
                                newTunnels.add(BlockPos(x, y, tz))
                            }
                        }
                    }
                }
            }

            // 3. Staircases (Diagonal 1x2 step descents)
            if (stairs) {
                val directions = arrayOf(
                    intArrayOf(1, 0),
                    intArrayOf(-1, 0),
                    intArrayOf(0, 1),
                    intArrayOf(0, -1)
                )

                for (x in (minX + 3)..(maxX - 3)) {
                    for (z in (minZ + 3)..(maxZ - 3)) {
                        for (y in (minY + 3)..maxY) {
                            for (dir in directions) {
                                val dx = dir[0]
                                val dz = dir[1]
                                var isStairs = true
                                for (step in 0..2) {
                                    val stepPos = BlockPos(x + step * dx, y - step, z + step * dz)
                                    if (!isStairStep(stepPos)) {
                                        isStairs = false
                                        break
                                    }
                                }
                                if (isStairs) {
                                    for (step in 0..2) {
                                        newStairs.add(BlockPos(x + step * dx, y - step, z + step * dz))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            detectedHoles.clear()
            detectedHoles.addAll(newHoles)

            detectedTunnels.clear()
            detectedTunnels.addAll(newTunnels)

            detectedStairs.clear()
            detectedStairs.addAll(newStairs)
        }
    }

    private fun checkHole(pos: BlockPos): HoleType? {
        val level = mc.level ?: return null
        if (!level.getBlockState(pos).isAir || !level.getBlockState(pos.above()).isAir) return null

        val floor = level.getBlockState(pos.below())
        if (!isBlastResistant(floor)) return null

        val north = level.getBlockState(pos.north())
        val south = level.getBlockState(pos.south())
        val east = level.getBlockState(pos.east())
        val west = level.getBlockState(pos.west())

        if (!isBlastResistant(north) || !isBlastResistant(south) || !isBlastResistant(east) || !isBlastResistant(west)) {
            return null
        }

        val allBedrock = floor.`is`(Blocks.BEDROCK) &&
                north.`is`(Blocks.BEDROCK) &&
                south.`is`(Blocks.BEDROCK) &&
                east.`is`(Blocks.BEDROCK) &&
                west.`is`(Blocks.BEDROCK)

        return if (allBedrock) HoleType.BEDROCK else HoleType.OBSIDIAN
    }

    private fun isBlastResistant(state: BlockState): Boolean {
        val b = state.block
        return b === Blocks.BEDROCK || b === Blocks.OBSIDIAN || b === Blocks.CRYING_OBSIDIAN ||
                b === Blocks.RESPAWN_ANCHOR || b === Blocks.ENDER_CHEST || b === Blocks.NETHERITE_BLOCK ||
                b === Blocks.ANVIL || b === Blocks.CHIPPED_ANVIL || b === Blocks.DAMAGED_ANVIL
    }

    @Suppress("DEPRECATION")
    private fun isSolidWall(state: BlockState): Boolean {
        return !state.isAir && state.isSolid
    }

    private fun isTunnelSliceX(pos: BlockPos): Boolean {
        val level = mc.level ?: return false
        if (!level.getBlockState(pos).isAir) return false
        if (!level.getBlockState(pos.above()).isAir) return false
        if (!isSolidWall(level.getBlockState(pos.below()))) return false
        if (!isSolidWall(level.getBlockState(pos.above(2)))) return false
        return isSolidWall(level.getBlockState(pos.north())) && isSolidWall(level.getBlockState(pos.south()))
    }

    private fun isTunnelSliceZ(pos: BlockPos): Boolean {
        val level = mc.level ?: return false
        if (!level.getBlockState(pos).isAir) return false
        if (!level.getBlockState(pos.above()).isAir) return false
        if (!isSolidWall(level.getBlockState(pos.below()))) return false
        if (!isSolidWall(level.getBlockState(pos.above(2)))) return false
        return isSolidWall(level.getBlockState(pos.east())) && isSolidWall(level.getBlockState(pos.west()))
    }

    private fun isStairStep(pos: BlockPos): Boolean {
        val level = mc.level ?: return false
        if (!level.getBlockState(pos).isAir) return false
        if (!level.getBlockState(pos.above()).isAir) return false
        if (!isSolidWall(level.getBlockState(pos.below()))) return false
        return isSolidWall(level.getBlockState(pos.above(2)))
    }

    @Commando
    fun onRenderOverlay(event: OverlayRenderEvent) {
        safeRun {
            if (detectedHoles.isEmpty() && detectedTunnels.isEmpty() && detectedStairs.isEmpty()) return@safeRun

            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun
            val camPos = camera.position()
            val matrix = MatrixControl.matrix4fStack
            val fAlpha = (fillAlpha * 255).toInt().coerceIn(0, 255)
            val thick = thickness.toFloat()

            // 1. Render Holes
            if (cpvpHoles) {
                for (hole in detectedHoles) {
                    val pos = hole.pos
                    val color = if (hole.type == HoleType.BEDROCK) bedrockHoleColor else obsidianHoleColor
                    val minX = pos.x.toDouble()
                    val minY = pos.y.toDouble()
                    val minZ = pos.z.toDouble()
                    val maxX = minX + 1.0
                    val maxY = minY + 1.0
                    val maxZ = minZ + 1.0

                    if (Box3DUtil.project(cachedBox, minX, minY, minZ, maxX, maxY, maxZ)) {
                        Box3DUtil.drawBox(
                            matrix = matrix,
                            box = cachedBox,
                            minX = minX, minY = minY, minZ = minZ,
                            maxX = maxX, maxY = maxY, maxZ = maxZ,
                            camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                            color = color,
                            fill = fill,
                            fillAlpha = fAlpha,
                            shading = true,
                            outline = outline,
                            glow = glow,
                            thickness = thick,
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                    }
                }
            }

            // 2. Render Tunnels
            if (tunnels) {
                for (pos in detectedTunnels) {
                    val minX = pos.x.toDouble()
                    val minY = pos.y.toDouble()
                    val minZ = pos.z.toDouble()
                    val maxX = minX + 1.0
                    val maxY = minY + 2.0
                    val maxZ = minZ + 1.0

                    if (Box3DUtil.project(cachedBox, minX, minY, minZ, maxX, maxY, maxZ)) {
                        Box3DUtil.drawBox(
                            matrix = matrix,
                            box = cachedBox,
                            minX = minX, minY = minY, minZ = minZ,
                            maxX = maxX, maxY = maxY, maxZ = maxZ,
                            camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                            color = tunnelColor,
                            fill = fill,
                            fillAlpha = fAlpha,
                            shading = true,
                            outline = outline,
                            glow = glow,
                            thickness = thick,
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                    }
                }
            }

            // 3. Render Stairs
            if (stairs) {
                for (pos in detectedStairs) {
                    val minX = pos.x.toDouble()
                    val minY = pos.y.toDouble()
                    val minZ = pos.z.toDouble()
                    val maxX = minX + 1.0
                    val maxY = minY + 2.0
                    val maxZ = minZ + 1.0

                    if (Box3DUtil.project(cachedBox, minX, minY, minZ, maxX, maxY, maxZ)) {
                        Box3DUtil.drawBox(
                            matrix = matrix,
                            box = cachedBox,
                            minX = minX, minY = minY, minZ = minZ,
                            maxX = maxX, maxY = maxY, maxZ = maxZ,
                            camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                            color = stairsColor,
                            fill = fill,
                            fillAlpha = fAlpha,
                            shading = true,
                            outline = outline,
                            glow = glow,
                            thickness = thick,
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                    }
                }
            }
        }
    }
}
