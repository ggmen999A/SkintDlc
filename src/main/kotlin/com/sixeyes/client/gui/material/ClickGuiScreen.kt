package com.sixeyes.client.gui.material

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.config.ConfigManager
import com.sixeyes.client.extensions.categories
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.components.CategoryPanel
import com.sixeyes.client.gui.material.components.ColorPickerWindow
import com.sixeyes.client.gui.material.components.FriendsListCard
import com.sixeyes.client.gui.material.components.KeybindComponent
import com.sixeyes.client.gui.material.components.ModuleComponent
import com.sixeyes.client.gui.material.components.NumberComponent
import com.sixeyes.client.gui.material.components.ThemeDrawer
import com.sixeyes.client.gui.material.mascot.MascotRenderer
import com.sixeyes.client.interfaces.IRenderable
import com.sixeyes.client.listener.listeners.RenderListener
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.ScissorUtil
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.client.util.sound.ClientSounds
import com.sixeyes.module.ModuleManager
import com.sixeyes.module.modules.render.ClickGuiModule
import com.sixeyes.module.setting.KeybindSetting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object ClickGuiScreen : Screen(Component.literal("Skint Client ClickGUI")), IRenderable {
    val panels: MutableList<CategoryPanel> = ArrayList()
    private var initialized = false

    var parentScreen: Screen? = null
    var activeColorPicker: ColorPickerWindow? = null

    // Search bar state
    var searchQuery: String = ""
    var isSearchFocused: Boolean = false

    // Spotlight Command Palette state
    var isSpotlightOpen: Boolean = false
    var spotlightQuery: String = ""
    var spotlightSelectedIndex: Int = 0
    private val spotlightAnim = AnimFloat(0f, 0f, 22f)
    private val spotlightScrollAnim = AnimFloat(0f, 0f, 18f)

    // Tooltip state
    var hoveredTooltip: String? = null

    // Preset dropdown state
    var isPresetMenuOpen: Boolean = false

    private var lastFrameTime = System.currentTimeMillis()
    private val openAnim = AnimFloat(0f, 0f, 18f)
    private var savedBlurriness: Int? = null

    private val configFile = File(mc.gameDirectory, "config/sixeyes/clickgui.json")
    private val gson = GsonBuilder().setPrettyPrinting().create()

    private data class PanelPosition(
        val x: Float,
        val y: Float,
        val expanded: Boolean,
        val subCategory: String? = null
    )

    private fun loadState() {
        if (!configFile.exists()) return
        try {
            val json = Files.readString(configFile.toPath())
            val type = object : TypeToken<Map<String, PanelPosition>>() {}.type
            val map: Map<String, PanelPosition>? = gson.fromJson(json, type)
            if (map != null) {
                // If legacy 6-panel state with "THEMES" exists, auto-migrate to clean 5-panel centered layout
                if (map.containsKey("THEMES") || map.containsKey("Themes")) {
                    saveState()
                    return
                }
                val window = runCatching { mc.window }.getOrNull()
                val screenW = window?.guiScaledWidth?.toFloat() ?: 1920f
                val screenH = window?.guiScaledHeight?.toFloat() ?: 1080f
                for (panel in panels) {
                    val saved = map[panel.category.name] ?: continue
                    panel.x = saved.x.coerceIn(4f, (screenW - panel.width - 4f).coerceAtLeast(4f))
                    panel.y = saved.y.coerceIn(4f, (screenH - 42f).coerceAtLeast(4f))
                    panel.isExpanded = saved.expanded
                    val restoredSub = saved.subCategory?.let { name ->
                        panel.category.subCategories.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    }
                    if (restoredSub != null) {
                        panel.activeSubCategory = restoredSub
                    }
                }

                val friendPos = map["FriendList"]
                if (friendPos != null) {
                    FriendsListCard.x = friendPos.x.coerceIn(4f, (screenW - FriendsListCard.width - 4f).coerceAtLeast(4f))
                    FriendsListCard.y = friendPos.y.coerceIn(4f, (screenH - 42f).coerceAtLeast(4f))
                }
                val mascotPos = map["Mascot"]
                if (mascotPos != null) {
                    MascotRenderer.customX = mascotPos.x.coerceIn(0f, (screenW - 50f).coerceAtLeast(0f))
                    MascotRenderer.customY = mascotPos.y.coerceIn(0f, (screenH - 50f).coerceAtLeast(0f))
                }
            }
        } catch (_: Exception) {}
    }

    fun saveState() {
        try {
            val map = HashMap<String, PanelPosition>()
            for (panel in panels) {
                map[panel.category.name] = PanelPosition(
                    x = panel.x,
                    y = panel.y,
                    expanded = panel.isExpanded,
                    subCategory = panel.activeSubCategory.name
                )
            }
            map["FriendList"] = PanelPosition(
                x = FriendsListCard.x,
                y = FriendsListCard.y,
                expanded = ClickGuiModule.showFriendsList
            )
            val mascotX = MascotRenderer.customX
            val mascotY = MascotRenderer.customY
            if (mascotX != null && mascotY != null) {
                map["Mascot"] = PanelPosition(x = mascotX, y = mascotY, expanded = true)
            }
            configFile.parentFile?.mkdirs()
            val tempFile = File(configFile.parentFile, "clickgui.json.tmp")
            Files.writeString(tempFile.toPath(), gson.toJson(map))
            try {
                Files.move(tempFile.toPath(), configFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tempFile.toPath(), configFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (_: Exception) {}
    }

    fun resetLayout() {
        val panelW = 136f
        val gap = 6f
        val totalW = categories.size * panelW + (categories.size - 1) * gap
        val window = runCatching { mc.window }.getOrNull()
        val winW = window?.guiScaledWidth?.toFloat() ?: 1920f
        val startX = ((winW - totalW) * 0.5f).coerceAtLeast(6f)
        val startY = 32f.coerceAtLeast(15f)

        categories.forEachIndexed { i, category ->
            val panel = panels.firstOrNull { it.category == category } ?: return@forEachIndexed
            panel.x = startX + i * (panelW + gap)
            panel.y = startY
            panel.isExpanded = true
        }

        val defFriendX = (startX + totalW + 10f).coerceAtMost(winW - FriendsListCard.width - 10f)
        FriendsListCard.x = if (defFriendX > startX + totalW) defFriendX else 10f
        FriendsListCard.y = startY
        MascotRenderer.resetPosition()

        saveState()
        NotificationManager.show("ClickGUI", "Panel layout reset to default")
    }

    private fun initPanels() {
        if (initialized && panels.isNotEmpty()) return

        panels.clear()
        val panelW = 136f
        val gap = 6f
        val totalW = categories.size * panelW + (categories.size - 1) * gap
        val window = runCatching { mc.window }.getOrNull()
        val winW = window?.guiScaledWidth?.toFloat() ?: 1920f
        val startX = ((winW - totalW) * 0.5f).coerceAtLeast(6f)
        val startY = 32f.coerceAtLeast(15f)

        categories.forEachIndexed { i, category ->
            val p = CategoryPanel(category, startX + i * (panelW + gap), startY, panelW)
            p.isExpanded = true
            panels.add(p)
        }

        loadState()
        initialized = true
    }

    override fun init() {
        super.init()
        initPanels()
        lastFrameTime = System.currentTimeMillis()
        openAnim.setImmediate(0f)
        hoveredTooltip = null
        isPresetMenuOpen = false
        isSpotlightOpen = false
        spotlightAnim.setImmediate(0f)

        if (ClickGuiModule.sounds) {
            ClientSounds.playGuiOpen()
        }

        if (ClickGuiModule.blur) {
            val currentBlur = mc.options.getMenuBackgroundBlurriness()
            val targetBlur = ClickGuiModule.blurStrength.toInt().coerceIn(1, 10)
            savedBlurriness = currentBlur
            try {
                mc.options.menuBackgroundBlurriness().set(targetBlur)
            } catch (_: Exception) {}
        }
    }

    fun openSpotlight() {
        clearAllListening()
        isSpotlightOpen = true
        spotlightQuery = ""
        spotlightSelectedIndex = 0
        spotlightScrollAnim.setImmediate(0f)
        spotlightAnim.setImmediate(0f)
    }

    fun closeSpotlight() {
        isSpotlightOpen = false
        spotlightQuery = ""
    }

    private fun ensureSpotlightVisible(index: Int) {
        val itemH = 28f
        val listH = 204f
        val itemTop = index * itemH
        val itemBottom = itemTop + itemH
        if (itemTop < spotlightScrollAnim.target) {
            spotlightScrollAnim.target = itemTop
        } else if (itemBottom > spotlightScrollAnim.target + listH) {
            spotlightScrollAnim.target = itemBottom - listH
        }
    }

    override fun render(mouseX: Int, mouseY: Int) {
        val now = System.currentTimeMillis()
        val dt = ((now - lastFrameTime) / 1000f).coerceIn(0.0001f, 0.1f)
        lastFrameTime = now

        M3Theme.update(dt)
        hoveredTooltip = null

        val matrix = MatrixControl.matrix4fStack
        val screenW = mc.window.guiScaledWidth.toFloat()
        val screenH = mc.window.guiScaledHeight.toFloat()
        val openProgress = openAnim.update(1f, dt)
        val centerW = screenW * 0.5f
        val centerH = screenH * 0.5f

        if (ClickGuiModule.blur) {
            val alpha = (110 * openProgress).toInt().coerceIn(0, 255)
            // 1. Dark ambient background tint
            RenderUtils.rect(
                matrix = matrix,
                x = 0f,
                y = 0f,
                width = screenW,
                height = screenH,
                color = Color4b(6, 7, 10, alpha),
                pipeline = ClientRenderPipeline.LOW
            )

            // 2. Cinematic top & bottom edge vignette
            val vignetteAlpha = (50 * openProgress).toInt().coerceIn(0, 255)
            if (vignetteAlpha > 0) {
                RenderUtils.gradientRect(
                    matrix = matrix,
                    x = 0f,
                    y = 0f,
                    width = screenW,
                    height = screenH * 0.25f,
                    topLeft = Color4b(0, 0, 0, vignetteAlpha),
                    topRight = Color4b(0, 0, 0, vignetteAlpha),
                    bottomRight = Color4b(0, 0, 0, 0),
                    bottomLeft = Color4b(0, 0, 0, 0),
                    pipeline = ClientRenderPipeline.LOW
                )
                RenderUtils.gradientRect(
                    matrix = matrix,
                    x = 0f,
                    y = screenH * 0.75f,
                    width = screenW,
                    height = screenH * 0.25f,
                    topLeft = Color4b(0, 0, 0, 0),
                    topRight = Color4b(0, 0, 0, 0),
                    bottomRight = Color4b(0, 0, 0, vignetteAlpha),
                    bottomLeft = Color4b(0, 0, 0, vignetteAlpha),
                    pipeline = ClientRenderPipeline.LOW
                )
            }

            // 3. Ultra-soft borderless ambient glow
            val ambientGlowAlpha = (12 * openProgress).toInt().coerceIn(0, 255)
            if (ambientGlowAlpha > 0) {
                val ambientGlow = M3Theme.currentPrimary.with(a = ambientGlowAlpha)
                val glowW = screenW * 0.75f
                val glowX = (screenW - glowW) * 0.5f
                val halfW = glowW * 0.5f
                RenderUtils.gradientRect(
                    matrix = matrix,
                    x = glowX,
                    y = 0f,
                    width = halfW,
                    height = screenH,
                    topLeft = Color4b.TRANSPARENT,
                    topRight = ambientGlow,
                    bottomRight = ambientGlow,
                    bottomLeft = Color4b.TRANSPARENT,
                    pipeline = ClientRenderPipeline.LOW
                )
                RenderUtils.gradientRect(
                    matrix = matrix,
                    x = glowX + halfW,
                    y = 0f,
                    width = halfW,
                    height = screenH,
                    topLeft = ambientGlow,
                    topRight = Color4b.TRANSPARENT,
                    bottomRight = Color4b.TRANSPARENT,
                    bottomLeft = ambientGlow,
                    pipeline = ClientRenderPipeline.LOW
                )
            }
        }

        // 4. Holiday snowfall (Retro New Year style)
        if (UIColors.isRetroNewYear && ClickGuiModule.snowfall) {
            HolidayAmbientRenderer.renderSnowfall(matrix, screenW, screenH, dt)
        }

        // 4b. Soft corner frost vignette
        if (UIColors.isRetroNewYear) {
            HolidayAmbientRenderer.renderFrostVignette(matrix, screenW, screenH, openProgress)
        }

        // 5. Holiday twinkling fairy lights along top screen edge
        if (UIColors.isRetroNewYear && ClickGuiModule.fairyLights) {
            HolidayAmbientRenderer.renderGarland(matrix, screenW, 0f, openProgress)
        }

        matrix.pushMatrix()
        val s = 0.94f + 0.06f * openProgress
        matrix.translate(centerW, centerH, 0f)
        matrix.scale(s, s, 1f)
        matrix.translate(-centerW, -centerH, 0f)

        // Render category panels
        for (panel in panels) {
            panel.render(matrix, mouseX, mouseY, dt)
        }

        // Render cards (Friend list)
        FriendsListCard.render(matrix, mouseX, mouseY, dt)

        // Render anime girl mascot
        MascotRenderer.render(matrix, screenW, screenH, openProgress, dt)

        // Render top bar (Presets on left, Search in center, Reset & Themes on right)
        renderTopBar(matrix, screenW, mouseX, mouseY)

        // Render bottom hint bar
        renderBottomHintBar(matrix, screenW, screenH)

        // Active color picker
        activeColorPicker?.render(matrix, mouseX, mouseY, dt)

        // Preset dropdown menu
        if (isPresetMenuOpen) {
            renderPresetDropdown(matrix, mouseX, mouseY)
        }

        matrix.popMatrix()

        // Render Slide-out Theme Drawer on top of panels
        ThemeDrawer.render(matrix, screenW, screenH, mouseX, mouseY, dt)

        // Render Spotlight Command Palette overlay
        renderSpotlight(matrix, screenW, screenH, mouseX, mouseY, dt)

        // Render floating tooltip on top of everything without scissor clipping
        val tooltip = hoveredTooltip
        if (tooltip != null && !isPresetMenuOpen && !ThemeDrawer.isOpen && !isSpotlightOpen) {
            renderTooltip(matrix, screenW, screenH, mouseX, mouseY, tooltip)
        }
    }

    private fun renderTopBar(matrix: Matrix4f, screenW: Float, mouseX: Int, mouseY: Int) {
        val palette = M3Theme.current
        val barH = 22f
        val padY = 8f
        val pAlpha = ClickGuiModule.panelAlpha.toInt().coerceIn(40, 255)
        val retroNewYear = UIColors.isRetroNewYear
        val activeAccent = if (retroNewYear) UIColors.festiveGold else palette.primary
        val activeBorderAccent = if (retroNewYear) UIColors.festiveGold.with(a = 185) else palette.primary

        // 1. Preset Button (Top Left)
        val presetText = "Preset: ${ConfigManager.activeProfile}"
        val font = Fonts.google_sans_medium
        val textW = font.width(presetText, 9f)
        val iconSize = 13f
        val iconGap = 5f
        val presetBtnW = textW + iconSize + iconGap + 22f
        val presetBtnX = 10f
        val isPresetHovered = mouseX >= presetBtnX && mouseX <= presetBtnX + presetBtnW &&
                mouseY >= padY && mouseY <= padY + barH

        val presetBg = if (isPresetMenuOpen || isPresetHovered) palette.surfaceContainerHighest.alpha(pAlpha) else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        val presetBorderCol = if (isPresetMenuOpen || isPresetHovered) activeBorderAccent else if (retroNewYear) UIColors.festiveGold.with(a = 75) else Color4b.TRANSPARENT
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = presetBtnX,
            y = padY,
            width = presetBtnW,
            height = barH,
            color = presetBg,
            radius = 6f,
            borderWidth = if (isPresetMenuOpen || isPresetHovered || retroNewYear) 1f else 0f,
            borderColor = presetBorderCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val presetIconCol = if (isPresetHovered || isPresetMenuOpen) activeAccent else if (retroNewYear) UIColors.festiveGold.with(a = 210) else palette.onSurfaceVariant
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.FOLDER,
            x = presetBtnX + 7f,
            y = padY + (barH - iconSize) * 0.5f,
            size = iconSize,
            color = presetIconCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val presetTextColor = if (isPresetHovered || isPresetMenuOpen) activeAccent else if (retroNewYear) Color4b(245, 238, 225, 235) else palette.onSurface
        font.drawString(
            matrix = matrix,
            text = presetText,
            x = presetBtnX + 7f + iconSize + iconGap,
            y = padY + (barH - 9f) * 0.5f,
            size = 9f,
            color = presetTextColor,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        val pChevX = presetBtnX + presetBtnW - 9f
        val pChevY = padY + barH * 0.5f
        val pChevCol = if (isPresetHovered || isPresetMenuOpen) activeAccent else if (retroNewYear) UIColors.festiveGold.with(a = 180) else palette.onSurfaceVariant
        if (isPresetMenuOpen) {
            RenderUtils.line(matrix, pChevX - 3f, pChevY + 1.5f, pChevX, pChevY - 1.5f, 1.3f, pChevCol, ClientRenderPipeline.WINDOW_RECT)
            RenderUtils.line(matrix, pChevX, pChevY - 1.5f, pChevX + 3f, pChevY + 1.5f, 1.3f, pChevCol, ClientRenderPipeline.WINDOW_RECT)
        } else {
            RenderUtils.line(matrix, pChevX - 3f, pChevY - 1.5f, pChevX, pChevY + 1.5f, 1.3f, pChevCol, ClientRenderPipeline.WINDOW_RECT)
            RenderUtils.line(matrix, pChevX, pChevY + 1.5f, pChevX + 3f, pChevY - 1.5f, 1.3f, pChevCol, ClientRenderPipeline.WINDOW_RECT)
        }

        // 2. Search Bar / Spotlight Trigger (Top Center)
        val searchW = 196f
        val searchX = (screenW - searchW) * 0.5f
        val isSearchHovered = mouseX >= searchX && mouseX <= searchX + searchW &&
                mouseY >= padY && mouseY <= padY + barH

        val searchBg = if (isSearchFocused || isSearchHovered) palette.surfaceContainerHighest.alpha(pAlpha) else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        val searchBorderCol = if (isSearchFocused || isSearchHovered) activeBorderAccent else if (retroNewYear) UIColors.festiveGold.with(a = 60) else Color4b.TRANSPARENT
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = searchX,
            y = padY,
            width = searchW,
            height = barH,
            color = searchBg,
            radius = 6f,
            borderWidth = if (isSearchFocused || isSearchHovered || retroNewYear) 1f else 0f,
            borderColor = searchBorderCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val searchIconSize = 13f
        val searchIconCol = if (isSearchFocused || isSearchHovered) activeAccent else if (retroNewYear) UIColors.festiveGold.with(a = 180) else palette.onSurfaceVariant.with(a = 150)
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.SEARCH,
            x = searchX + 8f,
            y = padY + (barH - searchIconSize) * 0.5f,
            size = searchIconSize,
            color = searchIconCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val searchFieldX = searchX + 8f + searchIconSize + 6f
        val placeholder = "Search modules... (Ctrl+K)"
        val col = if (isSearchFocused || isSearchHovered) (if (retroNewYear) Color4b(250, 245, 230, 255) else palette.onSurface) else (if (retroNewYear) Color4b(225, 218, 205, 170) else palette.onSurfaceVariant.with(a = 140))
        Fonts.google_sans_regular.drawString(
            matrix = matrix,
            text = placeholder,
            x = searchFieldX,
            y = padY + (barH - 8.5f) * 0.5f,
            size = 8.5f,
            color = col,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // 3. Themes Drawer Button (Top Right)
        val themeBtnW = 76f
        val themeBtnX = screenW - themeBtnW - 10f
        val isThemeHovered = mouseX >= themeBtnX && mouseX <= themeBtnX + themeBtnW &&
                mouseY >= padY && mouseY <= padY + barH
        val isDrawerOpen = ThemeDrawer.isOpen

        val themeBg = if (isDrawerOpen || isThemeHovered) palette.surfaceContainerHighest.alpha(pAlpha) else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        val themeBorderCol = if (isDrawerOpen || isThemeHovered) activeBorderAccent else if (retroNewYear) UIColors.festiveGold.with(a = 75) else Color4b.TRANSPARENT
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = themeBtnX,
            y = padY,
            width = themeBtnW,
            height = barH,
            color = themeBg,
            radius = 6f,
            borderWidth = if (isDrawerOpen || isThemeHovered || retroNewYear) 1f else 0f,
            borderColor = themeBorderCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val paletteIconSize = 13f
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.PALETTE,
            x = themeBtnX + 8f,
            y = padY + (barH - paletteIconSize) * 0.5f,
            size = paletteIconSize,
            color = M3Theme.currentPrimary,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val themeTextColor = if (isThemeHovered || isDrawerOpen) activeAccent else palette.onSurface
        font.drawString(
            matrix = matrix,
            text = "Themes",
            x = themeBtnX + 8f + paletteIconSize + 5f,
            y = padY + (barH - 9f) * 0.5f,
            size = 9f,
            color = themeTextColor,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // 4. Reset Layout Button (Left of Themes button)
        val resetBtnW = 24f
        val resetBtnX = themeBtnX - resetBtnW - 6f
        val isResetHovered = mouseX >= resetBtnX && mouseX <= resetBtnX + resetBtnW &&
                mouseY >= padY && mouseY <= padY + barH

        val resetBg = if (isResetHovered) palette.surfaceContainerHighest.alpha(pAlpha) else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        val resetBorderCol = if (isResetHovered) activeBorderAccent else if (retroNewYear) UIColors.festiveGold.with(a = 75) else Color4b.TRANSPARENT
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = resetBtnX,
            y = padY,
            width = resetBtnW,
            height = barH,
            color = resetBg,
            radius = 6f,
            borderWidth = if (isResetHovered || retroNewYear) 1f else 0f,
            borderColor = resetBorderCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val resetIconSize = 12f
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.REFRESH,
            x = resetBtnX + (resetBtnW - resetIconSize) * 0.5f,
            y = padY + (barH - resetIconSize) * 0.5f,
            size = resetIconSize,
            color = if (isResetHovered) activeAccent else if (retroNewYear) UIColors.festiveGold.with(a = 210) else palette.onSurfaceVariant,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
        if (isResetHovered) {
            hoveredTooltip = "Reset panels to default layout"
        }

        // 5. Open HUD Editor Button (Left of Reset Layout button)
        val hudBtnW = 24f
        val hudBtnX = resetBtnX - hudBtnW - 6f
        val isHudHovered = mouseX >= hudBtnX && mouseX <= hudBtnX + hudBtnW &&
                mouseY >= padY && mouseY <= padY + barH

        val hudBg = if (isHudHovered) palette.surfaceContainerHighest.alpha(pAlpha) else palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        val hudBorderCol = if (isHudHovered) activeBorderAccent else if (retroNewYear) UIColors.festiveGold.with(a = 75) else Color4b.TRANSPARENT
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = hudBtnX,
            y = padY,
            width = hudBtnW,
            height = barH,
            color = hudBg,
            radius = 6f,
            borderWidth = if (isHudHovered || retroNewYear) 1f else 0f,
            borderColor = hudBorderCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val hudIconSize = 12f
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.LAYERS,
            x = hudBtnX + (hudBtnW - hudIconSize) * 0.5f,
            y = padY + (barH - hudIconSize) * 0.5f,
            size = hudIconSize,
            color = if (isHudHovered) activeAccent else if (retroNewYear) UIColors.festiveGold.with(a = 210) else palette.onSurfaceVariant,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
        if (isHudHovered) {
            hoveredTooltip = "Open interactive HUD Editor"
        }
    }

    private fun renderBottomHintBar(matrix: Matrix4f, screenW: Float, screenH: Float) {
        val palette = M3Theme.current
        val font = Fonts.google_sans_medium
        val hintText = "[LMB] Toggle  •  [RMB] Settings / Reset Setting  •  [MMB] Bind  •  [Ctrl+K] Spotlight  •  [Esc] Close"
        val fontSize = 7.5f
        val textW = font.width(hintText, fontSize)
        val barW = textW + 18f
        val barH = 15f
        val barX = (screenW - barW) * 0.5f
        val barY = screenH - barH - 6f

        if (UIColors.isRetroNewYear) {
            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = barX,
                y = barY,
                width = barW,
                height = barH,
                color = Color4b(14, 18, 16, 195),
                radius = 4f,
                borderWidth = 0.75f,
                borderColor = UIColors.festiveGold.with(a = 80),
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        } else {
            RenderUtils.roundedRect(
                matrix = matrix,
                x = barX,
                y = barY,
                width = barW,
                height = barH,
                color = Color4b(12, 14, 18, 175),
                radius = 4f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        font.drawString(
            matrix = matrix,
            text = hintText,
            x = barX + 9f,
            y = barY + 3.5f,
            size = fontSize,
            color = if (UIColors.isRetroNewYear) Color4b(235, 228, 218, 210) else palette.onSurfaceVariant.with(a = 180),
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )
    }

    private fun renderSpotlight(
        matrix: Matrix4f,
        screenW: Float,
        screenH: Float,
        mouseX: Int,
        mouseY: Int,
        dt: Float
    ) {
        val animProg = spotlightAnim.update(if (isSpotlightOpen) 1f else 0f, dt)
        if (animProg <= 0.005f && !isSpotlightOpen) return

        val palette = M3Theme.current

        // 1. Fullscreen dark backdrop
        val scrimAlpha = (140 * animProg).toInt().coerceIn(0, 255)
        RenderUtils.rect(
            matrix = matrix,
            x = 0f,
            y = 0f,
            width = screenW,
            height = screenH,
            color = Color4b(0, 0, 0, scrimAlpha),
            pipeline = ClientRenderPipeline.LOW
        )

        // 2. Dialog card
        val dlgW = 380f
        val dlgH = 250f
        val dlgX = (screenW - dlgW) * 0.5f
        val dlgY = ((screenH - dlgH) * 0.38f) - (1f - animProg) * 16f

        // Shadow
        RenderUtils.roundedRect(
            matrix = matrix,
            x = dlgX - 6f,
            y = dlgY - 3f,
            width = dlgW + 12f,
            height = dlgH + 10f,
            color = Color4b(0, 0, 0, (65 * animProg).toInt()),
            radius = 12f,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // Card background + border
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = dlgX,
            y = dlgY,
            width = dlgW,
            height = dlgH,
            color = palette.surfaceContainerHighest.with(a = (250 * animProg).toInt()),
            radius = 9f,
            borderWidth = 1f,
            borderColor = palette.primary.with(a = (160 * animProg).toInt()),
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // 3. Search header
        val searchIconSize = 14f
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.SEARCH,
            x = dlgX + 11f,
            y = dlgY + (36f - searchIconSize) * 0.5f,
            size = searchIconSize,
            color = palette.primary,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        val cursor = if ((System.currentTimeMillis() / 450) % 2 == 0L) "|" else ""
        if (spotlightQuery.isEmpty()) {
            Fonts.google_sans_regular.drawString(
                matrix = matrix,
                text = "Type a module name...$cursor",
                x = dlgX + 32f,
                y = dlgY + 13f,
                size = 9.5f,
                color = palette.onSurfaceVariant.with(a = 150),
                shadow = false,
                pipeline = ClientRenderPipeline.POPUP_TEXT
            )
        } else {
            Fonts.google_sans_medium.drawString(
                matrix = matrix,
                text = "$spotlightQuery$cursor",
                x = dlgX + 32f,
                y = dlgY + 13f,
                size = 10f,
                color = palette.onSurface,
                shadow = false,
                pipeline = ClientRenderPipeline.POPUP_TEXT
            )
        }

        // Close shortcut chip on right
        val escChipText = "ESC"
        val escFont = Fonts.google_sans_medium
        val escW = escFont.width(escChipText, 7.5f) + 8f
        val escX = dlgX + dlgW - escW - 10f
        val escY = dlgY + 10f
        RenderUtils.roundedRect(
            matrix = matrix,
            x = escX,
            y = escY,
            width = escW,
            height = 15f,
            color = palette.surfaceContainerLow.with(a = 200),
            radius = 3.5f,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )
        escFont.drawString(
            matrix = matrix,
            text = escChipText,
            x = escX + 4f,
            y = escY + 4f,
            size = 7.5f,
            color = palette.onSurfaceVariant,
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        // Divider
        RenderUtils.gradientRect(
            matrix = matrix,
            x = dlgX + 8f,
            y = dlgY + 36f,
            width = dlgW - 16f,
            height = 1f,
            topLeft = palette.outlineVariant.with(a = 50),
            topRight = palette.outlineVariant.with(a = 120),
            bottomRight = palette.outlineVariant.with(a = 120),
            bottomLeft = palette.outlineVariant.with(a = 50),
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // 4. Results list
        val query = spotlightQuery.trim()
        val allModules = ModuleManager.modules
        val matches = if (query.isEmpty()) {
            allModules
        } else {
            allModules.filter {
                it.name.contains(query, ignoreCase = true) ||
                it.description.contains(query, ignoreCase = true) ||
                it.category.displayName.contains(query, ignoreCase = true)
            }
        }

        val listX = dlgX + 6f
        val listY = dlgY + 40f
        val listW = dlgW - 12f
        val listH = dlgH - 46f
        val itemH = 28f
        val totalItemsH = matches.size * itemH
        val maxScroll = (totalItemsH - listH).coerceAtLeast(0f)
        val curScroll = spotlightScrollAnim.update(spotlightScrollAnim.target.coerceIn(0f, maxScroll), dt)

        if (matches.isEmpty()) {
            Fonts.google_sans_medium.drawCenteredString(
                matrix = matrix,
                text = "No modules found matching '$query'",
                centerX = dlgX + dlgW * 0.5f,
                y = listY + listH * 0.45f,
                size = 9.5f,
                color = palette.onSurfaceVariant.with(a = 160),
                shadow = false,
                pipeline = ClientRenderPipeline.POPUP_TEXT
            )
            return
        }

        ScissorUtil.withScissor(listX, listY, listW, listH) {
            for (i in matches.indices) {
                val mod = matches[i]
                val itemY = listY + i * itemH - curScroll
                if (itemY + itemH < listY || itemY > listY + listH) continue

                val isSelected = (i == spotlightSelectedIndex)
                val isHovered = mouseX >= listX && mouseX <= listX + listW &&
                        mouseY >= itemY && mouseY <= itemY + itemH &&
                        mouseY >= listY && mouseY <= listY + listH

                // Highlight background
                if (isSelected || isHovered) {
                    val itemBg = if (isSelected) palette.primaryContainer.with(a = 140) else palette.surfaceContainerHigh.with(a = 90)
                    RenderUtils.roundedRect(
                        matrix = matrix,
                        x = listX + 2f,
                        y = itemY + 1f,
                        width = listW - 4f,
                        height = itemH - 2f,
                        color = itemBg,
                        radius = 5f,
                        pipeline = ClientRenderPipeline.POPUP_RECT
                    )
                }

                // Category badge
                val catText = mod.category.displayName.uppercase()
                val catFont = Fonts.google_sans_medium
                val catTextW = catFont.width(catText, 7f)
                val catBadgeW = catTextW + 8f
                val catBadgeH = 12f
                val catBadgeX = listX + 8f
                val catBadgeY = itemY + (itemH - catBadgeH) * 0.5f

                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = catBadgeX,
                    y = catBadgeY,
                    width = catBadgeW,
                    height = catBadgeH,
                    color = palette.surfaceContainerLowest.with(a = 180),
                    radius = 3f,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )
                catFont.drawString(
                    matrix = matrix,
                    text = catText,
                    x = catBadgeX + 4f,
                    y = catBadgeY + 2.5f,
                    size = 7f,
                    color = palette.primary,
                    shadow = false,
                    pipeline = ClientRenderPipeline.POPUP_TEXT
                )

                // Module name
                Fonts.google_sans_medium.drawString(
                    matrix = matrix,
                    text = mod.name,
                    x = catBadgeX + catBadgeW + 8f,
                    y = itemY + 5.5f,
                    size = 9.5f,
                    color = if (mod.isEnabled()) Color4b.WHITE else palette.onSurface,
                    shadow = false,
                    pipeline = ClientRenderPipeline.POPUP_TEXT
                )

                // Description (small, fitted)
                if (mod.description.isNotBlank()) {
                    val descMaxW = listW - (catBadgeW + 16f) - 90f
                    var desc = mod.description
                    if (Fonts.google_sans_regular.width(desc, 7.5f) > descMaxW) {
                        while (desc.isNotEmpty() && Fonts.google_sans_regular.width("$desc...", 7.5f) > descMaxW) {
                            desc = desc.dropLast(1)
                        }
                        desc = "$desc..."
                    }
                    Fonts.google_sans_regular.drawString(
                        matrix = matrix,
                        text = desc,
                        x = catBadgeX + catBadgeW + 8f,
                        y = itemY + 16f,
                        size = 7.5f,
                        color = palette.onSurfaceVariant.with(a = 140),
                        shadow = false,
                        pipeline = ClientRenderPipeline.POPUP_TEXT
                    )
                }

                // Keybind badge
                if (mod.key != InputConstants.UNKNOWN.value) {
                    val bindText = KeybindSetting.formatKey(mod.key)
                    val bindW = Fonts.google_sans_regular.width(bindText, 7.5f)
                    val bindBadgeW = bindW + 6f
                    val bindBadgeX = listX + listW - 42f - bindBadgeW
                    RenderUtils.roundedRectWithBorder(
                        matrix = matrix,
                        x = bindBadgeX,
                        y = itemY + (itemH - 12f) * 0.5f,
                        width = bindBadgeW,
                        height = 12f,
                        color = palette.surfaceContainerLowest.with(a = 160),
                        radius = 3f,
                        borderWidth = 0.8f,
                        borderColor = palette.outlineVariant.with(a = 70),
                        pipeline = ClientRenderPipeline.POPUP_RECT
                    )
                    Fonts.google_sans_medium.drawString(
                        matrix = matrix,
                        text = bindText,
                        x = bindBadgeX + 3f,
                        y = itemY + (itemH - 7.5f) * 0.5f - 0.5f,
                        size = 7.5f,
                        color = palette.onSurfaceVariant,
                        shadow = false,
                        pipeline = ClientRenderPipeline.POPUP_TEXT
                    )
                }

                // Toggle switch pill
                val pillW = 26f
                val pillH = 13f
                val pillX = listX + listW - pillW - 6f
                val pillY = itemY + (itemH - pillH) * 0.5f
                val pillBg = if (mod.isEnabled()) palette.primary else Color4b(50, 48, 58, 200)

                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = pillX,
                    y = pillY,
                    width = pillW,
                    height = pillH,
                    color = pillBg,
                    radius = 6.5f,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )

                val thumbSize = 9f
                val thumbX = if (mod.isEnabled()) pillX + pillW - thumbSize - 2f else pillX + 2f
                val thumbY = pillY + (pillH - thumbSize) * 0.5f
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = thumbX,
                    y = thumbY,
                    width = thumbSize,
                    height = thumbSize,
                    color = if (mod.isEnabled()) palette.onPrimary else palette.outline,
                    radius = 4.5f,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )
            }
        }
    }

    private fun renderPresetDropdown(matrix: Matrix4f, mouseX: Int, mouseY: Int) {
        val palette = M3Theme.current
        val presets = ConfigManager.listConfigs()
        val font = Fonts.google_sans_medium

        val menuX = 10f
        val menuY = 34f
        val menuW = 120f
        val itemH = 18f
        val totalItems = presets.size + 1
        val menuH = totalItems * itemH + 6f

        // Dropdown card
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = menuX,
            y = menuY,
            width = menuW,
            height = menuH,
            color = palette.surfaceContainerHighest,
            radius = 8f,
            borderWidth = 1f,
            borderColor = palette.outline.with(a = 100),
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        var curY = menuY + 3f
        for (preset in presets) {
            val isHovered = mouseX >= menuX && mouseX <= menuX + menuW && mouseY >= curY && mouseY <= curY + itemH
            val isActive = preset.equals(ConfigManager.activeProfile, ignoreCase = true)

            if (isHovered) {
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = menuX + 3f,
                    y = curY,
                    width = menuW - 6f,
                    height = itemH,
                    color = palette.primaryContainer.with(a = 120),
                    radius = 4f,
                    pipeline = ClientRenderPipeline.POPUP_RECT
                )
            }

            val itemText = if (isActive) "✓ $preset" else "  $preset"
            val itemColor = if (isActive) palette.primary else palette.onSurface
            font.drawString(
                matrix = matrix,
                text = itemText,
                x = menuX + 6f,
                y = curY + 4.5f,
                size = 8.5f,
                color = itemColor,
                shadow = false,
                pipeline = ClientRenderPipeline.POPUP_TEXT
            )
            curY += itemH
        }

        // Open Folder item
        val isFolderHovered = mouseX >= menuX && mouseX <= menuX + menuW && mouseY >= curY && mouseY <= curY + itemH
        if (isFolderHovered) {
            RenderUtils.roundedRect(
                matrix = matrix,
                x = menuX + 3f,
                y = curY,
                width = menuW - 6f,
                height = itemH,
                color = palette.primaryContainer.with(a = 120),
                radius = 4f,
                pipeline = ClientRenderPipeline.POPUP_RECT
            )
        }
        font.drawString(
            matrix = matrix,
            text = "📁 Open Folder",
            x = menuX + 6f,
            y = curY + 4.5f,
            size = 8.5f,
            color = palette.primary,
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )
    }

    private fun renderTooltip(
        matrix: Matrix4f,
        screenW: Float,
        screenH: Float,
        mouseX: Int,
        mouseY: Int,
        tooltip: String
    ) {
        val palette = M3Theme.current
        val font = Fonts.google_sans_regular
        val fontSize = 8.5f
        val pad = 6f
        val maxW = 160f

        val words = tooltip.split(" ")
        val lines = ArrayList<String>()
        var currentLine = ""

        for (word in words) {
            val test = if (currentLine.isEmpty()) word else "$currentLine $word"
            if (font.width(test, fontSize) > maxW && currentLine.isNotEmpty()) {
                lines.add(currentLine)
                currentLine = word
            } else {
                currentLine = test
            }
        }
        if (currentLine.isNotEmpty()) lines.add(currentLine)

        val longestW = lines.maxOfOrNull { font.width(it, fontSize) } ?: 20f
        val boxW = longestW + pad * 2f
        val lineH = 11f
        val boxH = lines.size * lineH + pad * 2f - 2f

        val boxX = (mouseX + 12f).coerceAtMost(screenW - boxW - 4f)
        val boxY = (mouseY + 12f).coerceAtMost(screenH - boxH - 4f)

        // Tooltip card background
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = boxX,
            y = boxY,
            width = boxW,
            height = boxH,
            color = palette.surfaceContainerHighest.with(a = 245),
            radius = 5f,
            borderWidth = 1f,
            borderColor = palette.outline.with(a = 120),
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        var textY = boxY + pad
        for (line in lines) {
            font.drawString(
                matrix = matrix,
                text = line,
                x = boxX + pad,
                y = textY,
                size = fontSize,
                color = palette.onSurface,
                shadow = false,
                pipeline = ClientRenderPipeline.POPUP_TEXT
            )
            textY += lineH
        }
    }

    override fun extractRenderState(guiGraphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick)
        RenderUtils.currentGraphics = guiGraphics
        try {
            if (!RenderListener.isOpenGLActive()) {
                render(mouseX, mouseY)
            }
        } finally {
            if (!RenderListener.isOpenGLActive()) {
                RenderUtils.currentGraphics = null
            }
        }
    }

    override fun extractBackground(guiGraphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        if (mc.level == null) {
            extractPanorama(guiGraphics, partialTick)
        }
        if (ClickGuiModule.blur || mc.options.getMenuBackgroundBlurriness() > 0) {
            extractBlurredBackground(guiGraphics)
        }
    }

    private fun normalizeButton(button: Int): Int = when (button) {
        InputConstants.MOUSE_BUTTON_LEFT -> 0
        InputConstants.MOUSE_BUTTON_RIGHT -> 1
        InputConstants.MOUSE_BUTTON_MIDDLE -> 2
        else -> button
    }

    fun clearAllListening(
        exceptModule: ModuleComponent? = null,
        exceptKeybind: KeybindComponent? = null,
        exceptNumber: NumberComponent? = null
    ) {
        for (panel in panels) {
            for (modComp in panel.moduleComponents) {
                if (modComp !== exceptModule) {
                    modComp.isBinding = false
                }
                for (settingComp in modComp.settingComponents) {
                    if (settingComp is KeybindComponent && settingComp !== exceptKeybind) {
                        settingComp.stopListening()
                    }
                    if (settingComp is NumberComponent && settingComp !== exceptNumber) {
                        settingComp.stopTyping()
                    }
                }
            }
        }
    }

    private fun handleActiveBindClick(button: Int): Boolean {
        if (button < 1) return false
        for (panel in panels) {
            for (modComp in panel.moduleComponents) {
                if (modComp.isBinding && button != 2) {
                    modComp.module.key = KeybindSetting.encodeMouseButton(button)
                    modComp.isBinding = false
                    return true
                }
                for (settingComp in modComp.settingComponents) {
                    if (settingComp is KeybindComponent && settingComp.bindMouseButton(button)) {
                        return true
                    }
                }
            }
        }
        return false
    }

    override fun mouseClicked(event: MouseButtonEvent, bl: Boolean): Boolean {
        val mouseX = event.x()
        val mouseY = event.y()
        val button = normalizeButton(event.button())
        val screenW = mc.window.guiScaledWidth.toFloat()
        val screenH = mc.window.guiScaledHeight.toFloat()
        val padY = 8f
        val barH = 22f

        // 0. Spotlight handling
        if (isSpotlightOpen) {
            val dlgW = 380f
            val dlgH = 250f
            val dlgX = (screenW - dlgW) * 0.5f
            val dlgY = ((screenH - dlgH) * 0.38f)

            if (mouseX >= dlgX && mouseX <= dlgX + dlgW && mouseY >= dlgY && mouseY <= dlgY + dlgH) {
                val listX = dlgX + 6f
                val listY = dlgY + 40f
                val listW = dlgW - 12f
                val listH = dlgH - 46f
                val itemH = 28f
                if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
                    val query = spotlightQuery.trim()
                    val matches = if (query.isEmpty()) ModuleManager.modules else {
                        ModuleManager.modules.filter {
                            it.name.contains(query, ignoreCase = true) ||
                            it.description.contains(query, ignoreCase = true) ||
                            it.category.displayName.contains(query, ignoreCase = true)
                        }
                    }
                    val clickedIndex = (((mouseY - listY) + spotlightScrollAnim.get()) / itemH).toInt()
                    val mod = matches.getOrNull(clickedIndex)
                    if (mod != null) {
                        mod.toggle()
                        spotlightSelectedIndex = clickedIndex
                        if (ClickGuiModule.sounds) {
                            if (UIColors.isRetroNewYear && ClickGuiModule.holidaySounds) {
                                HolidayAmbientRenderer.playToggleSound(mod.isEnabled())
                            } else {
                                ClientSounds.playToggle(mod.isEnabled())
                            }
                        }
                        return true
                    }
                }
                return true
            }

            // Clicked outside spotlight dialog -> close it
            closeSpotlight()
            return true
        }

        // 0.5 Themes Drawer button
        val themeBtnW = 76f
        val themeBtnX = screenW - themeBtnW - 10f
        if (button == 0 && mouseX >= themeBtnX && mouseX <= themeBtnX + themeBtnW &&
            mouseY >= padY && mouseY <= padY + barH) {
            ThemeDrawer.toggle()
            return true
        }

        // 0.6 Reset Layout button
        val resetBtnW = 24f
        val resetBtnX = themeBtnX - resetBtnW - 6f
        if (button == 0 && mouseX >= resetBtnX && mouseX <= resetBtnX + resetBtnW &&
            mouseY >= padY && mouseY <= padY + barH) {
            resetLayout()
            return true
        }

        // 0.65 Open HUD Editor button
        val hudBtnW = 24f
        val hudBtnX = resetBtnX - hudBtnW - 6f
        if (button == 0 && mouseX >= hudBtnX && mouseX <= hudBtnX + hudBtnW &&
            mouseY >= padY && mouseY <= padY + barH) {
            mc.gui.setScreen(com.sixeyes.client.ui.widget.HudEditorScreen(this))
            return true
        }

        // 0.7 If Theme Drawer is open, let it handle the click
        if (ThemeDrawer.mouseClicked(mouseX, mouseY, button)) {
            return true
        }

        // 1. Check preset menu clicks if open
        if (isPresetMenuOpen) {
            val presets = ConfigManager.listConfigs()
            val menuX = 10f
            val menuY = 34f
            val menuW = 120f
            val itemH = 18f
            var curY = menuY + 3f

            for (preset in presets) {
                if (mouseX >= menuX && mouseX <= menuX + menuW && mouseY >= curY && mouseY <= curY + itemH) {
                    if (ConfigManager.loadConfig(preset, activate = true)) {
                        NotificationManager.show("Config", "Loaded preset '$preset'")
                    }
                    isPresetMenuOpen = false
                    return true
                }
                curY += itemH
            }

            // Open folder
            if (mouseX >= menuX && mouseX <= menuX + menuW && mouseY >= curY && mouseY <= curY + itemH) {
                ConfigManager.openDirectory()
                isPresetMenuOpen = false
                return true
            }

            // Clicked outside menu
            isPresetMenuOpen = false
            return true
        }

        // 2. Preset button click
        val font = Fonts.google_sans_medium
        val presetText = "Preset: ${ConfigManager.activeProfile}"
        val presetBtnW = font.width(presetText, 9f) + 13f + 5f + 22f
        val presetBtnX = 10f
        if (mouseX >= presetBtnX && mouseX <= presetBtnX + presetBtnW && mouseY >= padY && mouseY <= padY + barH) {
            isPresetMenuOpen = !isPresetMenuOpen
            return true
        }

        // 3. Search bar click (Opens Spotlight)
        val searchW = 196f
        val searchX = (screenW - searchW) * 0.5f
        if (button == 0 && mouseX >= searchX && mouseX <= searchX + searchW && mouseY >= padY && mouseY <= padY + barH) {
            openSpotlight()
            return true
        }

        // 4. Color picker
        val picker = activeColorPicker
        if (picker != null) {
            if (!picker.mouseClicked(mouseX, mouseY, button)) {
                activeColorPicker = null
            }
            return true
        }

        // 4.5 Active keybind capture for extra mouse buttons (RMB, MMB, Mouse4, Mouse5)
        if (handleActiveBindClick(button)) {
            return true
        }

        // 4.6 Cards and mascot clicks
        if (FriendsListCard.mouseClicked(mouseX, mouseY, button)) {
            return true
        }
        if (MascotRenderer.mouseClicked(mouseX, mouseY, button, screenW, screenH)) {
            return true
        }

        // 5. Category panels
        for (i in panels.indices.reversed()) {
            val panel = panels[i]
            if (panel.mouseClicked(mouseX, mouseY, button)) {
                panels.removeAt(i)
                panels.add(panel)
                return true
            }
        }

        clearAllListening()
        return super.mouseClicked(event, bl)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        val mouseX = event.x()
        val mouseY = event.y()
        val button = normalizeButton(event.button())
        if (ThemeDrawer.mouseReleased(button)) return true
        activeColorPicker?.mouseReleased(mouseX, mouseY, button)
        FriendsListCard.mouseReleased(button)
        MascotRenderer.mouseReleased(button)
        for (panel in panels) {
            panel.mouseReleased(mouseX, mouseY, button)
        }
        return super.mouseReleased(event)
    }

    override fun mouseDragged(event: MouseButtonEvent, deltaX: Double, deltaY: Double): Boolean {
        val mouseX = event.x()
        val mouseY = event.y()
        val button = normalizeButton(event.button())
        val screenW = mc.window.guiScaledWidth.toFloat()
        val screenH = mc.window.guiScaledHeight.toFloat()
        if (ThemeDrawer.mouseDragged(mouseX, mouseY, button)) return true
        if (activeColorPicker?.mouseDragged(mouseX, mouseY, button, deltaX, deltaY) == true) {
            return true
        }
        if (FriendsListCard.mouseDragged(mouseX, mouseY, button, screenW, screenH)) return true
        if (MascotRenderer.mouseDragged(mouseX, mouseY, screenW, screenH)) return true
        for (panel in panels) {
            panel.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)
        }
        return super.mouseDragged(event, deltaX, deltaY)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (scrollY != 0.0) {
            if (FriendsListCard.mouseScrolled(mouseX, mouseY, scrollY)) return true
            if (isSpotlightOpen) {
                val query = spotlightQuery.trim()
                val count = if (query.isEmpty()) ModuleManager.modules.size else {
                    ModuleManager.modules.count {
                        it.name.contains(query, ignoreCase = true) ||
                        it.description.contains(query, ignoreCase = true) ||
                        it.category.displayName.contains(query, ignoreCase = true)
                    }
                }
                val maxScroll = (count * 28f - 204f).coerceAtLeast(0f)
                spotlightScrollAnim.target = (spotlightScrollAnim.target - scrollY.toFloat() * 24f).coerceIn(0f, maxScroll)
                return true
            }
            if (ThemeDrawer.mouseScrolled(mouseX, mouseY, scrollY)) return true
            val hoveredPanel = panels.asReversed().firstOrNull { it.isMouseOver(mouseX, mouseY) }
            if (hoveredPanel != null) {
                hoveredPanel.mouseScrolled(scrollY)
            } else {
                for (panel in panels) {
                    panel.mouseScrolled(scrollY)
                }
            }
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    fun isAnyNumberTyping(): Boolean {
        for (panel in panels) {
            for (modComp in panel.moduleComponents) {
                for (settingComp in modComp.settingComponents) {
                    if (settingComp is NumberComponent && settingComp.isTyping) {
                        return true
                    }
                }
            }
        }
        return false
    }

    fun isAnyBindingActive(): Boolean {
        for (panel in panels) {
            for (modComp in panel.moduleComponents) {
                if (modComp.isBinding) return true
                for (settingComp in modComp.settingComponents) {
                    if (settingComp is KeybindComponent && settingComp.isListening) return true
                }
            }
        }
        return false
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val keyCode = event.key()
        val scanCode = event.keycode()
        val modifiers = event.modifiers()
        val isCtrlPressed = event.hasControlDown() ||
                (modifiers and 192) != 0 ||
                (modifiers and 2) != 0 ||
                InputConstants.isKeyDown(341) ||
                InputConstants.isKeyDown(345)

        val isK = keyCode == InputConstants.KEY_K || event.shortcutKey() == 107 || event.shortcutKey() == 75 || keyCode == 75 || keyCode == 107
        val isF = keyCode == InputConstants.KEY_F || event.shortcutKey() == 102 || event.shortcutKey() == 70 || keyCode == 70 || keyCode == 102
        val isP = keyCode == InputConstants.KEY_P || event.shortcutKey() == 112 || event.shortcutKey() == 80 || keyCode == 80 || keyCode == 112

        // 0. Spotlight Command Palette
        if (isSpotlightOpen) {
            if (keyCode == InputConstants.KEY_ESCAPE || (isCtrlPressed && (isK || isF))) {
                closeSpotlight()
                return true
            }
            val query = spotlightQuery.trim()
            val matches = if (query.isEmpty()) ModuleManager.modules else {
                ModuleManager.modules.filter {
                    it.name.contains(query, ignoreCase = true) ||
                    it.description.contains(query, ignoreCase = true) ||
                    it.category.displayName.contains(query, ignoreCase = true)
                }
            }
            if (keyCode == InputConstants.KEY_DOWN) {
                if (matches.isNotEmpty()) {
                    spotlightSelectedIndex = (spotlightSelectedIndex + 1).coerceAtMost(matches.size - 1)
                    ensureSpotlightVisible(spotlightSelectedIndex)
                }
                return true
            }
            if (keyCode == InputConstants.KEY_UP) {
                if (matches.isNotEmpty()) {
                    spotlightSelectedIndex = (spotlightSelectedIndex - 1).coerceAtLeast(0)
                    ensureSpotlightVisible(spotlightSelectedIndex)
                }
                return true
            }
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER || keyCode == InputConstants.KEY_SPACE) {
                val mod = matches.getOrNull(spotlightSelectedIndex)
                if (mod != null) {
                    mod.toggle()
                    if (ClickGuiModule.sounds) {
                        if (UIColors.isRetroNewYear && ClickGuiModule.holidaySounds) {
                            HolidayAmbientRenderer.playToggleSound(mod.isEnabled())
                        } else {
                            ClientSounds.playToggle(mod.isEnabled())
                        }
                    }
                }
                return true
            }
            if (keyCode == InputConstants.KEY_BACKSPACE) {
                if (spotlightQuery.isNotEmpty()) {
                    spotlightQuery = spotlightQuery.dropLast(1)
                    spotlightSelectedIndex = 0
                }
                return true
            }
            return true
        }

        // If user is actively typing in a NumberComponent or binding a key, let panels handle first
        if (isAnyBindingActive()) {
            for (panel in panels) {
                if (panel.keyPressed(keyCode, scanCode, modifiers)) {
                    return true
                }
            }
        }

        // Ctrl+K or Ctrl+F opens Spotlight Command Palette
        if (isCtrlPressed && (isK || isF)) {
            openSpotlight()
            return true
        }

        // Quick search shortcut "/" when not in text input
        if (!isSearchFocused && !isAnyNumberTyping() && keyCode == InputConstants.KEY_SLASH) {
            openSpotlight()
            return true
        }

        // Ctrl+P opens Presets menu
        if (isCtrlPressed && isP) {
            isPresetMenuOpen = !isPresetMenuOpen
            return true
        }

        if (isSearchFocused) {
            if (keyCode == InputConstants.KEY_BACKSPACE) {
                if (searchQuery.isNotEmpty()) {
                    searchQuery = searchQuery.dropLast(1)
                }
                return true
            }
            if (keyCode == InputConstants.KEY_ESCAPE) {
                if (searchQuery.isNotEmpty()) {
                    searchQuery = ""
                } else {
                    isSearchFocused = false
                }
                return true
            }
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                isSearchFocused = false
                return true
            }
        }

        val picker = activeColorPicker
        if (picker != null) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                if (picker.isHexTyping) {
                    picker.stopHexTyping(commit = false)
                    return true
                }
                activeColorPicker = null
                return true
            }
            if (picker.keyPressed(keyCode, scanCode, modifiers)) {
                return true
            }
        }

        if (FriendsListCard.keyPressed(keyCode)) {
            return true
        }

        for (panel in panels) {
            if (panel.keyPressed(keyCode, scanCode, modifiers)) {
                return true
            }
        }

        if (keyCode == InputConstants.KEY_RSHIFT || (ClickGuiModule.key != InputConstants.UNKNOWN.value && keyCode == ClickGuiModule.key)) {
            onClose()
            return true
        }

        return super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        val ch = event.codepoint().toChar()

        // 1. Spotlight Command Palette typing
        if (isSpotlightOpen) {
            if (ch.isLetterOrDigit() || ch.isWhitespace() || ch in "_-+=#@!?/\\()[].,:;*&^%$") {
                spotlightQuery += ch
                spotlightSelectedIndex = 0
                return true
            }
            return true
        }

        // 1.5. ColorPicker HEX typing
        val picker = activeColorPicker
        if (picker != null && picker.isHexTyping) {
            if (picker.charTyped(ch)) {
                return true
            }
        }

        // 2. Top bar search typing
        if (isSearchFocused) {
            if (ch.isLetterOrDigit() || ch.isWhitespace() || ch == '_' || ch == '-') {
                searchQuery += ch
                return true
            }
        }

        // 2.5 Friends list input typing
        if (FriendsListCard.charTyped(ch)) {
            return true
        }

        // 3. Number component direct typing
        for (panel in panels) {
            if (panel.charTyped(ch, 0)) {
                return true
            }
        }

        return super.charTyped(event)
    }

    override fun isPauseScreen(): Boolean = false

    override fun onClose() {
        if (ClickGuiModule.sounds) {
            ClientSounds.playGuiClose()
        }
        val saved = savedBlurriness
        if (saved != null) {
            try {
                mc.options.menuBackgroundBlurriness().set(saved)
            } catch (_: Exception) {}
            savedBlurriness = null
        }
        saveState()
        clearAllListening()
        ThemeDrawer.isOpen = false
        activeColorPicker = null
        isSearchFocused = false
        isSpotlightOpen = false
        isPresetMenuOpen = false
        val parent = parentScreen
        if (ClickGuiModule.isEnabled()) {
            ClickGuiModule.setEnabled(false)
        }
        parentScreen = null
        if (mc.gui.screen() === this) {
            mc.gui.setScreen(parent)
        }
    }
}
