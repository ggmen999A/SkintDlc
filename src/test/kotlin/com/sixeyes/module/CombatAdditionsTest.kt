package com.sixeyes.module

import com.sixeyes.client.extensions.Category
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.module.modules.combat.AutoTotemModule
import com.sixeyes.module.modules.combat.SurroundModule
import com.sixeyes.module.modules.combat.TriggerBotModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CombatAdditionsTest {

    @Test
    fun `TriggerBotModule is registered with correct Legit category and defaults`() {
        assertEquals(Category.COMBAT, TriggerBotModule.category)
        assertEquals(SubCategory.LEGIT, TriggerBotModule.subCategory)
        assertEquals("TriggerBot", TriggerBotModule.name)

        assertTrue(TriggerBotModule.onlyCrits)
        assertTrue(TriggerBotModule.smartCrits)
        assertTrue(TriggerBotModule.weaponOnly)
        assertTrue(TriggerBotModule.checkShield)
        assertTrue(TriggerBotModule.playersOnly)
        assertEquals(0.95, TriggerBotModule.cooldownThreshold, 1e-4)
    }

    @Test
    fun `SurroundModule is registered with correct Protect category and defaults`() {
        assertEquals(Category.COMBAT, SurroundModule.category)
        assertEquals(SubCategory.PROTECT, SurroundModule.subCategory)
        assertEquals("Surround", SurroundModule.name)

        assertEquals(2.0, SurroundModule.blocksPerTick, 1e-4)
        assertEquals(50.0, SurroundModule.delay, 1e-4)
        assertTrue(SurroundModule.autoDisable)
        assertTrue(SurroundModule.centerPlayer)
    }

    @Test
    fun `AutoTotemModule has SwapBack and CrystalPredict options enabled`() {
        assertTrue(AutoTotemModule.swapBack)
        assertEquals("Smart", AutoTotemModule.swapBackMode)
        assertEquals(15.0, AutoTotemModule.swapBackHealth, 1e-4)

        assertTrue(AutoTotemModule.crystalPredict)
        assertEquals(5.5, AutoTotemModule.predictDistance, 1e-4)
    }
}
