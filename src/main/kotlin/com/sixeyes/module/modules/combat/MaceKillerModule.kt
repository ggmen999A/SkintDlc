package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EndCrystal
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando
import kotlin.math.ceil

/**
 * MaceKillerModule:
 * Exploits Minecraft 1.21's heavy smash mechanic with the Mace.
 *
 * When an attack packet is dispatched, spoof a fall height via packet sequence,
 * silently swap to the Mace, deliver massive smash damage, and switch back.
 * Sourced & optimized from Catlean / YouGame 1.21 exploit analysis.
 */
object MaceKillerModule : Module(
    name = "MaceKiller",
    category = COMBAT,
    description = "Packet fall exploit for maximum 1.21 Mace smash attack damage",
    subCategory = SubCategory.ATTACK
) {
    val height by number(
        name = "Height",
        value = 20.0,
        min = 2.0,
        max = 50.0,
        step = 1.0,
        precision = 0,
        unit = "m",
        description = "Spoofed fall height for smash multiplier"
    )

    val autoMaceSwap by boolean(
        name = "Auto Swap",
        value = true,
        description = "Silently swap to Mace before attacking and swap back"
    )

    val groundOnly by boolean(
        name = "Ground Only",
        value = false,
        description = "Only trigger when player is on ground"
    )

    val antiRubberband by boolean(
        name = "Anti Rubberband",
        value = true,
        description = "Send intermediate position status packets to prevent server setback"
    )

    val checkBlocking by boolean(
        name = "Check Shield",
        value = true,
        description = "Do not waste mace durability on blocking players"
    )

    private var previousSlot = -1
    private var isSpoofing = false

    override fun onEnable() {
        previousSlot = -1
        isSpoofing = false
    }

    override fun onDisable() {
        restoreSlot()
    }

    override fun reset() {
        restoreSlot()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (previousSlot != -1) {
            restoreSlot()
        }
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (!isEnabled()) return
        if (isSpoofing) return

        val entityId = when (val p = event.packet) {
            is ServerboundAttackPacket -> p.entityId()
            is ServerboundInteractPacket -> p.entityId()
            else -> return
        }

        safeRun {
            val target = level.getEntity(entityId) ?: return@safeRun
            if (target !is LivingEntity) return@safeRun
            if (target is Player && FriendManager.isFriend(target.gameProfile.name)) return@safeRun

            if (checkBlocking && target is Player && target.isBlocking) {
                return@safeRun
            }

            if (groundOnly && !player.onGround()) {
                return@safeRun
            }

            // Find Mace in hotbar
            val maceSlot = InventoryUtil.findItem(Items.MACE, inHotbar = true)
            val holdingMace = player.mainHandItem.`is`(Items.MACE)

            if (!holdingMace && maceSlot == -1) {
                return@safeRun
            }

            // Swap to Mace if needed
            if (!holdingMace && autoMaceSwap) {
                previousSlot = player.inventory.selectedSlot
                player.inventory.selectedSlot = maceSlot
            }

            isSpoofing = true
            try {
                val spoofH = height
                val curX = player.x
                val curY = player.y
                val curZ = player.z
                val col = player.horizontalCollision

                // Intermediate packets to avoid teleport rubberband
                if (antiRubberband && spoofH > 10.0) {
                    val steps = ceil(spoofH / 10.0).toInt()
                    for (i in 0 until steps) {
                        player.connection.send(
                            ServerboundMovePlayerPacket.StatusOnly(false, col)
                        )
                    }
                }

                // Send spoofed high position packet
                player.connection.send(
                    ServerboundMovePlayerPacket.Pos(curX, curY + spoofH, curZ, false, col)
                )

                // Return to current position packet
                player.connection.send(
                    ServerboundMovePlayerPacket.Pos(curX, curY, curZ, false, col)
                )
            } finally {
                isSpoofing = false
            }
        }
    }

    private fun restoreSlot() {
        if (previousSlot != -1) {
            safeRun {
                if (player.inventory.selectedSlot != previousSlot) {
                    player.inventory.selectedSlot = previousSlot
                }
            }
            previousSlot = -1
        }
    }
}
