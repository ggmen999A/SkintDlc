package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.ui.widget.DraggableManager
import com.sixeyes.client.ui.widget.WidgetManager
import com.sixeyes.module.Module
import com.sixeyes.module.setting.Setting

object InterfaceModule : Module(
    name = "Interface",
    category = RENDER,
    description = "Displays on-screen HUD widgets",
    subCategory = SubCategory.CLIENT
) {
    val WIDGET_NAMES = listOf(
        "Watermark",
        "Keybinds",
        "Potions",
        "Staffs",
        "Cooldowns",
        "Armor",
        "Target info",
        "Status bar",
        "Dynamic Island",
        "FPS",
        "BPS",
        "XYZ",
        "Session info"
    )

    val widgets by multiMode(
        name = "Widgets",
        value = WIDGET_NAMES.toSet(),
        modes = WIDGET_NAMES,
        description = "Enabled HUD widgets"
    )

    val targetHudStyle by mode(
        name = "TargetHUD Style",
        value = "Material 3 Bento",
        modes = listOf("Material 3 Bento", "Minimal Capsule", "Cyberpunk Neon"),
        description = "Visual design style for TargetHUD"
    )

    val scaleSetting by number(
        name = "Scale",
        value = 0.9,
        min = 0.6,
        max = 1.5,
        step = 0.05,
        precision = 2,
        description = "Scale of HUD elements"
    )

    val glassySetting by number(
        name = "Glassy",
        value = 0.55,
        min = 0.0,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "Frosted glass translucency intensity"
    )

    val blur by boolean(
        name = "Blur",
        value = true,
        description = "Backdrop blur behind HUD widgets (OpenGL)"
    )

    val blurRadius by number(
        name = "Blur Radius",
        value = 10.0,
        min = 2.0,
        max = 24.0,
        step = 1.0,
        precision = 0,
        description = "Backdrop blur softness radius"
    )

    val bloom by boolean(
        name = "Bloom",
        value = true,
        description = "Soft neon outer glow around HUD widgets"
    )

    val bloomStrength by number(
        name = "Bloom Strength",
        value = 0.75,
        min = 0.0,
        max = 1.5,
        step = 0.05,
        precision = 2,
        description = "Outer bloom glow intensity"
    )

    val glassPresetSetting = mode(
        name = "Glass Preset",
        value = "Custom",
        modes = listOf("Custom", "Frosted", "Neon", "Performance", "Vanilla"),
        description = "Apply a shared look preset to Glass HUD cards (Scoreboard, Hotbar)"
    )
    val glassPreset by glassPresetSetting

    val glassRadius by number(
        name = "Glass Radius",
        value = 9.0,
        min = 2.0,
        max = 16.0,
        step = 1.0,
        precision = 0,
        description = "Shared corner radius for Glass HUD cards"
    )

    val glassAlpha by number(
        name = "Glass Alpha",
        value = 255.0,
        min = 40.0,
        max = 255.0,
        step = 5.0,
        precision = 0,
        description = "Shared card opacity for Glass HUD cards"
    )

    val glassScale by number(
        name = "Glass Scale",
        value = 1.0,
        min = 0.75,
        max = 1.5,
        step = 0.05,
        precision = 2,
        description = "Shared scale for Glass HUD cards"
    )

    val offsetSetting by number(
        name = "Offset",
        value = 12.0,
        min = 5.0,
        max = 25.0,
        step = 1.0,
        precision = 0,
        description = "Widget spacing offset"
    )

    val locked by boolean(
        name = "Lock Positions",
        value = false,
        description = "Lock HUD widgets to prevent accidental dragging"
    )

    val clientName by mode(
        name = "Client Name",
        value = "Skint Client",
        modes = listOf("Skint Client", "Skint"),
        description = "Client name displayed in watermark"
    )

    val layoutPreset by mode(
        name = "Preset",
        value = "Custom",
        modes = listOf("Custom", "Competitive PvP", "Clean Minimal"),
        description = "Apply optimal widget arrangement preset"
    )

    val showRenderMetrics by boolean(
        name = "Render Metrics",
        value = false,
        description = "Show debug performance metrics (draw calls, verts, batches) in screen corner"
    )

    val gridSetting = boolean(
        name = "Grid",
        value = true,
        description = "Show visual alignment grid when dragging widgets"
    )
    var grid by gridSetting

    val gridSnapSetting = boolean(
        name = "Grid Snap",
        value = true,
        description = "Snap widgets to grid and guidelines while dragging"
    )
    var gridSnap by gridSnapSetting

    val gridSizeSetting by number(
        name = "Grid Size",
        value = 15.0,
        min = 8.0,
        max = 30.0,
        step = 1.0,
        precision = 0,
        description = "Spacing between grid lines in pixels"
    )

    val gridSize: Float
        get() = gridSizeSetting.toFloat()

    val scale: Float
        get() = scaleSetting.toFloat()

    val glassy: Float
        get() = (1.0 - glassySetting).toFloat()

    val offset: Float
        get() = offsetSetting.toFloat()

    init {
        state = true
    }

    override fun onEnable() {
        WidgetManager.load()
        DraggableManager.load()
        if (layoutPreset != "Custom") {
            DraggableManager.applyPreset(layoutPreset)
        }
    }

    override fun onDisable() {
        DraggableManager.save()
    }

    fun isWidgetActive(name: String): Boolean =
        state && widgets.contains(name)

    init {
        glassPresetSetting.addListener { applyGlassPreset(it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> setSharedSetting(name: String, value: T) {
        val setting = settings.firstOrNull { it.name == name } ?: return
        (setting as? Setting<T>)?.set(value)
    }

    /**
     * One-shot application of the Glass HUD look preset. Selecting "Custom"
     * keeps the current values untouched.
     */
    private fun applyGlassPreset(preset: String) {
        when (preset) {
            "Frosted" -> {
                setSharedSetting("Blur", true)
                setSharedSetting("Blur Radius", 12.0)
                setSharedSetting("Bloom", true)
                setSharedSetting("Bloom Strength", 0.55)
                setSharedSetting("Glassy", 0.65)
                setSharedSetting("Glass Radius", 10.0)
                setSharedSetting("Glass Alpha", 235.0)
            }
            "Neon" -> {
                setSharedSetting("Blur", true)
                setSharedSetting("Blur Radius", 8.0)
                setSharedSetting("Bloom", true)
                setSharedSetting("Bloom Strength", 1.2)
                setSharedSetting("Glassy", 0.8)
                setSharedSetting("Glass Radius", 12.0)
                setSharedSetting("Glass Alpha", 240.0)
            }
            "Performance" -> {
                setSharedSetting("Blur", false)
                setSharedSetting("Bloom", false)
                setSharedSetting("Glassy", 0.3)
                setSharedSetting("Glass Radius", 7.0)
                setSharedSetting("Glass Alpha", 255.0)
            }
            "Vanilla" -> {
                setSharedSetting("Blur", false)
                setSharedSetting("Bloom", false)
                setSharedSetting("Glassy", 0.15)
                setSharedSetting("Glass Radius", 4.0)
                setSharedSetting("Glass Alpha", 250.0)
            }
        }
    }
}
