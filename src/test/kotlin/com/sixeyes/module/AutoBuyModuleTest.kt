package com.sixeyes.module

import com.sixeyes.module.modules.other.autobuy.engine.ConfirmationSolver
import com.sixeyes.module.modules.other.autobuy.filter.AutoBuyServer
import com.sixeyes.module.modules.other.autobuy.filter.AutoBuyTarget
import com.sixeyes.module.modules.other.autobuy.filter.ItemSpecification
import com.sixeyes.module.modules.other.autobuy.filter.presets.ServerPresets
import com.sixeyes.module.modules.other.autobuy.market.MarketPriceTracker
import com.sixeyes.module.modules.other.autobuy.safety.BalanceTracker
import com.sixeyes.module.modules.other.autobuy.safety.CaptchaGuard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AutoBuyModuleTest {

    @Test
    fun `ConfirmationSolver detects confirmation GUI titles across FunTime, HolyWorld, and FillCube`() {
        assertTrue(ConfirmationSolver.isConfirmationTitle("Подтверждение покупки"))
        assertTrue(ConfirmationSolver.isConfirmationTitle("Покупка предмета"))
        assertTrue(ConfirmationSolver.isConfirmationTitle("Подтвердите действие"))
        assertTrue(ConfirmationSolver.isConfirmationTitle("Confirm Purchase"))
        assertTrue(ConfirmationSolver.isConfirmationTitle("Приобретение лота"))

        assertFalse(ConfirmationSolver.isConfirmationTitle("Аукцион"))
        assertFalse(ConfirmationSolver.isConfirmationTitle("Большой сундук"))
        assertFalse(ConfirmationSolver.isConfirmationTitle("Поиск: Алмазы"))
    }

    @Test
    fun `BalanceTracker parses scoreboard balance strings in diverse formats`() {
        val b1 = BalanceTracker.parseBalanceFromText("Баланс: 1,500,000$")
        assertNotNull(b1)
        assertEquals(1_500_000.0, b1, 1e-6)

        val b2 = BalanceTracker.parseBalanceFromText("§6Монеты: §f250.000")
        assertNotNull(b2)
        assertEquals(250_000.0, b2, 1e-6)

        val b3 = BalanceTracker.parseBalanceFromText("Филики: 50")
        assertNotNull(b3)
        assertEquals(50.0, b3, 1e-6)

        val b4 = BalanceTracker.parseBalanceFromText("Balance: $12.5k")
        assertNotNull(b4)
        assertEquals(12_500.0, b4, 1e-6)

        BalanceTracker.setBalanceManual(100_000.0)
        assertTrue(BalanceTracker.canAfford(50_000.0))
        assertTrue(BalanceTracker.canAfford(100_000.0))
        assertFalse(BalanceTracker.canAfford(100_001.0))
    }

    @Test
    fun `CaptchaGuard detects screen and chat challenge patterns`() {
        CaptchaGuard.reset()
        assertFalse(CaptchaGuard.isAlarmTriggered)

        assertTrue(CaptchaGuard.checkScreen("Проверка на бота"))
        assertTrue(CaptchaGuard.isAlarmTriggered)

        CaptchaGuard.reset()
        assertTrue(CaptchaGuard.checkScreen("Выберите изумруд"))
        assertTrue(CaptchaGuard.isAlarmTriggered)

        CaptchaGuard.reset()
        assertTrue(CaptchaGuard.checkChatMessage("Пожалуйста, введите капчу в чат: 7892"))
        assertTrue(CaptchaGuard.isAlarmTriggered)

        CaptchaGuard.reset()
        assertFalse(CaptchaGuard.checkScreen("Аукционы"))
        assertFalse(CaptchaGuard.isAlarmTriggered)
    }

    @Test
    fun `MarketPriceTracker calculates median, P25, and relative discount`() {
        MarketPriceTracker.clear()
        val item = "Сфера Афины"

        MarketPriceTracker.recordPrice(item, 1_000_000.0)
        MarketPriceTracker.recordPrice(item, 2_000_000.0)
        MarketPriceTracker.recordPrice(item, 3_000_000.0)

        val median = MarketPriceTracker.getMedian(item)
        assertNotNull(median)
        assertEquals(2_000_000.0, median, 1e-6)

        // 1.2M is 40% discount from 2.0M median -> should pass >= 25% discount check
        assertTrue(MarketPriceTracker.isDiscounted(item, 1_200_000.0, minDiscountPercent = 25.0))
        // 1.8M is 10% discount from 2.0M median -> should fail >= 25% discount check
        assertFalse(MarketPriceTracker.isDiscounted(item, 1_800_000.0, minDiscountPercent = 25.0))
    }

    @Test
    fun `ServerPresets loads meta targets for FunTime, HolyWorld, and FillCube`() {
        val ft = ServerPresets.getPresetsForServer(AutoBuyServer.FUNTIME)
        assertTrue(ft.isNotEmpty())
        assertTrue(ft.any { it.name.contains("Афины") })
        assertTrue(ft.any { it.name.contains("Титана") })
        assertTrue(ft.any { it.name.contains("Трапка") })
        assertTrue(ft.any { it.name.contains("Дезориентация") })

        val hw = ServerPresets.getPresetsForServer(AutoBuyServer.HOLYWORLD)
        assertTrue(hw.isNotEmpty())
        assertTrue(hw.any { it.name.contains("Stinger") })
        assertTrue(hw.any { it.name.contains("Cerber") })
        assertTrue(hw.any { it.name.contains("Динамитный бур") })
        assertTrue(hw.any { it.name.contains("Удлиненный динамит") })

        val fc = ServerPresets.getPresetsForServer(AutoBuyServer.FILLCUBE)
        assertTrue(fc.isNotEmpty())
        assertTrue(fc.any { it.name.contains("Талисман призрака") })
        assertTrue(fc.any { it.name.contains("Безумие кролика") })
        assertTrue(fc.any { it.name.contains("Амулет защиты") })
        assertTrue(fc.any { it.name.contains("Амулет сопротивления") })
        assertTrue(fc.any { it.name.contains("Амулет поглощения") })
        assertTrue(fc.any { it.name.contains("Спавнер") })
        assertTrue(fc.any { it.name.contains("Свиток") })
        assertTrue(fc.any { it.name.contains("Зелье силы") })
    }

    @Test
    fun `ConfirmationSolver solves confirmation slots from packet items list`() {
        // FunTime fixed slot 11
        val emptyList = List(27) { net.minecraft.world.item.ItemStack.EMPTY }
        assertEquals(null, ConfirmationSolver.findConfirmSlotInItems(emptyList, AutoBuyServer.FUNTIME))
    }
}
