package com.sixeyes.module.modules.other.autobuy.filter

import net.minecraft.world.item.Item

/**
 * Detailed component & item specifications for validating auction items.
 * Supports both direct Item references and string item IDs for safe headless tests & JSON serialization.
 */
data class ItemSpecification(
    val server: AutoBuyServer = AutoBuyServer.AUTO,
    val expectedItemId: String? = null,
    val expectedItem: Item? = null,
    val requiredNameKeywords: List<String> = emptyList(),
    val forbiddenNameKeywords: List<String> = emptyList(),
    val requiredLoreKeywords: List<String> = emptyList(),
    val forbiddenLoreKeywords: List<String> = emptyList(),
    val checkDamage: Boolean = false,
    val minDurabilityPercent: Double = 80.0,
    val allowCurses: Boolean = false,
    val customDataKeywords: List<String> = emptyList()
)
