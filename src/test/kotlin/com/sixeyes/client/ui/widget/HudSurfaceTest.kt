package com.sixeyes.client.ui.widget

import org.joml.Matrix4f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HudSurfaceTest {

    @Test
    fun `computeScreenUv maps identity screen quad with flipped OpenGL V`() {
        val uv = HudSurface.computeScreenUv(
            matrix = Matrix4f().identity(),
            x = 100f,
            y = 50f,
            width = 200f,
            height = 100f,
            screenW = 1000f,
            screenH = 500f
        )

        assertEquals(0.10f, uv.u0, 1e-5f)
        assertEquals(0.90f, uv.v0, 1e-5f)
        assertEquals(0.30f, uv.u1, 1e-5f)
        assertEquals(0.70f, uv.v1, 1e-5f)
    }

    @Test
    fun `computeScreenUv honors scaled matrix around pivot`() {
        val matrix = Matrix4f()
            .translate(100f, 100f, 0f)
            .scale(0.5f, 0.5f, 1f)
            .translate(-100f, -100f, 0f)

        val uv = HudSurface.computeScreenUv(
            matrix = matrix,
            x = 100f,
            y = 100f,
            width = 200f,
            height = 100f,
            screenW = 1000f,
            screenH = 500f
        )

        assertEquals(0.10f, uv.u0, 1e-5f)
        assertEquals(0.80f, uv.v0, 1e-5f)
        assertEquals(0.20f, uv.u1, 1e-5f)
        assertEquals(0.70f, uv.v1, 1e-5f)
    }

    @Test
    fun `hudSurfaceAlpha lowers opacity with glass intensity and backdrop blur`() {
        val defaultBlurAlpha = UIColors.hudSurfaceAlpha(alpha = 255, blurActive = true, glassIntensity = 0.55f)
        val fallbackAlpha = UIColors.hudSurfaceAlpha(alpha = 255, blurActive = false, glassIntensity = 0.55f)
        val maxGlassAlpha = UIColors.hudSurfaceAlpha(alpha = 255, blurActive = true, glassIntensity = 1.0f)

        assertTrue(defaultBlurAlpha < fallbackAlpha, "Blurred glass surface should be more translucent than fallback fill")
        assertTrue(maxGlassAlpha < defaultBlurAlpha, "Higher glass intensity should increase translucency")
        assertTrue(defaultBlurAlpha in 40..130, "Default blurred glass alpha=$defaultBlurAlpha should stay semi-transparent")
        assertEquals(0, UIColors.hudSurfaceAlpha(alpha = 0, blurActive = true, glassIntensity = 0.55f))
    }
}
