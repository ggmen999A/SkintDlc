package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.module.Module

/**
 * MotionBlurModule: Temporal frame accumulation with FPS-independent decay.
 */
object MotionBlurModule : Module(
    name = "MotionBlur",
    category = RENDER,
    description = "Temporal camera motion blur with FPS-independent decay",
    subCategory = SubCategory.COSMETIC
) {
    val strength by number(
        name = "Strength",
        value = 45.0,
        min = 5.0,
        max = 85.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Temporal trail intensity"
    )

    fun strengthFactor(): Float {
        val fps = mc.fps.coerceAtLeast(10)
        val normalized = (strength / 100.0).coerceIn(0.05, 0.85)
        return kotlin.math.min(0.95, Math.pow(normalized, 60.0 / fps)).toFloat()
    }
}
