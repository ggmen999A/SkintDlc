package com.sixeyes.module.modules.other.autobuy.filter

import java.util.UUID

data class AutoBuyTarget(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val enabled: Boolean = true,
    val maxTotalPrice: Double,
    val maxUnitPrice: Double,
    val minCount: Int = 1,
    val maxCount: Int = 64,
    val dynamicPricing: Boolean = false,
    val targetDiscountPercent: Double = 25.0,
    val specification: ItemSpecification
)
