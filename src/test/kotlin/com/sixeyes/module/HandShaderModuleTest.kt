package com.sixeyes.module

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.module.modules.render.HandShaderModule
import com.sixeyes.module.setting.EnumSetting
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HandShaderModuleTest {

    @AfterTest
    fun tearDown() {
        HandShaderModule.setEnabled(false, notify = false)
        HandShaderModule.reset()
    }

    @Test
    fun `HandShaderModule belongs to Render category and exposes shader settings`() {
        assertEquals("HandShader", HandShaderModule.name)
        assertEquals(RENDER, HandShaderModule.category)
        assertFalse(HandShaderModule.isEnabled())
        assertTrue(HandShaderModule.settings.size >= 15)
        assertEquals(10, HandShaderModule.Style.entries.size)
    }

    @Test
    fun `Glow quality Off disables glow pass cleanly`() {
        @Suppress("UNCHECKED_CAST")
        val glowSetting = HandShaderModule.settings.first { it.name == "Glow Blur" } as EnumSetting<HandShaderModule.GlowQuality>
        glowSetting.selectByName("Quarter")
        assertTrue(HandShaderModule.effectiveGlowStrength() > 0f)

        glowSetting.selectByName("Off")
        assertEquals(0f, HandShaderModule.effectiveGlowStrength())
        glowSetting.selectByName("Quarter")
    }

    @Test
    fun `HandShaderModule supports 4 render modes and target filtering`() {
        assertEquals(4, HandShaderModule.RenderMode.entries.size)
        assertEquals(5, HandShaderModule.TargetMode.entries.size)
        assertTrue(HandShaderModule.depthCheck)
        assertTrue(HandShaderModule.filterMaps)
    }

    @Test
    fun `HandShader 3_0 features and palette presets are properly registered`() {
        assertEquals(8, HandShaderModule.PalettePreset.entries.size)
        assertEquals(3, HandShaderModule.GlintMode.entries.size)
        assertTrue(HandShaderModule.smartSegmentation)
        assertTrue(HandShaderModule.weaponTrails)
        assertTrue(HandShaderModule.customGlint)
        assertTrue(HandShaderModule.combatOverheat)
        assertTrue(HandShaderModule.critShockwave)
    }
}
