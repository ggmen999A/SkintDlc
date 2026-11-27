package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.module.Module

object ScreensModule : Module(
    name = "Screens",
    category = RENDER,
    description = "Glass redesign of vanilla screens: server list, status screens, options & menus",
    subCategory = SubCategory.CLIENT
) {
    val serverList by boolean(
        name = "Server List",
        value = true,
        description = "Glass redesign of the multiplayer server list"
    )

    val statusScreens by boolean(
        name = "Status Screens",
        value = true,
        description = "Glass redesign of connect, disconnect and level loading screens"
    )

    val optionsScreens by boolean(
        name = "Options & Menus",
        value = true,
        description = "Glass redesign of options, controls and sound menus"
    )

    init {
        state = true
    }
}

