package com.sixeyes.client.command.impl

import com.sixeyes.client.command.Command
import com.sixeyes.client.command.CommandManager
import com.sixeyes.client.config.ConfigManager
import com.sixeyes.client.util.other.ChatUtil

object PresetCommand : Command(
    name = "preset",
    description = "Manage configuration presets and server-bound profiles",
    syntax = "preset <load <name> | save <name> | delete <name> | bind <name> | unbind | binds | clear | list | dir>",
    aliases = listOf("cfg", "config")
) {
    override fun execute(args: Array<String>) {
        val p = CommandManager.prefix

        if (args.isEmpty()) {
            val server = ConfigManager.currentServerKey()
            ChatUtil.send("Active profile: §d${ConfigManager.activeProfile}§f")
            ChatUtil.send("Current server: §7${server ?: "not connected"}§f")
            ChatUtil.raw("§8Usage: $p$syntax")
            return
        }

        when (args[0].lowercase()) {
            "load" -> {
                if (args.size < 2) {
                    ChatUtil.error("Usage: ${p}preset load <name>")
                    return
                }
                val name = args[1]
                if (ConfigManager.loadConfig(name, activate = true)) {
                    ChatUtil.success("Loaded preset '$name' (now the active profile)")
                } else {
                    ChatUtil.error("Preset '$name' does not exist or failed to load!")
                }
            }

            "save", "create" -> {
                if (args.size < 2) {
                    ChatUtil.error("Usage: ${p}preset save <name>")
                    return
                }
                val name = args[1]
                if (ConfigManager.saveConfig(name, activate = true)) {
                    ChatUtil.success("Saved preset '$name' (now the active profile)")
                } else {
                    ChatUtil.error("Failed to save preset '$name'!")
                }
            }

            "delete", "del", "remove" -> {
                if (args.size < 2) {
                    ChatUtil.error("Usage: ${p}preset delete <name>")
                    return
                }
                val name = args[1]
                if (ConfigManager.deleteConfig(name)) {
                    ChatUtil.success("Deleted preset '$name'")
                } else {
                    ChatUtil.error("Preset '$name' does not exist!")
                }
            }

            "bind" -> {
                if (args.size < 2) {
                    ChatUtil.error("Usage: ${p}preset bind <name>")
                    return
                }
                val name = args[1]
                val server = ConfigManager.currentServerKey()
                if (server == null) {
                    ChatUtil.error("Join a server or a singleplayer world first!")
                    return
                }
                when {
                    ConfigManager.bindCurrentServer(name) ->
                        ChatUtil.success("Server §f$server§a now loads preset '§d$name§a' on join")
                    !ConfigManager.listConfigs().any { it.equals(name, ignoreCase = true) } ->
                        ChatUtil.error("Preset '$name' does not exist! Save it first: ${p}preset save $name")
                    else ->
                        ChatUtil.error("Failed to bind '$name' to this server!")
                }
            }

            "unbind" -> {
                val server = ConfigManager.currentServerKey()
                if (server == null) {
                    ChatUtil.error("Join a server or a singleplayer world first!")
                    return
                }
                val removed = ConfigManager.unbindCurrentServer()
                if (removed != null) {
                    ChatUtil.success("Server §f$server§a no longer loads preset '§d$removed§a'")
                } else {
                    ChatUtil.error("This server has no bound preset!")
                }
            }

            "binds", "servers" -> {
                val binds = ConfigManager.serverBindings
                if (binds.isEmpty()) {
                    ChatUtil.send("No server bindings yet. Use ${p}preset bind <name> while connected.")
                    return
                }
                ChatUtil.send("Server bindings (${binds.size}):")
                for ((server, profile) in binds) {
                    val active = if (profile == ConfigManager.activeProfile) " §8(active)" else ""
                    ChatUtil.send("§7- §f$server §7-> §d$profile§7$active")
                }
            }

            "clear" -> {
                val count = ConfigManager.clearConfigs()
                ChatUtil.success("Cleared all presets and bindings ($count deleted)")
            }

            "list" -> {
                val configs = ConfigManager.listConfigs()
                if (configs.isEmpty()) {
                    ChatUtil.send("No presets found in directory.")
                    return
                }
                ChatUtil.send("Available presets (${configs.size}):")
                for (name in configs) {
                    val marker = if (name.equals(ConfigManager.activeProfile, ignoreCase = true)) "§8 (active)" else ""
                    ChatUtil.send("§7- §f$name$marker")
                }
            }

            "dir", "folder", "open" -> {
                if (ConfigManager.openDirectory()) {
                    ChatUtil.success("Opened presets directory")
                } else {
                    ChatUtil.error("Failed to open presets directory")
                }
            }

            else -> {
                ChatUtil.error("Unknown subcommand '${args[0]}'. Usage: $p$syntax")
            }
        }
    }
}
