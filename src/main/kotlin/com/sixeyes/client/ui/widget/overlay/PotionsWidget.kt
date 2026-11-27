package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.isHudEditing
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.ContainerWidget
import com.sixeyes.client.ui.widget.UIColors
import net.minecraft.network.chat.Component

class PotionsWidget : ContainerWidget(4f, 40f) {
    override val name: String = "Potions"
    override val icon: Int = LucideIcons.FLASK

    private val BAD_EFFECTS = setOf(
        "wither", "poison", "slowness", "weakness", "mining_fatigue",
        "nausea", "blindness", "hunger", "levitation", "unluck", "darkness"
    )

    private val COOL_EFFECTS = setOf(
        "speed", "strength", "regeneration", "resistance", "fire_resistance",
        "water_breathing", "invisibility", "night_vision", "absorption", "saturation"
    )

    private val maxDurations = HashMap<String, Int>()

    override fun getCurrentData(): Map<String, ColoredString> {
        val map = LinkedHashMap<String, ColoredString>()
        val player = mc.player

        if (player != null) {
            for (effect in player.activeEffects) {
                val key = effect.effect.registeredName.lowercase()
                val curDur = effect.duration
                val isInfinite = curDur < 0 || curDur > 32000

                val maxDur = maxDurations.compute(key) { _, prev ->
                    if (prev == null || curDur > prev) curDur else prev
                } ?: curDur

                val progress = if (isInfinite || maxDur <= 0) -1f else (curDur.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f)

                val totalSeconds = curDur / 20
                val isExpiring = !isInfinite && totalSeconds in 1..4
                val isBad = BAD_EFFECTS.any { key.contains(it) }
                val isGood = COOL_EFFECTS.any { key.contains(it) }
                val baseColor = when {
                    isBad -> UIColors.negativeColor()
                    isGood -> UIColors.positiveColor()
                    else -> UIColors.textColor()
                }
                val finalColor = if (isExpiring) {
                    UIColors.flashingColor(UIColors.negativeColor(), baseColor)
                } else {
                    baseColor
                }

                val level = when (effect.amplifier) {
                    0 -> ""
                    1 -> " II"
                    2 -> " III"
                    3 -> " IV"
                    4 -> " V"
                    else -> " " + (effect.amplifier + 1)
                }
                val effectName = Component.translatable(effect.descriptionId).string + level
                val durationText = if (isInfinite) "INF" else "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
                map[effectName] = ColoredString(durationText, finalColor, progress)
            }
        }

        // Preview dummy data in edit screens if no active potions
        if (map.isEmpty() && isHudEditing) {
            map["Скорость II"] = ColoredString("01:24", UIColors.positiveColor(), 0.70f)
            map["Сила II"] = ColoredString("00:45", UIColors.positiveColor(), 0.45f)
            map["Огнестойкость"] = ColoredString("03:10", UIColors.positiveColor(), 0.85f)
        }

        return map
    }
}
