package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.inventory.QuickItemUseExecutor
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

object AutoGAppleModule : Module(
    name = "AutoGApple",
    category = COMBAT,
    description = "Automatically eats Golden / Enchanted Golden Apples below an HP threshold",
    subCategory = SubCategory.PROTECT
) {
    enum class AppleType(val displayName: String) {
        NORMAL_FIRST("Both (Normal First)"),
        NORMAL_ONLY("Normal Only"),
        ENCHANTED_ONLY("Enchanted Only");

        override fun toString(): String = displayName
    }

    enum class SourceMode(val displayName: String) {
        OFFHAND_AND_HOTBAR("Offhand + Hotbar"),
        OFFHAND_ONLY("Offhand Only"),
        HOTBAR_ONLY("Hotbar Only");

        override fun toString(): String = displayName
    }

    val health by number(
        name = "Health",
        value = 15.0,
        min = 1.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "hp",
        description = "Eat an apple when your HP drops below this value"
    )

    val includeAbsorption by boolean(
        name = "Count Absorption",
        value = false,
        description = "Include absorption hearts when checking your current HP"
    )

    val appleType by enum(
        name = "Apples",
        defaultValue = AppleType.NORMAL_FIRST,
        description = "Which apple types AutoGApple may consume"
    )

    val source by enum(
        name = "Source",
        defaultValue = SourceMode.OFFHAND_AND_HOTBAR,
        description = "Where to look for apples"
    )

    val pauseAura by boolean(
        name = "Pause HitAura",
        value = true,
        description = "Pause HitAura attacks while eating to avoid Grim MultiActions"
    )

    var isEating: Boolean = false
        private set

    private var savedSlot: Int = -1
    private var eatSlot: Int = -1
    private var startedUseTick: Int = 0

    fun shouldPauseAura(): Boolean = isEnabled() && pauseAura && isEating

    override fun onEnable() {
        resetState(restoreInput = false)
    }

    override fun onDisable() {
        stopEating()
    }

    override fun reset() {
        stopEating()
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (event.packet is ClientboundLoginPacket || event.packet is ClientboundRespawnPacket) {
            resetState(restoreInput = true)
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (currentScreen != null || player.isDeadOrDying || QuickItemUseExecutor.isAnyBusy()) {
                if (isEating) stopEating()
                return@safeRun
            }

            if (isEating) {
                val activeStack = player.useItem
                val validActive = isValidApple(activeStack) && !player.cooldowns.isOnCooldown(activeStack)

                // Check if apple has disappeared, been cooled down, or slot no longer matches
                if (eatSlot in 0..8 && player.inventory.selectedSlot != eatSlot) {
                    // Player manually scrolled away
                    savedSlot = -1
                    stopEating()
                    return@safeRun
                }

                // Wait one tick after pressing keyUse before checking vanilla isUsingItem
                val ticksSinceStart = player.tickCount - startedUseTick
                if (ticksSinceStart > 2 && (!player.isUsingItem || !validActive)) {
                    stopEating()
                    return@safeRun
                }

                mc.options.keyUse.isDown = true
                return@safeRun
            }

            if (!shouldStartEating()) return@safeRun

            // Do not interrupt another active consumable (potions/chorus/food), only override AutoShield
            if (player.isUsingItem && !player.useItem.`is`(Items.SHIELD)) {
                return@safeRun
            }

            // If shielding, release RMB for 1 tick before switching to gapple
            if (player.isUsingItem) {
                mc.options.keyUse.isDown = false
                return@safeRun
            }

            val found = findAppleSource() ?: return@safeRun
            if (found == -1) {
                eatSlot = -1
                savedSlot = -1
            } else {
                eatSlot = found
                savedSlot = player.inventory.selectedSlot
                player.inventory.selectedSlot = found
            }

            isEating = true
            startedUseTick = player.tickCount
            mc.options.keyUse.isDown = true
        }
    }

    private fun shouldStartEating(): Boolean {
        val localPlayer = mc.player ?: return false
        val effectiveHp = localPlayer.health + if (includeAbsorption) localPlayer.absorptionAmount else 0f
        return effectiveHp < health.toFloat()
    }

    /**
     * Returns -1 for offhand, 0..8 for hotbar slot, or null if no ready apple exists.
     */
    private fun findAppleSource(): Int? {
        val localPlayer = mc.player ?: return null
        val checkOffhand = source != SourceMode.HOTBAR_ONLY
        val checkHotbar = source != SourceMode.OFFHAND_ONLY

        val candidates = when (appleType) {
            AppleType.NORMAL_FIRST -> listOf(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE)
            AppleType.NORMAL_ONLY -> listOf(Items.GOLDEN_APPLE)
            AppleType.ENCHANTED_ONLY -> listOf(Items.ENCHANTED_GOLDEN_APPLE)
        }

        for (targetItem in candidates) {
            if (checkOffhand) {
                val off = localPlayer.offhandItem
                if (!off.isEmpty && off.`is`(targetItem) && !localPlayer.cooldowns.isOnCooldown(off)) {
                    return -1
                }
            }
            if (checkHotbar) {
                val slot = InventoryUtil.findItem(targetItem, inHotbar = true)
                if (slot in 0..8) {
                    val stack = localPlayer.inventory.getItem(slot)
                    if (!localPlayer.cooldowns.isOnCooldown(stack)) {
                        return slot
                    }
                }
            }
        }
        return null
    }

    private fun isValidApple(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        return when (appleType) {
            AppleType.NORMAL_FIRST -> stack.`is`(Items.GOLDEN_APPLE) || stack.`is`(Items.ENCHANTED_GOLDEN_APPLE)
            AppleType.NORMAL_ONLY -> stack.`is`(Items.GOLDEN_APPLE)
            AppleType.ENCHANTED_ONLY -> stack.`is`(Items.ENCHANTED_GOLDEN_APPLE)
        }
    }

    private fun stopEating() {
        safeRun {
            if (savedSlot in 0..8 && player.inventory.selectedSlot == eatSlot) {
                player.inventory.selectedSlot = savedSlot
            }
        }
        resetState(restoreInput = true)
    }

    private fun resetState(restoreInput: Boolean) {
        val wasEating = isEating
        isEating = false
        savedSlot = -1
        eatSlot = -1
        startedUseTick = 0
        if (wasEating && restoreInput && inGame) {
            mc.options.keyUse.isDown = MoveUtil.isKeyPressed(mc.options.keyUse)
        }
    }
}
