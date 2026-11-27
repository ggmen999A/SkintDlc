package com.sixeyes.client.util.other

import com.sixeyes.client.extensions.mc
import net.minecraft.network.chat.Component

object ChatUtil {
    private const val PREFIX = "§8[§dSkint Client§8]"

    fun send(message: String) {
        mc.player?.sendSystemMessage(Component.literal("$PREFIX §f$message"))
    }

    fun success(message: String) {
        mc.player?.sendSystemMessage(Component.literal("$PREFIX §a$message"))
    }

    fun error(message: String) {
        mc.player?.sendSystemMessage(Component.literal("$PREFIX §c$message"))
    }

    fun warn(message: String) {
        mc.player?.sendSystemMessage(Component.literal("$PREFIX §e$message"))
    }

    fun info(message: String) {
        mc.player?.sendSystemMessage(Component.literal("$PREFIX §b$message"))
    }

    fun raw(message: String) {
        mc.player?.sendSystemMessage(Component.literal(message))
    }
}
