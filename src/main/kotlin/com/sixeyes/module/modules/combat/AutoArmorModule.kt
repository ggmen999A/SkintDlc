package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

/**
 * AutoArmor module: Automatically equips and upgrades the best available armor.
 * Evaluates armor tier, protection/blast enchantments, durability, and filters Curse of Binding.
 */
object AutoArmorModule : Module(
    name = "AutoArmor",
    category = COMBAT,
    description = "Automatically equips and upgrades the best armor in your inventory",
    subCategory = SubCategory.PROTECT
) {
    val delay by number(
        name = "Delay",
        value = 100.0,
        min = 0.0,
        max = 500.0,
        step = 10.0,
        precision = 0,
        unit = "ms",
        description = "Delay between armor equip actions"
    )

    val onlyInInv by boolean(
        name = "Only In Inventory",
        value = false,
        description = "Only equip armor when player inventory screen is open"
    )

    val noMove by boolean(
        name = "No Move",
        value = false,
        description = "Briefly pause player movement while swapping armor pieces"
    )

    val preferElytra by boolean(
        name = "Prefer Elytra",
        value = false,
        description = "Do not replace equipped Elytra with chestplates"
    )

    val elytraPriority by boolean(
        name = "Elytra Flight Protect",
        value = true,
        description = "Never swap chestplate while fall-flying with Elytra"
    )

    val saveLowDurability by boolean(
        name = "Save Low Durability",
        value = true,
        description = "Do not equip or retain armor near breaking point"
    )

    val minDurability by number(
        name = "Min Durability",
        value = 5.0,
        min = 1.0,
        max = 20.0,
        step = 1.0,
        precision = 0,
        unit = "%",
        description = "Minimum durability percentage to equip armor",
        isVisible = { saveLowDurability }
    )

    val blastPriority by boolean(
        name = "Blast Priority",
        value = false,
        description = "Prioritize Blast Protection over generic Protection (useful in Crystal PvP)"
    )

    private val equipTimer = TimerUtil()

    val ARMOR_SLOTS = listOf(
        EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,
        EquipmentSlot.LEGS,
        EquipmentSlot.FEET
    )

    override fun onEnable() {
        super.onEnable()
        equipTimer.reset()
    }

    override fun onDisable() {
        super.onDisable()
        if (noMove) {
            MoveUtil.updateMovementKeys()
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying) return@safeRun
            if (onlyInInv && currentScreen !is InventoryScreen) return@safeRun
            if (currentScreen != null && currentScreen !is InventoryScreen) return@safeRun
            if (!equipTimer.hasElapsed(delay.toLong())) return@safeRun

            val menu = player.inventoryMenu
            val slotsList = menu.slots

            // Check each armor slot
            for (slot in ARMOR_SLOTS) {
                // If player is flying with elytra and elytra protection is enabled, leave chestplate alone
                if (slot == EquipmentSlot.CHEST && elytraPriority && player.isFallFlying) continue

                val currentStack = player.getItemBySlot(slot)
                if (slot == EquipmentSlot.CHEST && preferElytra && currentStack.`is`(Items.ELYTRA)) {
                    continue
                }

                val currentScore = calculateScore(currentStack, blastPriority, saveLowDurability, minDurability)

                var bestScore = currentScore
                var bestSlotIndex = -1

                // Search main inventory (9..35) and hotbar (36..44)
                for (invSlot in InventoryMenu.INV_SLOT_START until InventoryMenu.USE_ROW_SLOT_END) {
                    if (invSlot >= slotsList.size) break
                    val invStack = slotsList[invSlot].item
                    if (invStack.isEmpty) continue

                    val itemSlot = getEquipmentSlot(invStack) ?: continue
                    if (itemSlot != slot) continue

                    val score = calculateScore(invStack, blastPriority, saveLowDurability, minDurability)
                    if (score > bestScore) {
                        bestScore = score
                        bestSlotIndex = invSlot
                    }
                }

                if (bestSlotIndex != -1 && bestScore > currentScore) {
                    val armorMenuSlot = getArmorMenuSlot(slot)
                    val gameMode = mc.gameMode ?: return@safeRun

                    if (noMove) {
                        MoveUtil.resetMovementKeys()
                    }

                    if (currentStack.isEmpty) {
                        // Directly equip via quick move
                        gameMode.handleContainerInput(0, bestSlotIndex, 0, ContainerInput.QUICK_MOVE, player)
                    } else {
                        // Slot is occupied: check if inventory has space to unequip first
                        val hasSpace = (InventoryMenu.INV_SLOT_START until InventoryMenu.USE_ROW_SLOT_END)
                            .any { slotsList[it].item.isEmpty }

                        if (hasSpace) {
                            // Shift-click old armor piece to inventory
                            gameMode.handleContainerInput(0, armorMenuSlot, 0, ContainerInput.QUICK_MOVE, player)
                        } else {
                            // Inventory full: perform cursor swap
                            gameMode.handleContainerInput(0, bestSlotIndex, 0, ContainerInput.PICKUP, player)
                            gameMode.handleContainerInput(0, armorMenuSlot, 0, ContainerInput.PICKUP, player)
                            gameMode.handleContainerInput(0, bestSlotIndex, 0, ContainerInput.PICKUP, player)
                        }
                    }

                    equipTimer.reset()
                    if (noMove) {
                        MoveUtil.updateMovementKeys()
                    }
                    return@safeRun
                }
            }
        }
    }

    fun getArmorMenuSlot(slot: EquipmentSlot): Int = when (slot) {
        EquipmentSlot.HEAD -> InventoryMenu.ARMOR_SLOT_START
        EquipmentSlot.CHEST -> InventoryMenu.ARMOR_SLOT_START + 1
        EquipmentSlot.LEGS -> InventoryMenu.ARMOR_SLOT_START + 2
        EquipmentSlot.FEET -> InventoryMenu.ARMOR_SLOT_START + 3
        else -> -1
    }

    fun getEquipmentSlot(stack: ItemStack): EquipmentSlot? {
        if (stack.isEmpty) return null
        val equippable = stack.get(DataComponents.EQUIPPABLE)
        if (equippable != null) {
            val slot = equippable.slot()
            if (slot in ARMOR_SLOTS) return slot
        }

        val id = stack.item.descriptionId.lowercase()
        return when {
            id.contains("helmet") || id.contains("turtle") -> EquipmentSlot.HEAD
            id.contains("chestplate") || id.contains("elytra") -> EquipmentSlot.CHEST
            id.contains("leggings") -> EquipmentSlot.LEGS
            id.contains("boots") -> EquipmentSlot.FEET
            else -> null
        }
    }

    fun calculateScore(
        stack: ItemStack,
        blastPriority: Boolean,
        saveLowDurability: Boolean,
        minDurabilityPercent: Double
    ): Double {
        if (stack.isEmpty) return -1.0
        if (hasBindingCurse(stack)) return -1.0
        if (saveLowDurability && isDurabilityTooLow(stack, minDurabilityPercent)) return -1.0

        val matScore = getMaterialScore(stack)
        val enchScore = getEnchantmentScore(stack, blastPriority)
        return matScore.toDouble() + enchScore.toDouble()
    }

    fun getMaterialScore(stack: ItemStack): Int {
        val id = stack.item.descriptionId.lowercase()
        return when {
            id.contains("netherite") -> 100
            id.contains("diamond") -> 80
            id.contains("iron") -> 50
            id.contains("chainmail") -> 40
            id.contains("golden") || id.contains("gold") -> 30
            id.contains("turtle") -> 45
            id.contains("leather") -> 20
            id.contains("elytra") -> if (preferElytra) 9999 else 15
            else -> 10
        }
    }

    fun getEnchantmentScore(stack: ItemStack, blastPriority: Boolean): Int {
        var score = 0
        val enchantments = stack.enchantments
        for (holder in enchantments.keySet()) {
            val key = holder.unwrapKey().orElse(null)?.identifier()?.path?.lowercase() ?: ""
            val lvl = enchantments.getLevel(holder)
            when {
                key.contains("blast_protection") -> score += if (blastPriority) lvl * 18 else lvl * 8
                key.contains("protection") -> score += if (blastPriority) lvl * 8 else lvl * 15
                key.contains("fire_protection") -> score += lvl * 6
                key.contains("projectile_protection") -> score += lvl * 5
                key.contains("unbreaking") -> score += lvl * 4
                key.contains("mending") -> score += 6
                key.contains("thorns") -> score += lvl * 2
                key.contains("feather_falling") -> score += lvl * 8
                key.contains("depth_strider") -> score += lvl * 6
                key.contains("respiration") -> score += lvl * 6
                key.contains("aqua_affinity") -> score += 5
            }
        }
        return score
    }

    fun hasBindingCurse(stack: ItemStack): Boolean {
        val enchantments = stack.enchantments
        for (holder in enchantments.keySet()) {
            val key = holder.unwrapKey().orElse(null)?.identifier()?.path?.lowercase() ?: ""
            if (key.contains("binding")) return true
        }
        return false
    }

    fun isDurabilityTooLow(stack: ItemStack, minDurabilityPercent: Double): Boolean {
        if (!stack.isDamageableItem) return false
        val maxDmg = stack.maxDamage
        if (maxDmg <= 0) return false
        val currentDmg = stack.damageValue
        val remaining = maxDmg - currentDmg
        val percent = (remaining.toFloat() / maxDmg.toFloat()) * 100f
        return percent <= minDurabilityPercent
    }
}
