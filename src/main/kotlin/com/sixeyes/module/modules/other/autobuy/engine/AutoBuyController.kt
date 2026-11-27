package com.sixeyes.module.modules.other.autobuy.engine

import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.notification.NotificationType
import com.sixeyes.module.modules.other.AuctionHelperModule
import com.sixeyes.module.modules.other.autobuy.filter.AutoBuyServer
import com.sixeyes.module.modules.other.autobuy.filter.AutoBuyTarget
import com.sixeyes.module.modules.other.autobuy.filter.ItemEvaluator
import com.sixeyes.module.modules.other.autobuy.filter.ScamDetector
import com.sixeyes.module.modules.other.autobuy.market.MarketPriceTracker
import com.sixeyes.module.modules.other.autobuy.safety.BalanceTracker
import com.sixeyes.module.modules.other.autobuy.safety.CaptchaGuard
import com.sixeyes.module.modules.other.autobuy.telemetry.AutoBuyTelemetry
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.inventory.ChestMenu

class AutoBuyController(
    var server: AutoBuyServer = AutoBuyServer.AUTO,
    var executionMode: ExecutionPipeline.ExecutionMode = ExecutionPipeline.ExecutionMode.RAGE,
    var reactionDelayMs: Long = 120L,
    var refreshDelayMs: Long = 500L,
    var autoConfirm: Boolean = true,
    var autoRefresh: Boolean = true,
    var unitPriceMode: Boolean = true
) {
    var targets: List<AutoBuyTarget> = emptyList()

    var lastOpenedScreenTitle: String = ""
    var lastOpenedContainerId: Int = -1

    private var lastRefreshTime: Long = 0L
    private var pendingClickAt: Long = 0L
    private var pendingSlotIndex: Int = -1
    private var pendingContainerId: Int = -1
    private var lastBoughtSlotIndex: Int = -1
    private var lastBoughtContainerId: Int = -1

    fun handlePacketOpenScreen(containerId: Int, title: String) {
        lastOpenedContainerId = containerId
        lastOpenedScreenTitle = title
    }

    fun handlePacketConfirmation(containerId: Int, items: List<net.minecraft.world.item.ItemStack>): Boolean {
        if (!autoConfirm) return false
        val cleanTitle = AuctionHelperModule.stripFormatting(lastOpenedScreenTitle).trim()
        val currentScreenTitle = (currentScreen as? AbstractContainerScreen<*>)?.let {
            AuctionHelperModule.stripFormatting(it.title.string).trim()
        } ?: ""

        val isConfirm = ConfirmationSolver.isConfirmationTitle(cleanTitle) || ConfirmationSolver.isConfirmationTitle(currentScreenTitle)
        if (!isConfirm && server != AutoBuyServer.FUNTIME) {
            return false
        }

        val confirmSlot = ConfirmationSolver.findConfirmSlotInItems(items, server) ?: return false
        val now = System.currentTimeMillis()

        if (executionMode == ExecutionPipeline.ExecutionMode.RAGE || now >= pendingClickAt) {
            val clicked = ExecutionPipeline.clickSlot(containerId, confirmSlot)
            if (clicked) {
                pendingClickAt = 0L
                NotificationManager.show(
                    title = "AutoBuy",
                    message = "Мгновенное подтверждение покупки (Пакет, слот $confirmSlot)",
                    type = NotificationType.SUCCESS
                )
                return true
            }
        }
        return false
    }

    fun onTick() {
        if (mc.level == null || mc.player == null) return

        BalanceTracker.updateFromScoreboard()

        val screen = currentScreen as? AbstractContainerScreen<*> ?: return
        val rawTitle = screen.title.string
        val cleanTitle = AuctionHelperModule.stripFormatting(rawTitle).trim()

        // 1. Check for Captcha Screens
        if (CaptchaGuard.checkScreen(cleanTitle)) {
            NotificationManager.show(
                title = "AutoBuy Security",
                message = "Капча обнаружена! Автобай приостановлен.",
                type = NotificationType.ERROR
            )
            return
        }

        val menu = screen.menu
        val now = System.currentTimeMillis()

        // 2. Handle Confirmation Screens
        if (autoConfirm && ConfirmationSolver.isConfirmationTitle(cleanTitle)) {
            val confirmSlot = ConfirmationSolver.findConfirmSlot(menu, server)
            if (confirmSlot != null) {
                if (executionMode == ExecutionPipeline.ExecutionMode.RAGE || now >= pendingClickAt) {
                    ExecutionPipeline.clickSlot(menu.containerId, confirmSlot)
                    pendingClickAt = 0L
                }
                return
            }
        }

        // 3. Handle Pending Legit Click
        if (pendingSlotIndex != -1 && menu.containerId == pendingContainerId) {
            if (now >= pendingClickAt) {
                ExecutionPipeline.clickSlot(pendingContainerId, pendingSlotIndex)
                pendingSlotIndex = -1
                pendingContainerId = -1
                pendingClickAt = 0L
            }
            return
        }

        // 4. Handle Auction House Screen
        if (!AuctionHelperModule.isAuctionScreenTitle(cleanTitle)) {
            return
        }

        val slotsList = menu.slots
        val maxSlotIndex = when (menu) {
            is ChestMenu -> minOf(menu.rowCount * 9 - 1, 44, slotsList.size - 1)
            else -> minOf(44, slotsList.size - 1)
        }
        if (maxSlotIndex < 0) return

        // 5. Scan slots for target matches
        for (i in 0..maxSlotIndex) {
            val slot = slotsList[i]
            if (!slot.isActive || !slot.hasItem()) continue

            // Record observed prices into market tracker
            val itemStack = slot.item
            val cleanItemName = AuctionHelperModule.stripFormatting(itemStack.hoverName.string).trim()

            val eval = ItemEvaluator.evaluateSlot(slot, targets, server, unitPriceMode)
            if (eval is ItemEvaluator.EvaluationResult.Match) {
                // Record into market tracker
                MarketPriceTracker.recordPrice(cleanItemName, eval.price.unitPrice)

                // Check player balance
                if (!BalanceTracker.canAfford(eval.price.totalPrice)) {
                    continue
                }

                // Avoid re-clicking same slot repeatedly in same container instance
                if (menu.containerId == lastBoughtContainerId && i == lastBoughtSlotIndex) {
                    continue
                }

                lastBoughtContainerId = menu.containerId
                lastBoughtSlotIndex = i

                if (executionMode == ExecutionPipeline.ExecutionMode.RAGE) {
                    ExecutionPipeline.clickSlot(menu.containerId, i)
                } else {
                    pendingContainerId = menu.containerId
                    pendingSlotIndex = i
                    pendingClickAt = now + ExecutionPipeline.calculateLegitDelay(reactionDelayMs)
                }

                val formattedPrice = AuctionHelperModule.formatPrice(eval.price.totalPrice)
                AutoBuyTelemetry.recordPurchase(
                    itemName = eval.target.name,
                    price = eval.price.totalPrice,
                    estimatedValue = MarketPriceTracker.getMedian(cleanItemName)
                )

                NotificationManager.show(
                    title = "AutoBuy",
                    message = "Покупка: ${eval.target.name} ($formattedPrice)",
                    type = NotificationType.SUCCESS
                )
                return
            } else {
                // Track prices for market median even if item didn't match our buy price
                val count = itemStack.count.coerceAtLeast(1)
                val lines = ScamDetector.extractLoreLines(itemStack)
                AuctionHelperModule.extractPriceFromLines(lines, count, server.displayName)?.let {
                    MarketPriceTracker.recordPrice(cleanItemName, it.unitPrice)
                }
            }
        }

        // 6. Auto-Refresh if no purchases made and delay elapsed
        if (autoRefresh && now - lastRefreshTime >= refreshDelayMs) {
            lastRefreshTime = now
            AuctionNavigator.triggerRefresh(menu)
        }
    }

    fun reset() {
        pendingClickAt = 0L
        pendingSlotIndex = -1
        pendingContainerId = -1
        lastBoughtSlotIndex = -1
        lastBoughtContainerId = -1
        lastRefreshTime = 0L
        lastOpenedScreenTitle = ""
        lastOpenedContainerId = -1
    }
}
