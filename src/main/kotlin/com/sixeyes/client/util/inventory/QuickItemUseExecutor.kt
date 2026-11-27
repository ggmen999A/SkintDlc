package com.sixeyes.client.util.inventory

import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.movement.MoveUtil
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.SwingAnimation
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shared state machine for hotkey-triggered item uses (ClickPearl, ServerHelper).
 * Runs inside [tick] on client ticks using vanilla [net.minecraft.client.multiplayer.MultiPlayerGameMode.useItem]
 * to avoid GLFW callback desyncs, hardcoded prediction sequences, and Grim slot/inventory flags.
 */
class QuickItemUseExecutor {
    enum class UseMode(val displayName: String) {
        LEGIT("Legit"),
        SILENT("Silent");

        override fun toString(): String = displayName
    }

    private enum class Stage {
        IDLE,
        PAUSE_FOR_INV_PULL,
        LEGIT_THROW,
        LEGIT_RESTORE,
        INV_SWAP_BACK
    }

    private var stage: Stage = Stage.IDLE
    private var queuedItem: Item? = null
    private var activeItem: Item? = null
    private var savedSelectedSlot: Int = -1
    private var targetHotbarSlot: Int = -1
    private var invSourceSlot: Int = -1
    private var pausedMovement: Boolean = false
    private var trackedBusy: Boolean = false
    private var completionCallback: (() -> Unit)? = null
    // When set, the throw is aimed with this pitch (e.g. 90° = straight down at feet)
    // and the camera rotation is restored immediately afterwards. null = use current look.
    private var throwPitch: Float? = null

    fun isBusy(): Boolean = stage != Stage.IDLE || queuedItem != null || pausedMovement

    fun trigger(item: Item, onComplete: (() -> Unit)? = null): Boolean {
        if (!inGame || currentScreen != null) return false
        val player = mc.player ?: return false
        if (player.isDeadOrDying) return false
        if (stage != Stage.IDLE || queuedItem != null) return false

        queuedItem = item
        completionCallback = onComplete
        updateBusyTracker()
        return true
    }

    fun reset(restoreSlot: Boolean, restoreKeys: Boolean) {
        if (restoreSlot && inGame) {
            val player = mc.player
            if (player != null && savedSelectedSlot in 0..8 && player.inventory.selectedSlot == targetHotbarSlot) {
                player.inventory.selectedSlot = savedSelectedSlot
            }
        }
        stage = Stage.IDLE
        queuedItem = null
        activeItem = null
        savedSelectedSlot = -1
        targetHotbarSlot = -1
        invSourceSlot = -1
        completionCallback = null
        throwPitch = null
        releaseMovementPause(restoreKeys)
        updateBusyTracker()
    }

    fun tick(
        mode: UseMode,
        fromInventory: Boolean,
        checkCooldown: Boolean,
        swingHand: Boolean,
        pitch: Float? = null
    ) {
        throwPitch = pitch
        val player = mc.player ?: run {
            reset(restoreSlot = false, restoreKeys = false)
            return
        }

        if (currentScreen != null || player.isDeadOrDying) {
            if (isBusy()) {
                finish()
            }
            return
        }

        if (pausedMovement) {
            MoveUtil.resetMovementKeys()
            player.isSprinting = false
        }

        when (stage) {
            Stage.IDLE -> {
                val item = queuedItem ?: return
                queuedItem = null
                startSequence(item, mode, fromInventory, checkCooldown, swingHand)
            }

            Stage.PAUSE_FOR_INV_PULL -> {
                val expected = activeItem ?: run {
                    finish()
                    return
                }
                val stack = if (invSourceSlot in 9..35) player.inventory.getItem(invSourceSlot) else ItemStack.EMPTY
                if (!isReadyItem(stack, expected, checkCooldown)) {
                    finish()
                    return
                }

                InventoryUtil.swapSlots(invSourceSlot, targetHotbarSlot)
                player.inventory.selectedSlot = targetHotbarSlot

                if (mode == UseMode.LEGIT) {
                    stage = Stage.LEGIT_THROW
                } else {
                    performUse(InteractionHand.MAIN_HAND, swingHand)
                    stage = Stage.INV_SWAP_BACK
                }
            }

            Stage.LEGIT_THROW -> {
                val expected = activeItem ?: run {
                    finish()
                    return
                }
                if (player.inventory.selectedSlot != targetHotbarSlot) {
                    // User manually scrolled away; leave their current slot alone
                    savedSelectedSlot = -1
                    finish()
                    return
                }
                val stack = player.inventory.getItem(targetHotbarSlot)
                if (!isReadyItem(stack, expected, checkCooldown)) {
                    stage = if (invSourceSlot != -1) Stage.INV_SWAP_BACK else Stage.LEGIT_RESTORE
                    return
                }

                performUse(InteractionHand.MAIN_HAND, swingHand)
                stage = if (invSourceSlot != -1) Stage.INV_SWAP_BACK else Stage.LEGIT_RESTORE
            }

            Stage.LEGIT_RESTORE -> {
                if (savedSelectedSlot in 0..8 && player.inventory.selectedSlot == targetHotbarSlot) {
                    player.inventory.selectedSlot = savedSelectedSlot
                }
                finish()
            }

            Stage.INV_SWAP_BACK -> {
                if (invSourceSlot != -1 && targetHotbarSlot in 0..8) {
                    InventoryUtil.swapSlots(invSourceSlot, targetHotbarSlot)
                }
                if (savedSelectedSlot in 0..8 && player.inventory.selectedSlot == targetHotbarSlot) {
                    player.inventory.selectedSlot = savedSelectedSlot
                }
                finish()
            }
        }
    }

    private fun startSequence(
        item: Item,
        mode: UseMode,
        fromInventory: Boolean,
        checkCooldown: Boolean,
        swingHand: Boolean
    ) {
        val player = mc.player ?: run {
            finish()
            return
        }

        if (isReadyItem(player.offhandItem, item, checkCooldown)) {
            performUse(InteractionHand.OFF_HAND, swingHand)
            finish()
            return
        }

        if (isReadyItem(player.mainHandItem, item, checkCooldown)) {
            performUse(InteractionHand.MAIN_HAND, swingHand)
            finish()
            return
        }

        val hbSlot = InventoryUtil.findItem(item, inHotbar = true)
        if (hbSlot in 0..8) {
            val stack = player.inventory.getItem(hbSlot)
            if (checkCooldown && player.cooldowns.isOnCooldown(stack)) {
                finish()
                return
            }
            savedSelectedSlot = player.inventory.selectedSlot
            targetHotbarSlot = hbSlot
            invSourceSlot = -1
            activeItem = item
            player.inventory.selectedSlot = hbSlot

            if (mode == UseMode.SILENT) {
                performUse(InteractionHand.MAIN_HAND, swingHand)
                player.inventory.selectedSlot = savedSelectedSlot
                finish()
            } else {
                stage = Stage.LEGIT_THROW
            }
            return
        }

        if (fromInventory) {
            val invSlot = InventoryUtil.findItem(item, inHotbar = false)
            if (invSlot in 9..35) {
                val stack = player.inventory.getItem(invSlot)
                if (checkCooldown && player.cooldowns.isOnCooldown(stack)) {
                    finish()
                    return
                }
                savedSelectedSlot = player.inventory.selectedSlot
                targetHotbarSlot = findSwapHotbarSlot(savedSelectedSlot)
                invSourceSlot = invSlot
                activeItem = item
                acquireMovementPause()
                stage = Stage.PAUSE_FOR_INV_PULL
                return
            }
        }

        finish()
    }

    private fun finish() {
        val callback = completionCallback
        reset(restoreSlot = false, restoreKeys = true)
        callback?.invoke()
    }

    private fun acquireMovementPause() {
        if (!pausedMovement) {
            pausedMovement = true
            activePauseCount.incrementAndGet()
        }
        MoveUtil.resetMovementKeys()
        mc.player?.isSprinting = false
    }

    private fun releaseMovementPause(restoreKeys: Boolean) {
        if (pausedMovement) {
            pausedMovement = false
            val remaining = activePauseCount.decrementAndGet()
            if (remaining < 0) activePauseCount.set(0)
            if (restoreKeys && inGame && activePauseCount.get() == 0) {
                MoveUtil.updateMovementKeys(includeSneak = true)
            }
        }
    }

    private fun updateBusyTracker() {
        val nowBusy = isBusy()
        if (nowBusy == trackedBusy) return
        trackedBusy = nowBusy
        if (nowBusy) {
            activeBusyCount.incrementAndGet()
        } else if (activeBusyCount.decrementAndGet() < 0) {
            activeBusyCount.set(0)
        }
    }

    private fun findSwapHotbarSlot(fallbackSlot: Int): Int {
        val player = mc.player ?: return fallbackSlot
        if (player.inventory.getItem(fallbackSlot).isEmpty) return fallbackSlot
        for (i in 0..8) {
            if (player.inventory.getItem(i).isEmpty) return i
        }
        return fallbackSlot
    }

    private fun isReadyItem(stack: ItemStack, target: Item, checkCooldown: Boolean): Boolean {
        if (stack.isEmpty || !stack.`is`(target)) return false
        val player = mc.player ?: return false
        return !(checkCooldown && player.cooldowns.isOnCooldown(stack))
    }

    private fun performUse(hand: InteractionHand, swingHand: Boolean) {
        val player = mc.player ?: return
        val gm = mc.gameMode ?: return

        val pitch = throwPitch
        val savedPitch = player.xRot
        if (pitch != null) player.xRot = pitch
        try {
            gm.useItem(player, hand)
        } finally {
            // Restore instantly so the camera never visibly snaps; the use-item
            // packet is already sent with the overridden pitch.
            if (pitch != null) player.xRot = savedPitch
        }

        if (swingHand) {
            player.swing(hand, SwingAnimation.DEFAULT, false)
        }
    }

    companion object {
        private val activePauseCount = AtomicInteger(0)
        private val activeBusyCount = AtomicInteger(0)

        fun isAnyMovementPaused(): Boolean = activePauseCount.get() > 0

        fun isAnyBusy(): Boolean = activeBusyCount.get() > 0
    }
}
