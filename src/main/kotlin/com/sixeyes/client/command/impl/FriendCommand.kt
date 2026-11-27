package com.sixeyes.client.command.impl

import com.sixeyes.client.command.Command
import com.sixeyes.client.command.CommandManager
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.util.other.ChatUtil

object FriendCommand : Command(
    name = "friend",
    description = "Manage friends list",
    syntax = "friend <add <name> | remove <name> | list | clear>",
    aliases = listOf("f", "friends")
) {
    override fun execute(args: Array<String>) {
        val p = CommandManager.prefix

        if (args.isEmpty()) {
            val list = FriendManager.getFriends()
            ChatUtil.send("Friends (${list.size}): ${if (list.isEmpty()) "none" else list.joinToString(", ")}")
            ChatUtil.raw("§8Usage: $p$syntax")
            return
        }

        when (args[0].lowercase()) {
            "add", "a" -> {
                if (args.size < 2) {
                    ChatUtil.error("Usage: ${p}friend add <name>")
                    return
                }
                val name = args[1]
                if (FriendManager.addFriend(name)) {
                    ChatUtil.success("Added '§a$name§f' to your friends list.")
                } else {
                    ChatUtil.warn("'§e$name§f' is already in your friends list.")
                }
            }

            "remove", "rem", "del", "delete", "rm" -> {
                if (args.size < 2) {
                    ChatUtil.error("Usage: ${p}friend remove <name>")
                    return
                }
                val name = args[1]
                if (FriendManager.removeFriend(name)) {
                    ChatUtil.success("Removed '§c$name§f' from your friends list.")
                } else {
                    ChatUtil.error("'§e$name§f' is not in your friends list.")
                }
            }

            "list", "l" -> {
                val list = FriendManager.getFriends()
                if (list.isEmpty()) {
                    ChatUtil.send("Your friends list is empty.")
                } else {
                    ChatUtil.send("Friends (§a${list.size}§f):")
                    for (friend in list) {
                        ChatUtil.raw(" §7- §a$friend")
                    }
                }
            }

            "clear" -> {
                val count = FriendManager.clear()
                ChatUtil.success("Cleared §c$count§f friend(s) from your list.")
            }

            else -> {
                val name = args[0]
                if (FriendManager.isFriend(name)) {
                    FriendManager.removeFriend(name)
                    ChatUtil.success("Removed '§c$name§f' from your friends list.")
                } else {
                    FriendManager.addFriend(name)
                    ChatUtil.success("Added '§a$name§f' to your friends list.")
                }
            }
        }
    }
}
