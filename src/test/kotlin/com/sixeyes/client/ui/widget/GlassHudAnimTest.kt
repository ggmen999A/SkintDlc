package com.sixeyes.client.ui.widget

import com.sixeyes.client.util.other.color.Color4b
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GlassHudAnimTest {

    @Test
    fun `test easeOutCubic endpoints and clamping`() {
        assertEquals(0f, GlassHudAnim.easeOutCubic(0f), 1e-4f)
        assertEquals(1f, GlassHudAnim.easeOutCubic(1f), 1e-4f)
        assertEquals(0.875f, GlassHudAnim.easeOutCubic(0.5f), 1e-4f)
        assertEquals(0f, GlassHudAnim.easeOutCubic(-3f), 1e-4f)
        assertEquals(1f, GlassHudAnim.easeOutCubic(3f), 1e-4f)
    }

    @Test
    fun `test pulse stays within unit range`() {
        for (i in 0 until 50) {
            val t = i * 137L
            val v = GlassHudAnim.pulse(t, 1000L)
            assertTrue(v in 0f..1f)
        }
        assertEquals(1f, GlassHudAnim.pulse(123L, 0L))
    }

    @Test
    fun `test panel reveal reports done state until begun`() {
        val reveal = PanelReveal(durationMs = 300L)
        assertEquals(1f, reveal.factor())
        reveal.begin()
        // Immediately after begin the factor must still be near the start of
        // the curve (definitely below the finished value).
        assertTrue(reveal.factor() < 1f)
        reveal.reset()
        assertEquals(1f, reveal.factor())
    }

    @Test
    fun `test panel reveal with zero duration completes instantly`() {
        val reveal = PanelReveal(durationMs = 0L)
        reveal.begin()
        assertEquals(1f, reveal.factor())
    }

    @Test
    fun `test idle fade disabled while never noted or timeout disabled`() {
        val tracker = IdleFadeTracker()
        assertEquals(1f, tracker.alphaFactor(3000L, 900L, 0.45f))
        tracker.note()
        assertEquals(1f, tracker.alphaFactor(0L, 900L, 0.45f))
        tracker.reset()
        assertEquals(1f, tracker.alphaFactor(3000L, 900L, 0.45f))
    }

    @Test
    fun `test change flash lifecycle`() {
        val flash = ChangeFlash(durationMs = 10_000L)
        assertEquals(0f, flash.factor("unknown"))
        flash.trigger("a")
        flash.trigger("b")
        assertTrue(flash.factor("a") > 0.99f)
        assertTrue(flash.factor("b") > 0.99f)
        flash.prune(setOf("a"))
        assertEquals(0f, flash.factor("b"))
        assertTrue(flash.factor("a") > 0.99f)
        flash.clear()
        assertEquals(0f, flash.factor("a"))
    }
}

class GlassHudStyleTest {

    private val shared = GlassHudStyles.SharedLook(
        radius = 9.0,
        alpha = 255.0,
        scale = 1.0,
        blur = true,
        bloom = true,
        bloomStrength = 0.75,
        accent = Color4b(0x66CCFFFF)
    )

    @Test
    fun `test own style overrides radius scale and blur strength`() {
        val style = GlassHudStyles.resolve(useOwn = true, ownRadius = 12.0, ownScale = 1.2, ownBlurStrength = 0.5, shared = shared)
        assertEquals(12f, style.radius, 1e-4f)
        assertEquals(1.2f, style.scale, 1e-4f)
        assertEquals(0.5f, style.blurStrength, 1e-4f)
        assertEquals(255, style.alpha)
        assertEquals(shared.accent.argb, style.accent.argb)
    }

    @Test
    fun `test shared style inherited when useOwn disabled`() {
        val style = GlassHudStyles.resolve(useOwn = false, ownRadius = 12.0, ownScale = 1.2, ownBlurStrength = 0.5, shared = shared)
        assertEquals(9f, style.radius, 1e-4f)
        assertEquals(1f, style.scale, 1e-4f)
        assertEquals(1f, style.blurStrength, 1e-4f)
    }

    @Test
    fun `test values clamped to safe ranges`() {
        val style = GlassHudStyles.resolve(useOwn = true, ownRadius = 99.0, ownScale = 9.0, ownBlurStrength = 9.0, shared = shared)
        assertEquals(16f, style.radius, 1e-4f)
        assertEquals(2f, style.scale, 1e-4f)
        assertEquals(1.5f, style.blurStrength, 1e-4f)

        val low = GlassHudStyles.resolve(useOwn = true, ownRadius = -1.0, ownScale = 0.1, ownBlurStrength = -1.0, shared = shared)
        assertEquals(2f, low.radius, 1e-4f)
        assertEquals(0.5f, low.scale, 1e-4f)
        assertEquals(0f, low.blurStrength, 1e-4f)
    }

    @Test
    fun `test shared look flags propagate`() {
        val noBlur = shared.copy(blur = false, bloom = false, bloomStrength = 0.0)
        val style = GlassHudStyles.resolve(useOwn = false, ownRadius = 9.0, ownScale = 1.0, shared = noBlur)
        assertFalse(style.blur)
        assertFalse(style.bloom)
        assertEquals(0f, style.bloomStrength, 1e-4f)
    }
}
