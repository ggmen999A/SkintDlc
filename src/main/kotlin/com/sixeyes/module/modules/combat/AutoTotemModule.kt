package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.world.entity.boss.enderdragon.EndCrystal
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

object AutoTotemModule : Module(
    name = "AutoTotem",
    category = COMBAT,
    description = "Smart totem equip with SwapBack (Sphere/GApple/Shield) and crystal predict",
    subCategory = SubCategory.PROTECT
) {
    val health by number(
        name = "Health",
        value = 10.0,
        min = 0.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "hp",
        description = "Equip a totem when your health drops below this"
    )

    val fallDistance by number(
        name = "Fall Distance",
        value = 3.0,
        min = 0.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "blocks",
        description = "Equip a totem while falling further than this"
    )

    val delay by number(
        name = "Delay",
        value = 50.0,
        min = 0.0,
        max = 1000.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Cooldown between totem swaps"
    )

    val emptyOffhand by boolean(
        name = "Empty Offhand",
        value = true,
        description = "Equip a totem whenever your offhand is empty"
    )

    val saveEnchanted by boolean(
        name = "Save Enchanted",
        value = true,
        description = "Use non-enchanted totems first and keep enchanted ones"
    )

    val crystalPredict by boolean(
        name = "Crystal Predict",
        value = true,
        description = "Equip totem immediately if an active End Crystal is near"
    )

    val predictDistance by number(
        name = "Predict Distance",
        value = 5.5,
        min = 2.0,
        max = 10.0,
        step = 0.5,
        precision = 1,
        unit = "blocks",
        description = "Distance to detect dangerous End Crystals",
        isVisible = { crystalPredict }
    )

    val swapBack by boolean(
        name = "SwapBack",
        value = true,
        description = "Restore previous offhand item (Sphere/GApple/Shield) when safe"
    )

    val swapBackMode by mode(
        name = "Restore Item",
        value = "Smart",
        modes = listOf("Smart", "Sphere", "GApple", "Shield"),
        description = "What item to return to offhand when health is restored",
        isVisible = { swapBack }
    )

    val swapBackHealth by number(
        name = "Restore Health",
        value = 15.0,
        min = 10.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "hp",
        description = "Health threshold to return offhand item",
        isVisible = { swapBack }
    )

    private val swapTimer = TimerUtil()

    override fun onEnable() {
        super.onEnable()
        swapTimer.reset()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (currentScreen != null) return@safeRun
            if (player.isDeadOrDying) return@safeRun
            if (!swapTimer.hasElapsed(delay.toLong())) return@safeRun

            val offhand = player.offhandItem
            val totalHealth = player.health + player.absorptionAmount

            // 1. Check danger conditions (low health, falling, crystal predict)
            val isLowHealth = totalHealth <= health
            val isFalling = player.fallDistance >= fallDistance
            val isOffhandEmpty = emptyOffhand && offhand.isEmpty
            val isCrystalNear = if (crystalPredict) {
                val box = player.boundingBox.inflate(predictDistance)
                val crystals = level.getEntitiesOfClass(EndCrystal::class.java, box)
                crystals.isNotEmpty()
            } else false

            val needTotem = isLowHealth || isFalling || isOffhandEmpty || isCrystalNear

            if (needTotem) {
                if (!offhand.`is`(Items.TOTEM_OF_UNDYING)) {
                    val totemSlot = InventoryUtil.findBestTotemSlot(saveEnchanted)
                    if (totemSlot != -1) {
                        InventoryUtil.swapToOffhand(totemSlot)
                        swapTimer.reset()
                    }
                }
                return@safeRun
            }

            // 2. SwapBack: restore Sphere / Shield / GApple if safe
            if (swapBack && offhand.`is`(Items.TOTEM_OF_UNDYING)) {
                val isSafeHealth = totalHealth >= swapBackHealth
                if (isSafeHealth && !isFalling && !isCrystalNear) {
                    val restoreSlot = InventoryUtil.findOffhandRestoreSlot(swapBackMode)
                    if (restoreSlot != -1) {
                        InventoryUtil.swapToOffhand(restoreSlot)
                        swapTimer.reset()
                    }
                }
            }
        }
    }
}
