package com.sixeyes.module.modules.player

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.notification.NotificationType
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.KeyPressEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import sweetie.evaware.flora.api.Commando

/**
 * FastExp module: Rapidly uses bottles of enchanting to mend equipped armor.
 * Features feet pitch lock, smart stop when all armor reaches full durability, and auto-refill.
 */
object FastExpModule : Module(
    name = "FastExp",
    category = PLAYER,
    description = "Rapidly throws Experience Bottles with feet pitch and smart repair auto-stop",
    subCategory = SubCategory.PLAYER_ACTION
) {
    val activationMode by mode(
        name = "Activation",
        value = "Toggle",
        modes = listOf("Toggle", "Hold Key", "Always"),
        description = "How the module triggers throwing"
    )

    val triggerKey by keybind(
        name = "Trigger Key",
        value = InputConstants.UNKNOWN.value,
        description = "Keybind to hold when Activation is 'Hold Key'",
        isVisible = { activationMode == "Hold Key" }
    )

    val throwMode by mode(
        name = "Throw Mode",
        value = "Silent Packet",
        modes = listOf("Silent Packet", "Legit", "Vanilla"),
        description = "Silent Packet sends pitch 90 to server without moving camera; Legit moves camera"
    )

    val pitch by number(
        name = "Pitch Angle",
        value = 90.0,
        min = 70.0,
        max = 90.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = "Pitch angle to throw bottles directly at feet",
        isVisible = { throwMode != "Vanilla" }
    )

    val delay by number(
        name = "Delay",
        value = 50.0,
        min = 0.0,
        max = 250.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Delay between each thrown bottle"
    )

    val stopOnFullRepair by boolean(
        name = "Stop On Full",
        value = true,
        description = "Automatically stop throwing when all equipped armor pieces are repaired"
    )

    val repairThreshold by number(
        name = "Repair Target",
        value = 100.0,
        min = 80.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        unit = "%",
        description = "Target durability percentage before stopping",
        isVisible = { stopOnFullRepair }
    )

    val checkOffhand by boolean(
        name = "Check Offhand",
        value = true,
        description = "Also verify durability of item in offhand"
    )

    val fromInventory by boolean(
        name = "From Inventory",
        value = true,
        description = "Pull exp bottles from main inventory if hotbar runs out"
    )

    val autoDisable by boolean(
        name = "Auto Disable",
        value = true,
        description = "Turn off module when all armor is repaired or bottles run out"
    )

    private val throwTimer = TimerUtil()
    private var isHoldingKey = false
    private var savedSlot = -1
    private var isThrowing = false

    override fun onEnable() {
        super.onEnable()
        throwTimer.reset()
        isHoldingKey = false
        savedSlot = -1
        isThrowing = false
    }

    override fun onDisable() {
        super.onDisable()
        restorePreviousSlot()
        isHoldingKey = false
        isThrowing = false
    }

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (activationMode != "Hold Key") return
        if (triggerKey == InputConstants.UNKNOWN.value) return
        if (event.key != triggerKey) return

        if (event.action == InputConstants.PRESS) {
            isHoldingKey = true
        } else if (event.action == InputConstants.RELEASE) {
            isHoldingKey = false
            restorePreviousSlot()
            isThrowing = false
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying) {
                restorePreviousSlot()
                return@safeRun
            }
            if (currentScreen != null) return@safeRun

            // 1. Verify activation condition
            val active = when (activationMode) {
                "Hold Key" -> isHoldingKey
                "Toggle" -> isEnabled()
                "Always" -> true
                else -> false
            }
            if (!active) {
                if (isThrowing) {
                    restorePreviousSlot()
                    isThrowing = false
                }
                return@safeRun
            }

            // 2. Check if repair is complete
            if (stopOnFullRepair && !needsRepair()) {
                if (isThrowing) {
                    restorePreviousSlot()
                    isThrowing = false
                    NotificationManager.show(
                        title = "FastExp",
                        message = "All armor pieces repaired to $repairThreshold%",
                        type = NotificationType.SUCCESS
                    )
                    if (autoDisable && isEnabled()) {
                        setEnabled(false)
                    }
                }
                return@safeRun
            }

            // 3. Find exp bottle in hotbar or inventory
            var expSlot = InventoryUtil.findItem(Items.EXPERIENCE_BOTTLE, inHotbar = true)
            if (expSlot == -1 && fromInventory) {
                val invSlot = InventoryUtil.findItem(Items.EXPERIENCE_BOTTLE, inHotbar = false)
                if (invSlot != -1) {
                    val targetHotbar = player.inventory.selectedSlot
                    InventoryUtil.swapSlots(invSlot, targetHotbar)
                    expSlot = targetHotbar
                }
            }

            if (expSlot == -1) {
                if (isThrowing) {
                    restorePreviousSlot()
                    isThrowing = false
                    NotificationManager.show(
                        title = "FastExp",
                        message = "Out of Experience Bottles",
                        type = NotificationType.WARNING
                    )
                    if (autoDisable && isEnabled()) {
                        setEnabled(false)
                    }
                }
                return@safeRun
            }

            // 4. Rate-limiting timer check
            if (!throwTimer.hasElapsed(delay.toLong())) return@safeRun

            // Save original slot if not already saved
            if (savedSlot == -1) {
                savedSlot = player.inventory.selectedSlot
            }

            // Switch to exp bottle slot
            if (player.inventory.selectedSlot != expSlot) {
                player.inventory.selectedSlot = expSlot
            }
            isThrowing = true

            // 5. Execute throw based on mode
            when (throwMode) {
                "Silent Packet" -> {
                    player.connection.send(
                        ServerboundUseItemPacket(
                            InteractionHand.MAIN_HAND,
                            0,
                            player.yRot,
                            pitch.toFloat()
                        )
                    )
                    player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                }
                "Legit" -> {
                    player.xRot = pitch.toFloat()
                    mc.gameMode?.useItem(player, InteractionHand.MAIN_HAND)
                }
                "Vanilla" -> {
                    mc.gameMode?.useItem(player, InteractionHand.MAIN_HAND)
                }
            }

            throwTimer.reset()
        }
    }

    private fun restorePreviousSlot() {
        if (!inGame) {
            savedSlot = -1
            return
        }
        val player = mc.player ?: return
        if (savedSlot in 0..8 && player.inventory.selectedSlot != savedSlot) {
            player.inventory.selectedSlot = savedSlot
        }
        savedSlot = -1
    }

    fun needsRepair(): Boolean {
        val player = mc.player ?: return false
        val armorSlots = listOf(
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
        )

        for (slot in armorSlots) {
            val stack = player.getItemBySlot(slot)
            if (isDamagedBelowThreshold(stack, repairThreshold)) return true
        }

        if (checkOffhand) {
            val offhand = player.offhandItem
            if (isDamagedBelowThreshold(offhand, repairThreshold)) return true
        }

        return false
    }

    fun isDamagedBelowThreshold(stack: ItemStack, thresholdPercent: Double): Boolean {
        if (stack.isEmpty || !stack.isDamageableItem) return false
        val maxDmg = stack.maxDamage
        if (maxDmg <= 0) return false
        val currentDmg = stack.damageValue
        if (currentDmg <= 0) return false

        val remaining = maxDmg - currentDmg
        val percent = (remaining.toFloat() / maxDmg.toFloat()) * 100f
        return percent < thresholdPercent
    }
}
