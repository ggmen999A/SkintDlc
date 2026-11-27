package com.sixeyes.module.modules.other.autobuy.filter

import com.sixeyes.module.modules.other.AuctionHelperModule
import net.minecraft.core.component.DataComponents
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

object ItemEvaluator {

    sealed class EvaluationResult {
        data class Match(
            val target: AutoBuyTarget,
            val slot: Slot,
            val price: AuctionHelperModule.ParsedPrice,
            val effectivePrice: Double
        ) : EvaluationResult()

        data class Rejected(
            val slot: Slot,
            val reason: String
        ) : EvaluationResult()
    }

    fun evaluateSlot(
        slot: Slot,
        targets: List<AutoBuyTarget>,
        server: AutoBuyServer = AutoBuyServer.AUTO,
        unitPriceMode: Boolean = true
    ): EvaluationResult {
        val stack = slot.item
        if (stack.isEmpty) return EvaluationResult.Rejected(slot, "Empty slot")

        val count = stack.count.coerceAtLeast(1)
        val loreLines = extractAllTextLines(stack)
        if (loreLines.isEmpty()) {
            return EvaluationResult.Rejected(slot, "No lore/text lines to parse price")
        }

        val parsedPrice = AuctionHelperModule.extractPriceFromLines(loreLines, count, server.displayName)
            ?: return EvaluationResult.Rejected(slot, "Could not parse price from lore")

        val effective = if (unitPriceMode) parsedPrice.unitPrice else parsedPrice.totalPrice
        if (effective <= 0.0 || !effective.isFinite()) {
            return EvaluationResult.Rejected(slot, "Invalid effective price: $effective")
        }

        for (target in targets) {
            if (!target.enabled) continue

            // 1. Stack count bounds
            if (count < target.minCount || count > target.maxCount) {
                continue
            }

            // 2. Scam and specification checks
            val scamCheck = ScamDetector.validate(stack, target.specification)
            if (scamCheck !is ScamDetector.ValidationResult.Valid) {
                continue
            }

            // 3. Price limits check
            if (parsedPrice.totalPrice > target.maxTotalPrice) {
                continue
            }
            if (parsedPrice.unitPrice > target.maxUnitPrice) {
                continue
            }

            // Target matched!
            return EvaluationResult.Match(
                target = target,
                slot = slot,
                price = parsedPrice,
                effectivePrice = effective
            )
        }

        return EvaluationResult.Rejected(slot, "No matching targets or price exceeded")
    }

    private fun extractAllTextLines(stack: ItemStack): List<String> {
        val list = ArrayList<String>()
        val lore = stack.get(DataComponents.LORE)
        if (lore != null && lore.lines.isNotEmpty()) {
            for (line in lore.lines) {
                list.add(line.string)
            }
        }
        return list
    }
}
