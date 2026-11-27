package com.sixeyes.module.modules.other.autobuy.filter

import com.sixeyes.module.modules.other.AuctionHelperModule
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import java.util.Locale

object ScamDetector {

    sealed class ValidationResult {
        object Valid : ValidationResult()
        data class Rejected(val reason: String) : ValidationResult()
    }

    private val CURSE_KEYWORDS = listOf(
        "проклятие",
        "curse",
        "несъёмност",
        "утрат",
        "привязк"
    )

    fun validate(stack: ItemStack, spec: ItemSpecification): ValidationResult {
        if (stack.isEmpty) return ValidationResult.Rejected("Empty stack")

        // 1. Expected Item Type Check
        if (spec.expectedItem != null && stack.item != spec.expectedItem) {
            return ValidationResult.Rejected("Item type mismatch: expected ${spec.expectedItem}, found ${stack.item}")
        }
        if (spec.expectedItemId != null) {
            val desc = stack.item.descriptionId.lowercase(Locale.ROOT)
            val cleanExpected = spec.expectedItemId.lowercase(Locale.ROOT).removePrefix("minecraft:")
            if (!desc.contains(cleanExpected)) {
                return ValidationResult.Rejected("Item ID mismatch: expected $cleanExpected, found $desc")
            }
        }

        val cleanName = AuctionHelperModule.stripFormatting(stack.hoverName.string).trim()
        val lowerName = cleanName.lowercase(Locale.ROOT)

        // 2. Name Keyword Requirements
        for (kw in spec.requiredNameKeywords) {
            if (!lowerName.contains(kw.lowercase(Locale.ROOT))) {
                return ValidationResult.Rejected("Missing required name keyword: $kw")
            }
        }

        // 3. Forbidden Name Keywords
        for (kw in spec.forbiddenNameKeywords) {
            if (lowerName.contains(kw.lowercase(Locale.ROOT))) {
                return ValidationResult.Rejected("Contains forbidden name keyword: $kw")
            }
        }

        // Extract Lore
        val loreLines = extractLoreLines(stack)
        val combinedLore = loreLines.joinToString("\n").lowercase(Locale.ROOT)

        // 4. Required Lore Keywords
        for (kw in spec.requiredLoreKeywords) {
            if (!combinedLore.contains(kw.lowercase(Locale.ROOT))) {
                return ValidationResult.Rejected("Missing required lore keyword: $kw")
            }
        }

        // 5. Forbidden Lore Keywords
        for (kw in spec.forbiddenLoreKeywords) {
            if (combinedLore.contains(kw.lowercase(Locale.ROOT))) {
                return ValidationResult.Rejected("Contains forbidden lore keyword: $kw")
            }
        }

        // 6. Curse of Binding / Vanishing Scam Detection
        if (!spec.allowCurses) {
            for (curse in CURSE_KEYWORDS) {
                if (combinedLore.contains(curse)) {
                    return ValidationResult.Rejected("Scam detected: Contains curse keyword '$curse'")
                }
            }
        }

        // 7. Durability Scam Check
        if (spec.checkDamage && stack.isDamageableItem) {
            val maxDamage = stack.maxDamage
            if (maxDamage > 0) {
                val currentDamage = stack.damageValue
                val remainingPercent = (1.0 - (currentDamage.toDouble() / maxDamage.toDouble())) * 100.0
                if (remainingPercent < spec.minDurabilityPercent) {
                    return ValidationResult.Rejected(
                        "Low durability scam: %.1f%% remaining (min required %.1f%%)".format(
                            Locale.US, remainingPercent, spec.minDurabilityPercent
                        )
                    )
                }
            }
        }

        // 8. Custom Data Verification (if specified)
        if (spec.customDataKeywords.isNotEmpty()) {
            val customDataComponent = stack.get(DataComponents.CUSTOM_DATA)
            val customDataStr = customDataComponent?.copyTag()?.toString()?.lowercase(Locale.ROOT) ?: ""
            for (kw in spec.customDataKeywords) {
                if (!customDataStr.contains(kw.lowercase(Locale.ROOT))) {
                    return ValidationResult.Rejected("Missing custom data tag: $kw")
                }
            }
        }

        return ValidationResult.Valid
    }

    fun extractLoreLines(stack: ItemStack): List<String> {
        val lore = stack.get(DataComponents.LORE)
        if (lore != null && lore.lines.isNotEmpty()) {
            val list = ArrayList<String>(lore.lines.size)
            for (line in lore.lines) {
                val clean = AuctionHelperModule.stripFormatting(line.string).trim()
                if (clean.isNotEmpty()) {
                    list.add(clean)
                }
            }
            return list
        }
        return emptyList()
    }
}
