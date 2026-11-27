package com.sixeyes.client.ui.screens

import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.other.IASCompat
import com.sixeyes.module.modules.render.ScreensModule
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.ImageButton
import net.minecraft.client.gui.screens.DirectJoinServerScreen
import net.minecraft.client.gui.screens.ManageServerScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen
import net.minecraft.client.multiplayer.ServerData
import java.util.WeakHashMap

/**
 * Multiplayer server list & sub-screen design:
 * - Frosted glass footer dock + Lucide-badged capsules (`JoinMultiplayerScreen`)
 * - Compact live-telemetry header bar showing online server count & branding
 * - Frosted glass modal cards + themed `EditBox` styling (`DirectJoinServerScreen`, `ManageServerScreen`)
 */
object ServerListDesign {

    private val hasIasMap = WeakHashMap<JoinMultiplayerScreen, Boolean>()

    fun isActive(): Boolean = ScreensModule.isEnabled() && ScreensModule.serverList

    fun isMultiplayerModal(screen: Screen): Boolean =
        isActive() && (screen is DirectJoinServerScreen || screen is ManageServerScreen)

    fun layout(screen: JoinMultiplayerScreen) {
        if (!isActive()) {
            GlassWidgets.clearButtons()
            return
        }

        IASCompat.suppress()

        GlassWidgets.clearButtons()
        GlassWidgets.registerScreenButtons(
            screen,
            icons = mapOf(
                "selectServer.select" to LucideIcons.PLAY_DEMO,
                "selectServer.direct" to LucideIcons.GLOBE,
                "selectServer.add" to LucideIcons.SPARKLES,
                "selectServer.edit" to LucideIcons.SETTINGS,
                "selectServer.delete" to LucideIcons.X,
                "selectServer.refresh" to LucideIcons.REFRESH,
                "gui.back" to LucideIcons.CHECK,
                "gui.cancel" to LucideIcons.X
            ),
            dangerKeys = setOf("selectServer.delete"),
            primaryKeys = setOf("selectServer.select"),
            centerContent = true
        )

        var joinBtn: AbstractButton? = null
        var directBtn: AbstractButton? = null
        var addBtn: AbstractButton? = null
        var editBtn: AbstractButton? = null
        var deleteBtn: AbstractButton? = null
        var refreshBtn: AbstractButton? = null
        var backBtn: AbstractButton? = null
        var iasBtn: AbstractButton? = null

        for (child in screen.children()) {
            if (child is EditBox) {
                GlassWidgets.registerEditBox(child, LucideIcons.SEARCH)
                continue
            }
            // Hide the vanilla "Select Server" title widget so our glass header bar sits cleanly at top
            if (child is AbstractWidget && child !is AbstractButton && GlassWidgets.widgetKey(child) == "multiplayer.title") {
                child.visible = false
                child.active = false
                child.setPosition(-9999, -9999)
                continue
            }
            if (child !is AbstractButton) continue

            when (GlassWidgets.widgetKey(child)) {
                "selectServer.select" -> joinBtn = child
                "selectServer.direct" -> directBtn = child
                "selectServer.add" -> addBtn = child
                "selectServer.edit" -> editBtn = child
                "selectServer.delete" -> deleteBtn = child
                "selectServer.refresh" -> refreshBtn = child
                "gui.back", "gui.cancel" -> backBtn = child
                else -> if (isIasButton(child)) iasBtn = child
            }
        }

        hasIasMap[screen] = iasBtn != null

        val row1 = listOfNotNull(joinBtn, directBtn, addBtn)
        val row2 = listOfNotNull(editBtn, deleteBtn, refreshBtn, backBtn)
        if (screen.width > 0 && screen.height > 0 && row1.isNotEmpty() && row2.isNotEmpty()) {
            val footer = computeFooterLayout(screen.width, screen.height, iasBtn != null)

            applyRow(row1, footer.startX, footer.row1Y, footer.rowW, footer.buttonH, footer.gapX)
            applyRow(row2, footer.startX, footer.row2Y, footer.rowW, footer.buttonH, footer.gapX)

            if (iasBtn != null) {
                iasBtn.setPosition(footer.iasX, footer.row2Y)
                iasBtn.width = footer.buttonH
                iasBtn.height = footer.buttonH
                GlassWidgets.setStyle(
                    iasBtn,
                    GlassWidgets.GlassButtonStyle(
                        icon = LucideIcons.USER,
                        isIconOnly = true
                    )
                )
            }
        }
    }

    fun layoutModal(screen: Screen) {
        if (!isMultiplayerModal(screen)) return
        GlassWidgets.clearButtons()
        GlassWidgets.registerScreenButtons(
            screen,
            icons = mapOf(
                "selectServer.select" to LucideIcons.PLAY_DEMO,
                "addServer.add" to LucideIcons.CHECK,
                "gui.done" to LucideIcons.CHECK,
                "gui.cancel" to LucideIcons.X,
                "addServer.resourcePack" to LucideIcons.LAYERS
            ),
            primaryKeys = setOf("selectServer.select", "addServer.add", "gui.done"),
            dangerKeys = setOf("gui.cancel"),
            defaultIcon = LucideIcons.SETTINGS,
            centerContent = true
        )
        for (child in screen.children()) {
            if (child is EditBox) {
                val icon = if (screen is DirectJoinServerScreen) LucideIcons.GLOBE else LucideIcons.SPARKLES
                GlassWidgets.registerEditBox(child, icon)
            }
        }
    }

    /** Frosted footer dock rendered behind action buttons at `extractBackground` TAIL. */
    fun renderBackgroundChrome(
        screen: JoinMultiplayerScreen,
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int
    ) {
        if (!isActive()) return
        GlassWidgets.beginScreen(screen.javaClass.name)

        val hasIas = hasIasMap[screen] ?: false
        val footer = computeFooterLayout(width, height, hasIas)
        val extraRight = if (hasIas) footer.buttonH + footer.gapX else 0
        val dockX = footer.startX - 9f
        val dockY = footer.row1Y - 5f
        val dockW = footer.rowW + extraRight + 18f
        val dockH = (footer.row2Y + footer.buttonH - footer.row1Y) + 10f

        GlassWidgets.drawCard(guiGraphics, dockX, dockY, dockW, dockH, radius = 15f, accentTint = 0.05f)
    }

    /** Compact glass header bar rendered above the list and strictly before tooltips. */
    fun renderHeaderOverlay(
        screen: JoinMultiplayerScreen,
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int
    ) {
        if (!isActive()) return
        GlassWidgets.beginScreen(screen.javaClass.name)

        val serverSummary = buildServerSummaryPill(screen)
        val barW = minOf(width - 28f, 390f).coerceAtLeast(220f)
        val barX = (width - barW) * 0.5f

        GlassWidgets.drawScreenHeaderBar(
            guiGraphics = guiGraphics,
            x = barX,
            y = 5f,
            w = barW,
            h = 22f,
            icon = LucideIcons.GLOBE,
            title = "MULTIPLAYER",
            badgeText = "BUTERBROD DLC",
            extraRightPills = listOf(serverSummary),
            compact = true
        )
    }

    /** Centered frosted glass modal backdrop card framing inputs & buttons. */
    fun renderModalBackground(
        screen: Screen,
        guiGraphics: GuiGraphicsExtractor,
        width: Int,
        height: Int
    ) {
        if (!isMultiplayerModal(screen)) return
        GlassWidgets.beginScreen(screen.javaClass.name)

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (child in screen.children()) {
            if (child is AbstractWidget && child.visible && child.x >= 0) {
                minX = minOf(minX, child.x.toFloat())
                minY = minOf(minY, child.y.toFloat())
                maxX = maxOf(maxX, (child.x + child.width).toFloat())
                maxY = maxOf(maxY, (child.y + child.height).toFloat())
            }
        }
        if (minX == Float.MAX_VALUE) return

        val cardW = maxOf(maxX - minX + 36f, 260f).coerceAtMost(width - 24f)
        val cardX = (width - cardW) * 0.5f
        val topPad = if (screen is ManageServerScreen) 48f else 42f
        val cardY = (minY - topPad).coerceAtLeast(10f)
        val cardH = (maxY + 14f - cardY).coerceAtLeast(120f)

        GlassWidgets.drawCard(guiGraphics, cardX, cardY, cardW, cardH, radius = 16f, accentTint = 0.06f)
    }

    private fun buildServerSummaryPill(screen: JoinMultiplayerScreen): Pair<String, Boolean> {
        val servers = screen.servers
        val total = servers.size()
        if (total == 0) return "NO SERVERS" to false

        var online = 0
        var pinging = 0
        for (i in 0 until total) {
            val state = servers.get(i).state()
            if (state == ServerData.State.SUCCESSFUL) online++
            else if (state == ServerData.State.PINGING) pinging++
        }
        return when {
            online > 0 -> "$online/$total ONLINE" to true
            pinging > 0 -> "PINGING ($total)" to false
            else -> "$total SAVED" to false
        }
    }

    internal data class ButtonRect(val x: Int, val y: Int, val width: Int, val height: Int)

    internal data class FooterLayout(
        val startX: Int,
        val rowW: Int,
        val row1Y: Int,
        val row2Y: Int,
        val buttonH: Int,
        val gapX: Int,
        val iasX: Int
    )

    internal fun computeFooterLayout(screenWidth: Int, screenHeight: Int, hasIasButton: Boolean): FooterLayout {
        val buttonH = 20
        val gapX = 6
        val gapY = 5
        val footerTop = screenHeight - 60
        val row1Y = footerTop + (60 - (buttonH * 2 + gapY)) / 2
        val row2Y = row1Y + buttonH + gapY

        val extraRight = if (hasIasButton) buttonH + gapX else 0
        val maxRowW = (screenWidth - 32 - extraRight * 2).coerceAtLeast(240)
        val rowW = minOf(354, maxRowW)
        val startX = (screenWidth - rowW) / 2
        return FooterLayout(
            startX = startX,
            rowW = rowW,
            row1Y = row1Y,
            row2Y = row2Y,
            buttonH = buttonH,
            gapX = gapX,
            iasX = startX + rowW + gapX
        )
    }

    internal fun computeRowRects(count: Int, startX: Int, y: Int, totalW: Int, height: Int, gap: Int): List<ButtonRect> {
        if (count <= 0) return emptyList()
        val avail = totalW - gap * (count - 1)
        val baseW = avail / count
        val rem = avail % count
        val result = ArrayList<ButtonRect>(count)
        var x = startX
        for (i in 0 until count) {
            val w = baseW + if (i < rem) 1 else 0
            result.add(ButtonRect(x, y, w, height))
            x += w + gap
        }
        return result
    }

    private fun applyRow(buttons: List<AbstractButton>, startX: Int, y: Int, totalW: Int, height: Int, gap: Int) {
        val rects = computeRowRects(buttons.size, startX, y, totalW, height, gap)
        for (i in buttons.indices) {
            val r = rects[i]
            buttons[i].setPosition(r.x, r.y)
            buttons[i].width = r.width
            buttons[i].height = r.height
        }
    }

    private fun isIasButton(button: AbstractButton): Boolean {
        val msg = button.message.string.lowercase()
        return msg.contains("account switcher") || (button is ImageButton && button.width <= 26 && button.height <= 26)
    }
}
