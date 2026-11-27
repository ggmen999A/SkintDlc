package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import sweetie.evaware.flora.api.Commando

/**
 * AutoTool module: Automatically equips the optimal tool when mining blocks
 * or attacking entities, with durability protection and swap-back.
 */
object AutoToolModule : Module(
    name = "AutoTool",
    category = PLAYER,
    description = "Automatically equips the best tool for mined blocks and counters shields",
    subCategory = SubCategory.PLAYER_ACTION
) {
    val swapBack by boolean(
        name = "Swap Back",
        value = true,
        description = "Return to previous hotbar slot after mining or attacking"
    )

    val saveDurability by boolean(
        name = "Save Durability",
        value = true,
        description = "Do not use tools near breaking point"
    )

    val minDurability by number(
        name = "Min Uses",
        value = 3.0,
        min = 1.0,
        max = 10.0,
        step = 1.0,
        precision = 0,
        unit = "uses",
        description = "Minimum remaining durability before saving tool",
        isVisible = { saveDurability }
    )

    val switchOnAttack by boolean(
        name = "Switch On Attack",
        value = true,
        description = "Equip optimal weapon when attacking entities"
    )

    val preferAxeOnShield by boolean(
        name = "Axe On Shield",
        value = true,
        description = "Equip an axe if target is blocking with shield",
        isVisible = { switchOnAttack }
    )

    private var previousSlot = -1
    private var isInteracting = false

    override fun onEnable() {
        super.onEnable()
        previousSlot = -1
        isInteracting = false
    }

    override fun onDisable() {
        super.onDisable()
        restoreSlot()
        isInteracting = false
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying || currentScreen != null) {
                restoreSlot()
                return@safeRun
            }

            val gameMode = mc.gameMode ?: return@safeRun
            val isMining = gameMode.isDestroying && mc.hitResult is BlockHitResult
            val hit = mc.hitResult

            // 1. Handle Block Mining
            if (isMining) {
                val blockHit = hit as BlockHitResult
                val state = level.getBlockState(blockHit.blockPos)
                if (!state.isAir) {
                    val bestSlot = findBestToolSlot(state)
                    if (bestSlot != -1) {
                        if (previousSlot == -1) {
                            previousSlot = player.inventory.selectedSlot
                        }
                        if (player.inventory.selectedSlot != bestSlot) {
                            player.inventory.selectedSlot = bestSlot
                        }
                        isInteracting = true
                        return@safeRun
                    }
                }
            }

            // 2. Handle Entity Attack
            if (switchOnAttack && mc.options.keyAttack.isDown && hit is EntityHitResult) {
                val target = hit.entity
                if (target is LivingEntity) {
                    val bestWeapon = findBestWeaponSlot(target)
                    if (bestWeapon != -1) {
                        if (previousSlot == -1) {
                            previousSlot = player.inventory.selectedSlot
                        }
                        if (player.inventory.selectedSlot != bestWeapon) {
                            player.inventory.selectedSlot = bestWeapon
                        }
                        isInteracting = true
                        return@safeRun
                    }
                }
            }

            // 3. Restore slot when interaction ends
            if (isInteracting && !isMining && !mc.options.keyAttack.isDown) {
                restoreSlot()
                isInteracting = false
            }
        }
    }

    private fun findBestToolSlot(state: BlockState): Int {
        val player = mc.player ?: return -1
        val items = player.inventory.nonEquipmentItems

        var bestSlot = -1
        var bestSpeed = 1.0f

        for (i in 0 until 9) {
            val stack = items[i]
            if (stack.isEmpty) continue
            if (saveDurability && !isDurabilitySafe(stack)) continue

            val speed = calculateDestroySpeed(stack, state)
            if (speed > bestSpeed) {
                bestSpeed = speed
                bestSlot = i
            }
        }

        return bestSlot
    }

    private fun findBestWeaponSlot(target: LivingEntity): Int {
        val player = mc.player ?: return -1
        val items = player.inventory.nonEquipmentItems

        val wantsAxe = preferAxeOnShield && target.isBlocking

        var bestSlot = -1
        var bestTier = -1

        for (i in 0 until 9) {
            val stack = items[i]
            if (stack.isEmpty) continue
            if (saveDurability && !isDurabilitySafe(stack)) continue

            val isAxe = stack.`is`(ItemTags.AXES)
            val isSword = stack.`is`(ItemTags.SWORDS)

            if (wantsAxe && !isAxe) continue
            if (!wantsAxe && !isSword && !isAxe) continue

            val tier = getWeaponTier(stack)
            if (tier > bestTier) {
                bestTier = tier
                bestSlot = i
            }
        }

        return bestSlot
    }

    fun calculateDestroySpeed(stack: ItemStack, state: BlockState): Float {
        var speed = stack.getDestroySpeed(state)
        if (speed > 1.0f) {
            val enchantments = stack.enchantments
            for (holder in enchantments.keySet()) {
                val path = holder.unwrapKey().orElse(null)?.identifier()?.path?.lowercase() ?: ""
                if (path.contains("efficiency")) {
                    val lvl = enchantments.getLevel(holder)
                    if (lvl > 0) {
                        speed += (lvl * lvl + 1).toFloat()
                    }
                }
            }
        }
        return speed
    }

    fun isDurabilitySafe(stack: ItemStack): Boolean {
        if (!stack.isDamageableItem) return true
        val maxDmg = stack.maxDamage
        if (maxDmg <= 0) return true
        val remaining = maxDmg - stack.damageValue
        return remaining > minDurability
    }

    private fun getWeaponTier(stack: ItemStack): Int {
        return when {
            stack.`is`(Items.NETHERITE_SWORD) -> 12
            stack.`is`(Items.NETHERITE_AXE) -> 11
            stack.`is`(Items.DIAMOND_SWORD) -> 10
            stack.`is`(Items.DIAMOND_AXE) -> 9
            stack.`is`(Items.IRON_SWORD) -> 8
            stack.`is`(Items.IRON_AXE) -> 7
            stack.`is`(Items.STONE_SWORD) -> 6
            stack.`is`(Items.STONE_AXE) -> 5
            stack.`is`(Items.GOLDEN_SWORD) -> 4
            stack.`is`(Items.GOLDEN_AXE) -> 3
            stack.`is`(Items.WOODEN_SWORD) -> 2
            stack.`is`(Items.WOODEN_AXE) -> 1
            else -> 0
        }
    }

    private fun restoreSlot() {
        if (!inGame) {
            previousSlot = -1
            return
        }
        val player = mc.player ?: return
        if (swapBack && previousSlot in 0..8 && player.inventory.selectedSlot != previousSlot) {
            player.inventory.selectedSlot = previousSlot
        }
        previousSlot = -1
    }
}
