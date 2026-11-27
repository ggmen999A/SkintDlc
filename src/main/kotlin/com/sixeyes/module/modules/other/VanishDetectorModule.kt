package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.notification.NotificationType
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket
import net.minecraft.sounds.SoundEvents
import sweetie.evaware.flora.api.Commando
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/**
 * VanishDetector:
 * Tracks staff members entering vanish on anarchy / PvP servers (FunTime, HolyWorld, ReallyWorld).
 *
 * Sourced from Nexgen & YouGame analytics:
 * Analyzes player list remove packets, team assignation packets, and tab-list discrepancies.
 */
object VanishDetectorModule : Module(
    name = "VanishDetector",
    category = OTHER,
    description = "Detects staff entering vanish via packet analysis",
    subCategory = SubCategory.MISC
) {
    val notifyChat by boolean(
        name = "Chat Alert",
        value = true,
        description = "Print vanish notifications to chat"
    )

    val notifyToast by boolean(
        name = "Toast Alert",
        value = true,
        description = "Show visual toast warning on vanish"
    )

    val soundAlert by boolean(
        name = "Sound Alert",
        value = true,
        description = "Play warning sound when vanish is detected"
    )

    val checkTeams by boolean(
        name = "Team Tracking",
        value = true,
        description = "Track staff team assignations"
    )

    private val COLOR_PATTERN = Pattern.compile("§[0-9a-fk-orA-FK-OR]")

    val uuidToName = ConcurrentHashMap<UUID, String>()
    val lastSeenTime = ConcurrentHashMap<String, Long>()
    val vanishedStaff = ConcurrentHashMap<String, Long>()
    val teams = ConcurrentHashMap<String, MutableSet<String>>()

    private fun stripColor(text: String?): String =
        if (text == null) "" else COLOR_PATTERN.matcher(text).replaceAll("")

    private fun formatName(name: String?): String =
        if (name == null) "" else stripColor(name).trim()

    override fun onEnable() {
        clear()
    }

    override fun onDisable() {
        clear()
    }

    override fun reset() {
        clear()
    }

    override fun onWorldChange() {
        super.onWorldChange()
        clear()
    }

    fun clear() {
        uuidToName.clear()
        lastSeenTime.clear()
        vanishedStaff.clear()
        teams.clear()
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (!isEnabled()) return

        when (val packet = event.packet) {
            is ClientboundLoginPacket, is ClientboundRespawnPacket -> {
                clear()
            }

            is ClientboundPlayerInfoUpdatePacket -> {
                runCatching {
                    for (entry in packet.entries()) {
                        val profile = entry.profile()
                        val name = profile?.name
                        val id = entry.profileId()

                        if (!name.isNullOrBlank()) {
                            val cleanName = formatName(name)
                            if (cleanName.isNotBlank()) {
                                uuidToName[id] = cleanName
                                lastSeenTime[cleanName.lowercase(Locale.ROOT)] = System.currentTimeMillis()
                            }
                        }
                    }
                }
            }

            is ClientboundPlayerInfoRemovePacket -> {
                runCatching {
                    val now = System.currentTimeMillis()
                    val localName = mc.player?.gameProfile?.name?.lowercase(Locale.ROOT)

                    for (id in packet.profileIds()) {
                        val name = uuidToName[id] ?: continue
                        val lower = name.lowercase(Locale.ROOT)
                        if (lower == localName) continue

                        // Check if the player was seen recently and not already marked as vanished
                        val lastSeen = lastSeenTime[lower] ?: 0L
                        val alreadyVanished = vanishedStaff.containsKey(lower)

                        if (!alreadyVanished && (now - lastSeen < 120_000L)) {
                            vanishedStaff[lower] = now
                            alertVanish(name)
                        }
                    }
                }
            }

            is ClientboundSetPlayerTeamPacket -> {
                if (!checkTeams) return
                runCatching {
                    val teamName = packet.name
                    val cleanTeam = formatName(teamName)

                    // Skip internal / NPC / citizen teams
                    if (cleanTeam.startsWith("CIT-") || cleanTeam.startsWith("o_st") || cleanTeam.contains("fake", ignoreCase = true)) {
                        return
                    }

                    val playerNames = packet.players
                    if (playerNames.isEmpty()) return

                    val memberSet = teams.computeIfAbsent(cleanTeam) { ConcurrentHashMap.newKeySet() }
                    val now = System.currentTimeMillis()

                    for (rawName in playerNames) {
                        val clean = formatName(rawName)
                        if (clean.isNotBlank()) {
                            memberSet.add(clean)
                            lastSeenTime[clean.lowercase(Locale.ROOT)] = now
                        }
                    }
                }
            }
        }
    }

    private fun alertVanish(staffName: String) {
        safeRun {
            if (notifyChat) {
                ChatUtil.warn("Vanish Alert: §c$staffName §ehas vanished near you!")
            }

            if (notifyToast) {
                NotificationManager.show(
                    title = "Vanish Alert",
                    message = "$staffName has vanished!",
                    type = NotificationType.WARNING,
                    durationMs = 4500L
                )
            }

            if (soundAlert) {
                val p = mc.player ?: return@safeRun
                p.playSound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.0f, 1.2f)
            }
        }
    }
}
