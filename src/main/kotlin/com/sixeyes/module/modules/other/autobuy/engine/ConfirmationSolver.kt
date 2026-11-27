package com.sixeyes.module.modules.other.autobuy.engine

import com.sixeyes.module.modules.other.AuctionHelperModule
import com.sixeyes.module.modules.other.autobuy.filter.AutoBuyServer
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Locale

object ConfirmationSolver {

    private val CONFIRM_TITLE_KEYWORDS = listOf(
        "подтверд",
        "покупк",
        "confirm",
        "приобрет"
    )

    private val CONFIRM_SLOT_KEYWORDS = listOf(
        "купить",
        "подтвердить",
        "да",
        "согласен",
        "confirm",
        "yes",
        "buy"
    )

    fun isConfirmationTitle(rawTitle: String): Boolean {
        val clean = AuctionHelperModule.stripFormatting(rawTitle).lowercase(Locale.ROOT).trim()
        return CONFIRM_TITLE_KEYWORDS.any { clean.contains(it) }
    }

    fun isGreenConfirmItem(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        if (stack.`is`(Items.EMERALD) || stack.`is`(Items.EMERALD_BLOCK)) return true
        val descId = stack.item.descriptionId.lowercase(Locale.ROOT)
        return descId.contains("lime") || descId.contains("green")
    }

    fun findConfirmSlot(menu: AbstractContainerMenu, server: AutoBuyServer): Int? {
        val slots = menu.slots
        if (slots.isEmpty()) return null

        // FunTime specific fixed layout: Slot 11 is green confirmation pane/wool
        if (server == AutoBuyServer.FUNTIME && slots.size > 11) {
            val ftSlot = slots[11]
            if (ftSlot.hasItem() && isGreenConfirmItem(ftSlot.item)) {
                return 11
            }
        }

        // Generic / HolyWorld / FillCube search: scan top rows for green/lime confirm button
        val searchLimit = minOf(slots.size - 1, 26)
        for (i in 0..searchLimit) {
            val slot = slots[i]
            if (!slot.hasItem()) continue

            val stack = slot.item
            val cleanName = AuctionHelperModule.stripFormatting(stack.hoverName.string).lowercase(Locale.ROOT)

            if (isGreenConfirmItem(stack) || CONFIRM_SLOT_KEYWORDS.any { cleanName.contains(it) }) {
                return i
            }
        }

        return null
    }

    fun findConfirmSlotInItems(items: List<ItemStack>, server: AutoBuyServer): Int? {
        if (items.isEmpty()) return null

        // FunTime specific fixed layout: Slot 11 is green confirmation pane/wool
        if (server == AutoBuyServer.FUNTIME && items.size > 11) {
            val ftStack = items[11]
            if (!ftStack.isEmpty && isGreenConfirmItem(ftStack)) {
                return 11
            }
        }

        // Generic / HolyWorld / FillCube search: scan top rows for green/lime confirm button
        val searchLimit = minOf(items.size - 1, 26)
        for (i in 0..searchLimit) {
            val stack = items[i]
            if (stack.isEmpty) continue

            val cleanName = AuctionHelperModule.stripFormatting(stack.hoverName.string).lowercase(Locale.ROOT)
            if (isGreenConfirmItem(stack) || CONFIRM_SLOT_KEYWORDS.any { cleanName.contains(it) }) {
                return i
            }
        }

        return null
    }
}
