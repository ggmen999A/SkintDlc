package com.sixeyes.client.ui.widget

import com.sixeyes.client.util.render.font.Font
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.InterfaceModule
import org.joml.Matrix4f

abstract class Widget(initialX: Float, initialY: Float) {
    abstract val name: String

    val draggable: Draggable by lazy {
        DraggableManager.create(name, initialX, initialY)
    }

    val isEnabled: Boolean
        get() = InterfaceModule.isWidgetActive(name)

    val duration: Long = 100L
    val easing: Easing = Easing.SINE_OUT

    fun scaled(value: Float): Float = value * InterfaceModule.scale
    fun getScale(): Float = InterfaceModule.scale
    fun getGap(): Float = scaled(3f)

    val mediumFont: Font
        get() = Fonts.product_sans_medium

    val semiBoldFont: Font
        get() = Fonts.product_sans_bold

    abstract fun render(matrix: Matrix4f)
}
