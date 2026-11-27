package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.module.Module

object CameraClipModule : Module(
    name = "CameraClip",
    category = RENDER,
    description = "Lets third-person camera pass through walls & adjust distance (useful inside traps/plasts)",
    subCategory = SubCategory.COSMETIC
) {
    val noClip by boolean(
        name = "No Clip",
        value = true,
        description = "Ignore block collisions in third-person view"
    )

    val distance by number(
        name = "Distance",
        value = 4.0,
        min = 1.5,
        max = 10.0,
        step = 0.25,
        precision = 2,
        description = "Third-person camera distance"
    )
}
