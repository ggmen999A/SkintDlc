package com.sixeyes.module

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.util.inventory.QuickItemUseExecutor
import com.sixeyes.module.modules.other.HealthResolverModule
import com.sixeyes.module.modules.render.PredictionsModule
import com.sixeyes.module.setting.KeybindSetting
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReallyWorldFeaturesTest {

    @Test
    fun `HealthResolver parses ReallyWorld and HolyWorld scoreboard strings cleanly`() {
        assertEquals("20 ❤", HealthResolverModule.stripFormatting("§c§l20 §4❤"))
        assertEquals("18.5 ♥", HealthResolverModule.stripFormatting("&#FF335518.5 &#AA0000♥"))

        assertEquals(20.0f, HealthResolverModule.parseHealthNumber("20 ❤"))
        assertEquals(18.5f, HealthResolverModule.parseHealthNumber("18.5 ♥"))
        assertEquals(16.5f, HealthResolverModule.parseHealthNumber("16,5"))
        assertEquals(15.5f, HealthResolverModule.parseHealthNumber("15.5 / 20"))
        assertNull(HealthResolverModule.parseHealthNumber("❤"))

        val rwHp = HealthResolverModule.parseObjectiveValue(
            objectiveTitle = "§c❤",
            objectiveName = "health",
            isHeartsRender = false,
            formattedText = "§c19.5 §4❤",
            rawValue = 19,
            allowNeutralBelowName = true
        )
        assertNotNull(rwHp)
        assertEquals(19.5f, rwHp, 1e-4f)

        val hwFallback = HealthResolverModule.parseObjectiveValue(
            objectiveTitle = "§4Здоровье",
            objectiveName = "sb_hp",
            isHeartsRender = true,
            formattedText = "",
            rawValue = 17,
            allowNeutralBelowName = true
        )
        assertEquals(17.0f, hwFallback)

        // Must ignore non-health below-name objectives like ping or kills
        val pingObj = HealthResolverModule.parseObjectiveValue(
            objectiveTitle = "Ping",
            objectiveName = "ping",
            isHeartsRender = false,
            formattedText = "§a42 ms",
            rawValue = 42,
            allowNeutralBelowName = true
        )
        assertNull(pingObj)
    }

    @Test
    fun `KeybindSetting supports mouse buttons without colliding with keyboard or unknown`() {
        val mmb = KeybindSetting.encodeMouseButton(2)
        val m4 = KeybindSetting.encodeMouseButton(3)
        val m5 = KeybindSetting.encodeMouseButton(4)

        assertTrue(KeybindSetting.isMouseButton(mmb))
        assertTrue(KeybindSetting.isMouseButton(m4))
        assertFalse(KeybindSetting.isMouseButton(InputConstants.UNKNOWN.value))
        assertFalse(KeybindSetting.isMouseButton(InputConstants.KEY_G))

        assertEquals(2, KeybindSetting.decodeMouseButton(mmb))
        assertEquals("MMB", KeybindSetting.formatKey(mmb))
        assertEquals("MOUSE4", KeybindSetting.formatKey(m4))
        assertEquals("MOUSE5", KeybindSetting.formatKey(m5))
        assertEquals("NONE", KeybindSetting.formatKey(InputConstants.UNKNOWN.value))

        assertEquals(mmb, KeybindSetting.parseKey("mmb"))
        assertEquals(m4, KeybindSetting.parseKey("MOUSE4"))
        assertEquals(KeybindSetting.encodeMouseButton(1), KeybindSetting.parseKey("RMB"))
    }

    @Test
    fun `PredictionsModule physics matches MC 26_3 throwable and arrow tick order`() {
        // Ender pearl in air: gravity 0.03 applied before 0.99 drag
        val pearlProfile = PredictionsModule.PhysicsProfile(
            gravity = 0.03,
            airDrag = 0.99,
            waterDrag = 0.80,
            arrowOrder = false
        )
        val (pPos, pVel) = PredictionsModule.stepPhysics(Vec3.ZERO, Vec3(1.0, 0.0, 0.0), inWater = false, pearlProfile)
        assertEquals(0.99, pVel.x, 1e-6)
        assertEquals(-0.03 * 0.99, pVel.y, 1e-6)
        assertEquals(0.99, pPos.x, 1e-6)

        // Arrow in water: drag 0.60 applied before 0.05 gravity
        val arrowProfile = PredictionsModule.PhysicsProfile(
            gravity = 0.05,
            airDrag = 0.99,
            waterDrag = 0.60,
            arrowOrder = true
        )
        val (aPos, aVel) = PredictionsModule.stepPhysics(Vec3.ZERO, Vec3(1.0, 0.0, 0.0), inWater = true, arrowProfile)
        assertEquals(1.0, aPos.x, 1e-6)
        assertEquals(0.60, aVel.x, 1e-6)
        assertEquals(-0.05, aVel.y, 1e-6)

        // Splash potion throw velocity with -20 pitch offset looking horizontally (pitch = 0, yaw = 0 -> +Z & slightly up)
        val potionVel = PredictionsModule.computeInitialVelocity(
            yaw = 0f,
            pitch = 0f,
            pitchOffset = -20f,
            speed = 0.5,
            shooterVel = Vec3.ZERO,
            shooterOnGround = true
        )
        assertTrue(potionVel.y > 0.0)
        assertTrue(potionVel.z > 0.0)
    }

    @Test
    fun `QuickItemUseExecutor exposes expected use modes and starts idle`() {
        val executor = QuickItemUseExecutor()
        assertFalse(executor.isBusy())
        assertFalse(QuickItemUseExecutor.isAnyBusy())
        assertFalse(QuickItemUseExecutor.isAnyMovementPaused())
        assertEquals("Legit", QuickItemUseExecutor.UseMode.LEGIT.toString())
        assertEquals("Silent", QuickItemUseExecutor.UseMode.SILENT.toString())
        assertEquals(listOf(QuickItemUseExecutor.UseMode.LEGIT, QuickItemUseExecutor.UseMode.SILENT), QuickItemUseExecutor.UseMode.entries)
    }
}
