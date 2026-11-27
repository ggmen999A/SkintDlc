package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.client.gui.screens.DeathScreen
import sweetie.evaware.flora.api.Commando

object AutoRespawnModule : Module(
    name = "AutoRespawn",
    category = OTHER,
    description = "Automatically respawns, logs death coordinates, and auto-executes commands",
    subCategory = SubCategory.MISC
) {
    val delay by number(
        name = "Delay",
        value = 50.0,
        min = 0.0,
        max = 3000.0,
        step = 50.0,
        unit = "ms",
        description = "Delay before requesting respawn in milliseconds"
    )

    val deathCoords by boolean(
        name = "Death Coords",
        value = true,
        description = "Print death coordinates and dimension in chat"
    )

    val autoKit by boolean(
        name = "Auto Kit",
        value = false,
        description = "Automatically request kit upon respawn"
    )

    val kitName by mode(
        name = "Kit",
        value = "starter",
        modes = listOf("starter", "pvp", "vip", "premium", "deluxe"),
        description = "Kit name to request"
    )

    val autoHome by boolean(
        name = "Auto Home",
        value = false,
        description = "Automatically teleport to home upon respawn"
    )

    val homeName by mode(
        name = "Home",
        value = "home",
        modes = listOf("home", "home1", "home2", "base"),
        description = "Home name to teleport to"
    )

    val autoSpawn by boolean(
        name = "Auto Spawn",
        value = false,
        description = "Automatically run /spawn upon respawn"
    )

    private var wasDead = false
    private var deathTime = -1L
    private var pendingCommands = false
    private var respawnTime = -1L

    override fun onEnable() {
        wasDead = false
        deathTime = -1L
        pendingCommands = false
        respawnTime = -1L
    }

    override fun onDisable() {
        wasDead = false
        deathTime = -1L
        pendingCommands = false
        respawnTime = -1L
    }

    override fun reset() {
        wasDead = false
        deathTime = -1L
        pendingCommands = false
        respawnTime = -1L
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            val currentScreen = mc.gui.screen()
            val isDying = currentScreen is DeathScreen || !player.isAlive

            if (isDying) {
                if (!wasDead) {
                    wasDead = true
                    deathTime = System.currentTimeMillis()

                    if (deathCoords) {
                        val posX = player.x.toInt()
                        val posY = player.y.toInt()
                        val posZ = player.z.toInt()
                        val dimension = level.dimension().identifier().path
                        ChatUtil.info("Смерть на §eX: §a$posX §eY: §a$posY §eZ: §a$posZ §7($dimension)")
                    }
                }

                if (deathTime > 0 && System.currentTimeMillis() - deathTime >= delay.toLong()) {
                    player.respawn()
                    mc.gui.setScreen(null)
                    deathTime = -1L
                    pendingCommands = true
                    respawnTime = System.currentTimeMillis()
                }
            } else {
                wasDead = false

                if (pendingCommands && respawnTime > 0 && System.currentTimeMillis() - respawnTime >= 500L) {
                    pendingCommands = false
                    respawnTime = -1L

                    if (autoKit) {
                        player.connection.sendCommand("kit $kitName")
                    }
                    if (autoHome) {
                        player.connection.sendCommand("home $homeName")
                    }
                    if (autoSpawn) {
                        player.connection.sendCommand("spawn")
                    }
                }
            }
        }
    }
}
