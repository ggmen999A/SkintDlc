package com.sixeyes.module

import com.sixeyes.module.modules.other.AuctionHelperModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuctionHelperModuleTest {

    @Test
    fun `stripFormatting removes legacy and hex codes cleanly`() {
        assertEquals("Цена: $100,000", AuctionHelperModule.stripFormatting("§a§lЦена: §f$100,000§r"))
        assertEquals("$ Ценa $250 000", AuctionHelperModule.stripFormatting("§x§5§5§f§f§5§5$ Ценa §x§f§f§a§a§0§0$250 000"))
        assertEquals("Market", AuctionHelperModule.stripFormatting("&#12ABEFMarket"))
    }

    @Test
    fun `auction and storage screen title checks distinguish auction GUIs from vanilla chests`() {
        assertTrue(AuctionHelperModule.isAuctionScreenTitle("§6[☃] Аукционы"))
        assertTrue(AuctionHelperModule.isAuctionScreenTitle("ꈁꀀꈂꌲꈂꀁ"))
        assertTrue(AuctionHelperModule.isAuctionScreenTitle("Поиск: Алмазы"))
        assertTrue(AuctionHelperModule.isAuctionScreenTitle("Маркет (1/5)"))
        assertTrue(AuctionHelperModule.isAuctionScreenTitle("Auction House"))

        assertFalse(AuctionHelperModule.isAuctionScreenTitle("Large Chest"))
        assertFalse(AuctionHelperModule.isAuctionScreenTitle("Сундук"))

        assertTrue(AuctionHelperModule.isStandardStorageTitle("Large Chest"))
        assertTrue(AuctionHelperModule.isStandardStorageTitle("Сундук"))
        assertTrue(AuctionHelperModule.isStandardStorageTitle("Эндер-сундук"))
        assertFalse(AuctionHelperModule.isStandardStorageTitle("Магазин ресурсов"))
    }

    @Test
    fun `extractPriceFromLines parses FunTime SpookyTime HolyWorld ReallyWorld and suffix formats`() {
        // FunTime with Latin homoglyph 'a' and hex colors
        val funTime = AuctionHelperModule.extractPriceFromLines(
            listOf("§x§5§5§f§f§5§5$ Ценa §f$1,500,000", "Продавец: Steve9999999"),
            itemCount = 1,
            serverMode = "FunTime"
        )
        assertNotNull(funTime)
        assertEquals(1_500_000.0, funTime.totalPrice, 1e-6)
        assertEquals(1_500_000.0, funTime.unitPrice, 1e-6)

        // SpookyTime with dot thousands separator
        val spooky = AuctionHelperModule.extractPriceFromLines(
            listOf("$ Цена: $ 150.000"),
            itemCount = 1,
            serverMode = "SpookyTime"
        )
        assertNotNull(spooky)
        assertEquals(150_000.0, spooky.totalPrice, 1e-6)

        // HolyWorld unit-only price line on stack of 64 must not double-divide by 64
        val holyUnitOnly = AuctionHelperModule.extractPriceFromLines(
            listOf("▍ Цена за 1 ед.: 1 250$"),
            itemCount = 64,
            serverMode = "HolyWorld"
        )
        assertNotNull(holyUnitOnly)
        assertEquals(1_250.0, holyUnitOnly.unitPrice, 1e-6)
        assertEquals(80_000.0, holyUnitOnly.totalPrice, 1e-6)

        // HolyWorld both total and unit lines regardless of order
        val holyBoth = AuctionHelperModule.extractPriceFromLines(
            listOf("▍ Цена за 1 ед.: 1 000$", "▍ Цена: 64 000$"),
            itemCount = 64,
            serverMode = "HolyWorld"
        )
        assertNotNull(holyBoth)
        assertEquals(64_000.0, holyBoth.totalPrice, 1e-6)
        assertEquals(1_000.0, holyBoth.unitPrice, 1e-6)

        // Stack lot whose price is smaller than stack size (no colon before price)
        val cheapStack = AuctionHelperModule.extractPriceFromLines(
            listOf("Цена за 64 шт 32$"),
            itemCount = 64,
            serverMode = "Auto"
        )
        assertNotNull(cheapStack)
        assertEquals(32.0, cheapStack.totalPrice, 1e-6)
        assertEquals(0.5, cheapStack.unitPrice, 1e-6)

        // Ignore trailing IDs / player names on same line
        val withTrailingId = AuctionHelperModule.extractPriceFromLines(
            listOf("Цена: 500$ (lot #987654)"),
            itemCount = 1,
            serverMode = "ReallyWorld"
        )
        assertNotNull(withTrailingId)
        assertEquals(500.0, withTrailingId.totalPrice, 1e-6)

        // Suffixes & decimals
        val suffixK = AuctionHelperModule.extractPriceFromLines(listOf("Price: $12.5k"), 1, "Auto")
        assertNotNull(suffixK)
        assertEquals(12_500.0, suffixK.totalPrice, 1e-6)

        val suffixM = AuctionHelperModule.extractPriceFromLines(listOf("Стоимость: 1,5М монет"), 1, "Auto")
        assertNotNull(suffixM)
        assertEquals(1_500_000.0, suffixM.totalPrice, 1e-6)

        // Mixed European decimal separator and multi-dot thousands
        assertEquals(1500.5, AuctionHelperModule.parseNumericToken("1.500,50")!!, 1e-6)
        assertEquals(1_250_000.0, AuctionHelperModule.parseNumericToken("1.250.000")!!, 1e-6)

        // Noise lines without price keywords return null
        assertNull(AuctionHelperModule.extractPriceFromLines(listOf("Истекает через: 12ч 30м", "Продавец: Alex123"), 1, "Auto"))
    }

    @Test
    fun `formatPrice formats large and fractional values compactly`() {
        assertEquals("1.5B", AuctionHelperModule.formatPrice(1_500_000_000.0))
        assertEquals("2.5M", AuctionHelperModule.formatPrice(2_500_000.0))
        assertEquals("12.5k", AuctionHelperModule.formatPrice(12_500.0))
        assertEquals("500", AuctionHelperModule.formatPrice(500.0))
        assertEquals("0.5", AuctionHelperModule.formatPrice(0.5))
    }
}
