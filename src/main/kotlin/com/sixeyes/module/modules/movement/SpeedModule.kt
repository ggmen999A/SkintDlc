package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object SpeedModule : Module(
    name = "Speed",
    category = MOVEMENT,
    description = "Increases movement speed with selectable modes",
    subCategory = SubCategory.RAGE
) {
    enum class SpeedMode(val displayName: String) {
        VANILLA("Vanilla"),
        STRAFE("Strafe");

        override fun toString(): String = displayName
    }

    val mode by enum(
        name = "Mode",
        defaultValue = SpeedMode.VANILLA,
        nameMapper = { it.displayName },
        description = "Speed mode"
    )

    val speed by number(
        name = "Speed",
        value = 0.35,
        min = 0.1,
        max = 2.0,
        step = 0.01,
        precision = 2,
        description = "Horizontal movement speed"
    )

    val yMotion by number(
        name = "Y Motion",
        value = 0.0,
        min = -0.5,
        max = 0.5,
        step = 0.01,
        precision = 2,
        description = "Optional vertical motion adjustment in Strafe mode",
        isVisible = { mode == SpeedMode.STRAFE }
    )

    val onGroundOnly by boolean(
        name = "On Ground Only",
        value = false,
        description = "Apply speed only while on ground"
    )

    override fun onDisable() {
        safeRun {
            if (MoveUtil.isMoving()) {
                val motion = player.deltaMovement
                player.deltaMovement = Vec3(motion.x * 0.6, motion.y, motion.z * 0.6)
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (!MoveUtil.isMoving()) return@safeRun
            if (onGroundOnly && !player.onGround()) return@safeRun
            if (player.isInWater || player.isInLava) return@safeRun

            when (mode) {
                SpeedMode.VANILLA -> {
                    MoveUtil.setSpeed(speed)
                }
                SpeedMode.STRAFE -> {
                    val motion = MoveUtil.forward(speed)
                    val y = if (player.onGround()) player.deltaMovement.y else player.deltaMovement.y + yMotion
                    player.deltaMovement = Vec3(motion[0], y, motion[1])
                }
            }
        }
    }
}
