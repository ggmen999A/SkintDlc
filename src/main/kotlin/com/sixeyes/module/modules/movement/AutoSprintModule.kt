package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import com.sixeyes.client.util.inventory.QuickItemUseExecutor
import com.sixeyes.module.modules.combat.AutoShieldModule
import com.sixeyes.module.modules.combat.HitAuraModule
import com.sixeyes.module.modules.combat.legit.LegitAuraModule
import com.sixeyes.module.modules.player.ScaffoldModule
import com.sixeyes.module.modules.movement.NoSlowModule
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

object AutoSprintModule : Module(
    name = "AutoSprint",
    category = MOVEMENT,
    description = "",
    subCategory = SubCategory.BASIC
) {
    fun shouldSprint(): Boolean {
        if (!isEnabled() || !inGame) return false
        if (HitAuraModule.shouldPreventSprint()) return false
        if (LegitAuraModule.shouldPreventSprint()) return false
        if (InventoryMoveModule.shouldPreventSprint()) return false
        if (ScaffoldModule.shouldPreventSprint()) return false
        if (AutoShieldModule.shouldPreventSprint()) return false
        if (QuickItemUseExecutor.isAnyMovementPaused()) return false
        if (NoSlowModule.shouldPreventSprint()) return false
        val p = mc.player
        if (p != null && p.isUsingItem && p.useItem.`is`(Items.SHIELD)) return false
        val screen = currentScreen
        if (screen != null && !InventoryMoveModule.canMoveInScreen(screen)) return false
        return true
    }

    override fun onDisable() {
        if (inGame) {
            mc.options.keySprint.isDown = MoveUtil.isKeyPressed(mc.options.keySprint)
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (HitAuraModule.shouldPreventSprint() || LegitAuraModule.shouldPreventSprint() ||
                InventoryMoveModule.shouldPreventSprint() ||
                ScaffoldModule.shouldPreventSprint() || AutoShieldModule.shouldPreventSprint() ||
                QuickItemUseExecutor.isAnyMovementPaused() ||
                NoSlowModule.shouldPreventSprint() ||
                (player.isUsingItem && player.useItem.`is`(Items.SHIELD))) {
                player.isSprinting = false
                mc.options.keySprint.isDown = false
                return@safeRun
            }

            if (shouldSprint()) {
                mc.options.keySprint.isDown = true
            } else {
                mc.options.keySprint.isDown = MoveUtil.isKeyPressed(mc.options.keySprint)
            }
        }
    }
}
