package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.component.DataComponents
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import sweetie.evaware.flora.api.Commando

object AutoSoupModule : Module(
    name = "AutoSoup",
    category = COMBAT,
    description = "Automatically eats soups when your health is low",
    subCategory = SubCategory.PROTECT
) {
    private val SOUPS = linkedMapOf(
        "Mushroom" to Items.MUSHROOM_STEW,
        "Rabbit" to Items.RABBIT_STEW,
        "Beetroot" to Items.BEETROOT_SOUP,
        "Suspicious" to Items.SUSPICIOUS_STEW
    )

    private const val DEFAULT_EAT_TICKS = 32
    private const val EAT_MARGIN = 150L

    val health by number(
        name = "Health",
        value = 14.0,
        min = 1.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "hp",
        description = "Eats a soup when your health drops below this"
    )
    val soups by multiMode(
        name = "Soups",
        value = setOf("Mushroom", "Rabbit", "Beetroot"),
        modes = SOUPS.keys.toList(),
        description = "Items to eat"
    )
    val delay by number(
        name = "Delay",
        value = 100.0,
        min = 0.0,
        max = 1000.0,
        step = 25.0,
        precision = 0,
        unit = "ms",
        description = "Delay between swapping and eating"
    )
    val swapBack by boolean(
        name = "Swap Back",
        value = true,
        description = "Return to the previously held item after eating"
    )
    val refill by boolean(
        name = "Refill",
        value = true,
        description = "Moves a new soup from the inventory into the used hotbar slot"
    )

    private enum class Stage { IDLE, SWAPPED, EATING }

    private var stage = Stage.IDLE
    private val stageTimer = TimerUtil()
    private var originalSlot = -1
    private var soupSlot = -1
    private var eatDuration = 0L

    override fun onDisable() = resetStage()

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying) return@safeRun

            when (stage) {
                Stage.IDLE -> handleIdle()
                Stage.SWAPPED -> handleSwapped()
                Stage.EATING -> handleEating()
            }
        }
    }

    private fun handleIdle() {
        safeRun {
            if (currentScreen != null) return@safeRun
            if (player.isUsingItem()) return@safeRun
            if (player.health + player.absorptionAmount > health) return@safeRun

            var slot = findSoupSlot(inventoryOnly = false)
            if (slot == -1) return@safeRun

            if (slot > 8) {
                val emptySlot = findEmptyHotbarSlot()
                if (emptySlot == -1) return@safeRun
                InventoryUtil.swapSlots(slot, emptySlot)
                slot = emptySlot
            }

            originalSlot = player.inventory.selectedSlot
            soupSlot = slot
            InventoryUtil.swapToSlot(slot)

            stage = Stage.SWAPPED
            stageTimer.reset()
        }
    }

    private fun handleSwapped() {
        safeRun {
            if (!stageTimer.hasElapsed(delay.toLong())) return@safeRun
            if (player.inventory.selectedSlot != soupSlot || !isSoup(player.inventory.nonEquipmentItems[soupSlot])) {
                abort()
                return@safeRun
            }
            eatSoup()
        }
    }

    private fun eatSoup() {
        safeRun {
            // the server finishes the eat on its own; the soup has to stay
            // selected for the whole duration or the use gets cancelled
            val stack = player.inventory.nonEquipmentItems[soupSlot]
            val ticks = stack.get(DataComponents.CONSUMABLE)?.consumeTicks() ?: DEFAULT_EAT_TICKS
            val latency = mc.connection?.getPlayerInfo(player.uuid)?.latency ?: 0
            eatDuration = ticks * 50L + latency + EAT_MARGIN

            val rot = RotationManager.getServerRotation()
            sendPacket(ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0, rot.yaw, rot.pitch))
            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)

            stage = Stage.EATING
            stageTimer.reset()
        }
    }

    private fun handleEating() {
        safeRun {
            if (!stageTimer.hasElapsed(eatDuration)) return@safeRun

            if (swapBack && originalSlot in 0..8) {
                InventoryUtil.swapToSlot(originalSlot)
            }
            if (refill) {
                refillSoup()
            }
            resetStage()
        }
    }

    private fun refillSoup() {
        safeRun {
            if (soupSlot !in 0..8) return@safeRun

            val invSlot = findSoupSlot(inventoryOnly = true)
            if (invSlot != -1) {
                InventoryUtil.swapSlots(invSlot, soupSlot)
            }
        }
    }

    private fun abort() {
        safeRun {
            if (swapBack && originalSlot in 0..8 && stage != Stage.IDLE) {
                InventoryUtil.swapToSlot(originalSlot)
            }
        }
        resetStage()
    }

    private fun resetStage() {
        stage = Stage.IDLE
        originalSlot = -1
        soupSlot = -1
        eatDuration = 0L
    }

    private fun findSoupSlot(inventoryOnly: Boolean): Int {
        return safeRun {
            val items = player.inventory.nonEquipmentItems
            val range = if (inventoryOnly) 9 until 36 else 0 until 36
            for (i in range) {
                if (isSoup(items[i])) return@safeRun i
            }
            -1
        } ?: -1
    }

    private fun findEmptyHotbarSlot(): Int {
        return safeRun {
            val items = player.inventory.nonEquipmentItems
            for (i in 0 until 9) {
                if (items[i].isEmpty) return@safeRun i
            }
            -1
        } ?: -1
    }

    private fun isSoup(stack: ItemStack): Boolean {
        val item = stack.item
        for ((label, soup) in SOUPS) {
            if (soup == item && soups.contains(label)) return true
        }
        return false
    }
}
