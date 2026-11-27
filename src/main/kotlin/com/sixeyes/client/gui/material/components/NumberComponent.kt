package com.sixeyes.client.gui.material.components

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.gui.material.AnimFloat
import com.sixeyes.client.gui.material.ClickGuiScreen
import com.sixeyes.client.gui.material.HolidayAmbientRenderer
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.ClickGuiModule
import com.sixeyes.module.setting.NumberSetting
import org.joml.Matrix4f

class NumberComponent(private val numSetting: NumberSetting) : SettingComponent(numSetting) {
    private var isDragging = false
    private val thumbAnim = AnimFloat(0f, 0f, 16f)

    var isTyping: Boolean = false
        private set
    private var typingBuffer: String = ""

    fun stopTyping(commit: Boolean = true) {
        if (!isTyping) return
        if (commit && typingBuffer.isNotBlank()) {
            val parsed = typingBuffer.toDoubleOrNull()
            if (parsed != null) {
                numSetting.set(parsed.coerceIn(numSetting.min, numSetting.max))
            }
        }
        isTyping = false
        typingBuffer = ""
    }

    override fun render(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        mouseX: Int,
        mouseY: Int,
        dt: Float
    ): Float {
        this.x = x
        this.y = y
        this.width = width
        this.height = 26f

        val palette = M3Theme.current
        val hovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), x, y, width, height)
        val expandThumb = thumbAnim.update(if (hovered || isDragging) 1f else 0f, dt)

        val cursor = if (isTyping && (System.currentTimeMillis() / 450) % 2 == 0L) "|" else ""
        val valText = if (isTyping) "$typingBuffer$cursor" else numSetting.getFormattedValue()
        val valW = Fonts.google_sans_medium.width(valText, 10f)

        val valBoxW = (valW + 6f).coerceAtLeast(18f)
        val valBoxX = x + width - valBoxW - 2f
        val valBoxY = y + 1f
        val valBoxH = 12f
        val isValHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), valBoxX, valBoxY, valBoxW, valBoxH)

        val maxTextW = valBoxX - (x + 2f) - 4f
        val fitted = fitText(numSetting.name, maxTextW, baseSize = 10f, minSize = 8f)

        // Setting name
        Fonts.google_sans_regular.drawString(
            matrix = matrix,
            text = fitted.text,
            x = x + 2f,
            y = y + 2f,
            size = fitted.size,
            color = palette.onSurface,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        val retroNewYear = UIColors.isRetroNewYear
        val activePrimary = if (retroNewYear) UIColors.festiveGold else UIColors.activeAccent()

        // Value text chip / input box
        if (isTyping) {
            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = valBoxX,
                y = valBoxY,
                width = valBoxW,
                height = valBoxH,
                color = palette.surfaceContainerHighest,
                radius = 3f,
                borderWidth = 1f,
                borderColor = activePrimary,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        } else if (isValHovered) {
            RenderUtils.roundedRect(
                matrix = matrix,
                x = valBoxX,
                y = valBoxY,
                width = valBoxW,
                height = valBoxH,
                color = if (retroNewYear) Color4b(60, 48, 44, 180) else palette.surfaceContainerHigh.with(a = 150),
                radius = 3f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        Fonts.google_sans_medium.drawRightString(
            matrix = matrix,
            text = valText,
            rightX = x + width - 4f,
            y = y + 2.5f,
            size = 10f,
            color = if (isTyping || isValHovered) activePrimary else if (retroNewYear) Color4b(235, 225, 212, 210) else palette.onSurfaceVariant,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // Track and thumb
        val trackX = x + 2f
        val trackY = y + 17f
        val trackW = width - 4f
        val trackH = 3.5f
        val trackRadius = 1.75f

        val range = (numSetting.max - numSetting.min).coerceAtLeast(0.0001)
        val percentage = ((numSetting.value - numSetting.min) / range).coerceIn(0.0, 1.0).toFloat()
        val fillW = trackW * percentage
        val trackBg = if (retroNewYear) Color4b(40, 44, 42, 255) else Color4b(54, 50, 64, 255)

        RenderUtils.roundedRect(
            matrix = matrix,
            x = trackX,
            y = trackY,
            width = trackW,
            height = trackH,
            color = trackBg,
            radius = trackRadius,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        if (fillW > 0.5f) {
            if (retroNewYear) {
                RenderUtils.roundedGradientRect(
                    matrix = matrix,
                    x = trackX,
                    y = trackY,
                    width = fillW,
                    height = trackH,
                    radius = trackRadius,
                    topLeft = UIColors.festiveRuby,
                    topRight = UIColors.festiveGold,
                    bottomRight = UIColors.festiveGold,
                    bottomLeft = UIColors.festiveRuby,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            } else {
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = trackX,
                    y = trackY,
                    width = fillW,
                    height = trackH,
                    color = activePrimary,
                    radius = trackRadius,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            }
        }

        val thumbBaseSize = 8f
        val thumbSize = thumbBaseSize + expandThumb * 2f
        val thumbX = trackX + fillW - thumbSize * 0.5f
        val thumbY = trackY + (trackH - thumbSize) * 0.5f

        if (retroNewYear) {
            // Soft glow around golden bead thumb when hovered/dragged
            if (hovered || isDragging) {
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = thumbX - 2f,
                    y = thumbY - 2f,
                    width = thumbSize + 4f,
                    height = thumbSize + 4f,
                    color = UIColors.festiveGold.with(a = 80),
                    radius = (thumbSize + 4f) * 0.5f,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            }
            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = thumbX,
                y = thumbY,
                width = thumbSize,
                height = thumbSize,
                color = UIColors.festiveGold,
                radius = thumbSize * 0.5f,
                borderWidth = 0.8f,
                borderColor = UIColors.festiveGoldWarm,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        } else {
            RenderUtils.roundedRect(
                matrix = matrix,
                x = thumbX,
                y = thumbY,
                width = thumbSize,
                height = thumbSize,
                color = activePrimary,
                radius = thumbSize * 0.5f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        if (isDragging) {
            updateValueFromMouse(mouseX.toDouble(), trackX, trackW)
        }

        return height
    }

    private fun updateValueFromMouse(mouseX: Double, trackX: Float, trackW: Float) {
        val pct = ((mouseX - trackX) / trackW).coerceIn(0.0, 1.0)
        val rawVal = numSetting.min + pct * (numSetting.max - numSetting.min)
        val oldVal = numSetting.value
        numSetting.set(rawVal)
        if (numSetting.value != oldVal && ClickGuiModule.sounds && UIColors.isRetroNewYear && ClickGuiModule.holidaySounds) {
            HolidayAmbientRenderer.playSliderStepSound()
        }
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (isHovered(mouseX, mouseY, x, y, width, height)) {
            if (button == 1) {
                // Right-Click: Instant reset to default value
                numSetting.reset()
                if (ClickGuiModule.sounds) {
                    HolidayAmbientRenderer.playSliderStepSound()
                }
                return true
            }

            if (button == 0) {
                val valW = Fonts.google_sans_medium.width(numSetting.getFormattedValue(), 10f)
                val valBoxW = (valW + 8f).coerceAtLeast(20f)
                val valBoxX = x + width - valBoxW - 2f
                if (isHovered(mouseX, mouseY, valBoxX, y + 1f, valBoxW, 13f)) {
                    if (!isTyping) {
                        ClickGuiScreen.clearAllListening(exceptNumber = this)
                        isTyping = true
                        typingBuffer = numSetting.getFormattedValue()
                    }
                    return true
                }

                if (isTyping) {
                    stopTyping(commit = true)
                }
                isDragging = true
                updateValueFromMouse(mouseX, x + 2f, width - 4f)
                return true
            }
        } else if (isTyping) {
            stopTyping(commit = true)
        }
        return false
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) {
        if (button == 0) {
            isDragging = false
        }
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double) {
        if (isDragging && button == 0) {
            updateValueFromMouse(mouseX, x + 2f, width - 4f)
        }
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (isTyping) {
            when (keyCode) {
                InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    stopTyping(commit = true)
                    return true
                }
                InputConstants.KEY_ESCAPE -> {
                    stopTyping(commit = false)
                    return true
                }
                InputConstants.KEY_BACKSPACE -> {
                    if (typingBuffer.isNotEmpty()) {
                        typingBuffer = typingBuffer.dropLast(1)
                    }
                    return true
                }
            }
            return true
        }
        return false
    }

    override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
        if (isTyping) {
            if (codePoint in '0'..'9' || codePoint == '.' || codePoint == '-') {
                if (codePoint == '-' && typingBuffer.isNotEmpty()) return true
                if (codePoint == '.' && typingBuffer.contains('.')) return true
                if (typingBuffer.length < 12) {
                    typingBuffer += codePoint
                }
                return true
            }
            return true
        }
        return false
    }
}
