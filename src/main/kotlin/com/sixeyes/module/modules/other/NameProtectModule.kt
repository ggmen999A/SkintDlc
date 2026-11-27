package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.module.Module

object NameProtectModule : Module(
    name = "NameProtect",
    category = OTHER,
    description = "Hides or replaces player names across chat, scoreboard, tab and nametags",
    subCategory = SubCategory.MISC
) {
    val scope by mode(
        name = "Scope",
        value = "Self",
        modes = listOf("Self", "Friends", "Everyone"),
        description = "Which names should be protected"
    )

    val alias by mode(
        name = "Alias",
        value = "Skint",
        modes = listOf("Skint", "SkintClient", "Player", "Protected", "Unknown", "You", "Ghost"),
        description = "Fake name replacement for protected players"
    )

    val hideInChat by boolean(
        name = "Chat",
        value = true,
        description = "Protect names in chat messages"
    )

    val hideInScoreboard by boolean(
        name = "Scoreboard",
        value = true,
        description = "Protect names in scoreboard sidebar"
    )

    val hideInTabList by boolean(
        name = "Tab List",
        value = true,
        description = "Protect names in player list (Tab)"
    )

    val hideInTags by boolean(
        name = "Tags",
        value = true,
        description = "Protect names in 3D player nametags"
    )

    val hideInTargetHud by boolean(
        name = "TargetHUD",
        value = true,
        description = "Protect names in TargetHUD"
    )

    @JvmStatic
    fun replaceText(text: String?): String {
        if (!isEnabled() || text.isNullOrEmpty()) return text ?: ""

        val selfName = mc.user.name
        var result: String = text

        val replacement = alias

        when (scope) {
            "Self" -> {
                if (!selfName.isNullOrEmpty() && result.contains(selfName)) {
                    result = result.replace(selfName, replacement)
                }
            }
            "Friends" -> {
                for (friend in FriendManager.getFriends()) {
                    if (friend.isNotBlank() && result.contains(friend)) {
                        result = result.replace(friend, "[Friend]")
                    }
                }
            }
            "Everyone" -> {
                if (!selfName.isNullOrEmpty() && result.contains(selfName)) {
                    result = result.replace(selfName, replacement)
                }
                for (friend in FriendManager.getFriends()) {
                    if (friend.isNotBlank() && result.contains(friend)) {
                        result = result.replace(friend, "[Friend]")
                    }
                }
            }
        }

        return result
    }

    fun protectName(originalName: String): String {
        if (!isEnabled()) return originalName

        val selfName = mc.user.name
        if (originalName.equals(selfName, ignoreCase = true)) {
            if (scope == "Self" || scope == "Everyone") {
                return alias
            }
        }

        if (FriendManager.isFriend(originalName)) {
            if (scope == "Friends" || scope == "Everyone") {
                return "[Friend]"
            }
        }

        if (scope == "Everyone") {
            return "Player"
        }

        return originalName
    }
}
