package com.sixeyes.client.gui.material

import com.sixeyes.client.extensions.Category
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import org.joml.Matrix4f

object CategoryIcons {
    fun getIcon(category: Category): Int = when (category) {
        Category.COMBAT -> LucideIcons.SWORDS
        Category.MOVEMENT -> LucideIcons.ZAP
        Category.RENDER -> LucideIcons.EYE
        Category.PLAYER -> LucideIcons.USER
        Category.OTHER -> LucideIcons.SLIDERS
    }

    fun draw(
        matrix: Matrix4f,
        category: Category,
        x: Float,
        y: Float,
        size: Float,
        color: Color4b,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.WINDOW_RECT
    ) {
        LucideIcons.draw(
            matrix = matrix,
            codepoint = getIcon(category),
            x = x,
            y = y,
            size = size,
            color = color,
            pipeline = pipeline
        )
    }
}
