package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

object PlacementOptimizerModule : Module(
    name = "PlacementOptimizer",
    category = COMBAT,
    description = "Optimizes right-click placement delays for crystals, blocks, and xp bottles with anchor safety",
    subCategory = SubCategory.ATTACK
) {
    val crystalDelay by number(
        name = "Crystal Delay",
        value = 0.0,
        min = 0.0,
        max = 4.0,
        step = 1.0,
        precision = 0,
        unit = "ticks",
        description = "Right-click delay when holding End Crystals (0 = instant spam)"
    )

    val blockDelay by number(
        name = "Block Delay",
        value = 3.0,
        min = 0.0,
        max = 5.0,
        step = 1.0,
        precision = 0,
        unit = "ticks",
        description = "Right-click delay when holding blocks (vanilla is 4)"
    )

    val xpDelay by number(
        name = "XP Delay",
        value = 0.0,
        min = 0.0,
        max = 4.0,
        step = 1.0,
        precision = 0,
        unit = "ticks",
        description = "Right-click delay when holding Experience Bottles"
    )

    val excludeAnchors by boolean(
        name = "Safe Anchors",
        value = true,
        description = "Preserve vanilla delay for Respawn Anchors and Glowstone to prevent accidental self-detonation"
    )

    fun onClientTick() {
        if (!isEnabled() || !inGame) return
        val player = mc.player ?: return
        val mainHand = player.mainHandItem.item
        val offHand = player.offhandItem.item

        if (excludeAnchors && (isAnchorOrGlowstone(mainHand) || isAnchorOrGlowstone(offHand))) {
            return
        }

        val targetDelay = when {
            mainHand == Items.END_CRYSTAL || offHand == Items.END_CRYSTAL -> crystalDelay.toInt()
            mainHand == Items.EXPERIENCE_BOTTLE || offHand == Items.EXPERIENCE_BOTTLE -> xpDelay.toInt()
            mainHand is BlockItem || offHand is BlockItem -> blockDelay.toInt()
            else -> -1
        }

        if (targetDelay >= 0) {
            if (targetDelay == 0) {
                mc.rightClickDelay = 0
            } else if (mc.rightClickDelay > targetDelay) {
                mc.rightClickDelay = targetDelay - 1
            }
        }
    }

    private fun isAnchorOrGlowstone(item: Item): Boolean {
        return item == Items.RESPAWN_ANCHOR || item == Items.GLOWSTONE
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            onClientTick()
        }
    }
}
