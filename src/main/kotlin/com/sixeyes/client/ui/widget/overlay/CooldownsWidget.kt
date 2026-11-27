package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.isHudEditing
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.ContainerWidget
import com.sixeyes.client.ui.widget.UIColors

class CooldownsWidget : ContainerWidget(500f, 140f) {
    override val name: String = "Cooldowns"
    override val icon: Int = LucideIcons.TIMER

    override fun getCurrentData(): Map<String, ColoredString> {
        val cooldownData = LinkedHashMap<String, ColoredString>()
        val player = mc.player

        if (player != null) {
            val cooldowns = player.cooldowns

            for (i in 0 until player.inventory.containerSize) {
                val stack = player.inventory.getItem(i)
                if (stack.isEmpty) continue
                if (!cooldowns.isOnCooldown(stack)) continue

                val pct = cooldowns.getCooldownPercent(stack, 0f)
                if (pct > 0f) {
                    val name = stack.hoverName.string
                    if (!cooldownData.containsKey(name)) {
                        val sec = "%.1fs".format(pct * 15f)
                        cooldownData[name] = ColoredString(sec, UIColors.secondary(), pct)
                    }
                }
            }
        }

        if (cooldownData.isEmpty() && isHudEditing) {
            cooldownData["Ender Pearl"] = ColoredString("12.4s", UIColors.secondary(), 0.65f)
            cooldownData["Golden Apple"] = ColoredString("2.8s", UIColors.positiveColor(), 0.35f)
        }

        return cooldownData
    }
}
