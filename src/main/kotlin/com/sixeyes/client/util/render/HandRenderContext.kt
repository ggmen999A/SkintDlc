package com.sixeyes.client.util.render

import com.sixeyes.client.extensions.mc
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack

object HandRenderContext {
    var currentHand: InteractionHand = InteractionHand.MAIN_HAND
    var currentItem: ItemStack = ItemStack.EMPTY
    var isArm: Boolean = false
    var isItem: Boolean = false

    // Combat kinetics
    var critProgress: Float = 1.0f
        private set
    var comboHeat: Float = 0.0f
        private set
    private var lastAttackTimeMs: Long = 0L
    private var lastUpdateNs: Long = System.nanoTime()

    fun reset() {
        currentHand = InteractionHand.MAIN_HAND
        currentItem = ItemStack.EMPTY
        isArm = false
        isItem = false
    }

    fun onAttack(isCrit: Boolean) {
        val now = System.currentTimeMillis()
        if (now - lastAttackTimeMs < 1500) {
            comboHeat = (comboHeat + 0.28f).coerceAtMost(1.0f)
        } else {
            comboHeat = 0.35f
        }
        lastAttackTimeMs = now

        if (isCrit) {
            critProgress = 0.0f
        }
    }

    fun updateKinetics() {
        val nowNs = System.nanoTime()
        val dt = ((nowNs - lastUpdateNs) * 1e-9).toFloat().coerceIn(0f, 0.1f)
        lastUpdateNs = nowNs

        // Animate crit shockwave (duration ~320ms)
        if (critProgress < 1.0f) {
            critProgress = (critProgress + dt * 3.1f).coerceAtMost(1.0f)
        }

        // Decay combo overheat after 1.2s of inactivity
        val idleMs = System.currentTimeMillis() - lastAttackTimeMs
        if (idleMs > 1200) {
            comboHeat = (comboHeat - dt * 0.45f).coerceAtLeast(0.0f)
        }
    }

    fun isShieldBlocking(): Boolean {
        val player = mc.player ?: return false
        if (!player.isUsingItem) return false
        val useItem = player.useItem
        val name = useItem.item.toString().lowercase()
        return name.contains("shield")
    }

    fun isBlacklisted(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        val id = stack.item.toString().lowercase()
        return id.contains("map") ||
               id.contains("compass") ||
               id.contains("clock") ||
               id.contains("spyglass") ||
               id.contains("banner")
    }
}
