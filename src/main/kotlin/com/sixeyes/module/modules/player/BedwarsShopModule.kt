package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.tags.ItemTags
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando
import java.util.Locale

/**
 * Autonomous quick-shop module for Bedwars (Hypixel, BlocksMC, Pika, Jartex, etc.).
 * Instantly purchases blocks, tools, armor, or utility items according to presets
 * within 1-2 ticks and auto-closes the merchant screen so you never stop sprinting.
 */
object BedwarsShopModule : Module(
    name = "BedwarsShop",
    category = PLAYER,
    description = "Autonomous Bedwars QuickShop auto-buy with zero-delay presets & instant close",
    subCategory = SubCategory.PLAYER_ACTION
) {
    val preset by mode(
        name = "Preset",
        value = "Rush",
        modes = listOf("Rush", "Defense", "Combat", "Utility"),
        description = "Which items to automatically purchase from the shop"
    )

    val delay by number(
        name = "Click Delay",
        value = 30.0,
        min = 0.0,
        max = 200.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Delay between container purchase clicks"
    )

    val autoClose by boolean(
        name = "Auto Close",
        value = true,
        description = "Instantly closes the shop container after purchases are complete"
    )

    val closeDelay by number(
        name = "Close Delay",
        value = 40.0,
        min = 0.0,
        max = 300.0,
        step = 10.0,
        precision = 0,
        unit = "ms",
        description = "Delay before auto-closing the shop window",
        isVisible = { autoClose }
    )

    val maxWoolPurchases by number(
        name = "Max Wool Buys",
        value = 2.0,
        min = 1.0,
        max = 5.0,
        step = 1.0,
        precision = 0,
        unit = "stacks",
        description = "Maximum wool purchases in Rush preset",
        isVisible = { preset == "Rush" }
    )

    private val clickTimer = TimerUtil()
    private val closeTimer = TimerUtil()
    private var lastContainerId = -1
    private var woolPurchasedCount = 0
    private var boughtAnyThisSession = false
    private var completedPreset = false

    override fun onEnable() {
        super.onEnable()
        clickTimer.reset()
        closeTimer.reset()
        lastContainerId = -1
        woolPurchasedCount = 0
        boughtAnyThisSession = false
        completedPreset = false
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            val screen = currentScreen as? AbstractContainerScreen<*> ?: run {
                lastContainerId = -1
                woolPurchasedCount = 0
                boughtAnyThisSession = false
                completedPreset = false
                return@safeRun
            }

            val title = screen.title.string.lowercase(Locale.ROOT)
            if (!isBedwarsShop(title)) return@safeRun

            val menu = screen.menu
            if (menu.containerId != lastContainerId) {
                lastContainerId = menu.containerId
                woolPurchasedCount = 0
                boughtAnyThisSession = false
                completedPreset = false
                clickTimer.reset()
                closeTimer.reset()
            }

            if (completedPreset) {
                if (autoClose && closeTimer.hasElapsed(closeDelay.toLong())) {
                    player.closeContainer()
                }
                return@safeRun
            }

            if (!clickTimer.hasElapsed(delay.toLong())) return@safeRun

            val slotsList = menu.slots
            val containerSize = when (menu) {
                is ChestMenu -> menu.rowCount * 9
                else -> if (slotsList.size > 36) slotsList.size - 36 else return@safeRun
            }
            if (containerSize <= 0) return@safeRun

            // Find matching shop item for the active preset
            var boughtSomething = false
            for (i in 0 until containerSize) {
                val slot = slotsList[i]
                if (!slot.isActive || !slot.hasItem()) continue

                val stack = slot.item
                if (matchesPreset(stack, preset)) {
                    val gameMode = mc.gameMode ?: return@safeRun
                    gameMode.handleContainerInput(menu.containerId, i, 0, ContainerInput.PICKUP, player)

                    if (isWool(stack)) {
                        woolPurchasedCount++
                    }

                    boughtSomething = true
                    boughtAnyThisSession = true
                    clickTimer.reset()
                    closeTimer.reset()
                    break
                }
            }

            if (!boughtSomething) {
                completedPreset = true
                if (autoClose && boughtAnyThisSession && closeTimer.hasElapsed(closeDelay.toLong())) {
                    player.closeContainer()
                }
            }
        }
    }

    private fun isBedwarsShop(title: String): Boolean {
        val lower = title.lowercase(Locale.ROOT)
        return lower.contains("shop") ||
            lower.contains("магазин") ||
            lower.contains("quick buy") ||
            lower.contains("быстрый") ||
            lower.contains("bed wars") ||
            lower.contains("bedwars") ||
            lower.contains("upgrades") ||
            lower.contains("торговец") ||
            lower.contains("merchant")
    }

    private fun matchesPreset(stack: ItemStack, preset: String): Boolean {
        if (stack.isEmpty) return false
        val item = stack.item
        val name = stack.hoverName.string.lowercase(Locale.ROOT)

        return when (preset) {
            "Rush" -> {
                if (isWool(stack) && woolPurchasedCount < maxWoolPurchases.toInt()) {
                    true
                } else {
                    item == Items.SHEARS
                }
            }
            "Defense" -> {
                item == Items.END_STONE ||
                    stack.`is`(ItemTags.PLANKS) ||
                    name.contains("wood") ||
                    name.contains("дерев") ||
                    (isWool(stack) && woolPurchasedCount < 1)
            }
            "Combat" -> {
                stack.`is`(ItemTags.SWORDS) ||
                    item == Items.IRON_SWORD ||
                    item == Items.STONE_SWORD ||
                    item == Items.CHAINMAIL_BOOTS ||
                    item == Items.IRON_BOOTS ||
                    item == Items.GOLDEN_APPLE
            }
            "Utility" -> {
                item == Items.FIRE_CHARGE ||
                    item == Items.TNT ||
                    item == Items.GOLDEN_APPLE ||
                    item == Items.ENDER_PEARL ||
                    item == Items.WATER_BUCKET
            }
            else -> false
        }
    }

    private fun isWool(stack: ItemStack): Boolean {
        val item = stack.item
        val id = item.descriptionId.lowercase(Locale.ROOT)
        return id.contains("wool") || stack.`is`(ItemTags.WOOL)
    }
}
