package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.ClickGuiScreen
import com.sixeyes.module.Module
import com.sixeyes.module.setting.BooleanSetting
import net.minecraft.client.gui.screens.TitleScreen

object ClickGuiModule : Module(
    name = "ClickGUI",
    category = RENDER,
    description = "Material 3 DropDown Graphical User Interface",
    key = InputConstants.KEY_RSHIFT,
    subCategory = SubCategory.CLIENT
) {
    enum class SubcategoryStyle(val displayName: String) {
        DEFAULT("Default"),
        NEW_YEAR("Retro New Year")
    }

    val subcategoryStyle by enum(
        name = "Subcategory Style",
        defaultValue = SubcategoryStyle.DEFAULT,
        nameMapper = { it.displayName },
        description = "Retro holiday accents for ClickGUI and HUD, including subcategory tabs"
    )

    val blur by boolean(
        name = "Background Blur",
        value = true,
        description = "Blur and dim background behind the GUI"
    )

    val blurStrength by number(
        name = "Blur Strength",
        value = 9.0,
        min = 1.0,
        max = 10.0,
        step = 1.0,
        precision = 0,
        description = "Minecraft menu blur strength (1-10)"
    )

    val panelAlpha by number(
        name = "Panel Alpha",
        value = 165.0,
        min = 40.0,
        max = 255.0,
        description = "Transparency of category panels"
    )

    val showHud by boolean(
        name = "Show HUD in GUI",
        value = false,
        description = "Show HUD widgets and editor while ClickGUI is open"
    )

    val sounds by boolean(
        name = "Sounds",
        value = true,
        description = "Play audio click feedback when interacting with GUI"
    )

    val snowfall by boolean(
        name = "Holiday Snowfall",
        value = true,
        description = "Falling snow particle animation in Retro New Year style"
    )

    val snowCaps by boolean(
        name = "Snow Caps",
        value = true,
        description = "Fluffy frosted snow caps on category panels in Retro New Year style"
    )

    val fairyLights by boolean(
        name = "Fairy Lights",
        value = true,
        description = "Twinkling retro holiday garland on ClickGUI top bar"
    )

    val holidaySounds by boolean(
        name = "Holiday Chimes",
        value = true,
        description = "Festive audio chimes when clicking modules and tabs in Retro New Year style"
    )

    enum class GirlSetting(val displayName: String) {
        NONE("None"),
        GIRL_PNG("Girl.png"),
        GIRL_GIF("Girl.gif"),
        CUSTOM("Custom")
    }

    val girlSetting by enum(
        name = "Girl Setting",
        defaultValue = GirlSetting.GIRL_PNG,
        nameMapper = { it.displayName },
        description = "Anime girl mascot overlay in ClickGUI"
    )

    val girlScale by number(
        name = "Girl Scale",
        value = 0.85,
        min = 0.4,
        max = 1.6,
        step = 0.05,
        precision = 2,
        description = "Mascot size scale"
    )

    val girlAlpha by number(
        name = "Girl Alpha",
        value = 255.0,
        min = 30.0,
        max = 255.0,
        step = 5.0,
        precision = 0,
        description = "Mascot opacity (0-255)"
    )

    val girlBreathing by boolean(
        name = "Girl Breathing",
        value = true,
        description = "Subtle idle sway and breathing animation for the mascot"
    )

    val girlInGame by boolean(
        name = "Girl In Game",
        value = false,
        description = "Keep mascot visible in HUD during gameplay"
    )

    val showFriendsListSetting = BooleanSetting(
        name = "Friend List Card",
        defaultValue = true,
        description = "Show Friend List card in ClickGUI"
    )
    var showFriendsList by register(showFriendsListSetting)

    @Suppress("SENSELESS_COMPARISON")
    override fun onEnable() {
        if (mc.gui == null) return
        val screen = mc.gui.screen()
        if (screen == null || screen is TitleScreen) {
            ClickGuiScreen.parentScreen = screen
            mc.gui.setScreen(ClickGuiScreen)
        } else {
            setEnabled(false)
        }
    }

    @Suppress("SENSELESS_COMPARISON")
    override fun onDisable() {
        if (mc.gui == null) return
        if (mc.gui.screen() is ClickGuiScreen) {
            val parent = ClickGuiScreen.parentScreen
            ClickGuiScreen.parentScreen = null
            mc.gui.setScreen(parent)
        }
    }
}
