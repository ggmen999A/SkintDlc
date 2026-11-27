package com.sixeyes.module.modules.other.autobuy.engine

import com.sixeyes.client.extensions.mc
import net.minecraft.world.inventory.ContainerInput
import java.util.Random

object ExecutionPipeline {

    enum class ExecutionMode(val displayName: String) {
        RAGE("Rage"),
        LEGIT("Legit");

        override fun toString(): String = displayName
    }

    private val random = Random()

    fun clickSlot(
        containerId: Int,
        slotIndex: Int,
        button: Int = 0,
        clickType: ContainerInput = ContainerInput.PICKUP
    ): Boolean {
        val player = mc.player ?: return false
        val gameMode = mc.gameMode ?: return false

        gameMode.handleContainerInput(containerId, slotIndex, button, clickType, player)
        return true
    }

    fun calculateLegitDelay(baseDelay: Long): Long {
        val gaussian = random.nextGaussian() * 25.0
        return (baseDelay + gaussian).toLong().coerceIn(75L, 350L)
    }
}
