package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.isHudEditing
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.ContainerWidget
import com.sixeyes.client.ui.widget.UIColors
import net.minecraft.world.level.GameType

class StaffsWidget : ContainerWidget(500f, 75f) {
    override val name: String = "Staffs"
    override val icon: Int = LucideIcons.SHIELD_ALERT

    data class Staff(val name: String, val status: Status)

    enum class Status(val label: String) {
        ONLINE("Online"),
        NEAR("Near"),
        GM3("Gm3"),
        VANISH("Vanish")
    }

    private var cacheStaffs = listOf<Staff>()
    private var lastUpdate = 0L

    override fun getCurrentData(): Map<String, ColoredString> {
        val map = LinkedHashMap<String, ColoredString>()
        val staffs = getStaffList()

        for (staff in staffs) {
            val color = when (staff.status) {
                Status.ONLINE -> UIColors.positiveColor()
                Status.NEAR -> UIColors.middleColor()
                Status.GM3, Status.VANISH -> UIColors.negativeColor()
            }
            map[staff.name] = ColoredString(staff.status.label, color)
        }

        if (map.isEmpty() && isHudEditing) {
            map["Admin"] = ColoredString("Near", UIColors.middleColor())
            map["Moderator"] = ColoredString("Online", UIColors.positiveColor())
        }
        return map
    }

    private fun getStaffList(): List<Staff> {
        val now = System.currentTimeMillis()
        if (now - lastUpdate > 1000L) {
            lastUpdate = now
            val list = ArrayList<Staff>()
            val connection = mc.connection
            val level = mc.level
            if (connection != null && level != null && !mc.hasSingleplayerServer()) {
                val onlineNames = HashSet<String>()

                for (info in connection.onlinePlayers) {
                    val name = info.profile.name
                    onlineNames.add(name)
                    val team = info.team
                    val prefix = team?.playerPrefix?.string?.trim() ?: ""

                    if (isStaffPrefix(prefix.lowercase()) || isStaffPrefix(name.lowercase())) {
                        var status = Status.ONLINE
                        if (info.gameMode == GameType.SPECTATOR) {
                            status = Status.GM3
                        } else if (level.players().any { it.gameProfile.name == name }) {
                            status = Status.NEAR
                        }
                        val displayName = if (prefix.isNotEmpty()) "$prefix $name" else name
                        list.add(Staff(displayName, status))
                    }
                }

                val scoreboard = level.scoreboard
                for (team in scoreboard.playerTeams) {
                    val prefix = team.playerPrefix.string.trim()
                    if (!isStaffPrefix(prefix.lowercase())) continue
                    for (name in team.players) {
                        if (!onlineNames.contains(name)) {
                            val displayName = if (prefix.isNotEmpty()) "$prefix $name" else name
                            list.add(Staff(displayName, Status.VANISH))
                        }
                    }
                }
            }
            cacheStaffs = list
        }
        return cacheStaffs
    }

    private fun isStaffPrefix(prefix: String): Boolean {
        return prefix.contains("helper") ||
                prefix.contains("moder") ||
                prefix.contains("admin") ||
                prefix.contains("owner") ||
                prefix.contains("developer") ||
                prefix.contains("staff") ||
                prefix.contains("curator") ||
                prefix.contains("куратор") ||
                prefix.contains("разраб") ||
                prefix.contains("модер") ||
                prefix.contains("админ") ||
                prefix.contains("стажер") ||
                prefix.contains("стажёр") ||
                prefix.contains("хелпер")
    }
}
