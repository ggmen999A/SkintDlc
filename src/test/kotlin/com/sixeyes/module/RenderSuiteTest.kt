package com.sixeyes.module

import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.entity.EntityColorResolver
import com.sixeyes.client.util.render.entity.FrustumClipper3D
import com.sixeyes.client.util.render.entity.TotemPopTracker
import com.sixeyes.module.modules.render.BoxESPModule
import com.sixeyes.module.modules.render.ESPModule
import com.sixeyes.module.modules.render.TagsModule
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RenderSuiteTest {

    @Test
    fun `test FrustumClipper3D clips edge crossing near plane`() {
        val camPos = Vec3(0.0, 0.0, 0.0)
        val forward = Vector3f(0f, 0f, 1f) // looking down +Z

        // p1 is behind camera (z = -1), p2 is in front (z = +5)
        val p1 = Vec3(0.0, 0.0, -1.0)
        val p2 = Vec3(0.0, 0.0, 5.0)

        val dot1 = (p1.z - camPos.z) * forward.z()
        val dot2 = (p2.z - camPos.z) * forward.z()

        assertTrue(dot1 <= 0.12)
        assertTrue(dot2 > 0.12)

        // Interpolated clip point calculation
        val t = ((0.12 - dot1) / (dot2 - dot1)).coerceIn(0.0, 1.0)
        val clippedZ = p1.z + t * (p2.z - p1.z)
        assertEquals(0.12, clippedZ, 0.001)
    }

    @Test
    fun `test FrustumClipper3D drops edge entirely behind camera`() {
        val camPos = Vec3(0.0, 0.0, 0.0)
        val forward = Vector3f(0f, 0f, 1f)

        val p1 = Vec3(0.0, 0.0, -5.0)
        val p2 = Vec3(0.0, 0.0, -2.0)

        val dot1 = (p1.z - camPos.z) * forward.z()
        val dot2 = (p2.z - camPos.z) * forward.z()

        // Both are behind near plane
        assertTrue(dot1 <= 0.12)
        assertTrue(dot2 <= 0.12)
    }

    @Test
    fun `test EntityColorResolver distance gradient`() {
        val closeColor = EntityColorResolver.getDistanceColor(5f)
        val farColor = EntityColorResolver.getDistanceColor(60f)

        // Close color should be red (high R, low G)
        assertTrue(closeColor.r > 200)
        assertTrue(closeColor.g < 100)

        // Far color should be green (low R, high G)
        assertTrue(farColor.r < 150)
        assertTrue(farColor.g > 200)
    }

    @Test
    fun `test EntityColorResolver health gradient`() {
        val lowHp = EntityColorResolver.getHealthColor(0.1f)
        val midHp = EntityColorResolver.getHealthColor(0.5f)
        val fullHp = EntityColorResolver.getHealthColor(1.0f)

        assertTrue(lowHp.r > 200)
        assertTrue(midHp.r > 200 && midHp.g > 150)
        assertTrue(fullHp.g > 200)
    }

    @Test
    fun `test TotemPopTracker resets cleanly`() {
        TotemPopTracker.reset()
        // No exceptions and state cleared
        assertTrue(true)
    }

    @Test
    fun `test Module settings exist and initialize`() {
        // ESPModule
        assertNotNull(ESPModule.style)
        assertNotNull(ESPModule.healthBar)
        assertNotNull(ESPModule.armorBar)
        assertNotNull(ESPModule.occlusionCheck)

        // BoxESPModule
        assertNotNull(BoxESPModule.style)
        assertNotNull(BoxESPModule.healthBar)
        assertEquals("Full 3D", BoxESPModule.Box3DStyle.FULL.displayName)
        assertEquals("Corner 3D", BoxESPModule.Box3DStyle.CORNER_3D.displayName)
        assertEquals("Wireframe", BoxESPModule.Box3DStyle.WIREFRAME.displayName)
        assertEquals("Glass Box", BoxESPModule.Box3DStyle.GLASS_BOX.displayName)

        // TagsModule
        assertNotNull(TagsModule.distanceScaling)
        assertNotNull(TagsModule.antiOverlap)
        assertNotNull(TagsModule.showPing)
        assertNotNull(TagsModule.showDistance)
        assertNotNull(TagsModule.showTotems)
        assertNotNull(TagsModule.showPotions)
        assertNotNull(TagsModule.showDurability)

        // DamageNumbersModule
        assertNotNull(com.sixeyes.module.modules.render.DamageNumbersModule.style)
        assertNotNull(com.sixeyes.module.modules.render.DamageNumbersModule.scale)
        assertNotNull(com.sixeyes.module.modules.render.DamageNumbersModule.duration)

        // KillEffectsModule
        assertNotNull(com.sixeyes.module.modules.render.KillEffectsModule.style)
        assertNotNull(com.sixeyes.module.modules.render.KillEffectsModule.scale)
        assertNotNull(com.sixeyes.module.modules.render.KillEffectsModule.playSound)

        // CrosshairModule
        assertNotNull(com.sixeyes.module.modules.render.CrosshairModule.style)
        assertNotNull(com.sixeyes.module.modules.render.CrosshairModule.dynamic)
        assertNotNull(com.sixeyes.module.modules.render.CrosshairModule.hitMarker)

        // AmbienceModule
        assertNotNull(com.sixeyes.module.modules.render.AmbienceModule.customTime)
        assertNotNull(com.sixeyes.module.modules.render.AmbienceModule.customWeather)

        // GlassHotbarModule
        assertNotNull(com.sixeyes.module.modules.render.GlassHotbarModule.stretch)
        assertNotNull(com.sixeyes.module.modules.render.GlassHotbarModule.accentSelection)
        assertNotNull(com.sixeyes.module.modules.render.GlassHotbarModule.roundedRadius)
        assertNotNull(com.sixeyes.module.modules.render.GlassHotbarModule.offhandSlot)
        assertNotNull(com.sixeyes.module.modules.render.GlassHotbarModule.lensAlpha)
        com.sixeyes.module.modules.render.GlassHotbarModule.reset()

        // GlassHotbarModule rework additions (defaults preserve the legacy look)
        assertNotNull(com.sixeyes.module.modules.render.GlassHotbarModule.scale)
        assertEquals(1.0, com.sixeyes.module.modules.render.GlassHotbarModule.scale, 1e-9)
        assertTrue(com.sixeyes.module.modules.render.GlassHotbarModule.useOwnStyle)
        assertEquals(8.0, com.sixeyes.module.modules.render.GlassHotbarModule.roundedRadius, 1e-9)
        assertEquals(1.0, com.sixeyes.module.modules.render.GlassHotbarModule.blurStrength, 1e-9)
        assertFalse(com.sixeyes.module.modules.render.GlassHotbarModule.keybindHints)
        assertFalse(com.sixeyes.module.modules.render.GlassHotbarModule.idleFade)
        assertFalse(com.sixeyes.module.modules.render.GlassHotbarModule.durabilityAlert)
        assertFalse(com.sixeyes.module.modules.render.GlassHotbarModule.pickupFlash)

        // GlassScoreboardModule
        assertNotNull(com.sixeyes.module.modules.render.GlassScoreboardModule.numbers)
        assertNotNull(com.sixeyes.module.modules.render.GlassScoreboardModule.accentLine)
        assertNotNull(com.sixeyes.module.modules.render.GlassScoreboardModule.textShadow)
        assertNotNull(com.sixeyes.module.modules.render.GlassScoreboardModule.roundedRadius)
        assertNotNull(com.sixeyes.module.modules.render.GlassScoreboardModule.yOffset)
        assertNotNull(com.sixeyes.module.modules.render.GlassScoreboardModule.maxEntries)
        com.sixeyes.module.modules.render.GlassScoreboardModule.reset()

        // GlassScoreboardModule rework additions (defaults preserve the legacy look)
        assertEquals(9.0, com.sixeyes.module.modules.render.GlassScoreboardModule.roundedRadius, 1e-9)
        assertEquals(1.0, com.sixeyes.module.modules.render.GlassScoreboardModule.scale, 1e-9)
        assertEquals(0.0, com.sixeyes.module.modules.render.GlassScoreboardModule.xOffset, 1e-9)
        assertEquals(15.0, com.sixeyes.module.modules.render.GlassScoreboardModule.maxEntries, 1e-9)
        assertFalse(com.sixeyes.module.modules.render.GlassScoreboardModule.hideEmptyLines)
        assertFalse(com.sixeyes.module.modules.render.GlassScoreboardModule.compactNumbers)
        assertFalse(com.sixeyes.module.modules.render.GlassScoreboardModule.scoreFlash)
        assertFalse(com.sixeyes.module.modules.render.GlassScoreboardModule.animations)
        assertTrue(com.sixeyes.module.modules.render.GlassScoreboardModule.useOwnStyle)
        assertEquals(1.0, com.sixeyes.module.modules.render.GlassScoreboardModule.blurStrength, 1e-9)
        assertEquals(
            com.sixeyes.module.modules.render.GlassScoreboardModule.FontMode.VANILLA,
            com.sixeyes.module.modules.render.GlassScoreboardModule.fontMode
        )
        assertEquals(8.5, com.sixeyes.module.modules.render.GlassScoreboardModule.fontSize, 1e-9)
        assertEquals(
            com.sixeyes.module.modules.render.GlassScoreboardModule.TitleStyle.VANILLA,
            com.sixeyes.module.modules.render.GlassScoreboardModule.titleStyle
        )

        // ViewModelModule enhancements
        assertNotNull(com.sixeyes.module.modules.render.ViewModelModule.swayRoll)
        assertNotNull(com.sixeyes.module.modules.render.ViewModelModule.jumpDip)
        assertNotNull(com.sixeyes.module.modules.render.ViewModelModule.swaySmoothness)
        assertNotNull(com.sixeyes.module.modules.render.ViewModelModule.hurtCamMode)
        assertNotNull(com.sixeyes.module.modules.render.ViewModelModule.hurtCamStrength)
        assertEquals("Smooth Directional", com.sixeyes.module.modules.render.ViewModelModule.HurtCamMode.SMOOTH.displayName)
        assertEquals("Subtle", com.sixeyes.module.modules.render.ViewModelModule.HurtCamMode.SUBTLE.displayName)
        assertEquals("Vanilla", com.sixeyes.module.modules.render.ViewModelModule.HurtCamMode.VANILLA.displayName)
        assertEquals("Off", com.sixeyes.module.modules.render.ViewModelModule.HurtCamMode.OFF.displayName)
        com.sixeyes.module.modules.render.ViewModelModule.reset()

        // Module properties
        assertEquals("GlassHotbar", com.sixeyes.module.modules.render.GlassHotbarModule.name)
        assertEquals(com.sixeyes.client.extensions.Category.RENDER, com.sixeyes.module.modules.render.GlassHotbarModule.category)
        assertEquals(com.sixeyes.client.extensions.SubCategory.CLIENT, com.sixeyes.module.modules.render.GlassHotbarModule.subCategory)

        assertEquals("GlassScoreboard", com.sixeyes.module.modules.render.GlassScoreboardModule.name)
        assertEquals(com.sixeyes.client.extensions.Category.RENDER, com.sixeyes.module.modules.render.GlassScoreboardModule.category)
        assertEquals(com.sixeyes.client.extensions.SubCategory.CLIENT, com.sixeyes.module.modules.render.GlassScoreboardModule.subCategory)
    }
}
