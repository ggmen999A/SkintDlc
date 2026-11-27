package com.sixeyes.module.modules.combat.autoswap

import com.sixeyes.client.extensions.mc
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Locale

object SwapItemResolver {
    private val hotbarRange = 0 until 9
    private val inventoryRange = 9 until 36

    private val cachedDefaultStacks = mapOf(
        SwapItemType.TOTEM to ItemStack(Items.TOTEM_OF_UNDYING),
        SwapItemType.SPHERE to ItemStack(Items.PLAYER_HEAD),
        SwapItemType.SHIELD to ItemStack(Items.SHIELD),
        SwapItemType.GAPPLE to ItemStack(Items.ENCHANTED_GOLDEN_APPLE),
        SwapItemType.CRYSTAL to ItemStack(Items.END_CRYSTAL),
        SwapItemType.ANCHOR to ItemStack(Items.RESPAWN_ANCHOR),
        SwapItemType.CROSSBOW to ItemStack(Items.CROSSBOW)
    )

    /**
     * Identifies what type of item is currently held in offhand.
     */
    fun getOffhandType(offhand: ItemStack): SwapItemType? {
        if (offhand.isEmpty) return null
        return when {
            offhand.`is`(Items.TOTEM_OF_UNDYING) -> SwapItemType.TOTEM
            isSphere(offhand) || offhand.`is`(Items.PLAYER_HEAD) -> SwapItemType.SPHERE
            offhand.`is`(Items.SHIELD) -> SwapItemType.SHIELD
            offhand.`is`(Items.GOLDEN_APPLE) || offhand.`is`(Items.ENCHANTED_GOLDEN_APPLE) -> SwapItemType.GAPPLE
            offhand.`is`(Items.END_CRYSTAL) -> SwapItemType.CRYSTAL
            offhand.`is`(Items.RESPAWN_ANCHOR) -> SwapItemType.ANCHOR
            offhand.`is`(Items.CROSSBOW) -> SwapItemType.CROSSBOW
            else -> null
        }
    }

    fun isSphere(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        if (!stack.`is`(Items.PLAYER_HEAD)) return false
        val name = stack.hoverName.string.lowercase(Locale.ROOT)
        return name.contains("шар") || name.contains("сфера") || name.contains("титан") ||
               name.contains("крушител") || name.contains("стойкост") || name.contains("sphere")
    }

    /**
     * Counts how many items of [target] type exist in player's inventory and offhand.
     */
    fun countItem(target: SwapItemType): Int {
        val player = mc.player ?: return 0
        val items = player.inventory.nonEquipmentItems
        var total = 0

        for (i in 0 until 36) {
            val stack = items[i]
            if (stack.isEmpty) continue
            val matches = when (target) {
                SwapItemType.TOTEM -> stack.`is`(Items.TOTEM_OF_UNDYING)
                SwapItemType.SPHERE -> isSphere(stack) || stack.`is`(Items.PLAYER_HEAD)
                SwapItemType.SHIELD -> stack.`is`(Items.SHIELD)
                SwapItemType.GAPPLE -> stack.`is`(Items.GOLDEN_APPLE) || stack.`is`(Items.ENCHANTED_GOLDEN_APPLE)
                SwapItemType.CRYSTAL -> stack.`is`(Items.END_CRYSTAL)
                SwapItemType.ANCHOR -> stack.`is`(Items.RESPAWN_ANCHOR)
                SwapItemType.CROSSBOW -> stack.`is`(Items.CROSSBOW)
            }
            if (matches) {
                total += if (target == SwapItemType.SHIELD) 1 else stack.count
            }
        }

        val offhand = player.offhandItem
        if (!offhand.isEmpty) {
            val matchesOffhand = when (target) {
                SwapItemType.TOTEM -> offhand.`is`(Items.TOTEM_OF_UNDYING)
                SwapItemType.SPHERE -> isSphere(offhand) || offhand.`is`(Items.PLAYER_HEAD)
                SwapItemType.SHIELD -> offhand.`is`(Items.SHIELD)
                SwapItemType.GAPPLE -> offhand.`is`(Items.GOLDEN_APPLE) || offhand.`is`(Items.ENCHANTED_GOLDEN_APPLE)
                SwapItemType.CRYSTAL -> offhand.`is`(Items.END_CRYSTAL)
                SwapItemType.ANCHOR -> offhand.`is`(Items.RESPAWN_ANCHOR)
                SwapItemType.CROSSBOW -> offhand.`is`(Items.CROSSBOW)
            }
            if (matchesOffhand) {
                total += if (target == SwapItemType.SHIELD) 1 else offhand.count
            }
        }

        return total
    }

    /**
     * Returns the live [ItemStack] from player's inventory or offhand for 3D rendering.
     * Retains custom enchantments, custom head textures, and durability.
     */
    fun getPreviewStack(target: SwapItemType): ItemStack {
        val player = mc.player
        if (player != null) {
            val offhand = player.offhandItem
            if (getOffhandType(offhand) == target) {
                return offhand
            }

            val slot = findSlot(target)
            if (slot != -1) {
                val invIdx = if (slot in 36..44) slot - 36 else slot
                if (invIdx in 0 until player.inventory.nonEquipmentItems.size) {
                    val stack = player.inventory.nonEquipmentItems[invIdx]
                    if (!stack.isEmpty) return stack
                }
            }
        }
        return cachedDefaultStacks[target] ?: ItemStack(Items.TOTEM_OF_UNDYING)
    }

    /**
     * Finds the best container slot for the target item type.
     * Prioritizes hotbar (slots 0..8 -> container 36..44) to enable 100% legit 'F' swap (zero flags),
     * and falls back to main inventory (slots 9..35 -> container 9..35).
     * Returns container slot suitable for InventoryUtil.swapToOffhand, or -1 if not found.
     */
    fun findSlot(
        target: SwapItemType,
        saveEnchantedTotem: Boolean = true,
        preferEnchantedGApple: Boolean = true
    ): Int {
        val player = mc.player ?: return -1
        val items = player.inventory.nonEquipmentItems

        return when (target) {
            SwapItemType.TOTEM -> findTotemSlot(items, saveEnchantedTotem)
            SwapItemType.SHIELD -> findShieldSlot(items)
            SwapItemType.SPHERE -> findSphereSlot(items)
            SwapItemType.GAPPLE -> findGAppleSlot(items, preferEnchantedGApple)
            SwapItemType.CRYSTAL -> findSimpleSlot(items) { it.`is`(Items.END_CRYSTAL) }
            SwapItemType.ANCHOR -> findSimpleSlot(items) { it.`is`(Items.RESPAWN_ANCHOR) }
            SwapItemType.CROSSBOW -> findSimpleSlot(items) { it.`is`(Items.CROSSBOW) }
        }
    }

    private fun findTotemSlot(items: List<ItemStack>, saveEnchanted: Boolean): Int {
        if (saveEnchanted) {
            val hbNonEnch = findSlotInRange(hotbarRange, items) { it.`is`(Items.TOTEM_OF_UNDYING) && !it.isEnchanted }
            if (hbNonEnch != -1) return hbNonEnch + 36
            val invNonEnch = findSlotInRange(inventoryRange, items) { it.`is`(Items.TOTEM_OF_UNDYING) && !it.isEnchanted }
            if (invNonEnch != -1) return invNonEnch
        }
        val hbAny = findSlotInRange(hotbarRange, items) { it.`is`(Items.TOTEM_OF_UNDYING) }
        if (hbAny != -1) return hbAny + 36
        return findSlotInRange(inventoryRange, items) { it.`is`(Items.TOTEM_OF_UNDYING) }
    }

    private fun findShieldSlot(items: List<ItemStack>): Int {
        var bestSlot = -1
        var lowestDamage = Int.MAX_VALUE

        for (i in hotbarRange) {
            val stack = items[i]
            if (stack.`is`(Items.SHIELD)) {
                val dmg = stack.damageValue
                if (dmg < lowestDamage) {
                    lowestDamage = dmg
                    bestSlot = i
                }
            }
        }
        if (bestSlot != -1) return bestSlot + 36

        for (i in inventoryRange) {
            val stack = items[i]
            if (stack.`is`(Items.SHIELD)) {
                val dmg = stack.damageValue
                if (dmg < lowestDamage) {
                    lowestDamage = dmg
                    bestSlot = i
                }
            }
        }
        return bestSlot
    }

    private fun findSphereSlot(items: List<ItemStack>): Int {
        val hbSphere = findSlotInRange(hotbarRange, items) { isSphere(it) }
        if (hbSphere != -1) return hbSphere + 36

        val invSphere = findSlotInRange(inventoryRange, items) { isSphere(it) }
        if (invSphere != -1) return invSphere

        val hbHead = findSlotInRange(hotbarRange, items) { it.`is`(Items.PLAYER_HEAD) }
        if (hbHead != -1) return hbHead + 36

        return findSlotInRange(inventoryRange, items) { it.`is`(Items.PLAYER_HEAD) }
    }

    private fun findGAppleSlot(items: List<ItemStack>, preferEnchanted: Boolean): Int {
        val firstType = if (preferEnchanted) Items.ENCHANTED_GOLDEN_APPLE else Items.GOLDEN_APPLE
        val secondType = if (preferEnchanted) Items.GOLDEN_APPLE else Items.ENCHANTED_GOLDEN_APPLE

        val hb1 = findSlotInRange(hotbarRange, items) { it.`is`(firstType) }
        if (hb1 != -1) return hb1 + 36
        val inv1 = findSlotInRange(inventoryRange, items) { it.`is`(firstType) }
        if (inv1 != -1) return inv1

        val hb2 = findSlotInRange(hotbarRange, items) { it.`is`(secondType) }
        if (hb2 != -1) return hb2 + 36
        return findSlotInRange(inventoryRange, items) { it.`is`(secondType) }
    }

    private fun findSimpleSlot(items: List<ItemStack>, predicate: (ItemStack) -> Boolean): Int {
        val hb = findSlotInRange(hotbarRange, items, predicate)
        if (hb != -1) return hb + 36
        return findSlotInRange(inventoryRange, items, predicate)
    }

    private inline fun findSlotInRange(range: IntRange, items: List<ItemStack>, predicate: (ItemStack) -> Boolean): Int {
        for (i in range) {
            if (i < items.size && predicate(items[i])) {
                return i
            }
        }
        return -1
    }
}
