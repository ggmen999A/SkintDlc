package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object FlightModule : Module(
    name = "Flight",
    category = MOVEMENT,
    description = "Allows flying with configurable speed and modes",
    subCategory = SubCategory.RAGE
) {
    enum class FlightMode(val displayName: String) {
        VANILLA("Vanilla"),
        MOTION("Motion");

        override fun toString(): String = displayName
    }

    val mode by enum(
        name = "Mode",
        defaultValue = FlightMode.VANILLA,
        nameMapper = { it.displayName },
        description = "Flight mode"
    )

    val speed by number(
        name = "Speed",
        value = 1.0,
        min = 0.1,
        max = 10.0,
        step = 0.1,
        precision = 1,
        description = "Horizontal flight speed"
    )

    val verticalSpeed by number(
        name = "Vertical Speed",
        value = 1.0,
        min = 0.1,
        max = 10.0,
        step = 0.1,
        precision = 1,
        description = "Vertical flight speed"
    )

    val antiKick by boolean(
        name = "AntiKick",
        value = false,
        description = "Apply small downward motion periodically in Vanilla mode"
    )

    private var tickCounter = 0

    override fun onEnable() {
        tickCounter = 0
        safeRun {
            player.abilities.mayfly = true
            player.abilities.flying = true
            player.onUpdateAbilities()
        }
    }

    override fun onDisable() {
        safeRun {
            val creative = player.isCreative || player.isSpectator
            player.abilities.mayfly = creative
            player.abilities.flying = creative && player.abilities.flying
            if (!creative) {
                player.abilities.flying = false
            }
            player.onUpdateAbilities()
            if (mode == FlightMode.MOTION) {
                player.deltaMovement = Vec3(player.deltaMovement.x * 0.5, 0.0, player.deltaMovement.z * 0.5)
            }
        }
    }

    override fun reset() {
        onDisable()
        tickCounter = 0
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            when (mode) {
                FlightMode.VANILLA -> {
                    if (!player.abilities.mayfly) {
                        player.abilities.mayfly = true
                    }
                    player.abilities.flying = true
                    player.onUpdateAbilities()

                    if (antiKick) {
                        tickCounter++
                        if (tickCounter >= 20) {
                            tickCounter = 0
                            player.deltaMovement = Vec3(player.deltaMovement.x, -0.04, player.deltaMovement.z)
                        } else if (tickCounter == 1) {
                            player.deltaMovement = Vec3(player.deltaMovement.x, 0.04, player.deltaMovement.z)
                        }
                    }
                }

                FlightMode.MOTION -> {
                    player.abilities.flying = false
                    player.onUpdateAbilities()

                    var y = 0.0
                    if (mc.options.keyJump.isDown) y += verticalSpeed
                    if (mc.options.keyShift.isDown) y -= verticalSpeed

                    if (MoveUtil.isMoving()) {
                        MoveUtil.setSpeed(speed)
                        player.deltaMovement = Vec3(player.deltaMovement.x, y, player.deltaMovement.z)
                    } else {
                        player.deltaMovement = Vec3(0.0, y, 0.0)
                    }
                    player.fallDistance = 0.0
                }
            }
        }
    }
}
