package com.sixeyes.client.ui.widget

import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.module.modules.render.InterfaceModule
import com.sixeyes.module.modules.render.ClickGuiModule
import kotlin.math.sin

object UIColors {
    // Vintage Holiday Palette (Deep royal ruby, velvet pine, and sparkling champagne gold)
    val festivePine = Color4b(18, 54, 34, 255)
    val festiveEmerald = Color4b(26, 92, 56, 255)
    val festiveRuby = Color4b(212, 32, 63, 255)
    val festiveCrimson = Color4b(146, 16, 42, 255)
    val festiveGold = Color4b(255, 204, 102, 255)
    val festiveGoldWarm = Color4b(236, 168, 68, 255)
    val festiveSnow = Color4b(246, 250, 255, 255)
    val festiveIce = Color4b(185, 230, 255, 255)

    val isRetroNewYear: Boolean
        get() = ClickGuiModule.subcategoryStyle == ClickGuiModule.SubcategoryStyle.NEW_YEAR

    fun hudSurfaceAlpha(
        alpha: Int = 255,
        blurActive: Boolean = false,
        glassIntensity: Float = InterfaceModule.glassySetting.toFloat()
    ): Int {
        val clamped = alpha.coerceIn(0, 255)
        val glass = glassIntensity.coerceIn(0f, 1f)
        // Keep a readable floor so HUD panels never dissolve into bright world
        // backgrounds (sunsets, snow) even at maximum glassiness.
        val opacity = if (blurActive) {
            0.60f - glass * 0.22f
        } else {
            0.88f - glass * 0.26f
        }
        return (clamped * opacity.coerceIn(0.35f, 0.95f)).toInt().coerceIn(0, 255)
    }

    // HUD and UI colors follow the palette selected in ClickGUI (M3Theme.current)
    fun primary(alpha: Int = 255): Color4b =
        M3Theme.current.primary.alpha(alpha.coerceIn(0, 255))

    fun secondary(alpha: Int = 255): Color4b =
        M3Theme.current.secondary.alpha(alpha.coerceIn(0, 255))

    fun festiveAccent(alpha: Int = 255): Color4b =
        M3Theme.current.tertiary.alpha(alpha.coerceIn(0, 255))

    fun activeAccent(alpha: Int = 255): Color4b =
        M3Theme.current.primary.alpha(alpha.coerceIn(0, 255))

    fun blur(alpha: Int = 255): Color4b =
        M3Theme.current.surfaceContainerHigh.alpha(hudSurfaceAlpha(alpha, blurActive = true))

    fun widgetBlur(alpha: Int = 255): Color4b =
        M3Theme.current.surfaceContainerLow.alpha(hudSurfaceAlpha(alpha, blurActive = false))

    fun backgroundBlur(alpha: Int = 255): Color4b =
        M3Theme.current.surfaceContainer.alpha(hudSurfaceAlpha(alpha, blurActive = true))

    fun textColor(alpha: Int = 255): Color4b =
        M3Theme.current.onSurface.alpha(alpha.coerceIn(0, 255))

    fun inactiveTextColor(alpha: Int = 255): Color4b =
        M3Theme.current.onSurfaceVariant.alpha(alpha.coerceIn(0, 255))

    // Semantic status colors, independent of the selected theme.
    fun positiveColor(alpha: Int = 255): Color4b =
        Color4b(130, 255, 130, alpha.coerceIn(0, 255))

    fun middleColor(alpha: Int = 255): Color4b =
        Color4b(255, 200, 95, alpha.coerceIn(0, 255))

    fun negativeColor(alpha: Int = 255): Color4b =
        Color4b(255, 80, 80, alpha.coerceIn(0, 255))

    fun gradient(index: Int, alpha: Int = 255): Color4b {
        val speed = 15
        val time = System.currentTimeMillis() / speed + index
        var angle = (time % 360L).toInt()
        angle = (if (angle > 180) 360 - angle else angle) + 180
        val colors = arrayOf(primary(alpha), secondary(alpha))
        val colorIndex = (angle / 360f * colors.size).toInt().coerceAtMost(colors.size - 1)
        val nextIndex = if (colorIndex == colors.size - 1) 0 else colorIndex + 1
        val progress = (angle / 360f * colors.size) - colorIndex
        return interpolate(colors[colorIndex], colors[nextIndex], 1f - progress.coerceIn(0f, 1f))
    }

    fun interpolate(to: Color4b, from: Color4b, amount: Float): Color4b {
        val factor = amount.coerceIn(0f, 1f)
        val r = (to.r + (from.r - to.r) * factor).toInt().coerceIn(0, 255)
        val g = (to.g + (from.g - to.g) * factor).toInt().coerceIn(0, 255)
        val b = (to.b + (from.b - to.b) * factor).toInt().coerceIn(0, 255)
        val a = (to.a + (from.a - to.a) * factor).toInt().coerceIn(0, 255)
        return Color4b(r, g, b, a)
    }

    fun flashingColor(flashColor: Color4b, defaultColor: Color4b, alpha: Float = 1f): Color4b {
        val time = (System.currentTimeMillis() % 1000L) / 1000.0
        val flashFactor = (sin(time * Math.PI * 2.0) * 0.5 + 0.5).toFloat()
        val r = (flashColor.r * flashFactor + defaultColor.r * (1f - flashFactor)).toInt().coerceIn(0, 255)
        val g = (flashColor.g * flashFactor + defaultColor.g * (1f - flashFactor)).toInt().coerceIn(0, 255)
        val b = (flashColor.b * flashFactor + defaultColor.b * (1f - flashFactor)).toInt().coerceIn(0, 255)
        val a = (alpha * 255f).toInt().coerceIn(0, 255)
        return Color4b(r, g, b, a)
    }
}
