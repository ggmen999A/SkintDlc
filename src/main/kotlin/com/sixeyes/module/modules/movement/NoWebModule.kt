package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object NoWebModule : Module(
    name = "NoWeb",
    category = MOVEMENT,
    description = "Removes or customizes cobweb slowdown for crystal PvP and bed fights",
    subCategory = SubCategory.BASIC
) {
    enum class WebMode(val displayName: String) {
        CANCEL("Cancel"),
        FAST("Fast"),
        GRIM("Grim")
    }

    val mode by enum(
        name = "Mode",
        defaultValue = WebMode.CANCEL,
        nameMapper = { it.displayName },
        description = "Bypass method: Cancel completely, Fast custom speed, or Grim timer bypass"
    )

    val verticalSpeed by number(
        name = "Vertical Speed",
        value = 0.85,
        min = 0.1,
        max = 1.5,
        step = 0.05,
        precision = 2,
        description = "Vertical movement speed inside web",
        isVisible = { mode == WebMode.FAST }
    )

    val horizontalSpeed by number(
        name = "Horizontal Speed",
        value = 0.28,
        min = 0.05,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "Horizontal speed inside web",
        isVisible = { mode == WebMode.FAST }
    )

    fun shouldCancelStuck(state: BlockState): Boolean {
        if (!isEnabled()) return false
        if (!state.`is`(Blocks.COBWEB)) return false
        return mode == WebMode.CANCEL
    }

    fun isInWeb(): Boolean {
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        val bb = player.boundingBox
        val minX = BlockPos.containing(bb.minX, bb.minY, bb.minZ)
        val maxX = BlockPos.containing(bb.maxX, bb.maxY, bb.maxZ)
        for (x in minX.x..maxX.x) {
            for (y in minX.y..maxX.y) {
                for (z in minX.z..maxX.z) {
                    val pos = BlockPos(x, y, z)
                    if (level.getBlockState(pos).`is`(Blocks.COBWEB)) {
                        return true
                    }
                }
            }
        }
        return false
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return
        safeRun {
            if (!isInWeb()) return@safeRun

            when (mode) {
                WebMode.CANCEL -> {
                    // Handled in MixinEntity.makeStuckInBlock
                }
                WebMode.FAST -> {
                    val currentVel = player.deltaMovement
                    var yMotion = currentVel.y

                    if (mc.options.keyJump.isDown) {
                        yMotion = verticalSpeed
                    } else if (mc.options.keyShift.isDown) {
                        yMotion = -verticalSpeed
                    }

                    player.deltaMovement = Vec3(currentVel.x, yMotion, currentVel.z)
                    MoveUtil.setSpeed(horizontalSpeed)
                }
                WebMode.GRIM -> {
                    if (mc.options.keyJump.isDown && player.onGround()) {
                        player.deltaMovement = Vec3(player.deltaMovement.x, 0.42, player.deltaMovement.z)
                    }
                    MoveUtil.setSpeed(0.18)
                }
            }
        }
    }
}
