package com.sixeyes.module

import com.sixeyes.client.extensions.OTHER
import com.sixeyes.module.modules.other.OptimizerModule
import net.minecraft.client.renderer.WeatherEffectRenderer
import net.minecraft.client.renderer.state.level.WeatherRenderState
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OptimizerModuleTest {

    @AfterTest
    fun tearDown() {
        OptimizerModule.setEnabled(false, notify = false)
        OptimizerModule.reset()
    }

    @Test
    fun `OptimizerModule metadata and settings belong to Other category`() {
        assertEquals("Optimizer", OptimizerModule.name)
        assertEquals(OTHER, OptimizerModule.category)
        assertTrue(OptimizerModule.settings.isNotEmpty())
        assertFalse(OptimizerModule.isEnabled())
    }

    @Test
    fun `Optimizations stay inactive while module is disabled`() {
        OptimizerModule.setEnabled(false, notify = false)
        assertFalse(OptimizerModule.shouldSimplifyItemClusters())
        assertFalse(OptimizerModule.shouldSkipParticleAdd(99999))
        assertFalse(OptimizerModule.shouldFastBlur())
        assertFalse(OptimizerModule.shouldFastHudSurface())
        assertFalse(OptimizerModule.shouldSkipVignette())
        assertFalse(OptimizerModule.shouldSkipStars())
        assertEquals(OptimizerModule.CloudMode.VANILLA, OptimizerModule.activeCloudMode())
        assertEquals(OptimizerModule.HudBlurMode.VANILLA, OptimizerModule.activeHudBlurMode())
        assertFalse(OptimizerModule.shouldCancelWeatherExtract())
    }

    @Test
    fun `GPU, HUD, particle and cloud optimizations activate when module is enabled`() {
        OptimizerModule.setEnabled(true, notify = false)
        assertTrue(OptimizerModule.shouldSimplifyItemClusters())
        assertTrue(OptimizerModule.shouldFastBlur())
        assertTrue(OptimizerModule.shouldFastHudSurface())
        assertTrue(OptimizerModule.shouldSkipVignette())
        assertTrue(OptimizerModule.shouldSkipStars())
        assertEquals(OptimizerModule.CloudMode.FAST, OptimizerModule.activeCloudMode())
        assertEquals(OptimizerModule.HudBlurMode.FAST, OptimizerModule.activeHudBlurMode())
        assertFalse(OptimizerModule.shouldSkipParticleAdd(100))
        assertTrue(OptimizerModule.shouldSkipParticleAdd(OptimizerModule.maxParticles.toInt()))
    }

    @Test
    fun `Weather thinning halves column lists in Light mode without modifying game options`() {
        OptimizerModule.setEnabled(true, notify = false)
        val state = WeatherRenderState()
        for (i in 0 until 10) {
            state.rainColumns.add(WeatherEffectRenderer.ColumnInstance(i, 0, i, 0, 0f, 0f, 0))
            state.snowColumns.add(WeatherEffectRenderer.ColumnInstance(i, 0, i, 0, 0f, 0f, 0))
        }

        OptimizerModule.thinWeatherState(state)
        assertEquals(5, state.rainColumns.size)
        assertEquals(5, state.snowColumns.size)
    }
}
