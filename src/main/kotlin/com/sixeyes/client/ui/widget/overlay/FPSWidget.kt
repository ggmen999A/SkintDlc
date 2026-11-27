package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.InformationWidget

class FPSWidget : InformationWidget(4f, 420f) {
    override val name: String = "FPS"
    override val icon: Int = LucideIcons.CPU
    private var animFps: Float = 0f

    override fun getValue(): String {
        val target = mc.fps.toFloat()
        animFps += (target - animFps) * 0.2f
        val fpsInt = animFps.toInt()
        val frameMs = if (fpsInt > 0) 1000f / fpsInt else 0f
        return "%d (%.1fms)".format(fpsInt, frameMs)
    }
}
