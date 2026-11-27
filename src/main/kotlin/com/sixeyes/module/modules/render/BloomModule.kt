package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.module.Module

/**
 * BloomModule: Cinematic multi-scale Dual-Kawase bloom and HDR glow.
 */
object BloomModule : Module(
    name = "Bloom",
    category = RENDER,
    description = "Cinematic multi-scale Dual-Kawase glow with HDR tone mapping",
    subCategory = SubCategory.COSMETIC
) {
    val strength by number(
        name = "Strength",
        value = 100.0,
        min = 0.0,
        max = 250.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Overall intensity of bloom glow"
    )

    val halo by number(
        name = "Halo",
        value = 100.0,
        min = 0.0,
        max = 250.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Wide ambient halo radius"
    )

    val spread by number(
        name = "Spread",
        value = 115.0,
        min = 50.0,
        max = 200.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Sampling spread of the blur filter"
    )

    val saturation by number(
        name = "Saturation",
        value = 115.0,
        min = 0.0,
        max = 200.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Color saturation of the bloom"
    )

    val threshold by number(
        name = "Threshold",
        value = 0.4,
        min = 0.0,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "Minimum brightness to trigger bloom"
    )
}
