package com.sixeyes.client.gui.material.components

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.setting.ColorSetting
import org.joml.Matrix4f

class ColorPickerWindow(
    val setting: ColorSetting,
    var x: Float,
    var y: Float,
    val width: Float = 152f
) {
    var height: Float = 205f

    private enum class Drag { NONE, WINDOW, SV, HUE, ALPHA }
    private var drag = Drag.NONE
    private var dragX = 0f
    private var dragY = 0f

    private var hue = 0f
    private var sat = 1f
    private var bri = 1f
    private var alpha = 1f
    private var lastColor: Color4b? = null
    private val hsbBuffer = FloatArray(3)

    // Interactive HEX state
    var isHexTyping = false
        private set
    private var hexBuffer = ""

    // Palette preset swatches
    private val paletteSwatches = listOf(
        Color4b.fromHex("#FF4757"), // Red
        Color4b.fromHex("#FFA502"), // Orange
        Color4b.fromHex("#ECCC68"), // Warm Yellow
        Color4b.fromHex("#2ED573"), // Mint Green
        Color4b.fromHex("#1E90FF"), // Electric Blue
        Color4b.fromHex("#A55EEA"), // Amethyst Purple
        Color4b.fromHex("#FFFFFF"), // Pure White
        Color4b.fromHex("#1E272E")  // Dark Slate
    )

    init {
        sync()
    }

    private fun sync() {
        val col = setting.value
        if (lastColor == null || col != lastColor) {
            lastColor = col
            val hsb = setting.getHSB(hsbBuffer)
            val h = hsb[0]
            val s = hsb[1]
            val b = hsb[2]
            if (s > 0.001f && b > 0.001f) hue = h
            sat = s
            bri = b
            alpha = col.a / 255f
        }
    }

    private fun applyColor() {
        lastColor = Color4b.ofHSB(hue, sat, bri, alpha).also { setting.set(it) }
    }

    fun stopHexTyping(commit: Boolean = true) {
        if (!isHexTyping) return
        if (commit && hexBuffer.isNotBlank()) {
            val clean = hexBuffer.trim()
            val parsed = runCatching { Color4b.fromHex(clean) }.getOrNull()
            if (parsed != null) {
                setting.set(parsed)
                sync()
            }
        }
        isHexTyping = false
        hexBuffer = ""
    }

    fun copyHexToClipboard() {
        val hex = setting.toHex()
        try {
            mc.keyboardHandler.clipboard = hex
            NotificationManager.show("Color Picker", "Copied $hex to clipboard")
        } catch (_: Exception) {}
    }

    fun pasteHexFromClipboard() {
        try {
            val clip = mc.keyboardHandler.clipboard?.trim().orEmpty()
            if (clip.isNotBlank()) {
                val parsed = runCatching { Color4b.fromHex(clip) }.getOrNull()
                if (parsed != null) {
                    setting.set(parsed)
                    sync()
                    NotificationManager.show("Color Picker", "Pasted ${setting.toHex()}")
                }
            }
        } catch (_: Exception) {}
    }

    fun render(matrix: Matrix4f, mouseX: Int, mouseY: Int, dt: Float) {
        sync()
        val palette = M3Theme.current

        // 1. Drop shadow & Window container
        RenderUtils.roundedRect(matrix, x - 4f, y - 2f, width + 8f, height + 6f, Color4b(0, 0, 0, 115), 10f, ClientRenderPipeline.WINDOW_RECT)
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            color = palette.surface,
            radius = 8f,
            borderWidth = 1f,
            borderColor = palette.outlineVariant.with(a = 120),
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 2. Window Header
        val headerH = 22f
        RenderUtils.roundedRect(matrix, x + 3f, y + 3f, width - 6f, headerH, palette.surfaceContainer, 6f, ClientRenderPipeline.WINDOW_RECT)

        // Title
        Fonts.google_sans_medium.drawString(
            matrix = matrix,
            text = setting.name,
            x = x + 8f,
            y = y + 7f,
            size = 9.5f,
            color = palette.onSurface,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // Close 'X' button
        val closeSize = 10f
        val closeX = x + width - 18f
        val closeY = y + 9f
        val isCloseHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), closeX - 2f, closeY - 2f, closeSize + 4f, closeSize + 4f)
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.X,
            x = closeX,
            y = closeY,
            size = closeSize,
            color = if (isCloseHovered) palette.primary else palette.onSurfaceVariant,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 3. Main SV (Saturation-Value) Square & Hue Strip
        val svX = x + 6f
        val svY = y + headerH + 6f
        val svSize = width - 28f
        val hueX = svX + svSize + 5f

        // SV Gradient box
        RenderUtils.gradientRect(
            matrix, svX, svY, svSize, svSize,
            Color4b.WHITE, Color4b.ofHSB(hue, 1f, 1f), Color4b.BLACK, Color4b.BLACK,
            ClientRenderPipeline.WINDOW_RECT
        )

        // SV selector circle indicator
        val curX = svX + sat * svSize
        val curY = svY + (1f - bri) * svSize
        RenderUtils.roundedRect(matrix, curX - 4f, curY - 4f, 8f, 8f, palette.surface, 4f, ClientRenderPipeline.WINDOW_RECT)
        RenderUtils.roundedRect(matrix, curX - 3f, curY - 3f, 6f, 6f, Color4b.WHITE, 3f, ClientRenderPipeline.WINDOW_RECT)

        // Hue vertical rainbow strip
        val segH = svSize / 12f
        for (i in 0 until 12) {
            val c1 = Color4b.ofHSB(i / 12f, 1f, 1f)
            val c2 = Color4b.ofHSB((i + 1) / 12f, 1f, 1f)
            RenderUtils.gradientRect(matrix, hueX, svY + i * segH, 11f, segH, c1, c1, c2, c2, ClientRenderPipeline.WINDOW_RECT)
        }
        val hueIndicatorY = (svY + hue * svSize).coerceIn(svY, svY + svSize)
        RenderUtils.roundedRect(matrix, hueX - 1f, hueIndicatorY - 2f, 13f, 4f, palette.surface, 2f, ClientRenderPipeline.WINDOW_RECT)
        RenderUtils.roundedRect(matrix, hueX, hueIndicatorY - 1.5f, 11f, 3f, Color4b.WHITE, 1.5f, ClientRenderPipeline.WINDOW_RECT)

        var curContentY = svY + svSize + 6f

        // 4. Alpha Slider (if supported)
        if (setting.hasAlpha) {
            val alphaW = width - 12f
            val alphaH = 10f
            val cols = (alphaW / 6f).toInt() + 1

            // Checkerboard background for alpha
            for (cIdx in 0 until cols) {
                val cx = svX + cIdx * 6f
                val cw = 6f.coerceAtMost(svX + alphaW - cx)
                if (cw <= 0f) continue
                val topLight = cIdx % 2 == 0
                RenderUtils.rect(matrix, cx, curContentY, cw, 5f, if (topLight) palette.surfaceBright else palette.surfaceContainer, ClientRenderPipeline.WINDOW_RECT)
                RenderUtils.rect(matrix, cx, curContentY + 5f, cw, 5f, if (topLight) palette.surfaceContainer else palette.surfaceBright, ClientRenderPipeline.WINDOW_RECT)
            }

            val col = setting.value
            RenderUtils.gradientRect(
                matrix, svX, curContentY, alphaW, alphaH,
                Color4b(col.r, col.g, col.b, 0), Color4b(col.r, col.g, col.b, 255),
                Color4b(col.r, col.g, col.b, 255), Color4b(col.r, col.g, col.b, 0),
                ClientRenderPipeline.WINDOW_RECT
            )

            val alphaIndicatorX = (svX + alpha * alphaW).coerceIn(svX, svX + alphaW)
            RenderUtils.roundedRect(matrix, alphaIndicatorX - 2f, curContentY - 1f, 4f, 12f, palette.surface, 2f, ClientRenderPipeline.WINDOW_RECT)
            RenderUtils.roundedRect(matrix, alphaIndicatorX - 1.5f, curContentY, 3f, 10f, Color4b.WHITE, 1.5f, ClientRenderPipeline.WINDOW_RECT)

            curContentY += alphaH + 6f
        }

        // 5. Preset Swatches (Quick Color Palette)
        val swatchSize = 11.5f
        val swatchGap = 3.5f
        val swatchStartY = curContentY
        var swatchCurX = svX

        for (swatch in paletteSwatches) {
            val isSwatchHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), swatchCurX, swatchStartY, swatchSize, swatchSize)
            RenderUtils.roundedRect(
                matrix = matrix,
                x = swatchCurX,
                y = swatchStartY,
                width = swatchSize,
                height = swatchSize,
                color = swatch,
                radius = if (isSwatchHovered) 3.5f else 2.5f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
            if (isSwatchHovered) {
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = swatchCurX - 1f,
                    y = swatchStartY - 1f,
                    width = swatchSize + 2f,
                    height = swatchSize + 2f,
                    color = Color4b(255, 255, 255, 80),
                    radius = 3.5f,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            }
            swatchCurX += swatchSize + swatchGap
        }

        curContentY += swatchSize + 6f

        // 6. Preview + Interactive HEX Field + Copy/Paste
        val previewW = 20f
        val previewH = 16f
        val previewX = svX

        // Checkerboard behind preview
        RenderUtils.rect(matrix, previewX, curContentY, previewW * 0.5f, previewH * 0.5f, palette.surfaceBright, ClientRenderPipeline.WINDOW_RECT)
        RenderUtils.rect(matrix, previewX + previewW * 0.5f, curContentY + previewH * 0.5f, previewW * 0.5f, previewH * 0.5f, palette.surfaceBright, ClientRenderPipeline.WINDOW_RECT)
        RenderUtils.roundedRect(matrix, previewX, curContentY, previewW, previewH, setting.value, 3f, ClientRenderPipeline.WINDOW_RECT)

        // HEX Input Field
        val hexX = previewX + previewW + 5f
        val hexW = 66f
        val hexH = previewH
        val isHexHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), hexX, curContentY, hexW, hexH)

        val hexBg = if (isHexTyping) palette.surfaceContainerHighest else palette.surfaceContainerHigh
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = hexX,
            y = curContentY,
            width = hexW,
            height = hexH,
            color = hexBg,
            radius = 3f,
            borderWidth = if (isHexTyping || isHexHovered) 1f else 0f,
            borderColor = if (isHexTyping) palette.primary else palette.outlineVariant,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val cursor = if (isHexTyping && (System.currentTimeMillis() / 450) % 2 == 0L) "|" else ""
        val hexText = if (isHexTyping) "$hexBuffer$cursor" else setting.toHex()
        Fonts.google_sans_medium.drawString(
            matrix = matrix,
            text = hexText,
            x = hexX + 4f,
            y = curContentY + 4f,
            size = 8f,
            color = if (isHexTyping) palette.primary else palette.onSurface,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // Copy button [C]
        val btnW = 22f
        val btnH = previewH
        val copyX = hexX + hexW + 4f
        val isCopyHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), copyX, curContentY, btnW, btnH)
        RenderUtils.roundedRect(
            matrix = matrix,
            x = copyX,
            y = curContentY,
            width = btnW,
            height = btnH,
            color = if (isCopyHovered) palette.primaryContainer else palette.surfaceContainerHigh,
            radius = 3f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
        Fonts.google_sans_medium.drawCenteredString(
            matrix = matrix,
            text = "Copy",
            centerX = copyX + btnW * 0.5f,
            y = curContentY + 4.5f,
            size = 7.5f,
            color = if (isCopyHovered) palette.onPrimaryContainer else palette.onSurfaceVariant,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // Paste button [P]
        val pasteX = copyX + btnW + 3f
        val isPasteHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), pasteX, curContentY, btnW, btnH)
        RenderUtils.roundedRect(
            matrix = matrix,
            x = pasteX,
            y = curContentY,
            width = btnW,
            height = btnH,
            color = if (isPasteHovered) palette.primaryContainer else palette.surfaceContainerHigh,
            radius = 3f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
        Fonts.google_sans_medium.drawCenteredString(
            matrix = matrix,
            text = "Paste",
            centerX = pasteX + btnW * 0.5f,
            y = curContentY + 4.5f,
            size = 7.5f,
            color = if (isPasteHovered) palette.onPrimaryContainer else palette.onSurfaceVariant,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        curContentY += previewH + 6f
        this.height = curContentY - y
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (!isHovered(mouseX, mouseY, x, y, width, height)) {
            if (isHexTyping) stopHexTyping(commit = true)
            return false
        }

        if (button != 0) return true

        // 1. Close button
        val closeX = x + width - 18f
        val closeY = y + 9f
        if (isHovered(mouseX, mouseY, closeX - 3f, closeY - 3f, 16f, 16f)) {
            return false // Closes the picker window in ClickGuiScreen
        }

        // 2. Drag window header
        if (isHovered(mouseX, mouseY, x, y, width - 20f, 24f)) {
            drag = Drag.WINDOW
            dragX = (mouseX - x).toFloat()
            dragY = (mouseY - y).toFloat()
            return true
        }

        val svX = x + 6f
        val svY = y + 28f
        val svSize = width - 28f
        val hueX = svX + svSize + 5f

        // 3. SV Saturation/Brightness square
        if (isHovered(mouseX, mouseY, svX, svY, svSize, svSize)) {
            if (isHexTyping) stopHexTyping(commit = true)
            drag = Drag.SV
            updateSV(mouseX, mouseY)
            return true
        }

        // 4. Hue slider
        if (isHovered(mouseX, mouseY, hueX - 2f, svY, 15f, svSize)) {
            if (isHexTyping) stopHexTyping(commit = true)
            drag = Drag.HUE
            updateHue(mouseY)
            return true
        }

        var curContentY = svY + svSize + 6f

        // 5. Alpha slider
        if (setting.hasAlpha) {
            val alphaW = width - 12f
            if (isHovered(mouseX, mouseY, svX, curContentY - 2f, alphaW, 14f)) {
                if (isHexTyping) stopHexTyping(commit = true)
                drag = Drag.ALPHA
                updateAlpha(mouseX)
                return true
            }
            curContentY += 16f
        }

        // 6. Palette Swatches
        val swatchSize = 11.5f
        val swatchGap = 3.5f
        var swatchCurX = svX
        for (swatch in paletteSwatches) {
            if (isHovered(mouseX, mouseY, swatchCurX, curContentY, swatchSize, swatchSize)) {
                if (isHexTyping) stopHexTyping(commit = true)
                setting.set(if (setting.hasAlpha) swatch.with(a = (alpha * 255).toInt()) else swatch)
                sync()
                return true
            }
            swatchCurX += swatchSize + swatchGap
        }
        curContentY += swatchSize + 6f

        // 7. Preview & HEX controls
        val previewW = 20f
        val hexX = svX + previewW + 5f
        val hexW = 66f
        val hexH = 16f

        // HEX box click
        if (isHovered(mouseX, mouseY, hexX, curContentY, hexW, hexH)) {
            if (!isHexTyping) {
                isHexTyping = true
                hexBuffer = setting.toHex()
            }
            return true
        }

        // Copy button click
        val btnW = 22f
        val copyX = hexX + hexW + 4f
        if (isHovered(mouseX, mouseY, copyX, curContentY, btnW, hexH)) {
            copyHexToClipboard()
            return true
        }

        // Paste button click
        val pasteX = copyX + btnW + 3f
        if (isHovered(mouseX, mouseY, pasteX, curContentY, btnW, hexH)) {
            pasteHexFromClipboard()
            return true
        }

        if (isHexTyping) {
            stopHexTyping(commit = true)
        }

        return true
    }

    fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (button != 0 || drag == Drag.NONE) return false
        when (drag) {
            Drag.WINDOW -> {
                val maxX = (mc.window.guiScaledWidth - width - 4f).coerceAtLeast(4f)
                val maxY = (mc.window.guiScaledHeight - height - 4f).coerceAtLeast(4f)
                x = (mouseX - dragX).toFloat().coerceIn(4f, maxX)
                y = (mouseY - dragY).toFloat().coerceIn(4f, maxY)
            }
            Drag.SV -> updateSV(mouseX, mouseY)
            Drag.HUE -> updateHue(mouseY)
            Drag.ALPHA -> updateAlpha(mouseX)
            Drag.NONE -> {}
        }
        return true
    }

    fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) {
        if (button == 0) drag = Drag.NONE
    }

    fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (isHexTyping) {
            when (keyCode) {
                InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    stopHexTyping(commit = true)
                    return true
                }
                InputConstants.KEY_ESCAPE -> {
                    stopHexTyping(commit = false)
                    return true
                }
                InputConstants.KEY_BACKSPACE -> {
                    if (hexBuffer.isNotEmpty()) {
                        hexBuffer = hexBuffer.dropLast(1)
                    }
                    return true
                }
                InputConstants.KEY_V -> {
                    val isCtrl = (modifiers and 192) != 0 || (modifiers and 2) != 0 || InputConstants.isKeyDown(341) || InputConstants.isKeyDown(345)
                    if (isCtrl) {
                        pasteHexFromClipboard()
                        return true
                    }
                }
                InputConstants.KEY_C -> {
                    val isCtrl = (modifiers and 192) != 0 || (modifiers and 2) != 0 || InputConstants.isKeyDown(341) || InputConstants.isKeyDown(345)
                    if (isCtrl) {
                        copyHexToClipboard()
                        return true
                    }
                }
            }
            return true
        }
        return false
    }

    fun charTyped(ch: Char): Boolean {
        if (isHexTyping) {
            val upper = ch.uppercaseChar()
            if (upper in '0'..'9' || upper in 'A'..'F' || upper == '#') {
                if (upper == '#' && hexBuffer.isNotEmpty()) return true
                val maxLen = if (setting.hasAlpha) 9 else 7
                if (hexBuffer.length < maxLen) {
                    hexBuffer += upper
                }
                return true
            }
            return true
        }
        return false
    }

    private fun updateSV(mouseX: Double, mouseY: Double) {
        val svX = x + 6f
        val svY = y + 28f
        val svSize = width - 28f
        sat = ((mouseX - svX) / svSize).toFloat().coerceIn(0f, 1f)
        bri = (1f - (mouseY - svY) / svSize).toFloat().coerceIn(0f, 1f)
        applyColor()
    }

    private fun updateHue(mouseY: Double) {
        val svY = y + 28f
        val svSize = width - 28f
        hue = ((mouseY - svY) / svSize).toFloat().coerceIn(0f, 1f)
        applyColor()
    }

    private fun updateAlpha(mouseX: Double) {
        val svX = x + 6f
        val alphaW = width - 12f
        alpha = ((mouseX - svX) / alphaW).toFloat().coerceIn(0f, 1f)
        applyColor()
    }

    private fun isHovered(mouseX: Double, mouseY: Double, x: Float, y: Float, w: Float, h: Float): Boolean =
        mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h
}
