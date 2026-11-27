package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PlayerMoveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.HitAuraModule
import net.minecraft.world.entity.MoverType
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object ElytraMotionModule : Module(
    name = "ElytraMotion",
    category = MOVEMENT,
    description = "Freezes elytra movement when within range of HitAura target",
    subCategory = SubCategory.RAGE
) {
    val attackDistance by number(
        name = "Distance",
        value = 3.0,
        min = 0.1,
        max = 5.0,
        step = 0.1,
        precision = 1,
        unit = "m",
        description = "Distance to HitAura target at which elytra movement freezes"
    )

    val autoFire by boolean(
        name = "Auto Fire",
        value = false,
        description = "Auto Fire option"
    )

    var freeze: Boolean = false
        private set

    private var forcedForward: Boolean = false

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (!player.isFallFlying) {
                freeze = false
                releaseForwardKey()
                return@safeRun
            }

            if (check()) {
                mc.options.keyUp.isDown = false
                forcedForward = false
                freeze = true
            } else {
                mc.options.keyUp.isDown = true
                forcedForward = true
                freeze = false
            }
        }
    }

    @Commando
    fun onMove(event: PlayerMoveEvent) {
        if (!isEnabled() || event.moverType != MoverType.SELF) return
        if (freeze) {
            event.movement = Vec3.ZERO
            event.cancel()
        }
    }

    fun check(): Boolean = safeRun {
        shouldFreeze(
            playerPos = player.position(),
            targetPos = HitAuraModule.currentTarget?.position(),
            isFallFlying = player.isFallFlying,
            auraEnabled = HitAuraModule.isEnabled(),
            distance = attackDistance
        )
    } ?: false

    internal fun shouldFreeze(
        playerPos: Vec3,
        targetPos: Vec3?,
        isFallFlying: Boolean,
        auraEnabled: Boolean,
        distance: Double
    ): Boolean {
        if (!auraEnabled || !isFallFlying || targetPos == null) return false
        return playerPos.distanceToSqr(targetPos) < distance * distance
    }

    private fun releaseForwardKey() {
        if (forcedForward) {
            mc.options.keyUp.isDown = MoveUtil.isKeyPressed(mc.options.keyUp)
            forcedForward = false
        }
    }

    override fun onDisable() {
        reset()
    }

    override fun reset() {
        freeze = false
        releaseForwardKey()
    }
}
