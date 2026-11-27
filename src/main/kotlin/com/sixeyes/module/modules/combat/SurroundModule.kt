package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.floor

object SurroundModule : Module(
    name = "Surround",
    category = COMBAT,
    description = "Automatically surrounds feet with Obsidian to protect from crystals and anchors",
    subCategory = SubCategory.PROTECT
) {
    val blocksPerTick by number(
        name = "Blocks/Tick",
        value = 2.0,
        min = 1.0,
        max = 4.0,
        step = 1.0,
        precision = 0,
        description = "Maximum blocks to place per tick"
    )

    val delay by number(
        name = "Delay",
        value = 50.0,
        min = 0.0,
        max = 250.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Cooldown between block placements"
    )

    val autoDisable by boolean(
        name = "Auto Disable",
        value = true,
        description = "Disable surround when jumping or moving out of position"
    )

    val centerPlayer by boolean(
        name = "Center",
        value = true,
        description = "Align player to the center of the block on enable"
    )

    private val placeTimer = TimerUtil()
    private var startPos: BlockPos? = null

    override fun onEnable() {
        super.onEnable()
        placeTimer.reset()

        val p = mc.player ?: return
        startPos = BlockPos.containing(p.x, p.y, p.z)

        if (centerPlayer && p.onGround()) {
            val cx = floor(p.x) + 0.5
            val cz = floor(p.z) + 0.5
            p.setPos(cx, p.y, cz)
        }
    }

    override fun onDisable() {
        super.onDisable()
        startPos = null
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (currentScreen != null) return@safeRun
            if (player.isDeadOrDying) return@safeRun

            val currentPos = BlockPos.containing(player.x, player.y, player.z)

            // Auto-disable if player leaves original block
            if (autoDisable) {
                if (startPos != null && (currentPos.x != startPos!!.x || currentPos.z != startPos!!.z || player.y > startPos!!.y + 0.5)) {
                    toggle()
                    return@safeRun
                }
            }

            if (!placeTimer.hasElapsed(delay.toLong())) return@safeRun

            // Find obsidian in hotbar
            val obsidianSlot = findObsidianHotbarSlot()
            if (obsidianSlot == -1) return@safeRun

            val offsets = arrayOf(
                currentPos.north(),
                currentPos.east(),
                currentPos.south(),
                currentPos.west()
            )

            var placedCount = 0
            val oldSlot = player.inventory.selectedSlot

            for (targetPos in offsets) {
                if (placedCount >= blocksPerTick.toInt()) break

                val state = level.getBlockState(targetPos)
                if (!state.canBeReplaced()) continue

                // Check for block underneath to place against
                val downPos = targetPos.below()
                val downState = level.getBlockState(downPos)
                val (placeAgainstPos, placeFace) = if (!downState.canBeReplaced()) {
                    downPos to Direction.UP
                } else {
                    findNeighborToPlaceAgainst(targetPos) ?: continue
                }

                // Silent swap to obsidian
                InventoryUtil.swapToSlot(obsidianSlot)

                val hitVec = Vec3(
                    placeAgainstPos.x + 0.5 + placeFace.stepX * 0.5,
                    placeAgainstPos.y + 0.5 + placeFace.stepY * 0.5,
                    placeAgainstPos.z + 0.5 + placeFace.stepZ * 0.5
                )
                val hitResult = BlockHitResult(hitVec, placeFace, placeAgainstPos, false)

                val gameMode = mc.gameMode ?: break
                val result = gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hitResult)
                if (result.consumesAction()) {
                    player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                    placedCount++
                }
            }

            // Restore previous slot
            if (placedCount > 0) {
                InventoryUtil.swapToSlot(oldSlot)
                placeTimer.reset()
            }
        }
    }

    private fun findNeighborToPlaceAgainst(pos: BlockPos): Pair<BlockPos, Direction>? {
        val level = mc.level ?: return null
        for (dir in Direction.entries) {
            val neighbor = pos.relative(dir)
            val state = level.getBlockState(neighbor)
            if (!state.canBeReplaced()) {
                return neighbor to dir.opposite
            }
        }
        return null
    }

    private fun findObsidianHotbarSlot(): Int {
        val p = mc.player ?: return -1
        val items = p.inventory.nonEquipmentItems
        for (i in 0 until 9) {
            val item = items[i].item
            if (item == Items.OBSIDIAN || item == Items.CRYING_OBSIDIAN || item == Items.RESPAWN_ANCHOR) {
                return i
            }
        }
        return -1
    }
}
