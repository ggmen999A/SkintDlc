package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.event.events.PlayerMoveEvent
import com.sixeyes.module.Module
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

/**
 * SafeWalk module: Prevents player from walking off block edges.
 * Useful for bridging, scaffolding, and avoiding void/lava falls.
 */
object SafeWalkModule : Module(
    name = "SafeWalk",
    category = MOVEMENT,
    description = "Prevents walking off block edges and falling into void or traps",
    subCategory = SubCategory.BASIC
) {
    val onlyOnGround by boolean(
        name = "Only On Ground",
        value = true,
        description = "Only active when standing on solid ground"
    )

    val onlyWithBlocks by boolean(
        name = "Only With Blocks",
        value = false,
        description = "Only active when holding a placeable block in hand"
    )

    val fallCheckHeight by number(
        name = "Edge Height",
        value = 1.0,
        min = 0.5,
        max = 3.0,
        step = 0.5,
        precision = 1,
        unit = "blocks",
        description = "Depth to check for solid ground below edge"
    )

    val pitchTrigger by boolean(
        name = "Pitch Trigger",
        value = false,
        description = "Only activate when looking downwards (bridging mode)"
    )

    val minPitch by number(
        name = "Min Pitch",
        value = 60.0,
        min = 45.0,
        max = 90.0,
        step = 5.0,
        precision = 0,
        unit = "°",
        description = "Minimum downward pitch to activate",
        isVisible = { pitchTrigger }
    )

    @Commando
    fun onMove(event: PlayerMoveEvent) {
        safeRun {
            if (onlyOnGround && !player.onGround()) return@safeRun
            if (player.isShiftKeyDown || player.isCrouching) return@safeRun
            if (player.isFallFlying || player.isPassenger) return@safeRun
            if (pitchTrigger && player.xRot < minPitch) return@safeRun
            if (onlyWithBlocks && !isHoldingBlock(player)) return@safeRun

            var x = event.movement.x
            var z = event.movement.z
            val y = event.movement.y

            val box = player.boundingBox
            val step = 0.05
            val level = mc.level ?: return@safeRun

            // Check X motion
            while (x != 0.0) {
                val testBox = box.move(x, -fallCheckHeight, 0.0)
                if (!level.noCollision(player, testBox)) {
                    break
                }
                if (x < step && x >= -step) {
                    x = 0.0
                    break
                }
                if (x > 0.0) x -= step else x += step
            }

            // Check Z motion
            while (z != 0.0) {
                val testBox = box.move(0.0, -fallCheckHeight, z)
                if (!level.noCollision(player, testBox)) {
                    break
                }
                if (z < step && z >= -step) {
                    z = 0.0
                    break
                }
                if (z > 0.0) z -= step else z += step
            }

            // Check diagonal motion
            while (x != 0.0 && z != 0.0) {
                val testBox = box.move(x, -fallCheckHeight, z)
                if (!level.noCollision(player, testBox)) {
                    break
                }
                if (x < step && x >= -step) x = 0.0 else if (x > 0.0) x -= step else x += step
                if (z < step && z >= -step) z = 0.0 else if (z > 0.0) z -= step else z += step
            }

            event.movement = Vec3(x, y, z)
        }
    }

    private fun isHoldingBlock(player: Player): Boolean {
        val mainHand = player.mainHandItem
        if (!mainHand.isEmpty && mainHand.item is BlockItem) return true
        val offHand = player.offhandItem
        return !offHand.isEmpty && offHand.item is BlockItem
    }
}
