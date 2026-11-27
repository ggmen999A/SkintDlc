package com.sixeyes.module.modules.player

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.notification.NotificationType
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.event.events.KeyPressEvent
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.LinkedList

/**
 * ChorusDelayModule:
 * Freezes incoming server teleport packets after eating Chorus Fruit,
 * renders a glowing 3D ghost box at the destination, and only teleports
 * when you press the confirmation key.
 *
 * Essential for FunTime / HolyWorld anarchy PvP to prevent teleporting into traps/lava.
 * Sourced & optimized from Catlean.
 */
object ChorusDelayModule : Module(
    name = "ChorusDelay",
    category = PLAYER,
    description = "Freezes Chorus teleport packets and renders destination box until confirmed",
    subCategory = SubCategory.WORLD
) {
    val confirmKey by keybind(
        name = "Confirm Key",
        value = InputConstants.KEY_LSHIFT,
        description = "Key to confirm and accept the pending teleport"
    )

    val maxDelay by number(
        name = "Max Delay",
        value = 5.0,
        min = 1.0,
        max = 15.0,
        step = 0.5,
        precision = 1,
        unit = "s",
        description = "Maximum seconds to hold teleport before auto-accepting"
    )

    val visualBox by boolean(
        name = "Destination Box",
        value = true,
        description = "Render glowing 3D box at the teleport destination"
    )

    val boxColor by color(
        name = "Box Color",
        value = Color4b.fromHex("#C084FC"),
        description = "Color of the teleport destination ghost box"
    )

    private val pendingPackets = LinkedList<ClientboundPlayerPositionPacket>()
    private var destination: Vec3? = null
    private var packetReceivedAt = 0L
    private var isEatingChorus = false
    private val box = ProjectedBox()

    override fun onEnable() {
        resetState()
    }

    override fun onDisable() {
        confirmTeleport()
        resetState()
    }

    override fun reset() {
        confirmTeleport()
        resetState()
    }

    override fun onWorldChange() {
        super.onWorldChange()
        resetState()
    }

    private fun resetState() {
        pendingPackets.clear()
        destination = null
        packetReceivedAt = 0L
        isEatingChorus = false
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return
        safeRun {
            // Track if player is holding & eating chorus fruit
            val isUsing = player.isUsingItem
            val usingItem = player.useItem
            isEatingChorus = isUsing && usingItem.`is`(Items.CHORUS_FRUIT)

            // Auto-accept if timeout reached to avoid server kick
            if (pendingPackets.isNotEmpty() && packetReceivedAt > 0L) {
                val elapsed = System.currentTimeMillis() - packetReceivedAt
                if (elapsed >= (maxDelay * 1000).toLong()) {
                    confirmTeleport()
                }
            }
        }
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (!isEnabled()) return

        when (val packet = event.packet) {
            is ClientboundLoginPacket, is ClientboundRespawnPacket -> {
                resetState()
            }

            is ClientboundPlayerPositionPacket -> {
                // If eating chorus or recently consumed chorus
                if (isEatingChorus || pendingPackets.isNotEmpty()) {
                    event.cancel()
                    pendingPackets.add(packet)
                    val targetPos = packet.change().position()
                    destination = targetPos
                    packetReceivedAt = System.currentTimeMillis()

                    ChatUtil.info("Chorus destination locked at (${targetPos.x.toInt()}, ${targetPos.y.toInt()}, ${targetPos.z.toInt()}). Press Shift to confirm.")
                    NotificationManager.show(
                        title = "Chorus Delay",
                        message = "Destination: ${targetPos.x.toInt()} ${targetPos.y.toInt()} ${targetPos.z.toInt()}",
                        type = NotificationType.INFO,
                        durationMs = 3500L
                    )
                }
            }
        }
    }

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (!isEnabled()) return
        if (event.action != 1) return // 1 = press

        if (event.key == confirmKey && pendingPackets.isNotEmpty()) {
            confirmTeleport()
            event.cancel()
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled() || !visualBox) return
        val dest = destination ?: return

        safeRun {
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun

            val halfW = 0.3
            val minX = dest.x - halfW
            val maxX = dest.x + halfW
            val minY = dest.y
            val maxY = dest.y + 1.8
            val minZ = dest.z - halfW
            val maxZ = dest.z + halfW

            if (!Box3DUtil.project(box, minX, minY, minZ, maxX, maxY, maxZ)) return@safeRun

            val camPos = camera.position()
            val matrix = MatrixControl.matrix4fStack
            val color = boxColor

            Box3DUtil.drawBox(
                matrix = matrix,
                box = box,
                minX = minX, minY = minY, minZ = minZ,
                maxX = maxX, maxY = maxY, maxZ = maxZ,
                camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                color = color,
                fill = true,
                fillAlpha = 65,
                shading = true,
                outline = true,
                glow = true,
                thickness = 1.5f
            )
        }
    }

    private fun confirmTeleport() {
        if (pendingPackets.isEmpty()) return
        safeRun {
            val conn = player.connection
            while (pendingPackets.isNotEmpty()) {
                val p = pendingPackets.poll() ?: break
                conn.handleMovePlayer(p)
            }
            ChatUtil.success("Chorus teleport accepted!")
            resetState()
        }
    }
}
