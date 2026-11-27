package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.world.entity.ai.attributes.Attributes
import sweetie.evaware.flora.api.Commando

object ReachModule : Module(
    name = "Reach",
    category = COMBAT,
    description = "Extends block and entity interaction range",
    subCategory = SubCategory.LEGIT
) {
    val blockReach by number(
        name = "Block Reach",
        value = 5.0,
        min = 3.0,
        max = 8.0,
        step = 0.1,
        precision = 1,
        description = "Block interaction range"
    )

    val entityReach by number(
        name = "Entity Reach",
        value = 4.5,
        min = 3.0,
        max = 8.0,
        step = 0.1,
        precision = 1,
        description = "Entity interaction range"
    )

    private var originalBlockReach: Double? = null
    private var originalEntityReach: Double? = null

    private fun captureDefaults() {
        safeRun {
            if (originalBlockReach == null) {
                originalBlockReach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE)?.baseValue
            }
            if (originalEntityReach == null) {
                originalEntityReach = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE)?.baseValue
            }
        }
    }

    private fun applyReach() {
        safeRun {
            captureDefaults()
            player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE)?.baseValue = blockReach
            player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE)?.baseValue = entityReach
        }
    }

    private fun restoreDefaults() {
        safeRun {
            originalBlockReach?.let {
                player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE)?.baseValue = it
            }
            originalEntityReach?.let {
                player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE)?.baseValue = it
            }
        }
        originalBlockReach = null
        originalEntityReach = null
    }

    override fun onEnable() {
        applyReach()
    }

    override fun onDisable() {
        restoreDefaults()
    }

    override fun reset() {
        restoreDefaults()
    }

    override fun onWorldChange() {
        originalBlockReach = null
        originalEntityReach = null
        if (isEnabled()) {
            applyReach()
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return
        applyReach()
    }
}
