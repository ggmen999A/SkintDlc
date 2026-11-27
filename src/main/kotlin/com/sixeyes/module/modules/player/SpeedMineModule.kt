package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.component.SwingAnimation
import sweetie.evaware.flora.api.Commando

/**
 * SpeedMineModule:
 * Fast packet-based block mining with speed multiplier, silent tool swap
 * on the finishing tick, and animated 3D breaking progress box.
 * Sourced & adapted from Catlean & YouGame PacketMine analytics.
 */
object SpeedMineModule : Module(
    name = "SpeedMine",
    category = PLAYER,
    description = "Packet-based fast block mining with silent tool swap",
    subCategory = SubCategory.PLAYER_ACTION
) {
    val speedMultiplier by number(
        name = "Speed",
        value = 1.35,
        min = 1.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        unit = "x",
        description = "Multiplier applied to block break delta"
    )

    val silentTool by boolean(
        name = "Silent Tool",
        value = true,
        description = "Silently swap to best tool on finishing tick"
    )

    val renderProgress by boolean(
        name = "Render",
        value = true,
        description = "Render 3D animated breaking progress box"
    )

    val progressColor by color(
        name = "Color",
        value = Color4b.fromHex("#4ADE80"),
        description = "Color of the block breaking indicator"
    )

    private var miningPos: BlockPos? = null
    private var miningDirection: Direction = Direction.UP
    private var miningSequence: Int = 0
    private var progress: Float = 0f
    private var previousSlot: Int = -1
    private val box = ProjectedBox()

    override fun onEnable() {
        resetState()
    }

    override fun onDisable() {
        abortMining()
        resetState()
    }

    override fun reset() {
        abortMining()
        resetState()
    }

    override fun onWorldChange() {
        super.onWorldChange()
        resetState()
    }

    private fun resetState() {
        miningPos = null
        miningDirection = Direction.UP
        miningSequence = 0
        progress = 0f
        previousSlot = -1
    }

    private fun abortMining() {
        val pos = miningPos ?: return
        safeRun {
            player.connection.send(
                ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                    pos,
                    miningDirection,
                    miningSequence
                )
            )
        }
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (!isEnabled()) return
        val packet = event.packet
        if (packet is ServerboundPlayerActionPacket) {
            when (packet.action) {
                ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK -> {
                    val pos = packet.pos
                    if (pos != miningPos) {
                        miningPos = pos
                        miningDirection = packet.direction
                        miningSequence = packet.sequence
                        progress = 0f
                    }
                }
                ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK -> {
                    if (packet.pos == miningPos && progress < 1.0f) {
                        // Cancel premature stop from client side
                    }
                }
                else -> {}
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return
        val pos = miningPos ?: return

        safeRun {
            val blockState = level.getBlockState(pos)
            if (blockState.isAir) {
                resetState()
                return@safeRun
            }

            if (player.distanceToSqr(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5) > 36.0) {
                abortMining()
                resetState()
                return@safeRun
            }

            // Calculate break delta
            val baseProgress = blockState.getDestroyProgress(player, level, pos)
            progress += (baseProgress * speedMultiplier.toFloat())

            if (progress >= 1.0f) {
                var swapped = false
                val oldSlot = player.inventory.selectedSlot

                if (silentTool) {
                    val bestSlot = findBestTool(blockState)
                    if (bestSlot != -1 && bestSlot != oldSlot) {
                        player.inventory.selectedSlot = bestSlot
                        swapped = true
                    }
                }

                try {
                    player.connection.send(
                        ServerboundPlayerActionPacket(
                            ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
                            pos,
                            miningDirection,
                            miningSequence
                        )
                    )
                    player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                } finally {
                    if (swapped) {
                        player.inventory.selectedSlot = oldSlot
                    }
                    resetState()
                }
            }
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled() || !renderProgress) return
        val pos = miningPos ?: return

        safeRun {
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun

            val scale = (progress.coerceIn(0.05f, 1.0f) * 0.5f).toDouble()
            val centerX = pos.x + 0.5
            val centerY = pos.y + 0.5
            val centerZ = pos.z + 0.5

            val minX = centerX - scale
            val maxX = centerX + scale
            val minY = centerY - scale
            val maxY = centerY + scale
            val minZ = centerZ - scale
            val maxZ = centerZ + scale

            if (!Box3DUtil.project(box, minX, minY, minZ, maxX, maxY, maxZ)) return@safeRun

            val camPos = camera.position()
            val matrix = MatrixControl.matrix4fStack
            val alpha = (progress.coerceIn(0.2f, 1.0f) * 200).toInt()
            val col = progressColor.alpha(alpha)

            Box3DUtil.drawBox(
                matrix = matrix,
                box = box,
                minX = minX, minY = minY, minZ = minZ,
                maxX = maxX, maxY = maxY, maxZ = maxZ,
                camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                color = col,
                fill = true,
                fillAlpha = (alpha * 0.4f).toInt(),
                shading = true,
                outline = true,
                glow = true,
                thickness = 1.2f
            )
        }
    }

    private fun findBestTool(state: net.minecraft.world.level.block.state.BlockState): Int {
        val player = mc.player ?: return -1
        val items = player.inventory.nonEquipmentItems
        var bestSlot = -1
        var bestSpeed = 1.0f

        for (i in 0 until 9) {
            val stack = items[i]
            if (stack.isEmpty) continue
            val speed = AutoToolModule.calculateDestroySpeed(stack, state)
            if (speed > bestSpeed) {
                bestSpeed = speed
                bestSlot = i
            }
        }

        return bestSlot
    }
}
