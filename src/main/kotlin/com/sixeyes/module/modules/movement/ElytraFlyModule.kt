package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.cos
import kotlin.math.sin

/**
 * ElytraFlyModule:
 * Multi-mode flight system for elytra: Boost, Glide, and AutoFirework.
 * Sourced & optimized from Catlean ElytraFlyStrategy & YouGame meta.
 */
object ElytraFlyModule : Module(
    name = "ElytraFly",
    category = MOVEMENT,
    description = "Advanced flight engine for Elytra: Boost, Glide and Auto-Firework",
    subCategory = SubCategory.RAGE
) {
    enum class FlightMode(val displayName: String) {
        BOOST("Boost"),
        GLIDE("Glide"),
        CONTROL("Control");

        override fun toString(): String = displayName
    }

    val mode by enum(
        name = "Mode",
        defaultValue = FlightMode.BOOST,
        description = "Flight calculation strategy"
    )

    val speed by number(
        name = "Speed",
        value = 1.6,
        min = 0.5,
        max = 3.5,
        step = 0.1,
        precision = 1,
        unit = "m/s",
        description = "Flight horizontal acceleration"
    )

    val autoDeploy by boolean(
        name = "Auto Deploy",
        value = true,
        description = "Automatically activate elytra when jumping/falling"
    )

    val autoFirework by boolean(
        name = "Auto Firework",
        value = false,
        description = "Automatically fire rockets when speed drops"
    )

    val minRocketSpeed by number(
        name = "Min Speed",
        value = 0.75,
        min = 0.2,
        max = 2.0,
        step = 0.05,
        precision = 2,
        unit = "m/s",
        description = "Threshold below which rockets are triggered",
        isVisible = { autoFirework }
    )

    private var lastRocketTime = 0L

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return

        safeRun {
            // Auto deploy check
            if (!player.isFallFlying) {
                if (autoDeploy && !player.onGround() && player.fallDistance > 0.4f) {
                    player.connection.send(
                        ServerboundPlayerCommandPacket(
                            player,
                            ServerboundPlayerCommandPacket.Action.START_FALL_FLYING
                        )
                    )
                }
                return@safeRun
            }

            val currentVelocity = player.deltaMovement
            val horizontalSpeed = Math.hypot(currentVelocity.x, currentVelocity.z)

            // Auto firework check
            if (autoFirework) {
                val now = System.currentTimeMillis()
                if (horizontalSpeed < minRocketSpeed && (now - lastRocketTime > 1500L)) {
                    val rocketSlot = InventoryUtil.findItem(Items.FIREWORK_ROCKET, inHotbar = true)
                    if (rocketSlot != -1) {
                        val oldSlot = player.inventory.selectedSlot
                        player.inventory.selectedSlot = rocketSlot
                        try {
                            player.connection.send(
                                ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0, player.yRot, player.xRot)
                            )
                            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                            lastRocketTime = now
                        } finally {
                            player.inventory.selectedSlot = oldSlot
                        }
                    }
                }
            }

            when (mode) {
                FlightMode.GLIDE -> {
                    // Counteract downward gravity if not sneaking
                    if (!mc.options.keyShift.isDown) {
                        player.deltaMovement = Vec3(currentVelocity.x, -0.005, currentVelocity.z)
                    }
                }

                FlightMode.BOOST -> {
                    if (MoveUtil.isMoving()) {
                        val yawRad = Math.toRadians(player.yRot.toDouble())
                        val forward = if (mc.options.keyUp.isDown) 1.0 else if (mc.options.keyDown.isDown) -1.0 else 0.0
                        val strafe = if (mc.options.keyLeft.isDown) 1.0 else if (mc.options.keyRight.isDown) -1.0 else 0.0

                        val angle = yawRad - Math.atan2(strafe, forward)
                        val spd = speed
                        val moveX = -sin(angle) * spd
                        val moveZ = cos(angle) * spd

                        val vertY = if (mc.options.keyJump.isDown) 0.5 else if (mc.options.keyShift.isDown) -0.5 else -0.01
                        player.deltaMovement = Vec3(moveX, vertY, moveZ)
                    }
                }

                FlightMode.CONTROL -> {
                    val look = player.lookAngle
                    val spd = speed
                    if (MoveUtil.isMoving()) {
                        player.deltaMovement = Vec3(look.x * spd, look.y * spd, look.z * spd)
                    } else {
                        player.deltaMovement = Vec3(0.0, -0.005, 0.0)
                    }
                }
            }
        }
    }
}
