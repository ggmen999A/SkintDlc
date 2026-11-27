package com.sixeyes.module

import com.sixeyes.client.extensions.Category
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.module.modules.combat.AutoArmorModule
import com.sixeyes.module.modules.movement.SafeWalkModule
import com.sixeyes.module.modules.movement.StepModule
import com.sixeyes.module.modules.player.AutoToolModule
import com.sixeyes.module.modules.player.FastExpModule
import com.sixeyes.module.modules.player.MiddleClickFriendModule
import com.sixeyes.module.modules.render.AmbienceModule
import com.sixeyes.module.setting.KeybindSetting
import net.minecraft.world.entity.EquipmentSlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UtilityModulesTest {

    @Test
    fun `AutoArmorModule has correct metadata and defaults`() {
        assertEquals("AutoArmor", AutoArmorModule.name)
        assertEquals(Category.COMBAT, AutoArmorModule.category)
        assertEquals(SubCategory.PROTECT, AutoArmorModule.subCategory)

        assertEquals(100.0, AutoArmorModule.delay, 1e-4)
        assertFalse(AutoArmorModule.onlyInInv)
        assertFalse(AutoArmorModule.noMove)
        assertFalse(AutoArmorModule.preferElytra)
        assertTrue(AutoArmorModule.elytraPriority)
        assertTrue(AutoArmorModule.saveLowDurability)
        assertEquals(5.0, AutoArmorModule.minDurability, 1e-4)
        assertFalse(AutoArmorModule.blastPriority)

        // Slot mapping tests
        assertEquals(5, AutoArmorModule.getArmorMenuSlot(EquipmentSlot.HEAD))
        assertEquals(6, AutoArmorModule.getArmorMenuSlot(EquipmentSlot.CHEST))
        assertEquals(7, AutoArmorModule.getArmorMenuSlot(EquipmentSlot.LEGS))
        assertEquals(8, AutoArmorModule.getArmorMenuSlot(EquipmentSlot.FEET))
    }

    @Test
    fun `MiddleClickFriendModule has correct metadata and defaults`() {
        assertEquals("MiddleClickFriend", MiddleClickFriendModule.name)
        assertEquals(Category.PLAYER, MiddleClickFriendModule.category)
        assertEquals(SubCategory.PLAYER_ACTION, MiddleClickFriendModule.subCategory)

        assertEquals(KeybindSetting.encodeMouseButton(2), MiddleClickFriendModule.button)
        assertTrue(MiddleClickFriendModule.cancelEvent)
        assertEquals(5.0, MiddleClickFriendModule.raytraceReach, 1e-4)
        assertTrue(MiddleClickFriendModule.sound)
    }

    @Test
    fun `FastExpModule has correct metadata and defaults`() {
        assertEquals("FastExp", FastExpModule.name)
        assertEquals(Category.PLAYER, FastExpModule.category)
        assertEquals(SubCategory.PLAYER_ACTION, FastExpModule.subCategory)

        assertEquals("Toggle", FastExpModule.activationMode)
        assertEquals("Silent Packet", FastExpModule.throwMode)
        assertEquals(90.0, FastExpModule.pitch, 1e-4)
        assertEquals(50.0, FastExpModule.delay, 1e-4)
        assertTrue(FastExpModule.stopOnFullRepair)
        assertEquals(100.0, FastExpModule.repairThreshold, 1e-4)
        assertTrue(FastExpModule.checkOffhand)
        assertTrue(FastExpModule.fromInventory)
        assertTrue(FastExpModule.autoDisable)
    }

    @Test
    fun `StepModule has correct metadata and defaults`() {
        assertEquals("Step", StepModule.name)
        assertEquals(Category.MOVEMENT, StepModule.category)
        assertEquals(SubCategory.BASIC, StepModule.subCategory)

        assertEquals(1.0, StepModule.stepHeight, 1e-4)
        assertFalse(StepModule.reverseStep)
        assertTrue(StepModule.disableInLiquid)
        assertTrue(StepModule.disableOnSneak)
    }

    @Test
    fun `SafeWalkModule has correct metadata and defaults`() {
        assertEquals("SafeWalk", SafeWalkModule.name)
        assertEquals(Category.MOVEMENT, SafeWalkModule.category)
        assertEquals(SubCategory.BASIC, SafeWalkModule.subCategory)

        assertTrue(SafeWalkModule.onlyOnGround)
        assertFalse(SafeWalkModule.onlyWithBlocks)
        assertEquals(1.0, SafeWalkModule.fallCheckHeight, 1e-4)
        assertFalse(SafeWalkModule.pitchTrigger)
        assertEquals(60.0, SafeWalkModule.minPitch, 1e-4)
    }

    @Test
    fun `AutoToolModule has correct metadata and defaults`() {
        assertEquals("AutoTool", AutoToolModule.name)
        assertEquals(Category.PLAYER, AutoToolModule.category)
        assertEquals(SubCategory.PLAYER_ACTION, AutoToolModule.subCategory)

        assertTrue(AutoToolModule.swapBack)
        assertTrue(AutoToolModule.saveDurability)
        assertEquals(3.0, AutoToolModule.minDurability, 1e-4)
        assertTrue(AutoToolModule.switchOnAttack)
        assertTrue(AutoToolModule.preferAxeOnShield)
    }

    @Test
    fun `AmbienceModule has correct metadata and defaults`() {
        assertEquals("Ambience", AmbienceModule.name)
        assertEquals(Category.RENDER, AmbienceModule.category)
        assertEquals(SubCategory.COSMETIC, AmbienceModule.subCategory)

        assertTrue(AmbienceModule.customTime)
        assertEquals("Night", AmbienceModule.timeMode)
        assertEquals(18000.0, AmbienceModule.time, 1e-4)
        assertEquals(20.0, AmbienceModule.cycleSpeed, 1e-4)
    }
}
