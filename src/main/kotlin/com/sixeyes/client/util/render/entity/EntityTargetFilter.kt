package com.sixeyes.client.util.render.entity

import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.module.modules.combat.AntiBotModule
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ambient.AmbientCreature
import net.minecraft.world.entity.animal.Animal
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

object EntityTargetFilter {

    fun isValidTarget(
        entity: Entity,
        targets: Set<String>,
        maxDistance: Double,
        allowSelf: Boolean = false
    ): Boolean {
        if (!inGame) return false
        if (entity !is LivingEntity) return false
        if (!entity.isAlive || entity.isRemoved || entity.health <= 0f) return false
        val localPlayer = mc.player ?: return false

        if (entity === localPlayer) {
            if (!allowSelf) return false
            if (mc.options.cameraType.isFirstPerson) return false
            return true
        }

        // Check if entity is flagged as a bot
        if (AntiBotModule.shouldHideFromTags(entity)) return false

        // Check invisibles
        if (entity.isInvisible && !targets.contains("Invisibles")) return false

        // Distance check
        val distSq = localPlayer.distanceToSqr(entity)
        if (distSq > maxDistance * maxDistance) return false

        // Target type match
        return when (entity) {
            is Player -> targets.contains("Players")
            is Enemy -> targets.contains("Mobs")
            is Animal, is AmbientCreature -> targets.contains("Animals")
            is Mob -> targets.contains("Mobs")
            else -> false
        }
    }

    /**
     * Checks if the entity is occluded by blocks (behind a wall) from the player's eye perspective.
     */
    fun isOccluded(entity: LivingEntity): Boolean {
        val level = mc.level ?: return false
        val localPlayer = mc.player ?: return false
        val start = localPlayer.eyePosition
        val end = entity.eyePosition

        val clipContext = ClipContext(
            start,
            end,
            ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE,
            localPlayer
        )
        val hit = level.clip(clipContext)
        return hit.type == HitResult.Type.BLOCK
    }
}
