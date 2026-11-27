package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.module.Module
import sweetie.evaware.flora.api.Commando

object PacketLoggerModule : Module(
    name = "PacketLogger",
    category = OTHER,
    description = "Logs sent and received packets to chat for debugging",
    subCategory = SubCategory.DEBUG
) {
    val outgoing by boolean("Outgoing", true, "Log packets sent by the client")
    val incoming by boolean("Incoming", true, "Log packets received from the server")
    val filter by mode("Filter", "All", listOf("All", "Contains", "Excludes"), "Filter packet names")
    val matchText by mode("Match", "Packet", listOf("Packet", "Move", "Chat", "KeepAlive", "Action", "Interact"), "Preset text used when filter is not All")
    val showFullName by boolean("Full Name", false, "Show full class name instead of simple name")
    val maxPerTick by number("Max/Tick", 20.0, 1.0, 100.0, 1.0, 0, "", "Maximum packets logged per event burst tick")

    private var loggedThisTick = 0
    private var lastTickTime = 0L

    override fun onEnable() {
        loggedThisTick = 0
        lastTickTime = System.currentTimeMillis()
    }

    override fun reset() {
        loggedThisTick = 0
        lastTickTime = System.currentTimeMillis()
    }

    private fun canLog(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastTickTime > 50) {
            lastTickTime = now
            loggedThisTick = 0
        }
        if (loggedThisTick >= maxPerTick.toInt()) return false
        loggedThisTick++
        return true
    }

    private fun shouldLog(name: String): Boolean {
        if (filter == "All") return true
        val needle = matchText.lowercase()
        val hay = name.lowercase()
        return when (filter) {
            "Contains" -> hay.contains(needle)
            "Excludes" -> !hay.contains(needle)
            else -> true
        }
    }

    private fun format(direction: String, packet: Any) {
        val clazz = packet::class.java
        val name = if (showFullName) clazz.name else (clazz.simpleName.ifBlank { clazz.name })
        if (!shouldLog(name)) return
        if (!canLog()) return
        val prefix = if (direction == "OUT") "§e[OUT]" else "§b[IN]"
        ChatUtil.raw("§8[§dPacketLogger§8] $prefix §f$name")
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (!outgoing) return
        format("OUT", event.packet)
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (!incoming) return
        format("IN", event.packet)
    }
}
