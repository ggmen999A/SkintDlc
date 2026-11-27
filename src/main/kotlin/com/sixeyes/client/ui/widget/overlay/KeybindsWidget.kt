package com.sixeyes.client.ui.widget.overlay

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.isHudEditing
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.ContainerWidget
import com.sixeyes.module.ModuleManager
import com.sixeyes.module.setting.KeybindSetting

class KeybindsWidget : ContainerWidget(500f, 10f) {
    override val name: String = "Keybinds"
    override val icon: Int = LucideIcons.KEYBOARD

    override fun getCurrentData(): Map<String, ColoredString> {
        val map = LinkedHashMap<String, ColoredString>()

        for (m in ModuleManager.modules) {
            if (m.isEnabled() && m.key != InputConstants.UNKNOWN.value) {
                val keyName = KeybindSetting.formatKey(m.key)
                val displayName = if (m.name.equals("HitAura", ignoreCase = true)) "Aura" else m.name
                map[displayName] = ColoredString(keyName)
            }
        }

        if (map.isEmpty() && isHudEditing) {
            map["Aura"] = ColoredString("R")
            map["AutoGApple"] = ColoredString("M5")
            map["TriggerBot"] = ColoredString("K")
        }

        return map
    }
}
