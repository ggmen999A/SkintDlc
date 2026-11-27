package com.sixeyes.module.modules.other.autobuy.telemetry

import com.sixeyes.module.modules.other.AuctionHelperModule
import java.util.concurrent.atomic.AtomicInteger

object AutoBuyTelemetry {

    val itemsBought = AtomicInteger(0)

    @Volatile
    var totalSpent: Double = 0.0
        private set

    @Volatile
    var estimatedProfit: Double = 0.0
        private set

    @Volatile
    var lastBoughtItem: String = "None"
        private set

    @Volatile
    var lastBoughtPrice: Double = 0.0
        private set

    @Volatile
    var sessionStartTime: Long = System.currentTimeMillis()
        private set

    fun recordPurchase(itemName: String, price: Double, estimatedValue: Double? = null) {
        itemsBought.incrementAndGet()
        totalSpent += price
        lastBoughtItem = itemName
        lastBoughtPrice = price

        if (estimatedValue != null && estimatedValue > price) {
            val taxRate = 0.05 // default 5% server tax
            val netSell = estimatedValue * (1.0 - taxRate)
            val profit = (netSell - price).coerceAtLeast(0.0)
            estimatedProfit += profit
        }
    }

    fun reset() {
        itemsBought.set(0)
        totalSpent = 0.0
        estimatedProfit = 0.0
        lastBoughtItem = "None"
        lastBoughtPrice = 0.0
        sessionStartTime = System.currentTimeMillis()
    }

    fun getSummary(): String {
        val spentFormatted = AuctionHelperModule.formatPrice(totalSpent)
        val profitFormatted = AuctionHelperModule.formatPrice(estimatedProfit)
        return "Bought: ${itemsBought.get()} | Spent: $spentFormatted | Est. Profit: +$profitFormatted"
    }
}
