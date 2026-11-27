package com.sixeyes.client.ui.widget

import com.sixeyes.client.extensions.isHudEditing
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.ScissorUtil
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import org.joml.Matrix4f

abstract class ContainerWidget(initialX: Float, initialY: Float) : Widget(initialX, initialY) {
    open val icon: Int? = null
    val activeElements = ArrayList<ContainerElement>()

    private val showAnimation = AnimationUtil()
    private val widthAnimation = AnimationUtil()
    private val heightAnimation = AnimationUtil()
    private var targetWidth: Float = 0f
    private var targetHeight: Float = 0f
    private var containerHeight: Float = 0f

    fun shouldShow(): Boolean =
        activeElements.any { it.valid || it.animation.value > 0.01 }

    fun containerElements(): List<ContainerElement> {
        return activeElements
    }

    protected abstract fun getCurrentData(): Map<String, ColoredString>

    protected open fun shouldKeep(element: ContainerElement, currentData: Map<String, ColoredString>): Boolean =
        currentData.containsKey(element.first)

    private fun getOffset(): Float = getGap() * 1.3f
    private fun getDefaultHeight(): Float = getFontSize(true) + getGap() * 3f
    private fun fullAlpha(): Int = (showAnimation.value * 255.0).toInt().coerceIn(0, 255)
    private fun getFontSize(header: Boolean): Float = scaled(if (header) 8f else 7f)

    override fun render(matrix: Matrix4f) {
        val x = draggable.x
        val y = draggable.y

        // Always update elements first so shouldShow() has up-to-date state
        updateActiveElements()

        widthAnimation.update()
        heightAnimation.update()
        showAnimation.update()

        val inScreen = isHudEditing
        val visible = shouldShow() || inScreen
        showAnimation.run(if (visible) 1.0 else 0.0, duration, easing)

        // Always calculate targetWidth and targetHeight
        val offset = getOffset() * 1.2f
        val headerSize = getFontSize(true)
        val headerWidth = mediumFont.getWidth(name, headerSize)

        val ic = icon
        val iconSize = if (ic != null) scaled(11f) else 0f
        val iconGap = if (ic != null) scaled(4.5f) else 0f
        val headerContentW = if (ic != null) iconSize + iconGap + headerWidth else headerWidth

        targetWidth = headerContentW + getOffset() * 4f
        targetHeight = getDefaultHeight()
        containerHeight = 0f

        val elementSize = getFontSize(false)
        for (containerElement in activeElements) {
            val first = containerElement.first
            val second = containerElement.second.text
            val hasProgress = containerElement.second.progress in 0f..1f
            val addition = elementSize + getGap() + (if (hasProgress) scaled(3f) else 0f)
            if (containerElement.valid) {
                addHeight(addition)
            }
            updateWidth(first, second, offset * 4f)
        }

        // If widget was completely hidden, initialize width/height immediately to prevent popping
        if (showAnimation.value <= 0.01 && !visible) {
            widthAnimation.setImmediate(targetWidth.toDouble())
            heightAnimation.setImmediate(targetHeight.toDouble())
        } else {
            widthAnimation.run(targetWidth.toDouble(), duration, easing)
            heightAnimation.run(targetHeight.toDouble(), duration, easing)
        }

        val animWidth = widthAnimation.value.toFloat().coerceAtLeast(targetWidth.coerceAtLeast(30f))
        val animHeight = heightAnimation.value.toFloat().coerceAtLeast(targetHeight.coerceAtLeast(getDefaultHeight()))

        draggable.width = animWidth
        draggable.height = animHeight

        if (showAnimation.value <= 0.01) return

        val round = getGap() * 2f
        val alpha = fullAlpha()

        HudSurface.draw(matrix, x, y, animWidth, animHeight, round, alpha)

        if (ic != null) {
            val totalHeaderW = iconSize + iconGap + headerWidth
            val iconX = x + (animWidth - totalHeaderW) * 0.5f
            val iconY = y + (getDefaultHeight() - iconSize) * 0.5f
            // Keep each widget's own semantic icon; the holiday theme changes the
            // ornamentation and palette without replacing every widget with one glyph.
            LucideIcons.draw(
                matrix = matrix,
                codepoint = ic,
                x = iconX,
                y = iconY,
                size = iconSize,
                color = UIColors.primary(alpha),
                pipeline = ClientRenderPipeline.GUI_RECT
            )
            mediumFont.drawGradientString(
                matrix, name,
                iconX + iconSize + iconGap,
                y + getDefaultHeight() / 2f - headerSize / 2f,
                headerSize,
                UIColors.primary(alpha),
                UIColors.secondary(alpha),
                headerWidth / 4f
            )
        } else {
            mediumFont.drawCenteredGradientString(
                matrix, name,
                x + animWidth / 2f,
                y + getDefaultHeight() / 2f - headerSize / 2f,
                headerSize,
                UIColors.primary(alpha),
                UIColors.secondary(alpha),
                headerWidth / 4f
            )
        }

        ScissorUtil.withScissor(x, y, animWidth, animHeight) {
            var elementY = y + getDefaultHeight() + offset / 2f
            val xFirst = x + offset
            val xSecondBase = x + animWidth - offset

            for (containerElement in activeElements) {
                val first = containerElement.first
                val second = containerElement.second.text
                val anim = containerElement.animation.value.toFloat()
                val sex = scaled(2f) * (1f - anim)
                val elementAlpha = (anim * showAnimation.value * 255.0).toInt().coerceIn(0, 255)

                mediumFont.drawString(matrix, first, xFirst, elementY - sex, elementSize, UIColors.textColor(elementAlpha))

                val secondWidth = mediumFont.getWidth(second, elementSize)
                val secondColor = containerElement.second.color
                val elementSecondColor = Color4b(secondColor.r, secondColor.g, secondColor.b, elementAlpha)

                val progress = containerElement.second.progress
                val hasProgress = progress in 0f..1f

                val isKeybind = this is com.sixeyes.client.ui.widget.overlay.KeybindsWidget
                if (isKeybind && second.isNotEmpty()) {
                    val keyPadX = scaled(3.5f)
                    val keyPadY = scaled(1.5f)
                    val keyW = secondWidth + keyPadX * 2f
                    val keyH = elementSize + keyPadY * 2f
                    val keyX = xSecondBase - keyW
                    val keyY = elementY - sex - keyPadY
                    RenderUtils.roundedRectWithBorder(
                        matrix = matrix,
                        x = keyX,
                        y = keyY,
                        width = keyW,
                        height = keyH,
                        color = UIColors.textColor((elementAlpha * 0.12f).toInt()),
                        radius = scaled(2.5f),
                        borderWidth = 0.6f,
                        borderColor = UIColors.textColor((elementAlpha * 0.25f).toInt()),
                        pipeline = ClientRenderPipeline.GUI_RECT
                    )
                    mediumFont.drawString(matrix, second, keyX + keyPadX, elementY - sex, elementSize, elementSecondColor)
                } else {
                    mediumFont.drawString(matrix, second, xSecondBase - secondWidth, elementY - sex, elementSize, elementSecondColor)
                }

                if (hasProgress) {
                    val barY = elementY - sex + elementSize + scaled(2f)
                    val barW = xSecondBase - xFirst
                    val bgCol = UIColors.textColor((elementAlpha * 0.12f).toInt())
                    val fillCol = Color4b(secondColor.r, secondColor.g, secondColor.b, (elementAlpha * 0.75f).toInt())
                    RenderUtils.roundedRect(matrix, xFirst, barY, barW, scaled(1.5f), bgCol, 0.75f)
                    if (progress > 0.01f) {
                        RenderUtils.roundedRect(matrix, xFirst, barY, (barW * progress).coerceAtMost(barW), scaled(1.5f), fillCol, 0.75f)
                    }
                }

                val addition = elementSize + getGap() + (if (hasProgress) scaled(3f) else 0f)
                elementY += addition * anim
            }
        }
    }

    private fun addHeight(value: Float) {
        containerHeight += value
        targetHeight = getDefaultHeight() + containerHeight + getOffset()
    }

    private fun updateWidth(first: String, second: String, gap: Float) {
        val fontSize = getFontSize(false)
        val firstWidth = mediumFont.getWidth(first, fontSize)
        val secondWidth = mediumFont.getWidth(second, fontSize)
        val total = firstWidth + gap + secondWidth
        if (total > targetWidth) {
            targetWidth = total
        }
    }

    private fun updateActiveElements() {
        for (element in activeElements) {
            element.animation.update()
        }

        val currentData = getCurrentData()
        val lookup = HashMap<String, ContainerElement>(activeElements.size * 2 + 1)
        for (e in activeElements) {
            lookup[e.first] = e
        }

        for ((name, value) in currentData) {
            val element = lookup[name]
            if (element == null) {
                val newElement = ContainerElement(name, value)
                newElement.valid = true
                newElement.animation.run(1.0, duration, easing)
                activeElements.add(newElement)
                lookup[name] = newElement
            } else {
                if (element.second != value) {
                    element.second = value
                }
                element.valid = true
            }
        }

        val iterator = activeElements.iterator()
        while (iterator.hasNext()) {
            val element = iterator.next()
            val anim = element.animation

            if (!shouldKeep(element, currentData)) {
                element.valid = false
                anim.run(0.0, duration, easing)
                if (anim.value <= 0.05) {
                    iterator.remove()
                }
            } else if (element.valid) {
                anim.run(1.0, duration, easing)
            }
        }
    }

    class ContainerElement(
        var first: String,
        var second: ColoredString
    ) {
        var valid: Boolean = true
        val animation = AnimationUtil()
    }

    data class ColoredString(
        val text: String,
        val color: Color4b = UIColors.textColor(),
        val progress: Float = -1f
    )
}
