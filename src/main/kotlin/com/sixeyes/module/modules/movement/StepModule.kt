package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

/**
 * Step module: Allows smooth stepping up full blocks without jumping.
 * Uses 1.21's native STEP_HEIGHT attribute for 100% collision accuracy,
 * with reverse step for fast ledge drops.
 */
object StepModule : Module(
    name = "Step",
    category = MOVEMENT,
    description = "Step up blocks seamlessly without jumping",
    subCategory = SubCategory.BASIC
) {
    val stepHeight by number(
        name = "Height",
        value = 1.0,
        min = 1.0,
        max = 2.5,
        step = 0.5,
        precision = 1,
        unit = "blocks",
        description = "Maximum step height"
    )

    val reverseStep by boolean(
        name = "Reverse Step",
        value = false,
        description = "Pulls player down rapidly when stepping off 1-block ledges"
    )

    val disableInLiquid by boolean(
        name = "Disable In Liquid",
        value = true,
        description = "Disable step when submerged in water or lava"
    )

    val disableOnSneak by boolean(
        name = "Disable On Sneak",
        value = true,
        description = "Disable step when crouching"
    )

    override fun onDisable() {
        super.onDisable()
        resetStepHeight()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying || player.isFallFlying) {
                resetStepHeight()
                return@safeRun
            }

            if (disableInLiquid && (player.isInWater || player.isInLava)) {
                resetStepHeight()
                return@safeRun
            }

            if (disableOnSneak && (player.isShiftKeyDown || player.isCrouching)) {
                resetStepHeight()
                return@safeRun
            }

            // Set native 1.21 step height attribute
            val stepAttr = player.getAttribute(Attributes.STEP_HEIGHT)
            if (stepAttr != null && stepAttr.baseValue != stepHeight) {
                stepAttr.baseValue = stepHeight
            }

            // Reverse Step: fast drop off small ledges
            if (reverseStep && !mc.options.keyJump.isDown && !player.isPassenger) {
                if (player.onGround() && player.fallDistance <= 0.05f) {
                    val box = player.boundingBox
                    val groundCheck = box.move(0.0, -1.1, 0.0)
                    val currentLevel = mc.level ?: return@safeRun

                    if (currentLevel.noCollision(player, groundCheck)) {
                        player.deltaMovement = Vec3(player.deltaMovement.x, -1.0, player.deltaMovement.z)
                    }
                }
            }
        }
    }

    fun resetStepHeight() {
        if (!inGame) return
        val player = mc.player ?: return
        val stepAttr = player.getAttribute(Attributes.STEP_HEIGHT) ?: return
        if (stepAttr.baseValue != 0.6) {
            stepAttr.baseValue = 0.6
        }
    }
}
