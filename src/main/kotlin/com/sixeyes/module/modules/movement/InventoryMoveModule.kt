package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.sendPacket
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.event.events.ScreenCloseEvent
import com.sixeyes.module.Module
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen
import net.minecraft.client.gui.screens.inventory.AnvilScreen
import net.minecraft.client.gui.screens.inventory.BookEditScreen
import net.minecraft.client.gui.screens.inventory.StructureBlockEditScreen
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket
import net.minecraft.network.protocol.game.ServerboundContainerSlotStateChangedPacket
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket
import net.minecraft.world.entity.player.Input
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.random.Random

object InventoryMoveModule : Module(
    name = "Inventory Move",
    category = MOVEMENT,
    description = "Move with screens open (Grim mode stops movement on clicks/swaps/closes to bypass GrimAC)",
    subCategory = SubCategory.BASIC
) {
    enum class Mode(val displayName: String) {
        NORMAL("Normal"),
        GRIM("Grim")
    }

    val mode by enum(
        name = "Mode",
        defaultValue = Mode.GRIM,
        nameMapper = { it.displayName },
        description = "Grim: stops movement on item clicks/swaps and delays close to bypass GrimAC"
    )
    val sneak by boolean("Sneak", false, "")
    val slowness by boolean(
        name = "Slowness",
        value = false,
        description = "Stops movement when clicking items in Normal mode",
        isVisible = { mode == Mode.NORMAL }
    )
    val stopTicks by number(
        name = "Stop Ticks",
        value = 2.0,
        min = 1.0,
        max = 10.0,
        step = 1.0,
        precision = 0,
        unit = "tick",
        description = "Ticks to remain stopped before sending click/swap",
        isVisible = { mode == Mode.GRIM }
    )
    val minDelay by number(
        name = "Min Delay",
        value = 1.0,
        min = 0.0,
        max = 10.0,
        step = 1.0,
        precision = 0,
        unit = "tick",
        description = "Minimum delay between consecutive clicks",
        isVisible = { mode == Mode.GRIM }
    )
    val maxDelay by number(
        name = "Max Delay",
        value = 2.0,
        min = 0.0,
        max = 10.0,
        step = 1.0,
        precision = 0,
        unit = "tick",
        description = "Maximum delay between consecutive clicks",
        isVisible = { mode == Mode.GRIM }
    )

    private class HeldClick(val packet: Packet<*>, val releaseTick: Long)

    private val packetQueue = ArrayDeque<Packet<*>>()
    private val grimQueue = ArrayDeque<HeldClick>()
    private val timerUtil = TimerUtil()
    private var slowed = false
    private var flushing = false
    private var closingPending = false

    private var grimTick = 0L
    private var grimNextRelease = 0L
    private var grimResumeTick = 0L
    private var grimLastSendTick = -1L
    private var grimSending = false
    private var allowClose = false
    private var grimClosePendingScreen: Screen? = null
    private var pendingClosePacket: ServerboundContainerClosePacket? = null

    override fun onDisable() {
        flushGrimQueue()
        val pendingClose = grimClosePendingScreen
        grimClosePendingScreen = null
        if (pendingClose != null && currentScreen == pendingClose) {
            allowClose = true
            try {
                pendingClose.onClose()
            } finally {
                allowClose = false
            }
        }
        val pendingPkt = pendingClosePacket
        pendingClosePacket = null
        if (pendingPkt != null) {
            sendPacket(pendingPkt)
        }
        flushPackets()
        slowed = false
        closingPending = false
        allowClose = false
        grimNextRelease = 0L
        grimResumeTick = 0L
        grimLastSendTick = -1L
        MoveUtil.resetMovementKeys()
    }

    override fun reset() {
        grimQueue.clear()
        grimClosePendingScreen = null
        pendingClosePacket = null
        grimNextRelease = 0L
        grimResumeTick = 0L
        grimLastSendTick = -1L
        slowed = false
        closingPending = false
        allowClose = false
        MoveUtil.resetMovementKeys()
    }

    fun isPlayerMoving(): Boolean {
        val player = mc.player ?: return false
        val movingInput = MoveUtil.isMoving() || MoveUtil.movementKeys.any(MoveUtil::isKeyPressed) || mc.options.keyJump.isDown
        val movingVelocity = Math.hypot(player.deltaMovement.x, player.deltaMovement.z) > 0.01
        return movingInput || movingVelocity || (!player.onGround() && !player.isInWater && !player.isFallFlying)
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            grimTick++

            val screen = currentScreen ?: run {
                if (grimQueue.isNotEmpty()) {
                    grimQueue.clear()
                }
                grimClosePendingScreen = null
                pendingClosePacket = null
                slowed = false
                allowClose = false
                return@safeRun
            }

            if (isTypingScreen(screen)) return@safeRun

            if (mode == Mode.GRIM) {
                // In Grim mode, sprinting and sneaking while a container screen is open is strictly disallowed
                if (screen is AbstractContainerScreen<*>) {
                    mc.options.keySprint.isDown = false
                    player.isSprinting = false
                    mc.options.keyShift.isDown = false
                }

                processGrimQueue()

                if (slowed) {
                    stopPlayer()
                    return@safeRun
                }

                MoveUtil.updateMovementKeys(includeSneak = sneak)
                return@safeRun
            }

            // Normal mode
            if (!timerUtil.isComplete(100) && slowness) {
                slowed = true
                MoveUtil.resetMovementKeys()
                player.isSprinting = false
                return@safeRun
            }

            slowed = false

            if (packetQueue.isNotEmpty() && !flushing && !MoveUtil.isMoving() && !mc.options.keyJump.isDown && timerUtil.isComplete(100)) {
                flushPackets()
            }

            MoveUtil.updateMovementKeys(includeSneak = sneak)
            if (slowness && screen is AbstractContainerScreen<*>) {
                mc.options.keySprint.isDown = false
                player.isSprinting = false
            }
        }
    }

    @Commando
    fun onPacket(event: PacketSendEvent) {
        if (flushing || grimSending) return

        val packet = event.packet

        if (mode == Mode.GRIM) {
            if (packet is ServerboundContainerClosePacket) {
                if (allowClose) return

                // If player is moving or in the middle of delayed actions, hold the close packet
                if (isPlayerMoving() || slowed || grimQueue.isNotEmpty()) {
                    event.cancel = true
                    pendingClosePacket = packet
                    stopPlayer()
                    grimResumeTick = grimTick + stopTicks.toLong().coerceAtLeast(2L)
                    return
                }
                return
            }

            if (isContainerActionPacket(packet)) {
                if (currentScreen !is AbstractContainerScreen<*>) return

                stopPlayer()
                queueGrimPacket(packet)
                event.cancel = true
                return
            }
            return
        }

        if (!isContainerActionPacket(packet)) return
        if (currentScreen !is AbstractContainerScreen<*>) return
        if (!slowness) return

        val isMovingOrHolding = MoveUtil.isMoving()
            || mc.options.keyJump.isDown
            || MoveUtil.movementKeys.any(MoveUtil::isKeyPressed)

        if (isMovingOrHolding) {
            packetQueue.addLast(packet)
            event.cancel = true
            timerUtil.reset()
            slowed = true
            MoveUtil.resetMovementKeys()
            safeRun { player.isSprinting = false }
        }
    }

    @Commando
    fun onCloseScreen(event: ScreenCloseEvent) {
        val screen = event.screen
        if (screen !is AbstractContainerScreen<*>) return

        if (mode == Mode.GRIM) {
            if (allowClose) return

            // If player is moving, slowed, or clicks are queued, keep screen open until player is safely stopped
            if (isPlayerMoving() || slowed || grimQueue.isNotEmpty()) {
                event.cancel = true
                grimClosePendingScreen = screen
                stopPlayer()
                grimResumeTick = grimTick + stopTicks.toLong().coerceAtLeast(2L)
                return
            }
            return
        }

        if (packetQueue.isNotEmpty() && slowness && !flushing) {
            event.cancel = true
            if (closingPending) return

            closingPending = true
            slowed = true
            timerUtil.reset()
            MoveUtil.resetMovementKeys()

            CompletableFuture.delayedExecutor(100, TimeUnit.MILLISECONDS, mc).execute {
                flushPackets()
                slowed = false
                closingPending = false
                screen.onClose()
            }
        }
    }

    fun slownessIsEnabled(): Boolean = (mode == Mode.GRIM) || slowness

    fun shouldPreventSprint(): Boolean {
        if (!isEnabled()) return false
        if (mode == Mode.GRIM) {
            return slowed || currentScreen is AbstractContainerScreen<*>
        }
        if (!slowness) return false
        return slowed || currentScreen is AbstractContainerScreen<*>
    }

    fun canMoveInScreen(screen: Screen): Boolean {
        return isEnabled() && !isTypingScreen(screen)
    }

    private fun stopPlayer() {
        slowed = true
        MoveUtil.resetMovementKeys()
        val player = mc.player ?: return
        player.isSprinting = false
        mc.options.keySprint.isDown = false
        mc.options.keyShift.isDown = false
        player.input.keyPresses = Input.EMPTY
        player.input.moveVector = Vec2.ZERO
        player.lastSentInput = Input.EMPTY
        player.deltaMovement = Vec3(0.0, player.deltaMovement.y, 0.0)

        if (player.connection.hasClientLoaded()) {
            grimSending = true
            try {
                sendPacket(ServerboundPlayerInputPacket(Input.EMPTY))
            } finally {
                grimSending = false
            }
        }
    }

    private fun processGrimQueue() {
        val player = mc.player ?: return

        // 1. Process queued container actions (clicks/swaps)
        if (grimQueue.isNotEmpty()) {
            if (currentScreen !is AbstractContainerScreen<*>) {
                grimQueue.clear()
                slowed = false
                return
            }

            slowed = true
            stopPlayer()

            val next = grimQueue.peekFirst() ?: return

            // Wait until scheduled release tick
            if (grimTick < next.releaseTick) return

            // At most one action packet per tick
            if (grimLastSendTick >= grimTick) return

            // If player is airborne, wait until they land on ground (safety timeout: 10 ticks)
            if (!player.onGround() && !player.isInWater && !player.isFallFlying && grimTick < next.releaseTick + 10) {
                return
            }

            // Wait until horizontal speed drops
            val horizSpeed = Math.hypot(player.deltaMovement.x, player.deltaMovement.z)
            if (horizSpeed > 0.02 && grimTick < next.releaseTick + 5) {
                return
            }

            val held = grimQueue.removeFirst()
            grimSending = true
            try {
                sendPacket(held.packet)
            } finally {
                grimSending = false
            }
            grimLastSendTick = grimTick
            grimResumeTick = grimTick + 2
            return
        }

        // 2. grimQueue is empty: check if player is holding an item on their cursor
        val hasCarried = !player.containerMenu.carried.isEmpty
        if (hasCarried && currentScreen is AbstractContainerScreen<*>) {
            // While holding an item on cursor, player MUST remain stopped until placed down
            slowed = true
            stopPlayer()
            return
        }

        // 3. Check for pending screen close or close packet
        val pendingScreen = grimClosePendingScreen
        val pendingClose = pendingClosePacket

        if (pendingScreen != null || pendingClose != null) {
            slowed = true
            stopPlayer()

            if (grimTick >= grimResumeTick && grimTick > grimLastSendTick) {
                if (pendingScreen != null && currentScreen == pendingScreen) {
                    allowClose = true
                    try {
                        pendingScreen.onClose()
                    } finally {
                        allowClose = false
                        grimClosePendingScreen = null
                    }
                }
                if (pendingClose != null) {
                    grimSending = true
                    try {
                        sendPacket(pendingClose)
                    } finally {
                        grimSending = false
                        pendingClosePacket = null
                    }
                }
                grimResumeTick = grimTick + 1
            }
            return
        }

        // 4. Movement resumption: ensure 2 ticks of complete stillness after any action
        if (grimTick >= grimResumeTick) {
            slowed = false
        } else {
            slowed = true
            stopPlayer()
        }
    }

    private fun queueGrimPacket(packet: Packet<*>) {
        val min = minOf(minDelay, maxDelay).toInt().coerceAtLeast(0)
        val max = maxOf(minDelay, maxDelay).toInt().coerceAtLeast(min)
        val delay = if (max > min) min + Random.nextInt(max - min + 1) else min
        val stop = stopTicks.toInt().coerceAtLeast(2)

        val moving = isPlayerMoving()

        val baseTick = if (grimQueue.isEmpty()) {
            if (moving) grimTick + stop else grimTick + delay
        } else {
            maxOf(grimNextRelease, grimTick + delay)
        }

        val releaseTick = maxOf(baseTick, grimLastSendTick + 1)
        grimNextRelease = releaseTick + maxOf(delay, 1)
        grimResumeTick = releaseTick + 2
        grimQueue.addLast(HeldClick(packet, releaseTick))
    }

    private fun flushGrimQueue() {
        if (grimQueue.isEmpty()) return
        grimSending = true
        try {
            while (grimQueue.isNotEmpty()) {
                sendPacket(grimQueue.removeFirst().packet)
            }
        } finally {
            grimSending = false
        }
    }

    private fun flushPackets() {
        if (packetQueue.isEmpty()) return
        flushing = true
        try {
            while (packetQueue.isNotEmpty()) {
                sendPacket(packetQueue.removeFirst())
            }
        } finally {
            flushing = false
        }
    }

    private fun isContainerActionPacket(packet: Packet<*>): Boolean {
        return packet is ServerboundContainerClickPacket
            || packet is ServerboundContainerButtonClickPacket
            || packet is ServerboundSetCreativeModeSlotPacket
            || packet is ServerboundContainerSlotStateChangedPacket
    }

    private fun isTypingScreen(screen: Screen): Boolean {
        return screen is ChatScreen
            || screen is AbstractSignEditScreen
            || screen is AnvilScreen
            || screen is AbstractCommandBlockEditScreen
            || screen is StructureBlockEditScreen
            || screen is BookEditScreen
            || screen.children().any { it is EditBox && it.isFocused }
    }
}
