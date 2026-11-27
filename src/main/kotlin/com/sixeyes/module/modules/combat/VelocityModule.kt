package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.common.ClientboundPingPacket
import net.minecraft.network.protocol.common.ServerboundPongPacket
import net.minecraft.network.protocol.game.ClientboundExplodePacket
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.ArrayDeque
import java.util.concurrent.ThreadLocalRandom
import kotlin.random.Random

object VelocityModule : Module(
    name = "Velocity",
    category = COMBAT,
    description = "Reduces or negates incoming knockback and explosion velocity",
    subCategory = SubCategory.PROTECT
) {
    enum class VelocityMode(val displayName: String) {
        CANCEL("Cancel"),
        JUMP_RESET("JumpReset"),
        GRIM("Grim"),
        CUSTOM("Custom")
    }

    enum class GrimMethod(val displayName: String) {
        TRANSACTION("Transaction (Skip)"),
        DELAY("Transaction (Delay)");

        override fun toString(): String = displayName
    }

    enum class GrimAirMode(val displayName: String) {
        JUMP_RESET("JumpReset (Safe)"),
        VANILLA("Normal KB"),
        CANCEL("Cancel (Risky)");

        override fun toString(): String = displayName
    }

    val mode by enum(
        name = "Mode",
        defaultValue = VelocityMode.JUMP_RESET,
        nameMapper = { it.displayName },
        description = "JumpReset - legit jump bypass; Grim - transaction velocity bypass + JumpReset in air; Cancel - full cancel; Custom - percentage"
    )

    val grimMethod by enum(
        name = "Grim Mode",
        defaultValue = GrimMethod.TRANSACTION,
        isVisible = { mode == VelocityMode.GRIM },
        description = "Transaction (Skip) cancels ping transactions around KB; Delay defers pong replies in FIFO order"
    )

    val grimAirMode by enum(
        name = "In Air",
        defaultValue = GrimAirMode.JUMP_RESET,
        isVisible = { mode == VelocityMode.GRIM },
        description = "How Grim mode handles knockback while airborne (JumpReset leaves air KB untouched & jumps on landing)"
    )

    val skipTransactions by number(
        name = "Skip Pings",
        value = 4.0,
        min = 1.0,
        max = 10.0,
        step = 1.0,
        precision = 0,
        isVisible = { mode == VelocityMode.GRIM && grimMethod == GrimMethod.TRANSACTION },
        description = "Number of ClientboundPing transactions to cancel after each grounded knockback"
    )

    val pingDelayMs by number(
        name = "Ping Delay",
        value = 250.0,
        min = 50.0,
        max = 1000.0,
        step = 25.0,
        precision = 0,
        unit = "ms",
        isVisible = { mode == VelocityMode.GRIM && grimMethod == GrimMethod.DELAY },
        description = "How long to defer ping/pong replies while cancelling grounded knockback"
    )

    val horizontal by number(
        name = "Horizontal",
        value = 0.0,
        min = 0.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        unit = "%",
        isVisible = { mode == VelocityMode.CUSTOM },
        description = "Horizontal knockback percentage"
    )

    val vertical by number(
        name = "Vertical",
        value = 100.0,
        min = 0.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        unit = "%",
        isVisible = { mode == VelocityMode.CUSTOM },
        description = "Vertical knockback percentage"
    )

    val chance by number(
        name = "Chance",
        value = 100.0,
        min = 0.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        unit = "%",
        isVisible = { mode == VelocityMode.CUSTOM },
        description = "Chance to apply custom velocity reduction"
    )

    val polar by boolean(
        name = "Polar Random",
        value = true,
        isVisible = { mode == VelocityMode.JUMP_RESET || (mode == VelocityMode.GRIM && grimAirMode == GrimAirMode.JUMP_RESET) },
        description = "Adds 0-2 tick random delay before jumping to bypass Polar & strict checks"
    )

    val explosions by boolean(
        name = "Explosions",
        value = true,
        description = "Apply velocity reduction to explosions"
    )

    private data class DeferredPing(val id: Int, val releaseAtMs: Long)

    private var needJump: Boolean = false
    private var polarTicks: Int = 0
    private var hurtTicks: Int = 0

    // Grim transaction state
    private var remainingSkipPings: Int = 0
    private var skipWindowUntilMs: Long = 0L
    private var delayWindowUntilMs: Long = 0L
    private val deferredPings = ArrayDeque<DeferredPing>()

    override fun onEnable() {
        resetState(flushPings = false)
    }

    override fun onDisable() {
        resetState(flushPings = true)
    }

    override fun reset() {
        resetState(flushPings = false)
    }

    private fun resetState(flushPings: Boolean) {
        needJump = false
        polarTicks = 0
        hurtTicks = 0
        remainingSkipPings = 0
        skipWindowUntilMs = 0L
        delayWindowUntilMs = 0L
        if (flushPings) {
            flushAllDeferredPings()
        } else {
            deferredPings.clear()
        }
    }

    private fun flushExpiredDeferredPings(now: Long) {
        val conn = mc.player?.connection ?: run {
            deferredPings.clear()
            return
        }
        while (deferredPings.isNotEmpty() && now >= deferredPings.peekFirst().releaseAtMs) {
            val next = deferredPings.removeFirst()
            conn.send(ServerboundPongPacket(next.id))
        }
    }

    private fun flushAllDeferredPings() {
        val conn = mc.player?.connection
        if (conn == null || !inGame) {
            deferredPings.clear()
            return
        }
        while (deferredPings.isNotEmpty()) {
            conn.send(ServerboundPongPacket(deferredPings.removeFirst().id))
        }
    }

    private fun scheduleJumpReset() {
        needJump = true
        hurtTicks = 0
        polarTicks = if (polar && ThreadLocalRandom.current().nextDouble() <= 0.75) {
            ThreadLocalRandom.current().nextInt(0, 3)
        } else {
            0
        }
    }

    private fun handleGrimVelocity(event: PacketReceiveEvent, canJumpReset: Boolean) {
        val localPlayer = mc.player ?: return
        val allowCancel = localPlayer.onGround() || grimAirMode == GrimAirMode.CANCEL

        if (!allowCancel) {
            if (grimAirMode == GrimAirMode.JUMP_RESET && canJumpReset) {
                scheduleJumpReset()
            }
            return
        }

        event.cancel = true
        val now = System.currentTimeMillis()
        when (grimMethod) {
            GrimMethod.TRANSACTION -> {
                remainingSkipPings = skipTransactions.toInt().coerceAtLeast(1)
                skipWindowUntilMs = now + 350L
            }
            GrimMethod.DELAY -> {
                delayWindowUntilMs = now + pingDelayMs.toLong()
            }
        }
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        safeRun {
            when (val packet = event.packet) {
                is ClientboundLoginPacket, is ClientboundRespawnPacket -> {
                    resetState(flushPings = false)
                }

                is ClientboundPingPacket -> {
                    if (mode != VelocityMode.GRIM) return@safeRun
                    val now = System.currentTimeMillis()
                    when (grimMethod) {
                        GrimMethod.TRANSACTION -> {
                            if (remainingSkipPings > 0 && now <= skipWindowUntilMs) {
                                event.cancel = true
                                remainingSkipPings--
                            } else {
                                remainingSkipPings = 0
                            }
                        }
                        GrimMethod.DELAY -> {
                            if (now <= delayWindowUntilMs || deferredPings.isNotEmpty()) {
                                // Only buffer transactions during/right after KB, keeping strict FIFO order
                                if (now <= delayWindowUntilMs && deferredPings.size < 32) {
                                    event.cancel = true
                                    deferredPings.addLast(DeferredPing(packet.id, now + pingDelayMs.toLong()))
                                } else {
                                    // Flush any buffered pongs first before allowing a live ping to answer
                                    flushAllDeferredPings()
                                }
                            }
                        }
                    }
                }

                is ClientboundSetEntityMotionPacket -> {
                    if (packet.id() != player.id) return@safeRun

                    val motion = packet.movement()
                    val hasKnockback = motion.lengthSqr() > 0.0001
                    if (!hasKnockback) return@safeRun

                    when (mode) {
                        VelocityMode.CANCEL -> {
                            event.cancel = true
                        }

                        VelocityMode.JUMP_RESET -> {
                            if (motion.y > 0.0 || motion.horizontalDistanceSqr() > 0.0001) {
                                scheduleJumpReset()
                            }
                        }

                        VelocityMode.GRIM -> {
                            handleGrimVelocity(
                                event = event,
                                canJumpReset = motion.y > 0.0 || motion.horizontalDistanceSqr() > 0.0001
                            )
                        }

                        VelocityMode.CUSTOM -> {
                            if (Random.nextDouble(100.0) <= chance) {
                                event.cancel = true
                                val hFactor = horizontal / 100.0
                                val vFactor = vertical / 100.0
                                player.deltaMovement = Vec3(
                                    motion.x * hFactor,
                                    motion.y * vFactor,
                                    motion.z * hFactor
                                )
                            }
                        }
                    }
                }

                is ClientboundExplodePacket -> {
                    if (!explosions) return@safeRun

                    val knockback = packet.playerKnockback()
                    if (!knockback.isPresent) return@safeRun

                    when (mode) {
                        VelocityMode.CANCEL -> {
                            event.cancel = true
                        }

                        VelocityMode.GRIM -> {
                            handleGrimVelocity(event = event, canJumpReset = true)
                        }

                        VelocityMode.JUMP_RESET -> {
                            scheduleJumpReset()
                        }

                        VelocityMode.CUSTOM -> {
                            if (Random.nextDouble(100.0) <= chance) {
                                event.cancel = true
                                val kb = knockback.get()
                                val hFactor = horizontal / 100.0
                                val vFactor = vertical / 100.0
                                player.deltaMovement = player.deltaMovement.add(
                                    kb.x * hFactor,
                                    kb.y * vFactor,
                                    kb.z * hFactor
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (mode == VelocityMode.GRIM && grimMethod == GrimMethod.DELAY && deferredPings.isNotEmpty()) {
                flushExpiredDeferredPings(System.currentTimeMillis())
            }

            val allowJumpReset = mode == VelocityMode.JUMP_RESET ||
                (mode == VelocityMode.GRIM && grimAirMode == GrimAirMode.JUMP_RESET)
            if (!allowJumpReset || !needJump) return@safeRun

            hurtTicks++

            if (polarTicks > 0) {
                polarTicks--
                return@safeRun
            }

            if (player.onGround() && !player.isInWater && !player.isInLava) {
                player.jumpFromGround()
                needJump = false
                hurtTicks = 0
            } else if (hurtTicks > 8) {
                needJump = false
                hurtTicks = 0
            }
        }
    }
}
