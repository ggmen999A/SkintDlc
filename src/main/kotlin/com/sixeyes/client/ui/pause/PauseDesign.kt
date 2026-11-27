package com.sixeyes.client.ui.pause

import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.VulkanShapes
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.title.Spring
import com.sixeyes.module.modules.render.PauseMenuModule
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.PauseScreen
import net.minecraft.network.chat.contents.TranslatableContents
import org.joml.Matrix4f
import java.util.WeakHashMap
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Custom pause screen layout: re-lays out the vanilla PauseScreen widgets
 * into a centered themed column (glass buttons with icons), with a client
 * header, an info pill (world / ping / players / session) and an accent
 * glow backdrop. Colors follow the M3 theme selected in ClickGUI.
 */
object PauseDesign {

    private val identityMatrix = Matrix4f()
    private val startNanos = System.nanoTime()

    class ButtonStyle(
        val icon: Int,
        val isPrimary: Boolean = false,
        val isDanger: Boolean = false
    )

    private val styles = WeakHashMap<AbstractWidget, ButtonStyle>()
    private val hovers = WeakHashMap<AbstractWidget, Spring>()
    private val presence = Spring(0.0, 0.4, 0.85)

    var sessionStartMillis: Long = System.currentTimeMillis()

    var laidOut: Boolean = false
        private set

    private var columnX = 0f
    private var columnW = 200f
    private var headerY = 0f

    fun isActive(): Boolean = PauseMenuModule.isEnabled()

    fun isPauseWidget(widget: AbstractWidget): Boolean = styles.containsKey(widget)

    private fun time(): Float = ((System.nanoTime() - startNanos) / 1.0e9).toFloat()

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    fun layout(screen: PauseScreen, guiButton: Button, width: Int, height: Int) {
        val wasLaid = laidOut
        laidOut = false
        styles.clear()
        hovers.clear()
        if (wasLaid) presence.snap(1.0) else presence.snap(0.0)
        presence.setTarget(1.0)

        var back: AbstractWidget? = null
        var advancements: AbstractWidget? = null
        var stats: AbstractWidget? = null
        var options: AbstractWidget? = null
        var worldOptions: AbstractWidget? = null
        var playerReporting: AbstractWidget? = null
        var disconnect: AbstractWidget? = null

        for (child in screen.children()) {
            if (child !is AbstractWidget) continue
            when (widgetKey(child)) {
                "menu.returnToGame" -> back = child
                "gui.advancements" -> advancements = child
                "gui.stats" -> stats = child
                "menu.options" -> options = child
                "options.worldOptions.button" -> worldOptions = child
                "menu.playerReporting" -> playerReporting = child
                "menu.returnToMenu", "menu.disconnect" -> disconnect = child
            }
        }

        if (back == null || disconnect == null) return

        val buttonH = if (height >= 280) 22 else 20
        val gap = if (height >= 280) 5 else 4
        columnW = (width * 0.36f).coerceIn(200f, 250f)
        val columnX = ((width - columnW) / 2f).roundToInt()
        this.columnX = columnX.toFloat()

        val headerH = 46f
        val infoH = if (PauseMenuModule.showInfo) 28f else 0f

        val rows = mutableListOf<List<Pair<AbstractWidget, ButtonStyle>>>()
        rows.add(listOf(back to ButtonStyle(LucideIcons.GAMEPAD, isPrimary = true)))
        rows.add(
            pairRow(
                advancements?.let { it to ButtonStyle(LucideIcons.CROWN) },
                stats?.let { it to ButtonStyle(LucideIcons.LAYERS) }
            )
        )
        rows.add(
            pairRow(
                options?.let { it to ButtonStyle(LucideIcons.SETTINGS) },
                worldOptions?.let { it to ButtonStyle(LucideIcons.GLOBE) }
            )
        )
        rows.add(
            pairRow(
                guiButton to ButtonStyle(LucideIcons.PUZZLE),
                playerReporting?.let { it to ButtonStyle(LucideIcons.X) }
            )
        )
        rows.removeAll { it.isEmpty() }

        val total = (headerH + infoH + rows.size * (buttonH + gap) + 6f + buttonH).roundToInt()
        val top = maxOf(10, ((height - total) / 2f).roundToInt())
        headerY = top.toFloat()

        var y = top + (headerH + infoH).roundToInt()
        for (row in rows) {
            if (row.size == 1) {
                place(row[0], columnX, y, columnW.roundToInt(), buttonH)
            } else {
                val half = ((columnW - gap) / 2f).roundToInt()
                place(row[0], columnX, y, half, buttonH)
                place(row[1], columnX + half + gap, y, columnW.roundToInt() - half - gap, buttonH)
            }
            y += buttonH + gap
        }
        place(disconnect to ButtonStyle(LucideIcons.POWER, isDanger = true), columnX, y + 6, columnW.roundToInt(), buttonH)

        val handled = rows.flatten().map { it.first }.toMutableSet()
        handled.add(disconnect)
        for (child in screen.children()) {
            if (child is AbstractWidget && child !in handled) {
                child.visible = false
                child.active = false
                child.setPosition(-9999, -9999)
            }
        }

        laidOut = true
    }

    private fun pairRow(
        a: Pair<AbstractWidget, ButtonStyle>?,
        b: Pair<AbstractWidget, ButtonStyle>?
    ): List<Pair<AbstractWidget, ButtonStyle>> = listOfNotNull(a, b)

    private fun place(entry: Pair<AbstractWidget, ButtonStyle>, x: Int, y: Int, w: Int, h: Int) {
        val widget = entry.first
        widget.setPosition(x, y)
        widget.width = w
        widget.height = h
        styles[widget] = entry.second
    }

    private fun widgetKey(widget: AbstractWidget): String {
        val contents = widget.message.contents
        if (contents is TranslatableContents) return contents.key
        return widget.message.string.lowercase()
    }

    fun renderBackdrop(guiGraphics: GuiGraphicsExtractor, width: Int, height: Int) {
        if (!laidOut || !PauseMenuModule.glow) return

        RenderUtils.currentGraphics = guiGraphics
        try {
            val p = presence.getFloat().coerceIn(0f, 1f)
            val accent = M3Theme.current.primary.argb
            val breathe = 0.5f + 0.5f * sin(time() * 0.7f)
            val glowAlpha = ((13.0f + 7.0f * breathe) * p).roundToInt().coerceIn(0, 255)
            val glow = withAlpha(accent, glowAlpha)

            val glowW = columnW + 120f
            val glowX = columnX - 60f
            VulkanShapes.drawCustom(guiGraphics, glowX, 0f, glowW / 2f, height.toFloat(), 0f, 0f, 0f, 0f, 0, glow, glow, 0)
            VulkanShapes.drawCustom(guiGraphics, glowX + glowW / 2f, 0f, glowW / 2f, height.toFloat(), 0f, 0f, 0f, 0f, glow, 0, 0, glow)

            val topAlpha = (36 * p).roundToInt().coerceIn(0, 255)
            VulkanShapes.drawCustom(guiGraphics, 0f, 0f, width.toFloat(), height * 0.14f, 0f, 0f, 0f, 0f, topAlpha shl 24, topAlpha shl 24, 0, 0)
            val bottomAlpha = (48 * p).roundToInt().coerceIn(0, 255)
            VulkanShapes.drawCustom(guiGraphics, 0f, height * 0.82f, width.toFloat(), height * 0.18f, 0f, 0f, 0f, 0f, 0, 0, bottomAlpha shl 24, bottomAlpha shl 24)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    fun renderForeground(guiGraphics: GuiGraphicsExtractor, width: Int) {
        if (!laidOut) return

        RenderUtils.currentGraphics = guiGraphics
        try {
            val p = presence.getFloat().coerceIn(0f, 1f)
            val palette = M3Theme.current

            val titleAlpha = (255 * p).roundToInt().coerceIn(0, 255)
            Fonts.google_sans_bold.drawString(identityMatrix, "BUTERBROD DLC", columnX, headerY, 13f, Color4b(255, 255, 255, titleAlpha))

            val linePulse = 110f + 50f * sin(time() * 1.6f)
            val lineAlpha = (linePulse * p).roundToInt().coerceIn(0, 255)
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                columnX, headerY + 18f, columnW - 2f, 1.5f,
                palette.primary.alpha(lineAlpha),
                0.75f
            )

            val subAlpha = (170 * p).roundToInt().coerceIn(0, 255)
            Fonts.google_sans_regular.drawString(
                identityMatrix,
                "Game Paused  ·  Skint Client 1.0.1",
                columnX, headerY + 24f, 8.5f,
                Color4b(200, 205, 220, subAlpha)
            )

            if (PauseMenuModule.showInfo) {
                infoPill(guiGraphics, p)
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    private fun infoPill(guiGraphics: GuiGraphicsExtractor, p: Float) {
        val segments = infoSegments()
        if (segments.isEmpty()) return

        val font = Fonts.google_sans_medium
        val size = 7.8f
        val separator = "·"
        val separatorW = font.width(separator, size)
        val separatorSlot = separatorW + 10f

        var segs = segments
        var totalW = totalWidth(font, segs, size, separatorSlot)
        while (segs.size > 2 && totalW > columnW - 26f) {
            segs = segs.subList(0, segs.size - 1)
            totalW = totalWidth(font, segs, size, separatorSlot)
        }

        val pillH = 20f
        val pillW = (totalW + 22f).coerceAtMost(columnW - 2f)
        val pillX = columnX + (columnW - pillW) / 2f
        val pillY = headerY + 38f

        VulkanShapes.drawRoundedRect(
            guiGraphics,
            pillX, pillY + 2f, pillW, pillH,
            Color4b(0, 0, 0, (70 * p).roundToInt().coerceIn(0, 255)),
            pillH / 2f
        )
        VulkanShapes.drawRoundedRectWithBorder(
            guiGraphics,
            pillX, pillY, pillW, pillH,
            Color4b(18, 19, 26, (200 * p).roundToInt().coerceIn(0, 255)),
            pillH / 2f, 1f,
            Color4b(255, 255, 255, (26 * p).roundToInt().coerceIn(0, 255))
        )

        val textY = pillY + (pillH - font.height(size)) / 2f - 1f
        var x = pillX + (pillW - totalW) / 2f

        val textCol = Color4b(215, 220, 235, (215 * p).roundToInt().coerceIn(0, 255))
        val sepCol = M3Theme.current.primary.alpha((200 * p).roundToInt().coerceIn(0, 255))

        for ((index, text) in segs.withIndex()) {
            font.drawString(identityMatrix, text, x, textY, size, textCol)
            x += font.width(text, size)
            if (index < segs.size - 1) {
                font.drawString(identityMatrix, separator, x + 5f, textY, size, sepCol)
                x += separatorSlot
            }
        }
    }

    private fun totalWidth(
        font: com.sixeyes.client.util.render.font.Font,
        texts: List<String>,
        size: Float,
        separatorSlot: Float
    ): Float = texts.fold(0f) { acc, text -> acc + font.width(text, size) } + (texts.size - 1) * separatorSlot

    private fun infoSegments(): List<String> {
        val mc = Minecraft.getInstance()
        val segments = mutableListOf<String>()

        if (mc.hasSingleplayerServer()) {
            val levelName = mc.singleplayerServer?.worldData?.levelName
            segments.add(if (levelName.isNullOrBlank()) "Singleplayer" else levelName)
        } else {
            val server = mc.currentServer
            segments.add(
                when {
                    server != null && server.name.isNotBlank() -> server.name
                    server != null && server.ip.isNotBlank() -> server.ip
                    else -> "Multiplayer"
                }
            )
        }

        val connection = mc.connection
        mc.player?.let { player ->
            connection?.getPlayerInfo(player.uuid)?.let { info ->
                segments.add("${info.latency} ms")
            }
        }
        connection?.onlinePlayers?.let { players ->
            if (players.isNotEmpty()) segments.add("${players.size} online")
        }
        segments.add(sessionText())

        return segments
    }

    private fun sessionText(): String {
        val seconds = (System.currentTimeMillis() - sessionStartMillis) / 1000L
        val hours = seconds / 3600L
        val minutes = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, secs)
        } else {
            "%02d:%02d".format(minutes, secs)
        }
    }

    fun renderButton(button: AbstractButton, guiGraphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val style = styles[button] ?: return
        val hover = hovers.computeIfAbsent(button) { Spring(0.0, 0.28, 0.78) }
        val h = hover.setTarget(if (button.isHovered && button.isActive) 1.0 else 0.0).getFloat().coerceIn(0f, 1.2f)

        val grow = minOf(1.6f, minOf(button.width.toFloat(), button.height.toFloat()) * 0.07f) * h
        val gx = button.x - grow
        val gy = button.y - grow * 0.7f
        val gw = button.width + grow * 2.0f
        val gh = button.height + grow * 1.4f
        val radius = gh / 2.0f

        val palette = M3Theme.current
        val alphaMultiplier = button.alpha * (if (button.isActive) 1.0f else 0.5f)
        val baseAlpha = ((180 + h * 45) * alphaMultiplier).roundToInt().coerceIn(0, 255)

        val baseColor: Color4b
        val borderColor: Color4b
        val iconColor: Color4b
        val textColor: Color4b

        when {
            style.isPrimary -> {
                val container = palette.primaryContainer
                baseColor = Color4b(container.r, container.g, container.b, baseAlpha)
                borderColor = palette.primary.alpha(((110 + h * 60) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                val onContainer = palette.onPrimaryContainer
                val fgAlpha = ((235 + h * 20) * alphaMultiplier).roundToInt().coerceIn(0, 255)
                iconColor = Color4b(onContainer.r, onContainer.g, onContainer.b, fgAlpha)
                textColor = iconColor
            }
            style.isDanger -> {
                val red = (40 + h * 50).roundToInt()
                baseColor = Color4b(red, 14, 16, baseAlpha)
                borderColor = Color4b(255, 70, 90, ((60 + h * 90) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                iconColor = Color4b(255, 110, 125, ((200 + h * 55) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                textColor = Color4b(255, 120, 130, ((210 + h * 45) * alphaMultiplier).roundToInt().coerceIn(0, 255))
            }
            else -> {
                val bg = 18 + (h * 16).roundToInt()
                baseColor = Color4b(bg, bg + 1, bg + 8, baseAlpha)
                borderColor = Color4b(255, 255, 255, ((if (button.isHovered) 50 else 24) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                iconColor = Color4b(255, 255, 255, ((if (button.isHovered) 255 else 190) * alphaMultiplier).roundToInt().coerceIn(0, 255))
                textColor = Color4b(255, 255, 255, ((if (h > 0.5f) 255 else 225) * alphaMultiplier).roundToInt().coerceIn(0, 255))
            }
        }

        RenderUtils.currentGraphics = guiGraphics
        try {
            VulkanShapes.drawRoundedRect(
                guiGraphics,
                gx, gy + 1.5f, gw, gh,
                Color4b(0, 0, 0, (60 * alphaMultiplier).roundToInt().coerceIn(0, 255)),
                radius
            )
            VulkanShapes.drawRoundedRectWithBorder(
                guiGraphics,
                gx, gy, gw, gh,
                baseColor, radius, 1.0f, borderColor
            )

            LucideIcons.drawIcon(
                guiGraphics,
                style.icon,
                gx + 15.0f, gy + gh / 2.0f,
                10.0f,
                iconColor.argb
            )

            val font = Fonts.google_sans_medium
            val textSize = 9.5f
            val text = button.message.string
            val textH = font.height(textSize)
            val textY = gy + gh / 2.0f - textH / 2.0f - 1.0f
            font.drawString(identityMatrix, text, gx + 28.0f, textY, textSize, textColor)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }
}
