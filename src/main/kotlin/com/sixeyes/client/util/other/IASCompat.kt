package com.sixeyes.client.util.other

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen

object IASCompat {

    fun init() {
        suppress()
    }

    fun suppress() {
        try {
            val configClass = Class.forName("ru.vidtu.ias.config.IASConfig")
            configClass.getField("titleText").setBoolean(null, false)
            configClass.getField("titleButton").setBoolean(null, false)
            configClass.getField("serversText").setBoolean(null, false)

            try {
                val mcClass = Class.forName("ru.vidtu.ias.IASMinecraft")
                val textField = mcClass.getDeclaredField("text")
                textField.isAccessible = true
                textField.set(null, net.minecraft.network.chat.Component.empty())
            } catch (_: Throwable) {}

            try {
                val iasClass = Class.forName("ru.vidtu.ias.IAS")
                iasClass.getMethod("saveConfig").invoke(null)
            } catch (_: Throwable) {}
        } catch (_: Throwable) {
            // IAS not present
        }
    }

    fun openAccountScreen(parent: Screen?): Boolean {
        return try {
            val iasScreenClass = Class.forName("ru.vidtu.ias.screen.AccountScreen")
            val constructor = iasScreenClass.getConstructor(Screen::class.java)
            val mc = Minecraft.getInstance()
            val screen = constructor.newInstance(parent ?: mc.gui.screen()) as Screen
            mc.gui.setScreen(screen)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun isIASPresent(): Boolean {
        return try {
            Class.forName("ru.vidtu.ias.screen.AccountScreen")
            true
        } catch (_: Throwable) {
            false
        }
    }
}
