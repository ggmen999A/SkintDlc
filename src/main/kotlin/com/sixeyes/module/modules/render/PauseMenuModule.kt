package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.module.Module

object PauseMenuModule : Module(
    name = "PauseMenu",
    category = RENDER,
    description = "Themed pause screen with glass buttons and session info",
    subCategory = SubCategory.CLIENT
) {
    val showInfo by boolean(
        name = "Show Info",
        value = true,
        description = "Server, ping, players and session time in the pause menu"
    )

    val glow by boolean(
        name = "Accent Glow",
        value = true,
        description = "Accent tinted glow behind the pause menu"
    )

    init {
        state = true
    }
}
