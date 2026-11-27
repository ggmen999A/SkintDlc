package com.sixeyes.client.ui.screens

import com.sixeyes.client.gui.material.ClickGuiScreen
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.module.modules.render.ScreensModule
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.AbstractSliderButton
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.StringWidget
import net.minecraft.client.gui.components.events.ContainerEventHandler
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen
import net.minecraft.client.gui.screens.PauseScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.options.OptionsScreen
import net.minecraft.client.gui.screens.options.OptionsSubScreen
import net.minecraft.client.gui.screens.packs.PackSelectionScreen
import net.minecraft.client.gui.screens.telemetry.TelemetryInfoScreen
import java.util.WeakHashMap

/**
 * Styling & header orchestration for options, controls, keybinds, language,
 * resource packs, sound, video, accessibility, telemetry, and credits screens.
 */
object OptionScreensDesign {

    private val minContentTopY = WeakHashMap<Screen, Int>()

    private val keyIcons = mapOf(
        // Main options categories
        "options.fov" to LucideIcons.EYE,
        "options.skinCustomisation" to LucideIcons.USER,
        "options.sounds" to LucideIcons.SETTINGS,
        "options.video" to LucideIcons.PLAY_DEMO,
        "options.controls" to LucideIcons.GAMEPAD,
        "options.language" to LucideIcons.LANGUAGES,
        "options.chat" to LucideIcons.PUZZLE,
        "options.resourcepack" to LucideIcons.LAYERS,
        "options.accessibility" to LucideIcons.ACCESSIBILITY,
        "options.online" to LucideIcons.GLOBE,
        "options.telemetry" to LucideIcons.ACTIVITY,
        "options.credits_and_attribution" to LucideIcons.SPARKLES,
        "options.mouse_settings" to LucideIcons.GAUGE,
        "options.keybinds" to LucideIcons.KEYBOARD,
        "controls.keybinds" to LucideIcons.KEYBOARD,
        "controls.resetAll" to LucideIcons.REFRESH,
        "selectWorld.resourcePacks.openFolder" to LucideIcons.FOLDER,
        "pack.openFolder" to LucideIcons.FOLDER,
        "gui.done" to LucideIcons.CHECK,
        "gui.back" to LucideIcons.CHECK,
        "gui.cancel" to LucideIcons.X,
        "gui.reset" to LucideIcons.REFRESH
    )

    private val primaryKeys = setOf("gui.done", "gui.back", "gui.proceed")
    private val dangerKeys = setOf("gui.cancel", "gui.reset", "controls.resetAll")

    fun isActive(): Boolean = ScreensModule.isEnabled() && ScreensModule.optionsScreens

    fun isOptionScreen(screen: Screen): Boolean {
        if (!isActive()) return false
        if (screen is TitleScreen ||
            screen is PauseScreen ||
            screen is ClickGuiScreen ||
            screen is ChatScreen ||
            screen is AbstractContainerScreen<*>
        ) {
            return false
        }
        if (screen is OptionsScreen ||
            screen is OptionsSubScreen ||
            screen is PackSelectionScreen ||
            screen is TelemetryInfoScreen ||
            screen is CreditsAndAttributionScreen
        ) {
            return true
        }
        val name = screen.javaClass.simpleName
        return name.contains("Options") ||
            name.contains("Settings") ||
            name.contains("Controls") ||
            name.contains("KeyBinds") ||
            name.contains("Language") ||
            name.contains("Skin") ||
            name.contains("Audio") ||
            name.contains("Video") ||
            name.contains("Accessibility") ||
            name.contains("Pack") ||
            name.contains("Telemetry")
    }

    fun onScreenInit(screen: Screen) {
        if (!isOptionScreen(screen)) return
        GlassWidgets.beginScreen(screen.javaClass.name)

        val widgets = ArrayList<AbstractWidget>()
        for (child in screen.children()) {
            collectWidgets(child, widgets)
        }

        var minY = 34
        val screenTitle = screen.title.string
        for (widget in widgets) {
            if (widget is StringWidget && widget.message.string.equals(screenTitle, ignoreCase = true)) {
                widget.visible = false
                widget.active = false
                widget.setPosition(-9999, -9999)
                continue
            }

            if (widget.visible && widget.x >= 0 && widget.y > 0) {
                minY = minOf(minY, widget.y)
            }

            if (widget is EditBox) {
                GlassWidgets.registerEditBox(widget, LucideIcons.SEARCH)
            } else if (widget is AbstractButton || widget is AbstractSliderButton) {
                val key = GlassWidgets.widgetKey(widget)
                val icon = getIconForWidget(widget, key)
                val isPrimary = isPrimaryWidget(key, widget.message.string)
                val isDanger = isDangerWidget(key, widget.message.string)

                GlassWidgets.setStyle(
                    widget,
                    GlassWidgets.GlassButtonStyle(
                        icon = icon,
                        isPrimary = isPrimary,
                        isDanger = isDanger,
                        centerContent = isPrimary || isDanger
                    )
                )
            }
        }
        minContentTopY[screen] = minY
    }

    fun renderBackdrop(guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        GlassWidgets.drawBackdrop(guiGraphics, width, height)
    }

    /**
     * Renders a frosted Liquid Glass card container framing options buttons
     * on screens that do not have their own scroll list (such as main OptionsScreen).
     */
    fun renderBackgroundCard(screen: Screen, guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        if (!isOptionScreen(screen)) return
        val hasList = screen.children().any { it is net.minecraft.client.gui.components.AbstractSelectionList<*> }
        if (hasList) return

        GlassWidgets.beginScreen(screen.javaClass.name)

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE

        for (child in screen.children()) {
            if (child is AbstractWidget && child.visible && child.x >= 0) {
                val key = GlassWidgets.widgetKey(child)
                val text = child.message.string.lowercase()
                if (isPrimaryWidget(key, text) || key == "gui.done" || text == "done" || text == "готово") {
                    continue
                }
                minX = minOf(minX, child.x.toFloat())
                minY = minOf(minY, child.y.toFloat())
                maxX = maxOf(maxX, (child.x + child.width).toFloat())
                maxY = maxOf(maxY, (child.y + child.height).toFloat())
            }
        }

        if (minX < Float.MAX_VALUE && maxX > minX && maxY > minY) {
            val padX = 14f
            val padY = 12f
            val cardX = minX - padX
            val cardY = minY - padY
            val cardW = (maxX - minX) + padX * 2f
            val cardH = (maxY - minY) + padY * 2f

            GlassWidgets.drawCard(
                guiGraphics = guiGraphics,
                x = cardX,
                y = cardY,
                w = cardW,
                h = cardH,
                radius = 16f,
                accentTint = 0.05f
            )
        }
    }

    fun renderHeader(screen: Screen, guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        if (!isOptionScreen(screen)) return
        GlassWidgets.beginScreen(screen.javaClass.name)

        val topLimit = minContentTopY[screen] ?: 34
        val compact = topLimit < 32
        val maxBottom = (topLimit - 3).coerceAtLeast(18)
        val barH = if (compact) (maxBottom - 3f).coerceIn(15f, 19f) else 22f
        val barY = if (compact) 3f else 5f
        val barW = minOf(width - 28f, 420f).coerceAtLeast(220f)
        val barX = (width - barW) * 0.5f

        GlassWidgets.drawScreenHeaderBar(
            guiGraphics = guiGraphics,
            x = barX,
            y = barY,
            w = barW,
            h = barH,
            icon = getScreenIcon(screen),
            title = screen.title.string.uppercase(),
            badgeText = "BUTERBROD DLC",
            compact = true
        )
    }

    private fun collectWidgets(element: GuiEventListener, list: MutableList<AbstractWidget>) {
        if (element is AbstractWidget) {
            list.add(element)
        }
        if (element is ContainerEventHandler) {
            for (child in element.children()) {
                collectWidgets(child, list)
            }
        }
    }

    private fun getScreenIcon(screen: Screen): Int {
        val name = screen.javaClass.simpleName
        return when {
            screen is PackSelectionScreen || name.contains("Pack") -> LucideIcons.LAYERS
            screen is TelemetryInfoScreen || name.contains("Telemetry") -> LucideIcons.ACTIVITY
            screen is CreditsAndAttributionScreen -> LucideIcons.SPARKLES
            name.contains("Video") -> LucideIcons.PALETTE
            name.contains("KeyBinds") -> LucideIcons.KEYBOARD
            name.contains("Control") || name.contains("Mouse") -> LucideIcons.GAMEPAD
            name.contains("Language") -> LucideIcons.LANGUAGES
            name.contains("Sound") || name.contains("Audio") -> LucideIcons.SLIDERS
            name.contains("Skin") -> LucideIcons.USER
            name.contains("Accessibility") -> LucideIcons.ACCESSIBILITY
            name.contains("Online") -> LucideIcons.GLOBE
            else -> LucideIcons.SETTINGS
        }
    }

    private fun isPrimaryWidget(key: String, raw: String): Boolean {
        if (key in primaryKeys) return true
        val lower = raw.lowercase()
        return lower == "done" || lower == "готово" || lower == "back" || lower == "назад"
    }

    private fun isDangerWidget(key: String, raw: String): Boolean {
        if (key in dangerKeys) return true
        val lower = raw.lowercase()
        return lower == "cancel" || lower == "отмена" ||
            lower.contains("reset keys") || lower.contains("сбросить")
    }

    private fun getIconForWidget(widget: AbstractWidget, key: String): Int {
        keyIcons[key]?.let { return it }

        val lowerKey = key.lowercase()
        val text = widget.message.string.lowercase()
        return when {
            isPrimaryWidget(key, text) -> LucideIcons.CHECK
            isDangerWidget(key, text) -> LucideIcons.X
            widget is AbstractSliderButton -> LucideIcons.SLIDERS
            lowerKey.contains("fov") || text.contains("fov") || text.contains("поле зрения") -> LucideIcons.EYE
            lowerKey.contains("skin") || text.contains("скин") || text.contains("skin") -> LucideIcons.USER
            lowerKey.contains("sound") || lowerKey.contains("audio") || text.contains("звук") || text.contains("музык") -> LucideIcons.SLIDERS
            lowerKey.contains("video") || lowerKey.contains("render") || text.contains("график") || text.contains("видео") -> LucideIcons.PALETTE
            lowerKey.contains("keybind") || lowerKey.startsWith("key.") || text.contains("клавиш") -> LucideIcons.KEYBOARD
            lowerKey.contains("control") || lowerKey.contains("mouse") || text.contains("управлен") || text.contains("мыш") -> LucideIcons.GAMEPAD
            lowerKey.contains("language") || text.contains("язык") || text.contains("language") -> LucideIcons.LANGUAGES
            lowerKey.contains("chat") || text.contains("чат") || text.contains("chat") -> LucideIcons.PUZZLE
            lowerKey.contains("pack") || lowerKey.contains("resource") || text.contains("набор") || text.contains("ресурс") -> LucideIcons.LAYERS
            lowerKey.contains("accessib") || text.contains("спец") || text.contains("accessib") -> LucideIcons.ACCESSIBILITY
            lowerKey.contains("online") || lowerKey.contains("realm") || text.contains("сетев") -> LucideIcons.GLOBE
            lowerKey.contains("telemetry") || text.contains("телеметр") -> LucideIcons.ACTIVITY
            lowerKey.contains("folder") || text.contains("папк") -> LucideIcons.FOLDER
            lowerKey.contains("credit") || text.contains("благодар") -> LucideIcons.SPARKLES
            else -> LucideIcons.SETTINGS
        }
    }
}
