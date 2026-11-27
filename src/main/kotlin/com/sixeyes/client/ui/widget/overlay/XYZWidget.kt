package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.InformationWidget
import net.minecraft.core.Direction

class XYZWidget : InformationWidget(4f, 390f) {
    override val name: String = "XYZ"
    override val icon: Int = LucideIcons.MAP_PIN

    override fun getValue(): String {
        val player = mc.player ?: return "0.0, 0.0, 0.0"
        val facing = player.direction.name.lowercase().replaceFirstChar { it.uppercase() }
        val axisHint = when (player.direction.axis) {
            Direction.Axis.X -> if (player.direction.stepX > 0) "+X" else "-X"
            Direction.Axis.Z -> if (player.direction.stepZ > 0) "+Z" else "-Z"
            else -> ""
        }
        val facingTag = if (axisHint.isNotEmpty()) "[$facing $axisHint]" else "[$facing]"
        return "%.1f, %.1f, %.1f %s".format(player.x, player.y, player.z, facingTag)
    }
}
