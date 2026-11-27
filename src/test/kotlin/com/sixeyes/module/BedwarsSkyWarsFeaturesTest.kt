package com.sixeyes.module

import com.sixeyes.client.extensions.Category
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.module.modules.combat.TriggerBotModule
import com.sixeyes.module.modules.player.BedwarsShopModule
import com.sixeyes.module.modules.player.ChestStealerModule
import com.sixeyes.module.modules.player.ScaffoldModule
import com.sixeyes.module.modules.player.VoidRescueModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BedwarsSkyWarsFeaturesTest {

    @Test
    fun `BedwarsShopModule has correct category and default presets`() {
        assertEquals("BedwarsShop", BedwarsShopModule.name)
        assertEquals(Category.PLAYER, BedwarsShopModule.category)
        assertEquals(SubCategory.PLAYER_ACTION, BedwarsShopModule.subCategory)
        assertFalse(BedwarsShopModule.isEnabled())

        assertEquals("Rush", BedwarsShopModule.preset)
        assertTrue(BedwarsShopModule.autoClose)
        assertEquals(30.0, BedwarsShopModule.delay, 1e-4)
        assertEquals(2.0, BedwarsShopModule.maxWoolPurchases, 1e-4)

        // Title detection
        val shopMethod = BedwarsShopModule::class.java.getDeclaredMethod("isBedwarsShop", String::class.java)
        shopMethod.isAccessible = true

        assertTrue(shopMethod.invoke(BedwarsShopModule, "Quick Buy / Быстрый закуп") as Boolean)
        assertTrue(shopMethod.invoke(BedwarsShopModule, "Item Shop") as Boolean)
        assertTrue(shopMethod.invoke(BedwarsShopModule, "Bed Wars Upgrades") as Boolean)
        assertFalse(shopMethod.invoke(BedwarsShopModule, "Chest") as Boolean)
    }

    @Test
    fun `VoidRescueModule has correct category and rescue strategies`() {
        assertEquals("VoidRescue", VoidRescueModule.name)
        assertEquals(Category.PLAYER, VoidRescueModule.category)
        assertEquals(SubCategory.PLAYER_ACTION, VoidRescueModule.subCategory)
        assertFalse(VoidRescueModule.isEnabled())

        assertTrue(VoidRescueModule.pearlSave)
        assertTrue(VoidRescueModule.blockClutch)
        assertTrue(VoidRescueModule.waterMlg)
        assertTrue(VoidRescueModule.silentRotation)
        assertEquals(2.5, VoidRescueModule.minFallDistance, 1e-4)
        assertEquals(28.0, VoidRescueModule.maxPearlDistance, 1e-4)
    }

    @Test
    fun `ChestStealerModule supports SkyWars mode and priority looting`() {
        assertEquals(Category.PLAYER, ChestStealerModule.category)
        assertTrue(ChestStealerModule.priorityLoot)
        assertTrue(ChestStealerModule.autoEquipArmor)
        assertEquals(128.0, ChestStealerModule.maxBlocks, 1e-4)
    }

    @Test
    fun `ScaffoldModule supports Eagle mode and sneak tick throttling`() {
        assertEquals("Scaffold", ScaffoldModule.name)
        assertEquals(2.0, ScaffoldModule.eagleSneakTicks, 1e-4)

        // Verify EAGLE enum value exists
        val modes = ScaffoldModule.Mode.entries.map { it.displayName }
        assertTrue(modes.contains("Eagle"))
        assertTrue(modes.contains("Fast"))
        assertTrue(modes.contains("Legit"))
    }

    @Test
    fun `TriggerBotModule supports 1_9+ and 1_8 modes with dedicated settings`() {
        assertEquals("TriggerBot", TriggerBotModule.name)
        assertEquals(Category.COMBAT, TriggerBotModule.category)
        assertEquals(SubCategory.LEGIT, TriggerBotModule.subCategory)

        // Check enum modes
        val modes = TriggerBotModule.Mode.entries.map { it.displayName }
        assertTrue(modes.contains("1.9+"))
        assertTrue(modes.contains("1.8"))

        assertEquals(TriggerBotModule.Mode.MODE_1_9, TriggerBotModule.mode)
        assertEquals(0.95, TriggerBotModule.cooldownThreshold, 1e-4)
        assertEquals(25.0, TriggerBotModule.randomDelay, 1e-4)
        assertTrue(TriggerBotModule.checkShield)

        // 1.8 defaults
        assertEquals(11.0, TriggerBotModule.minCps, 1e-4)
        assertEquals(15.0, TriggerBotModule.maxCps, 1e-4)
        assertTrue(TriggerBotModule.randomizeCps)
        assertEquals(35.0, TriggerBotModule.reactionDelay, 1e-4)
    }
}
