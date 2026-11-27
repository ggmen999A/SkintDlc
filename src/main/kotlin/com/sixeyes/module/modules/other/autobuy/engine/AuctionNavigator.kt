package com.sixeyes.module.modules.other.autobuy.engine

import com.sixeyes.client.extensions.mc
import com.sixeyes.module.modules.other.AuctionHelperModule
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.Items
import java.util.Locale

object AuctionNavigator {

    private val REFRESH_KEYWORDS = listOf("обновить", "refresh", "перезагруз")
    private val NEXT_PAGE_KEYWORDS = listOf("след", "next", "вперед", "вперёд", "->", "»")
    private val PREV_PAGE_KEYWORDS = listOf("пред", "prev", "назад", "<-", "«")

    fun findRefreshSlot(menu: AbstractContainerMenu): Int? {
        val slots = menu.slots
        // Common default refresh slot in chest GUIs is 49
        if (slots.size > 49) {
            val candidate = slots[49]
            if (candidate.hasItem()) {
                val stack = candidate.item
                if (stack.`is`(Items.COMPASS) || stack.`is`(Items.CLOCK)) {
                    return 49
                }
                val clean = AuctionHelperModule.stripFormatting(stack.hoverName.string).lowercase(Locale.ROOT)
                if (REFRESH_KEYWORDS.any { clean.contains(it) }) {
                    return 49
                }
            }
        }

        // Fallback scan bottom row
        val startSlot = (slots.size - 9).coerceAtLeast(0)
        for (i in startSlot until slots.size) {
            val slot = slots[i]
            if (!slot.hasItem()) continue
            val clean = AuctionHelperModule.stripFormatting(slot.item.hoverName.string).lowercase(Locale.ROOT)
            if (REFRESH_KEYWORDS.any { clean.contains(it) }) {
                return i
            }
        }

        return if (slots.size > 49) 49 else null
    }

    fun findNextPageSlot(menu: AbstractContainerMenu): Int? {
        val slots = menu.slots
        if (slots.size > 53 && slots[53].hasItem()) {
            val clean = AuctionHelperModule.stripFormatting(slots[53].item.hoverName.string).lowercase(Locale.ROOT)
            if (NEXT_PAGE_KEYWORDS.any { clean.contains(it) }) return 53
        }

        val start = (slots.size - 9).coerceAtLeast(0)
        for (i in start until slots.size) {
            val slot = slots[i]
            if (!slot.hasItem()) continue
            val clean = AuctionHelperModule.stripFormatting(slot.item.hoverName.string).lowercase(Locale.ROOT)
            if (NEXT_PAGE_KEYWORDS.any { clean.contains(it) }) {
                return i
            }
        }
        return null
    }

    fun triggerRefresh(menu: AbstractContainerMenu): Boolean {
        val slotIndex = findRefreshSlot(menu) ?: return false
        return ExecutionPipeline.clickSlot(menu.containerId, slotIndex)
    }

    fun sendAuctionCommand() {
        val player = mc.player ?: return
        player.connection.sendCommand("ah")
    }
}
