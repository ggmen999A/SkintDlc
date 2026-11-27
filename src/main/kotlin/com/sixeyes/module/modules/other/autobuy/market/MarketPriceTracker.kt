package com.sixeyes.module.modules.other.autobuy.market

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

object MarketPriceTracker {

    private const val MAX_HISTORY_SIZE = 100

    private val priceHistory = ConcurrentHashMap<String, CopyOnWriteArrayList<Double>>()

    fun recordPrice(itemName: String, unitPrice: Double) {
        if (unitPrice <= 0.0 || !unitPrice.isFinite()) return
        val list = priceHistory.computeIfAbsent(itemName.trim().lowercase()) { CopyOnWriteArrayList() }
        list.add(unitPrice)
        if (list.size > MAX_HISTORY_SIZE) {
            list.removeAt(0)
        }
    }

    fun getMedian(itemName: String): Double? {
        val list = priceHistory[itemName.trim().lowercase()] ?: return null
        if (list.isEmpty()) return null
        val sorted = list.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        }
    }

    fun getP25(itemName: String): Double? {
        val list = priceHistory[itemName.trim().lowercase()] ?: return null
        if (list.isEmpty()) return null
        val sorted = list.sorted()
        val index = (sorted.size * 0.25).toInt().coerceIn(0, sorted.size - 1)
        return sorted[index]
    }

    fun isDiscounted(itemName: String, currentUnitPrice: Double, minDiscountPercent: Double = 25.0): Boolean {
        val median = getMedian(itemName) ?: return false
        if (median <= 0.0) return false
        val discount = ((median - currentUnitPrice) / median) * 100.0
        return discount >= minDiscountPercent
    }

    fun clear() {
        priceHistory.clear()
    }
}
