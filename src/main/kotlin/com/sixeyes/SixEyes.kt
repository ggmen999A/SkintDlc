package com.sixeyes

import com.sixeyes.client.command.CommandManager
import com.sixeyes.client.config.ConfigManager
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.gui.material.ClickGuiScreen
import com.sixeyes.client.listener.ListenerManager
import com.sixeyes.client.ui.pause.PauseDesign
import com.sixeyes.client.ui.widget.DraggableManager
import com.sixeyes.client.util.render.VulkanShapePipelines
import com.sixeyes.client.util.render.font.VulkanFontPipelines
import com.sixeyes.module.ModuleManager
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents

object SixEyes : ClientModInitializer {
	var initialized = false
		private set

	override fun onInitializeClient() {
		PauseDesign.sessionStartMillis = System.currentTimeMillis()

		VulkanFontPipelines.init()
		VulkanShapePipelines.init()
		ListenerManager.load()
		ModuleManager.load()
		CommandManager.load()
		FriendManager.load()
		ConfigManager.init()
		com.sixeyes.client.util.other.IASCompat.init()

		initialized = true

		ClientLifecycleEvents.CLIENT_STOPPING.register(ClientLifecycleEvents.ClientStopping {
			shutdownSave()
		})

		Runtime.getRuntime().addShutdownHook(Thread {
			shutdownSave()
		})
	}

	fun shutdownSave() {
		try {
			DraggableManager.save()
		} catch (e: Exception) {
			e.printStackTrace()
		}
		try {
			ClickGuiScreen.saveState()
		} catch (e: Exception) {
			e.printStackTrace()
		}
		try {
			FriendManager.save()
		} catch (e: Exception) {
			e.printStackTrace()
		}
		try {
			ConfigManager.shutdownSave()
		} catch (e: Exception) {
			e.printStackTrace()
		}
	}
}
