package com.sixeyes.client.ui.widget

import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.module.modules.render.InterfaceModule
import kotlin.math.roundToInt

/**
 * Resolved visual style for a Glass HUD card. Shared values come from the
 * InterfaceModule "Glass HUD" group; modules can override radius, scale and
 * blur strength when their "Use Own Style" option is enabled.
 */
data class GlassHudStyle(
    val radius: Float,
    val alpha: Int,
    val scale: Float,
    val blur: Boolean,
    val blurStrength: Float,
    val bloom: Boolean,
    val bloomStrength: Float,
    val accent: Color4b
)

object GlassHudStyles {

    /**
     * Snapshot of the shared look. Kept as an explicit data holder so the
     * resolution logic stays unit-testable without module singletons.
     */
    data class SharedLook(
        val radius: Double,
        val alpha: Double,
        val scale: Double,
        val blur: Boolean,
        val bloom: Boolean,
        val bloomStrength: Double,
        val accent: Color4b
    )

    fun sharedLook(): SharedLook = SharedLook(
        radius = InterfaceModule.glassRadius,
        alpha = InterfaceModule.glassAlpha,
        scale = InterfaceModule.glassScale,
        blur = InterfaceModule.blur,
        bloom = InterfaceModule.bloom,
        bloomStrength = InterfaceModule.bloomStrength,
        accent = M3Theme.currentPrimary
    )

    fun resolve(
        useOwn: Boolean,
        ownRadius: Double,
        ownScale: Double,
        ownBlurStrength: Double = 1.0,
        shared: SharedLook = sharedLook()
    ): GlassHudStyle = GlassHudStyle(
        radius = (if (useOwn) ownRadius else shared.radius).coerceIn(2.0, 16.0).toFloat(),
        alpha = shared.alpha.coerceIn(0.0, 255.0).roundToInt(),
        scale = (if (useOwn) ownScale else shared.scale).coerceIn(0.5, 2.0).toFloat(),
        blur = shared.blur,
        blurStrength = (if (useOwn) ownBlurStrength else 1.0).coerceIn(0.0, 1.5).toFloat(),
        bloom = shared.bloom,
        bloomStrength = shared.bloomStrength.coerceIn(0.0, 1.5).toFloat(),
        accent = shared.accent
    )
}
