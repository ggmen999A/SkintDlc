package com.sixeyes.client.ui.screens

import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.other.IASCompat
import com.sixeyes.module.modules.render.ScreensModule
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractScrollArea
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ConfirmScreen
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.DisconnectedScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen

/**
 * Central coordinator connecting [MixinScreen], list/scroll/input mixins, and
 * the screen-specific designs ([ServerListDesign], [StatusDesign], [OptionScreensDesign]).
 */
object ScreenRouter {

    private var activeRenderScreen: Screen? = null

    fun isGlassScreen(screen: Screen?): Boolean {
        if (screen == null || !ScreensModule.isEnabled()) return false
        return OptionScreensDesign.isOptionScreen(screen) ||
            (ServerListDesign.isActive() && (screen is JoinMultiplayerScreen || ServerListDesign.isMultiplayerModal(screen))) ||
            (StatusDesign.isActive() && (screen is DisconnectedScreen || screen is ConnectScreen || StatusDesign.isTransitionScreen(screen) || screen is net.minecraft.client.gui.screens.LevelLoadingScreen)) ||
            (screen is ConfirmScreen && (ServerListDesign.isActive() || OptionScreensDesign.isActive() || StatusDesign.isActive()))
    }

    fun shouldUseGlassMenuBackground(screen: Screen): Boolean = isGlassScreen(screen)

    fun renderMenuBackdrop(screen: Screen, guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        val danger = screen is DisconnectedScreen
        GlassWidgets.beginScreen(screen.javaClass.name)
        GlassWidgets.drawBackdrop(guiGraphics, width, height, dangerTint = danger)
    }

    fun beginRender(screen: Screen) {
        activeRenderScreen = screen
        if (isGlassScreen(screen)) {
            GlassWidgets.beginScreen(screen.javaClass.name)
        }
    }

    fun endRender() {
        activeRenderScreen = null
    }

    fun onScreenInit(screen: Screen) {
        OptionScreensDesign.onScreenInit(screen)
        ServerListDesign.layoutModal(screen)

        if (screen is ConfirmScreen && isGlassScreen(screen)) {
            GlassWidgets.clearButtons()
            GlassWidgets.registerScreenButtons(
                screen,
                icons = mapOf(
                    "gui.yes" to LucideIcons.CHECK,
                    "gui.proceed" to LucideIcons.CHECK,
                    "gui.no" to LucideIcons.X,
                    "gui.cancel" to LucideIcons.X
                ),
                primaryKeys = setOf("gui.yes", "gui.proceed"),
                dangerKeys = setOf("gui.no", "gui.cancel"),
                centerContent = true
            )
        }
    }

    fun onBackgroundTail(screen: Screen, guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        when {
            screen is JoinMultiplayerScreen -> ServerListDesign.renderBackgroundChrome(screen, guiGraphics, width, height)
            ServerListDesign.isMultiplayerModal(screen) -> ServerListDesign.renderModalBackground(screen, guiGraphics, width, height)
            screen is DisconnectedScreen -> StatusDesign.renderDisconnectBackground(guiGraphics, width, height)
            StatusDesign.isTransitionScreen(screen) -> StatusDesign.renderTransitionBackground(screen, guiGraphics, width, height)
            screen is ConfirmScreen && isGlassScreen(screen) -> renderConfirmModalBackground(screen, guiGraphics, width, height)
            OptionScreensDesign.isOptionScreen(screen) -> OptionScreensDesign.renderBackgroundCard(screen, guiGraphics, width, height)
        }
    }

    fun onRenderBeforeTooltips(
        screen: Screen,
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int
    ) {
        if (screen is JoinMultiplayerScreen && ServerListDesign.isActive()) {
            IASCompat.suppress()
            ServerListDesign.renderHeaderOverlay(screen, guiGraphics, width, height)
        } else if (OptionScreensDesign.isOptionScreen(screen)) {
            OptionScreensDesign.renderHeader(screen, guiGraphics, width, height)
        }
    }

    fun shouldStyleList(): Boolean =
        isGlassScreen(activeRenderScreen)

    fun shouldStyleScrollArea(area: AbstractScrollArea): Boolean =
        isGlassScreen(activeRenderScreen)

    fun shouldStyleEditBox(editBox: EditBox): Boolean =
        GlassWidgets.isStyledEditBox(editBox) || isGlassScreen(activeRenderScreen)

    fun renderListPanel(
        guiGraphics: GuiGraphicsExtractor,
        listX: Int,
        listY: Int,
        listWidth: Int,
        listHeight: Int,
        rowLeft: Int,
        rowWidth: Int,
        contentHeight: Int = -1
    ) {
        val panelX: Float
        val panelW: Float
        if (listWidth > rowWidth + 36) {
            panelX = maxOf(listX + 4f, rowLeft - 14f)
            panelW = minOf(listX + listWidth - 4f - panelX, rowWidth + 36f)
        } else {
            panelX = listX + 2f
            panelW = (listWidth - 4f).coerceAtLeast(20f)
        }

        // Dynamically hug content when list doesn't fill its allotted container (e.g. ControlsScreen with only 5 entries)
        val panelH = if (contentHeight in 1 until listHeight) {
            (contentHeight.toFloat() + 20f).coerceAtMost(listHeight.toFloat() - 4f)
        } else {
            (listHeight.toFloat() - 4f).coerceAtLeast(16f)
        }

        GlassWidgets.drawListPanel(
            guiGraphics = guiGraphics,
            x = panelX,
            y = listY.toFloat() + 2f,
            w = panelW,
            h = panelH,
            radius = 14f
        )
    }

    fun renderListRow(
        listWidth: Int,
        listRowWidth: Int,
        guiGraphics: GuiGraphicsExtractor,
        rowKey: Any,
        rowX: Float,
        rowY: Float,
        rowW: Float,
        rowH: Float,
        hovered: Boolean,
        selected: Boolean
    ) {
        val expandX = if (listWidth > listRowWidth + 28) 3.5f else 0f
        GlassWidgets.drawListRowCard(
            guiGraphics = guiGraphics,
            rowKey = rowKey,
            x = rowX - expandX,
            y = rowY + 1f,
            w = rowW + expandX * 2f,
            h = (rowH - 2f).coerceAtLeast(8f),
            hovered = hovered,
            selected = selected,
            radius = 10f
        )
    }

    private fun renderConfirmModalBackground(
        screen: ConfirmScreen,
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int
    ) {
        GlassWidgets.beginScreen(screen.javaClass.name)
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (child in screen.children()) {
            if (child is AbstractWidget && child.visible && child.x >= 0) {
                minY = minOf(minY, child.y.toFloat())
                maxY = maxOf(maxY, (child.y + child.height).toFloat())
            }
        }
        val cardW = minOf(width - 28f, 360f)
        val cardX = (width - cardW) * 0.5f
        val cardY = if (minY != Float.MAX_VALUE) (minY - 62f).coerceAtLeast(24f) else (height * 0.5f - 70f)
        val cardH = if (maxY != -Float.MAX_VALUE) (maxY + 14f - cardY).coerceAtLeast(110f) else 140f

        GlassWidgets.drawCard(guiGraphics, cardX, cardY, cardW, cardH, radius = 16f, accentTint = 0.06f)
    }
}
