package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import sweetie.evaware.flora.api.Commando
import java.util.UUID

object AntiBotModule : Module(
    name = "AntiBot",
    category = COMBAT,
    description = "Filters server NPCs and anti-cheat trap-bots out of targeting",
    subCategory = SubCategory.LEGIT
) {
    private const val PING = "Ping"
    private const val TAB_LIST = "TabList"
    private const val UUID_CHECK = "UUID"
    private const val ENTITY_ID = "EntityID"
    private const val INVISIBLE = "Invisible"

    private val ZERO_UUID = UUID(0L, 0L)

    val checks by multiMode(
        name = "Checks",
        value = setOf(PING, TAB_LIST, UUID_CHECK, ENTITY_ID, INVISIBLE),
        modes = listOf(PING, TAB_LIST, UUID_CHECK, ENTITY_ID, INVISIBLE)
    )
    val ping by number(
        name = "Ping",
        value = 0.0,
        min = 0.0,
        max = 50.0,
        step = 1.0,
        precision = 0,
        unit = "ms",
        description = "Players with a latency at or below this are treated as bots"
    )
    val gracePeriod by number(
        name = "Grace",
        value = 3.0,
        min = 0.0,
        max = 15.0,
        step = 0.5,
        precision = 1,
        unit = "s",
        description = "Time an entity must exist before Ping / TabList checks apply"
    )
    val hideInTags by boolean(
        name = "Hide In Tags",
        value = false,
        description = "Hide flagged bots from the Tags module"
    )
    val notify by boolean(
        name = "Notify",
        value = false,
        description = "Print a chat message when a bot gets flagged"
    )

    // entity id -> uuid of the first entity that claimed it
    private val idOwners = HashMap<Int, UUID>()
    private val spawnTimes = HashMap<Int, Long>()
    private val botIds = HashSet<Int>()

    override fun onEnable() = clearTracking()

    override fun onDisable() = clearTracking()

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        when (val packet = event.packet) {
            is ClientboundAddEntityPacket -> trackSpawn(packet)
            is ClientboundRemoveEntitiesPacket -> {
                for (id in packet.entityIds) {
                    idOwners.remove(id)
                    spawnTimes.remove(id)
                }
            }
            is ClientboundRespawnPacket, is ClientboundLoginPacket -> clearTracking()
        }
    }

    private fun trackSpawn(packet: ClientboundAddEntityPacket) {
        val id = packet.id
        val uuid = packet.uuid
        spawnTimes[id] = System.currentTimeMillis()

        if (id < 0) {
            flagBot(id, "negative entity id")
            return
        }

        val owner = idOwners[id]
        if (owner == null) {
            idOwners[id] = uuid
        } else if (owner != uuid) {
            flagBot(id, "duplicate entity id")
            idOwners[id] = uuid
        }
    }

    private fun flagBot(id: Int, reason: String) {
        if (botIds.add(id) && notify) {
            ChatUtil.info("Bot flagged (#$id): $reason")
        }
    }

    private fun clearTracking() {
        idOwners.clear()
        spawnTimes.clear()
        botIds.clear()
    }

    /**
     * Returns true when the entity is considered a fake player
     * (server NPC or anti-cheat trap bot).
     */
    fun isBot(entity: Entity): Boolean {
        if (!isEnabled() || entity !is Player) return false

        val active = checks
        if (active.isEmpty()) return false

        val id = entity.id
        if (active.contains(ENTITY_ID) && (id < 0 || id in botIds)) return true
        if (active.contains(INVISIBLE) && entity.isInvisible) return true

        val uuid = entity.uuid
        if (active.contains(UUID_CHECK) && isFakeUuid(uuid)) return true

        val graceMs = (gracePeriod * 1000.0).toLong()
        val age = spawnTimes[id]?.let { System.currentTimeMillis() - it }
        if (age != null && age < graceMs) return false

        val info = mc.connection?.getPlayerInfo(uuid)

        if (active.contains(TAB_LIST) && info == null) return true

        if (active.contains(PING)) {
            val latency = info?.latency ?: -1
            if (latency < 0 || latency <= ping.toInt()) return true
        }

        return false
    }

    fun shouldHideFromTags(entity: Entity): Boolean {
        return isEnabled() && hideInTags && entity is Player && isBot(entity)
    }

    private fun isFakeUuid(uuid: UUID): Boolean {
        // offline-mode servers give players v3, online mode v4 - anything else is crafted
        val version = uuid.version()
        if (version != 3 && version != 4) return true
        return uuid == ZERO_UUID
    }
}
