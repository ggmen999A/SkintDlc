package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ClientboundGameEventPacket
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import sweetie.evaware.flora.api.Commando

/**
 * Ambience module: Customizes in-game world time, celestial cycles, weather and atmospheric lighting.
 * Overrides server time and weather synchronization for optimal visibility and visual aesthetics.
 */
object AmbienceModule : Module(
    name = "Ambience",
    category = RENDER,
    description = "Customizes world time, celestial cycles, weather and atmospheric lighting",
    subCategory = SubCategory.COSMETIC
) {
    val customTime by boolean(
        name = "Custom Time",
        value = true,
        description = "Override world celestial time"
    )

    val timeMode by mode(
        name = "Time Mode",
        value = "Night",
        modes = listOf("Night", "Midnight", "Day", "Sunset", "Static", "Cycle"),
        description = "World time preset",
        isVisible = { customTime }
    )

    val time by number(
        name = "Time",
        value = 18000.0,
        min = 0.0,
        max = 24000.0,
        step = 500.0,
        precision = 0,
        unit = "ticks",
        description = "Fixed day time when Time Mode is Static",
        isVisible = { customTime && timeMode == "Static" }
    )

    val cycleSpeed by number(
        name = "Cycle Speed",
        value = 20.0,
        min = 1.0,
        max = 100.0,
        step = 5.0,
        precision = 0,
        unit = "ticks/s",
        description = "Speed of celestial rotation when Time Mode is Cycle",
        isVisible = { customTime && timeMode == "Cycle" }
    )

    val customWeather by boolean(
        name = "Custom Weather",
        value = true,
        description = "Override server weather (e.g. force clear skies or aesthetic rain)"
    )

    val weatherMode by mode(
        name = "Weather",
        value = "Clear",
        modes = listOf("Clear", "Rain", "Thunder"),
        description = "Weather state preset",
        isVisible = { customWeather }
    )

    private var currentCycleTime = 18000L

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (!isEnabled()) return
        val packet = event.packet
        if (customTime && packet is ClientboundSetTimePacket) {
            event.cancel = true
        }
        if (customWeather && packet is ClientboundGameEventPacket) {
            val eventType = packet.event
            if (eventType == ClientboundGameEventPacket.START_RAINING ||
                eventType == ClientboundGameEventPacket.STOP_RAINING ||
                eventType == ClientboundGameEventPacket.RAIN_LEVEL_CHANGE ||
                eventType == ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE
            ) {
                event.cancel = true
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (customTime) {
                val targetTime = when (timeMode) {
                    "Day" -> 1000L
                    "Sunset" -> 12500L
                    "Night" -> 18000L
                    "Midnight" -> 21000L
                    "Static" -> time.toLong()
                    "Cycle" -> {
                        currentCycleTime = (currentCycleTime + cycleSpeed.toLong()) % 24000L
                        currentCycleTime
                    }
                    else -> 18000L
                }
                level.setTimeFromServer(targetTime)
            }

            if (customWeather) {
                val isRaining = weatherMode == "Rain" || weatherMode == "Thunder"
                level.setRainLevel(if (isRaining) 1.0f else 0.0f)
                level.setThunderLevel(if (weatherMode == "Thunder") 1.0f else 0.0f)
            }
        }
    }
}
