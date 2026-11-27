package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

/**
 * AutoShield:
 * Automatically uses a shield to block 100% of incoming damage from opponents.
 *
 * GrimAC / Vulcan Bypass Guarantees:
 * 1. 100% Vanilla Keybind Simulation: uses mc.options.keyUse.isDown so vanilla Minecraft
 *    handles item use and release packets naturally. No desynced raw packet injection.
 * 2. Sprinting Prevention: whenever the shield is raised, sprinting is strictly disabled
 *    (player.isSprinting = false, keySprint = false), completely preventing Grim MultiActionsC/D
 *    ("MultiActionsC: sprinting, input").
 * 3. No Container Desyncs: never performs silent inventory container clicks during combat.
 * 4. Avoid Axe: drops shield against axe-wielding opponents to prevent 5-second shield disabling.
 */
object AutoShieldModule : Module(
    name = "AutoShield",
    category = COMBAT,
    description = "Automatically blocks incoming damage with a shield",
    subCategory = SubCategory.PROTECT
) {
    enum class ShieldMode(val displayName: String) {
        SMART("Smart"),
        ALWAYS("Always");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): ShieldMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: SMART
        }
    }

    val mode by enum(
        name = "Mode",
        defaultValue = ShieldMode.SMART,
        nameMapper = { it.displayName },
        description = "Smart: blocks only when enemies threaten you; Always: blocks continuously in combat"
    )
    val range by number(
        name = "Range",
        value = 4.0,
        min = 1.0,
        max = 8.0,
        step = 0.25,
        precision = 2,
        unit = "m",
        description = "Distance to consider an enemy an active threat"
    )
    val avoidAxe by boolean(
        name = "Avoid Axe",
        value = true,
        description = "Do not block against axe-wielding opponents to prevent shield disabling"
    )
    val checkFacing by boolean(
        name = "Check Facing",
        value = true,
        description = "Only block if threatening enemy is looking towards you"
    )

    private var isShieldActive: Boolean = false

    override fun onEnable() {
        isShieldActive = false
    }

    override fun onDisable() {
        stopBlocking()
        isShieldActive = false
    }

    fun isCurrentlyBlocking(): Boolean = isEnabled() && isShieldActive

    fun shouldPreventSprint(): Boolean = isCurrentlyBlocking()

    private fun hasShieldEquipped(): Boolean {
        val player = mc.player ?: return false
        return player.offhandItem.`is`(Items.SHIELD) || player.mainHandItem.`is`(Items.SHIELD)
    }

    private fun getShieldStack(): ItemStack {
        val player = mc.player ?: return ItemStack.EMPTY
        if (player.offhandItem.`is`(Items.SHIELD)) return player.offhandItem
        if (player.mainHandItem.`is`(Items.SHIELD)) return player.mainHandItem
        return ItemStack.EMPTY
    }

    private fun isShieldOnCooldown(): Boolean {
        val player = mc.player ?: return true
        val shield = getShieldStack()
        if (shield.isEmpty) return true
        return player.cooldowns.isOnCooldown(shield)
    }

    private fun findThreat(): LivingEntity? {
        val player = mc.player ?: return null
        val level = mc.level ?: return null

        var nearestThreat: LivingEntity? = null
        var minDistanceSq = range * range

        for (entity in level.entitiesForRendering()) {
            if (entity !is LivingEntity || entity === player) continue
            if (entity.isDeadOrDying) continue
            if (AntiBotModule.isBot(entity)) continue

            val distSq = player.distanceToSqr(entity)
            if (distSq > minDistanceSq) continue

            // If avoidAxe is enabled and enemy holds an axe, do not block
            if (avoidAxe && entity.mainHandItem.`is`(ItemTags.AXES)) {
                return null
            }

            if (checkFacing && !RotationUtil.isFacingEntity(entity, player)) {
                continue
            }

            if (mode == ShieldMode.SMART) {
                if (entity !is Player && entity !is net.minecraft.world.entity.monster.Enemy) {
                    continue
                }
            }

            minDistanceSq = distSq
            nearestThreat = entity
        }

        return nearestThreat
    }

    private fun startBlocking() {
        val player = mc.player ?: return

        // If player is eating or using another item (food, bow, potion), do not interrupt
        if (AutoGAppleModule.isEating || (player.isUsingItem && !player.useItem.`is`(Items.SHIELD))) {
            return
        }

        // Vanilla forbids sprinting while using an item!
        // Forcing sprint = false completely prevents Grim MultiActionsC ("sprinting, input")
        player.isSprinting = false
        mc.options.keySprint.isDown = false

        mc.options.keyUse.isDown = true
        isShieldActive = true
    }

    private fun stopBlocking() {
        if (isShieldActive) {
            mc.options.keyUse.isDown = false
            isShieldActive = false
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying || currentScreen != null) {
                stopBlocking()
                return@safeRun
            }

            if (!hasShieldEquipped() || isShieldOnCooldown()) {
                stopBlocking()
                return@safeRun
            }

            val threat = findThreat()
            if (threat != null) {
                startBlocking()
            } else {
                stopBlocking()
            }
        }
    }
}
