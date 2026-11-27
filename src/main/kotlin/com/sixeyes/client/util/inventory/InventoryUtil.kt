package com.sixeyes.client.util.inventory

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.movement.MoveUtil
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.tags.ItemTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation

object InventoryUtil {
    private val Hotbar_rad = 0 until 9
    private val invent_rad = 9 until 36
    private val allslots = 0 until 36

    var actionDelayTimer: Long = 0L
    var resetTimer: Long = 0L
    var isSlowed: Boolean = false
    var pendingAction: Runnable? = null

    fun applySlowness(totalDelay: Long, action: Runnable) {
        if (isSlowed) return

        MoveUtil.resetMovementKeys()

        isSlowed = true
        pendingAction = action

        val now = System.currentTimeMillis()
        actionDelayTimer = now + 1
        resetTimer = now + totalDelay
    }

    fun resetKeys() {
        MoveUtil.updateMovementKeys()
        isSlowed = false
        pendingAction = null
    }

    fun swapToOffhand(slot: Int, silentSwapBack: Boolean = false) {
        if (slot == -1) return
        val player = mc.player ?: return
        val gameMode = mc.gameMode ?: return

        // If the item is in the hotbar (container slots 36..44), use legit vanilla 'F' offhand swap
        if (slot in 36..44) {
            val hotbarIdx = slot - 36
            val oldSlot = player.inventory.selectedSlot

            if (hotbarIdx != oldSlot) {
                player.inventory.selectedSlot = hotbarIdx
                val gm = mc.gameMode as? com.sixeyes.mixin.MultiPlayerGameModeAccessor
                if (gm != null) {
                    gm.invokeEnsureHasSentCarriedItem()
                } else {
                    player.connection.send(net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(hotbarIdx))
                }
            }

            player.connection.send(
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
                    net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                    net.minecraft.core.BlockPos.ZERO,
                    net.minecraft.core.Direction.DOWN
                )
            )

            if (silentSwapBack && hotbarIdx != oldSlot) {
                player.inventory.selectedSlot = oldSlot
                val gm = mc.gameMode as? com.sixeyes.mixin.MultiPlayerGameModeAccessor
                if (gm != null) {
                    gm.invokeEnsureHasSentCarriedItem()
                } else {
                    player.connection.send(net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(oldSlot))
                }
            }
            return
        }

        // For main inventory items (slots 9..35): swap using container input without illegal close packet
        val syncId = player.containerMenu.containerId
        gameMode.handleContainerInput(syncId, slot, 40, ContainerInput.SWAP, player)
        // Never send ServerboundContainerClosePacket for inventory (syncId == 0) - causes Grim BadPackets flag
        if (syncId != 0) {
            player.connection.send(ServerboundContainerClosePacket(syncId))
        }
    }

    fun swapSlots(from: Int, to: Int, closeInvPacket: Boolean = true) {
        val player = mc.player ?: return
        val gameMode = mc.gameMode ?: return

        val syncId = player.containerMenu.containerId
        val swapSlot = when {
            to in Hotbar_rad -> to
            from in Hotbar_rad -> from
            else -> return
        }

        val slot = if (swapSlot == to) from else to
        gameMode.handleContainerInput(syncId, slot, swapSlot, ContainerInput.SWAP, player)
        // Only send close packet if an actual external container is open
        if (closeInvPacket && syncId != 0) {
            player.connection.send(ServerboundContainerClosePacket(syncId))
        }
    }

    fun useItem(hand: InteractionHand) {
        val player = mc.player ?: return
        player.connection.send(ServerboundUseItemPacket(hand, 0, player.yRot, player.xRot))
        player.swing(hand, SwingAnimation.DEFAULT, false)
    }

    fun swapToSlot(slot: Int) {
        val player = mc.player ?: return
        if (player.inventory.selectedSlot == slot) return
        // Silent: vanilla 26.3 syncs via ensureHasSentCarriedItem() on next use.
        // Manual packet would duplicate -> Grim BadPacketsA.
        player.inventory.selectedSlot = slot
    }

    fun findItem(item: Item, inHotbar: Boolean): Int {
        val player = mc.player ?: return -1
        val items = player.inventory.nonEquipmentItems
        val range = if (inHotbar) Hotbar_rad else invent_rad
        var finalSlot = -1

        for (i in range) {
            if (items[i].item == item) {
                finalSlot = i
            }
        }
        return finalSlot
    }

    fun findItem(input: Item): Int {
        val slot = findFirstSlot(allslots) { _, stack -> stack.item == input }
        return if (slot in Hotbar_rad) slot + 36 else slot
    }

    fun hasElytraEquipped(): Boolean {
        val player = mc.player ?: return false
        return player.getItemBySlot(EquipmentSlot.CHEST).`is`(Items.ELYTRA)
    }

    fun findAxeInInventory(inHotbar: Boolean): Int {
        val range = if (inHotbar) Hotbar_rad else invent_rad
        return findFirstSlot(range) { _, stack -> stack.`is`(ItemTags.AXES) }
    }

    fun getAxeTier(stack: ItemStack): Int {
        return when {
            stack.`is`(Items.NETHERITE_AXE) -> 6
            stack.`is`(Items.DIAMOND_AXE) -> 5
            stack.`is`(Items.IRON_AXE) -> 4
            stack.`is`(Items.STONE_AXE) -> 3
            stack.`is`(Items.WOODEN_AXE) -> 2
            stack.`is`(Items.GOLDEN_AXE) -> 1
            stack.`is`(ItemTags.AXES) -> 1
            else -> 0
        }
    }

    fun findBestAxeSlot(inHotbar: Boolean = true): Int {
        val player = mc.player ?: return -1
        val items = player.inventory.nonEquipmentItems
        val range = if (inHotbar) Hotbar_rad else invent_rad
        var bestSlot = -1
        var bestTier = 0

        for (i in range) {
            val tier = getAxeTier(items[i])
            if (tier > bestTier) {
                bestTier = tier
                bestSlot = i
            }
        }
        return bestSlot
    }

    fun findShieldSlot(inHotbar: Boolean = false): Int {
        val range = if (inHotbar) Hotbar_rad else invent_rad
        return findFirstSlot(range) { _, stack -> stack.`is`(Items.SHIELD) }
    }

    fun findBestShieldSlotForOffhand(): Int {
        val slot = findFirstSlot(allslots) { _, stack -> stack.`is`(Items.SHIELD) }
        return if (slot in Hotbar_rad) slot + 36 else slot
    }

    fun findBestSlotInHotBar(): Int {
        val emptySlot = findEmptySlot()
        return if (emptySlot != -1) emptySlot else findNonSwordSlot()
    }

    fun findEmptySlot(): Int {
        val selected = mc.player?.inventory?.selectedSlot ?: return -1
        return findFirstSlot(Hotbar_rad) { idx, stack -> stack.isEmpty && idx != selected }
    }

    private fun findNonSwordSlot(): Int {
        val selected = mc.player?.inventory?.selectedSlot ?: return -1
        return findFirstSlot(Hotbar_rad) { idx, stack -> !stack.`is`(ItemTags.SWORDS) && idx != selected }
    }

    fun countNonEnchantedTotems(): Int {
        val player = mc.player ?: return 0
        val items = player.inventory.nonEquipmentItems
        var count = 0

        for (i in allslots) {
            val stack = items[i]
            if (stack.`is`(Items.TOTEM_OF_UNDYING) && !stack.isEnchanted) {
                count++
            }
        }
        return count
    }

    fun findBestTotemSlot(saveEnchanted: Boolean): Int {
        val slot = findFirstSlot(allslots) { _, stack ->
            stack.`is`(Items.TOTEM_OF_UNDYING) && (!saveEnchanted || !stack.isEnchanted)
        }
        return if (slot in Hotbar_rad) slot + 36 else slot
    }

    fun findOffhandRestoreSlot(mode: String): Int {
        val slot = when (mode) {
            "Sphere" -> findFirstSlot(allslots) { _, stack -> stack.`is`(Items.PLAYER_HEAD) }
            "GApple" -> findFirstSlot(allslots) { _, stack -> stack.`is`(Items.ENCHANTED_GOLDEN_APPLE) || stack.`is`(Items.GOLDEN_APPLE) }
            "Shield" -> findFirstSlot(allslots) { _, stack -> stack.`is`(Items.SHIELD) }
            else -> { // "Smart"
                val sphere = findFirstSlot(allslots) { _, stack -> stack.`is`(Items.PLAYER_HEAD) }
                if (sphere != -1) sphere else {
                    val shield = findFirstSlot(allslots) { _, stack -> stack.`is`(Items.SHIELD) }
                    if (shield != -1) shield else {
                        findFirstSlot(allslots) { _, stack -> stack.`is`(Items.ENCHANTED_GOLDEN_APPLE) || stack.`is`(Items.GOLDEN_APPLE) }
                    }
                }
            }
        }
        return if (slot in Hotbar_rad) slot + 36 else slot
    }

    private inline fun findFirstSlot(range: IntRange, predicate: (Int, ItemStack) -> Boolean): Int {
        val items = mc.player?.inventory?.nonEquipmentItems ?: return -1
        for (i in range) {
            if (predicate(i, items[i])) {
                return i
            }
        }
        return -1
    }
}
