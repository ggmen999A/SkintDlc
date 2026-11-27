package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.InformationWidget
import kotlin.math.hypot

class BPSWidget : InformationWidget(4f, 405f) {
    override val name: String = "BPS"
    override val icon: Int = LucideIcons.GAUGE

    override fun getValue(): String {
        val player = mc.player ?: return "0.00 m/s"
        val dx = player.x - player.xo
        val dz = player.z - player.zo
        val bps = hypot(dx, dz) * 20.0
        return "%.2f m/s".format(bps)
    }
}
