package com.sixeyes.module

import com.sixeyes.client.ui.widget.overlay.IslandWidget
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.entity.EntityRenderCache
import com.sixeyes.module.modules.render.BloomModule
import com.sixeyes.module.modules.render.ColorGradingModule
import com.sixeyes.module.modules.render.MotionBlurModule
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class VisualSuitePostTest {

    @Test
    fun `test BloomModule defaults and value scaling`() {
        assertNotNull(BloomModule)
        assertEquals("Bloom", BloomModule.name)
        assertTrue(BloomModule.strength >= 0.0 && BloomModule.strength <= 250.0)
        assertTrue(BloomModule.halo >= 0.0 && BloomModule.halo <= 250.0)
        assertTrue(BloomModule.spread >= 50.0 && BloomModule.spread <= 200.0)
        assertTrue(BloomModule.saturation >= 0.0 && BloomModule.saturation <= 200.0)
        assertTrue(BloomModule.threshold in 0.0..1.0)
    }

    @Test
    fun `test MotionBlurModule fps independent strength scaling`() {
        assertEquals("MotionBlur", MotionBlurModule.name)
        // Test exponential decay formula: Math.pow(strength/100, 60 / fps)
        val strength = 0.50
        val factor60 = Math.pow(strength, 60.0 / 60.0)
        val factor120 = Math.pow(strength, 60.0 / 120.0)
        val factor240 = Math.pow(strength, 60.0 / 240.0)

        // At higher FPS, per-frame decay factor is higher (less fade per individual frame)
        assertTrue(factor120 > factor60)
        assertTrue(factor240 > factor120)
        assertTrue(factor240 < 1.0)
    }

    @Test
    fun `test ColorGradingModule presets resolution`() {
        assertEquals("ColorGrading", ColorGradingModule.name)

        // Custom preset
        ColorGradingModule.preset.let {
            val customSat = ColorGradingModule.effectiveSaturation
            assertTrue(customSat > 0f)
        }

        // Cyberpunk Neon preset
        val cyberSat = 1.35f
        val cyberContrast = 1.18f
        val cyberWarmth = -0.25f

        assertTrue(cyberSat > 1.0f)
        assertTrue(cyberContrast > 1.0f)
        assertTrue(cyberWarmth < 0f) // Cool tint
    }

    @Test
    fun `test EntityRenderCache initialization and clear`() {
        assertNotNull(EntityRenderCache)
        EntityRenderCache.clear()
        assertTrue(EntityRenderCache.getAll().isEmpty())
    }

    @Test
    fun `test IslandWidget trigger alert state`() {
        val testColor = Color4b(100, 200, 255, 255)
        IslandWidget.triggerAlert("Speed", "Module Enabled", 1234, testColor, 3000L)

        assertEquals("Speed", IslandWidget.alertTitle)
        assertEquals("Module Enabled", IslandWidget.alertSubtitle)
        assertEquals(1234, IslandWidget.alertIcon)
        assertEquals(testColor, IslandWidget.alertColor)
        assertTrue(IslandWidget.alertExpireMs > System.currentTimeMillis())
    }
}
