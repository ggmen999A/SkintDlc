package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.listener.listeners.RenderListener
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.mixin.AbstractContainerScreenAccessor
import com.sixeyes.module.Module
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sin

object AuctionHelperModule : Module(
    name = "AuctionHelper",
    category = OTHER,
    description = "Highlights cheapest items in auction GUIs on FunTime, HolyWorld, ReallyWorld",
    subCategory = SubCategory.MISC
) {
    val server by mode(
        name = "Server",
        value = "Auto",
        modes = listOf("Auto", "FunTime", "HolyWorld", "ReallyWorld", "SpookyTime", "FillCube"),
        description = "Price parsing mode for different anarchy servers"
    )

    val maxSlots by number(
        name = "Max Slots",
        value = 3.0,
        min = 1.0,
        max = 8.0,
        step = 1.0,
        precision = 0,
        description = "Number of cheapest slots to highlight"
    )

    val highlightColor by color(
        name = "Color",
        value = Color4b(0, 255, 127, 120),
        description = "Highlight color for cheap lots"
    )

    val bestColor by color(
        name = "Best Deal Color",
        value = Color4b(255, 215, 0, 160),
        description = "Highlight color for the #1 cheapest item"
    )

    val showPriceBadge by boolean(
        name = "Price Badge",
        value = true,
        description = "Display compact price tag above slot"
    )

    val unitPrice by boolean(
        name = "Unit Price",
        value = true,
        description = "Calculate and sort by price per 1 item if stack > 1"
    )

    private val HEX_COLOR_PATTERN = Pattern.compile("§x(?:§[0-9a-fA-F]){6}|&#[0-9a-fA-F]{6}")
    private val LEGACY_COLOR_PATTERN = Pattern.compile("§[0-9a-fk-orxA-FK-ORX]")
    private val STRIP_UNIT_PREFIX_PATTERN = Pattern.compile("""(?iu)(?:^|\s)(?:з[аa]|per)\s+\d+\s*(?:ед\.?|шт\.?|items?)?""")
    private val PRICE_TOKEN_PATTERN = Pattern.compile(
        """(\d[\d\s\u00A0\u202F,.'’]*\d|\d+)\s*(тыс\.?|млн\.?|млрд\.?|[kKmMbBкКмМтТ])?"""
    )

    data class ParsedPrice(
        val totalPrice: Double,
        val unitPrice: Double
    )

    private data class AuctionSlot(
        val slot: Slot,
        val totalPrice: Double,
        val effectivePrice: Double
    )

    /**
     * Vulkan path: called from MixinAbstractContainerScreen at extractContents TAIL so
     * highlights and price badges render cleanly above container slots while staying
     * underneath carried items and deferred tooltips.
     */
    fun onVulkanContainerRender(screen: AbstractContainerScreen<*>, guiGraphics: GuiGraphicsExtractor) {
        if (!isEnabled() || RenderListener.isOpenGLActive()) return
        val prevGraphics = RenderUtils.currentGraphics
        RenderUtils.currentGraphics = guiGraphics
        try {
            guiGraphics.nextStratum()
            renderContainerOverlay(screen)
            guiGraphics.nextStratum()
        } finally {
            RenderUtils.currentGraphics = prevGraphics
        }
    }

    /**
     * OpenGL path: called from RenderListener.hookRenderArray when a container screen is open.
     */
    fun onOpenGlContainerRender(screen: AbstractContainerScreen<*>) {
        if (!isEnabled() || !RenderListener.isOpenGLActive()) return
        renderContainerOverlay(screen)
    }

    private fun renderContainerOverlay(screen: AbstractContainerScreen<*>) {
        if (mc.level == null && mc.player == null) return

        val rawTitle = screen.title.string
        val cleanTitle = stripFormatting(rawTitle).trim()
        val isChest = screen.menu is ChestMenu
        val knownAuctionTitle = isAuctionScreenTitle(cleanTitle)
        if (!knownAuctionTitle && (!isChest || isStandardStorageTitle(cleanTitle))) {
            return
        }

        val candidateSlots = collectCandidateSlots(screen)
        if (candidateSlots.isEmpty()) return
        if (!knownAuctionTitle && candidateSlots.size < 2) return

        candidateSlots.sortBy { it.effectivePrice }
        val countToHighlight = minOf(maxSlots.toInt().coerceAtLeast(1), candidateSlots.size)

        val accessor = screen as? AbstractContainerScreenAccessor
        val left = accessor?.leftPos ?: ((screen.width - 176) / 2)
        val top = accessor?.topPos ?: ((screen.height - 166) / 2)

        val matrix = MatrixControl.matrix4fStack
        val pulse = (sin(System.currentTimeMillis() * 0.006) * 0.2 + 0.8).toFloat()

        for (idx in 0 until countToHighlight) {
            val itemData = candidateSlots[idx]
            val slotX = (left + itemData.slot.x).toFloat()
            val slotY = (top + itemData.slot.y).toFloat()

            val isTop1 = idx == 0
            val baseColor = if (isTop1) bestColor else highlightColor
            val fillCol = baseColor.with(a = (baseColor.a * pulse).toInt().coerceIn(0, 255))
            val borderCol = Color4b(
                baseColor.r,
                baseColor.g,
                baseColor.b,
                (235 * pulse).toInt().coerceIn(0, 255)
            )

            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = slotX - 1f,
                y = slotY - 1f,
                width = 18f,
                height = 18f,
                color = fillCol,
                radius = 2.5f,
                borderWidth = 1.5f,
                borderColor = borderCol,
                pipeline = ClientRenderPipeline.POPUP_RECT
            )

            if (showPriceBadge) {
                val displayPrice = if (unitPrice) itemData.effectivePrice else itemData.totalPrice
                val formatted = formatPrice(displayPrice)
                val font = Fonts.google_sans_medium
                val fontSize = 6.2f
                val textW = font.getWidth(formatted, fontSize)
                val textH = font.getHeight(fontSize)
                val badgeW = textW + 4f
                val badgeH = 7.5f
                val badgeX = slotX + 8f - badgeW * 0.5f
                val badgeY = (slotY - badgeH - 0.5f).coerceAtLeast(2f)

                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = badgeX,
                    y = badgeY,
                    width = badgeW,
                    height = badgeH,
                    color = Color4b(15, 15, 15, 215),
                    radius = 2f,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )

                font.drawString(
                    matrix = matrix,
                    text = formatted,
                    x = badgeX + 2f,
                    y = badgeY + ((badgeH - textH) * 0.5f).coerceAtLeast(0.5f),
                    size = fontSize,
                    color = if (isTop1) Color4b(255, 230, 100, 255) else Color4b.WHITE,
                    shadow = false,
                    pipeline = ClientRenderPipeline.POPUP_TEXT
                )
            }
        }
    }

    private fun collectCandidateSlots(screen: AbstractContainerScreen<*>): MutableList<AuctionSlot> {
        val slotsList = screen.menu.slots
        val containerSlots = when (val menu = screen.menu) {
            is ChestMenu -> menu.rowCount * 9
            else -> if (slotsList.size > 36) slotsList.size - 36 else slotsList.size
        }
        val maxSlotIndex = minOf(44, containerSlots - 1, slotsList.size - 1)
        if (maxSlotIndex < 0) return ArrayList(0)

        val candidateSlots = ArrayList<AuctionSlot>()
        for (i in 0..maxSlotIndex) {
            val slot = slotsList[i]
            if (!slot.isActive) continue
            val item = slot.item
            if (item.isEmpty) continue

            val parsed = parsePrice(item) ?: continue
            val effective = if (unitPrice) parsed.unitPrice else parsed.totalPrice
            if (effective > 0.0) {
                candidateSlots.add(AuctionSlot(slot, parsed.totalPrice, effective))
            }
        }
        return candidateSlots
    }

    private fun parsePrice(stack: ItemStack): ParsedPrice? {
        if (stack.isEmpty) return null
        val count = stack.count.coerceAtLeast(1)

        val lore = stack.get(DataComponents.LORE)
        if (lore != null && lore.lines.isNotEmpty()) {
            val loreLines = ArrayList<String>(lore.lines.size)
            for (line in lore.lines) {
                loreLines.add(line.string)
            }
            extractPriceFromLines(loreLines, count, server)?.let { return it }
        }

        val level = mc.level ?: return null
        return try {
            val tooltip = stack.getTooltipLines(Item.TooltipContext.of(level), mc.player, TooltipFlag.NORMAL)
            val tooltipLines = ArrayList<String>(tooltip.size)
            for (line in tooltip) {
                tooltipLines.add(line.string)
            }
            extractPriceFromLines(tooltipLines, count, server)
        } catch (_: Exception) {
            null
        }
    }

    internal fun stripFormatting(text: String): String {
        if (text.isEmpty()) return ""
        val withoutHex = HEX_COLOR_PATTERN.matcher(text).replaceAll("")
        return LEGACY_COLOR_PATTERN.matcher(withoutHex).replaceAll("")
    }

    internal fun isAuctionScreenTitle(rawTitle: String): Boolean {
        val clean = stripFormatting(rawTitle).trim()
        if (clean.isEmpty()) return false
        val lower = clean.lowercase(Locale.ROOT)
        return lower.contains("аукцион") ||
            lower.contains("поиск") ||
            lower.contains("маркет") ||
            lower.contains("рынок") ||
            lower.contains("биржа") ||
            lower.contains("auction") ||
            lower.contains("market") ||
            lower.contains("[ah]") ||
            clean.contains("ꈁꀀꈂꌲꈂꀁ")
    }

    internal fun isStandardStorageTitle(rawTitle: String): Boolean {
        val clean = stripFormatting(rawTitle).trim().lowercase(Locale.ROOT)
        return clean == "chest" ||
            clean == "large chest" ||
            clean == "ender chest" ||
            clean == "shulker box" ||
            clean == "barrel" ||
            clean == "сундук" ||
            clean == "большой сундук" ||
            clean == "эндер-сундук" ||
            clean == "эндер сундук" ||
            clean == "ящик шалкера" ||
            clean == "бочка"
    }

    internal fun extractPriceFromLines(
        lines: List<String>,
        itemCount: Int,
        serverMode: String = "Auto"
    ): ParsedPrice? {
        val safeCount = itemCount.coerceAtLeast(1)
        var explicitTotal: Double? = null
        var explicitUnit: Double? = null

        for (raw in lines) {
            val clean = stripFormatting(raw)
                .replace("¤", "")
                .replace("▍", "")
                .replace("┃", "")
                .trim()
            if (clean.isEmpty()) continue

            val keywordIdx = findPriceKeywordIndex(clean, serverMode)
            if (keywordIdx == -1) continue

            val value = extractValueAfterKeyword(clean, keywordIdx) ?: continue
            if (value <= 0.0 || !value.isFinite()) continue

            if (isUnitPriceLine(clean)) {
                if (explicitUnit == null) explicitUnit = value
            } else {
                if (explicitTotal == null) explicitTotal = value
            }
        }

        return when {
            explicitTotal != null && explicitUnit != null -> ParsedPrice(explicitTotal, explicitUnit)
            explicitTotal != null -> ParsedPrice(explicitTotal, explicitTotal / safeCount)
            explicitUnit != null -> ParsedPrice(explicitUnit * safeCount, explicitUnit)
            else -> null
        }
    }

    private fun normalizeHomoglyphs(lower: String): String {
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            sb.append(
                when (ch) {
                    'a' -> 'а'
                    'c' -> 'с'
                    'e' -> 'е'
                    'o' -> 'о'
                    'p' -> 'р'
                    'x' -> 'х'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private fun findPriceKeywordIndex(clean: String, serverMode: String): Int {
        val lower = clean.lowercase(Locale.ROOT)
        val norm = normalizeHomoglyphs(lower)

        val ruKeywords = arrayOf("цена", "цен", "стоим")
        for (kw in ruKeywords) {
            val idx = norm.indexOf(kw)
            if (idx != -1) return idx
        }

        if (serverMode == "Auto" || serverMode == "FunTime") {
            val cenIdx = lower.indexOf("cen")
            if (cenIdx != -1) return cenIdx
        }

        if (serverMode == "Auto") {
            val priceIdx = lower.indexOf("price")
            if (priceIdx != -1) return priceIdx
            val costIdx = lower.indexOf("cost")
            if (costIdx != -1) return costIdx
        }

        return -1
    }

    private fun isUnitPriceLine(clean: String): Boolean {
        val norm = normalizeHomoglyphs(clean.lowercase(Locale.ROOT))
        return norm.contains("за 1") ||
            norm.contains("за ед") ||
            norm.contains("за шт") ||
            norm.contains("/шт") ||
            norm.contains("/ед") ||
            norm.contains("per 1") ||
            norm.contains("per item") ||
            norm.contains("each")
    }

    private fun extractValueAfterKeyword(clean: String, keywordIdx: Int): Double? {
        var target = clean.substring(keywordIdx)
        val colonIdx = target.indexOf(':')
        if (colonIdx != -1 && colonIdx + 1 < target.length) {
            val afterColon = target.substring(colonIdx + 1)
            if (PRICE_TOKEN_PATTERN.matcher(afterColon).find()) {
                target = afterColon
            }
        } else {
            // Strip phrases like "за 1 шт" when no colon separates keyword and value
            target = STRIP_UNIT_PREFIX_PATTERN.matcher(target).replaceAll(" ")
        }

        val matcher = PRICE_TOKEN_PATTERN.matcher(target)
        while (matcher.find()) {
            val numRaw = matcher.group(1) ?: continue
            val suffix = matcher.group(2)
            val parsed = parseNumericToken(numRaw, suffix) ?: continue
            if (parsed > 0.0 && parsed.isFinite()) {
                return parsed
            }
        }
        return null
    }

    internal fun parseNumericToken(rawNumber: String, suffix: String? = null): Double? {
        val compact = rawNumber.replace(Regex("""[\s\u00A0\u202F'’]"""), "")
        if (compact.isEmpty()) return null

        val multiplier = when (suffix?.lowercase(Locale.ROOT)?.trimEnd('.')) {
            "k", "к", "тыс" -> 1_000.0
            "m", "м", "млн" -> 1_000_000.0
            "b", "т", "млрд" -> 1_000_000_000.0
            else -> 1.0
        }

        val normalized = normalizeSeparators(compact, hasMultiplier = multiplier > 1.0) ?: return null
        val base = normalized.toDoubleOrNull() ?: return null
        val result = base * multiplier
        return if (result.isFinite() && result > 0.0) result else null
    }

    private fun normalizeSeparators(compact: String, hasMultiplier: Boolean): String? {
        val dots = compact.count { it == '.' }
        val commas = compact.count { it == ',' }

        return when {
            dots == 0 && commas == 0 -> compact
            dots > 1 && commas == 0 -> compact.replace(".", "")
            commas > 1 && dots == 0 -> compact.replace(",", "")
            dots >= 1 && commas >= 1 -> {
                val lastDot = compact.lastIndexOf('.')
                val lastComma = compact.lastIndexOf(',')
                val decIdx = maxOf(lastDot, lastComma)
                val fracDigits = compact.length - decIdx - 1
                if (fracDigits in 1..2 || (hasMultiplier && fracDigits in 1..3)) {
                    val intPart = compact.substring(0, decIdx).replace(".", "").replace(",", "")
                    val fracPart = compact.substring(decIdx + 1)
                    "$intPart.$fracPart"
                } else {
                    compact.replace(".", "").replace(",", "")
                }
            }
            else -> {
                // Single '.' or ','
                val sepIdx = compact.indexOfFirst { it == '.' || it == ',' }
                val left = compact.substring(0, sepIdx)
                val right = compact.substring(sepIdx + 1)
                if (right.isEmpty()) return left
                if (!hasMultiplier && right.length == 3 && left.isNotEmpty() && left != "0") {
                    left + right
                } else {
                    "$left.$right"
                }
            }
        }
    }

    internal fun formatPrice(price: Double): String {
        return when {
            price >= 1_000_000_000.0 -> "%.1fB".format(Locale.US, price / 1_000_000_000.0)
            price >= 1_000_000.0 -> "%.1fM".format(Locale.US, price / 1_000_000.0)
            price >= 1_000.0 -> "%.1fk".format(Locale.US, price / 1_000.0)
            abs(price - price.roundToLong()) < 0.05 -> price.roundToLong().toString()
            else -> "%.1f".format(Locale.US, price)
        }
    }
}
