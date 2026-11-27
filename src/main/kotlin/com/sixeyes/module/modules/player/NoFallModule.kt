package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.mixin.ServerboundMovePlayerPacketAccessor
import com.sixeyes.module.Module
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

/**
 * NoFall module: Prevents taking fall damage when falling from heights.
 * Includes multiple modes suited for vanilla servers without anticheat,
 * packet spoofing, collision prediction, and Grim bypass.
 */
object NoFallModule : Module(
    name = "NoFall",
    category = PLAYER,
    description = "Prevents taking fall damage from any height",
    subCategory = SubCategory.PLAYER_ACTION
) {
    enum class NoFallMode(val displayName: String) {
        PACKET("Packet"),
        SPOOF("Spoof"),
        PREDICT("Predict"),
        GRIM("Grim");

        override fun toString(): String = displayName
    }

    val mode by enum(
        name = "Mode",
        defaultValue = NoFallMode.PACKET,
        nameMapper = { it.displayName },
        description = "NoFall mode (Packet is recommended for servers without AC)"
    )

    val fallDistance by number(
        name = "Fall Distance",
        value = 2.5,
        min = 1.5,
        max = 6.0,
        step = 0.5,
        precision = 1,
        unit = "blocks",
        description = "Distance threshold to reset fall damage"
    )

    val predictDistance by number(
        name = "Catch Distance",
        value = 2.0,
        min = 0.5,
        max = 4.0,
        step = 0.5,
        precision = 1,
        unit = "blocks",
        description = "Distance above ground to catch fall in Predict mode",
        isVisible = { mode == NoFallMode.PREDICT }
    )

    val resetClient by boolean(
        name = "Reset Client",
        value = true,
        description = "Reset client fall distance locally to avoid visual camera impact shake"
    )

    val ignoreMace by boolean(
        name = "Ignore Mace",
        value = false,
        description = "Disable NoFall while holding a Mace to allow smash attacks"
    )

    val disableInLiquid by boolean(
        name = "Disable In Liquid",
        value = true,
        description = "Disable NoFall while submerged in water or lava"
    )

    val disableOnElytra by boolean(
        name = "Disable On Elytra",
        value = true,
        description = "Disable NoFall while gliding with Elytra"
    )

    private var lastFallY: Double = Double.NaN

    override fun onDisable() {
        super.onDisable()
        reset()
    }

    override fun reset() {
        lastFallY = Double.NaN
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (!shouldCancelFall(player)) {
                lastFallY = Double.NaN
                return@safeRun
            }

            if (player.onGround()) {
                lastFallY = Double.NaN
                return@safeRun
            }

            if (player.deltaMovement.y >= 0.0) {
                lastFallY = player.y
                return@safeRun
            }

            if (lastFallY.isNaN() || player.y > lastFallY) {
                lastFallY = player.y
            }

            val currentDisplacement = lastFallY - player.y
            val currentFallDist = maxOf(player.fallDistance, currentDisplacement)

            when (mode) {
                NoFallMode.PACKET -> {
                    if (currentFallDist >= fallDistance) {
                        player.connection.send(
                            ServerboundMovePlayerPacket.StatusOnly(true, player.horizontalCollision)
                        )
                        lastFallY = player.y
                        if (resetClient) {
                            player.fallDistance = 0.0
                        }
                    }
                }

                NoFallMode.PREDICT -> {
                    if (currentFallDist >= 2.0) {
                        val distanceToGround = MoveUtil.getDistanceToGround()
                        val velocityY = -player.deltaMovement.y
                        if (distanceToGround <= maxOf(predictDistance.toFloat(), (velocityY * 1.5).toFloat())) {
                            player.connection.send(
                                ServerboundMovePlayerPacket.StatusOnly(true, player.horizontalCollision)
                            )
                            lastFallY = player.y
                            if (resetClient) {
                                player.fallDistance = 0.0
                            }
                        }
                    }
                }

                NoFallMode.GRIM -> {
                    if (currentFallDist >= fallDistance) {
                        player.connection.send(
                            ServerboundMovePlayerPacket.PosRot(
                                player.x,
                                player.y + 1.0e-9,
                                player.z,
                                player.yRot,
                                player.xRot,
                                false,
                                player.horizontalCollision
                            )
                        )
                        lastFallY = player.y
                        if (resetClient) {
                            player.fallDistance = 0.0
                        }
                    }
                }

                NoFallMode.SPOOF -> {
                    // Handled in onPacketSend
                }
            }
        }
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (mode != NoFallMode.SPOOF) return

        safeRun {
            if (!shouldCancelFall(player)) return@safeRun

            val packet = event.packet
            if (packet is ServerboundMovePlayerPacket) {
                if (!player.onGround() && player.deltaMovement.y < 0.0 && player.fallDistance > 1.5) {
                    (packet as ServerboundMovePlayerPacketAccessor).setGround(true)
                    if (resetClient) {
                        player.fallDistance = 0.0
                    }
                }
            }
        }
    }

    private fun shouldCancelFall(player: LocalPlayer): Boolean {
        if (player.isDeadOrDying || player.isSpectator || player.isCreative) return false
        if (player.abilities.flying || (disableOnElytra && player.isFallFlying)) return false
        if (player.isPassenger) return false
        if (disableInLiquid && (player.isInWater || player.isInLava)) return false
        if (player.onClimbable()) return false
        if (MoveUtil.isInWeb()) return false
        if (ignoreMace && isHoldingMace(player)) return false
        return true
    }

    private fun isHoldingMace(player: LocalPlayer): Boolean {
        val main = player.mainHandItem
        val off = player.offhandItem
        return (!main.isEmpty && main.`is`(Items.MACE)) || (!off.isEmpty && off.`is`(Items.MACE))
    }
}
