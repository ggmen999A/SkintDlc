package com.sixeyes.client.util.render.entity

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.listener.Listener
import com.sixeyes.event.EventManager
import com.sixeyes.event.events.PacketReceiveEvent
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket
import net.minecraft.world.entity.player.Player
import sweetie.evaware.flora.api.Commando
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object TotemPopTracker : Listener() {
    private val popMap = ConcurrentHashMap<UUID, Int>()

    override fun init() {
        EventManager.register(this)
    }

    fun getPopCount(player: Player): Int {
        return popMap[player.uuid] ?: 0
    }

    fun reset() {
        popMap.clear()
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        val packet = event.packet
        if (packet is ClientboundEntityEventPacket) {
            val level = mc.level ?: return
            val entity = packet.getEntity(level) ?: return
            if (entity !is Player) return

            // Event 35 = TOTEM_OF_UNDYING_ACTIVATE
            if (packet.eventId.toInt() == 35) {
                val current = popMap[entity.uuid] ?: 0
                popMap[entity.uuid] = current + 1
            }
            // Event 3 = DEATH
            else if (packet.eventId.toInt() == 3) {
                popMap.remove(entity.uuid)
            }
        }
    }
}
