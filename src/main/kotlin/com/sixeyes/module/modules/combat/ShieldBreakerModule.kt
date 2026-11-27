package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.EntityHitResult
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.ConcurrentHashMap

/**
 * AutoAxe / ShieldBreaker:
 * Silently switches to an axe before attack, disabling the opponent's shield
 * for 5 seconds (100 ticks), then silently returns to sword.
 *
 * Grim BadPacketsA fix (26.3 lazy sync):
 * Vanilla 26.3 sends HeldItemChange only via
 * MultiPlayerGameMode.ensureHasSentCarriedItem() inside attack/use/interact
 * (selectedSlot vs carriedIndex). Manual ServerboundSetCarriedItemPacket
 * duplicates with that auto-sync (Grim sees 1,1 / 0,0).
 * Therefore slots are swapped SILENTLY (set selectedSlot only) and vanilla
 * sends the single packet before the attack lands.
 */
object ShieldBreakerModule : Module(
    name = "ShieldBreaker",
    category = COMBAT,
    description = "Switches to an axe for 1 tick to disable enemy shields (AutoAxe)",
    subCategory = SubCategory.ATTACK
) {
    val checkAngle by boolean(
        name = "Check Angle",
        value = true,
        description = "Only switch to axe if enemy shield actually faces you (180° blocking arc)"
    )
    val swapDelay by number(
        name = "Swap Delay",
        value = 1.0,
        min = 1.0,
        max = 5.0,
        step = 1.0,
        precision = 0,
        unit = "ticks",
        description = "Ticks to hold the axe before returning to sword (default: 1 tick)"
    )
    val smartAxe by boolean(
        name = "Smart Axe",
        value = true,
        description = "Select highest tier axe (Netherite > Diamond > Iron > Stone > Wood)"
    )
    val hotbarOnly by boolean(
        name = "Hotbar Only",
        value = true,
        description = "Only use axes in hotbar to avoid inventory desynchronization"
    )
    val ignoreFriends by boolean(
        name = "Ignore Friends",
        value = true,
        description = "Do not break shields of teammates in your friends list"
    )

    // Tracks target entity IDs and the timestamp until which their shield is disabled (5 seconds)
    private val disabledShields = ConcurrentHashMap<Int, Long>()

    // Slot state tracking
    // NOTE (26.3): Vanilla sends HeldItemChange LAZILY via
    // MultiPlayerGameMode.ensureHasSentCarriedItem() on next attack/use/interact
    // (selectedSlot vs carriedIndex). Manual ServerboundSetCarriedItemPacket here
    // would DUPLICATE with vanilla's auto-sync -> Grim BadPacketsA (slot == last).
    // Therefore safeSwapToSlot MUST be silent (only set selectedSlot).
    // lastSentSlot is kept only as a read-only mirror of what was actually sent
    // (updated by onPacketSend) for debugging, NOT used for dedup decisions.
    private var lastSentSlot: Int = -1
    private var originalSlot: Int = -1
    private var pendingSwapBack: Boolean = false
    private var ticksHeld: Int = 0
    private var currentAxeTargetId: Int = -1
    // Slot we actually switched to for the in-flight axe attack (for user-intervention check)
    private var currentAxeSlot: Int = -1

    override fun onEnable() {
        resetState()
    }

    override fun onDisable() {
        safeRun {
            if (pendingSwapBack && originalSlot in 0..8) {
                safeSwapToSlot(originalSlot)
            }
        }
        resetState()
    }

    override fun reset() {
        resetState()
    }

    fun resetState() {
        originalSlot = -1
        pendingSwapBack = false
        ticksHeld = 0
        currentAxeTargetId = -1
        currentAxeSlot = -1
        disabledShields.clear()
    }

    fun isShieldBroken(target: LivingEntity): Boolean {
        val expireTime = disabledShields[target.id] ?: return false
        if (System.currentTimeMillis() < expireTime) {
            return true
        }
        disabledShields.remove(target.id)
        return false
    }

    fun shouldBreakShield(target: LivingEntity): Boolean {
        if (!isEnabled()) return false
        if (currentScreen != null) return false

        // If target's shield was already broken in the last 5 seconds, it cannot block!
        if (isShieldBroken(target)) return false

        // Target must actually be using a shield
        if (!target.isBlocking) return false

        // Do not break shields of friends
        if (ignoreFriends && FriendManager.isFriend(target)) return false

        val localPlayer = mc.player ?: return false

        // Check if shield faces attacker (vanilla 180° blocking cone)
        if (checkAngle && !RotationUtil.isFacingEntity(target, localPlayer)) {
            return false
        }

        val axeSlot = findAxeSlot()
        return axeSlot != -1
    }

    fun findAxeSlot(): Int {
        return if (smartAxe) {
            InventoryUtil.findBestAxeSlot(inHotbar = hotbarOnly)
        } else {
            InventoryUtil.findAxeInInventory(inHotbar = hotbarOnly)
        }
    }

    /**
     * Silently swaps selection WITHOUT sending a packet.
     * Vanilla 26.3 sends HeldItemChange lazily in
     * MultiPlayerGameMode.ensureHasSentCarriedItem() before the next
     * attack/use/interact (selectedSlot vs carriedIndex). Manual send here
     * duplicates with that auto-sync and Grim flags slot == lastSlot.
     * Must be silent; packet will be sent by vanilla before the attack lands.
     */
    fun safeSwapToSlot(slot: Int): Boolean {
        if (slot !in 0..8) return false
        val player = mc.player ?: return false
        if (player.inventory.selectedSlot == slot) return true
        player.inventory.selectedSlot = slot
        return true
    }

    /**
     * Called before an attack is executed (by HitAura or manual combat).
     */
    fun onPreAttack(target: LivingEntity): Boolean {
        if (!shouldBreakShield(target)) return false

        val player = mc.player ?: return false
        val axeSlot = findAxeSlot()
        if (axeSlot == -1) return false

        if (player.inventory.selectedSlot == axeSlot) {
            // Already holding axe
            currentAxeTargetId = target.id
            return true
        }

        if (!pendingSwapBack) {
            originalSlot = player.inventory.selectedSlot
        }

        if (safeSwapToSlot(axeSlot)) {
            pendingSwapBack = true
            ticksHeld = 0
            currentAxeTargetId = target.id
            currentAxeSlot = axeSlot
            return true
        }
        return false
    }

    /**
     * Called immediately after the attack packet is sent.
     */
    fun onPostAttack(target: LivingEntity) {
        if (currentAxeTargetId == target.id) {
            // Axe hit connected! Target's shield is disabled for 5.0 seconds (100 ticks) in vanilla.
            // Record this so we DO NOT swap back to axe until the 5s window has elapsed!
            disabledShields[target.id] = System.currentTimeMillis() + 5000L
            currentAxeTargetId = -1
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying) {
                resetState()
                return@safeRun
            }

            // Clean expired shield cooldowns
            val now = System.currentTimeMillis()
            disabledShields.entries.removeIf { now >= it.value }

            // Handle returning to sword on the next tick
            if (pendingSwapBack) {
                ticksHeld++
                if (ticksHeld >= swapDelay.toInt()) {
                    if (originalSlot !in 0..8) {
                        pendingSwapBack = false
                        originalSlot = -1
                        currentAxeSlot = -1
                        ticksHeld = 0
                    } else if (currentAxeSlot != -1 && player.inventory.selectedSlot != currentAxeSlot) {
                        // User scrolled / pressed number while holding axe.
                        // Respect user input, do not force back to stale original.
                        pendingSwapBack = false
                        originalSlot = -1
                        currentAxeSlot = -1
                        ticksHeld = 0
                    } else if (safeSwapToSlot(originalSlot)) {
                        pendingSwapBack = false
                        originalSlot = -1
                        currentAxeSlot = -1
                        ticksHeld = 0
                    } else {
                        // Silent swap rarely fails (only invalid slot / no player).
                        // Keep pending for retry next tick instead of hanging.
                        ticksHeld = swapDelay.toInt()
                    }
                }
            }
        }
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        when (val packet = event.packet) {
            is ClientboundSetHeldSlotPacket -> {
                val serverSlot = packet.slot()
                if (serverSlot !in 0..8) return
                // Server forced slot (respawn, login, container sync, command).
                // Silent swap means no manual prime needed; vanilla's carriedIndex
                // will sync on next attack/use. Just cancel in-flight swap.
                pendingSwapBack = false
                originalSlot = -1
                currentAxeTargetId = -1
                currentAxeSlot = -1
                ticksHeld = 0
            }
            is ClientboundRespawnPacket, is ClientboundLoginPacket -> {
                // World change: drop pending swap.
                pendingSwapBack = false
                originalSlot = -1
                currentAxeTargetId = -1
                currentAxeSlot = -1
                ticksHeld = 0
            }
            else -> Unit
        }
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        val packet = event.packet
        if (packet is ServerboundSetCarriedItemPacket) {
            lastSentSlot = packet.slot
        } else if (packet is ServerboundInteractPacket) {
            if (pendingSwapBack && currentAxeTargetId != -1) {
                disabledShields[currentAxeTargetId] = System.currentTimeMillis() + 5000L
            }
        }
    }
}
