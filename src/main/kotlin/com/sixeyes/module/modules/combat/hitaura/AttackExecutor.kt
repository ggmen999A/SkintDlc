package com.sixeyes.module.modules.combat.hitaura

import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.sendPacket
import com.sixeyes.client.util.combat.AuraTelemetry
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.module.modules.combat.AutoShieldModule
import com.sixeyes.module.modules.combat.HitAuraModule.ClickMode
import com.sixeyes.module.modules.combat.HitAuraModule.SprintResetMode
import com.sixeyes.module.modules.combat.NeuroAIModule
import com.sixeyes.module.modules.combat.ShieldBreakerModule
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.LivingEntity

class AttackExecutor(
    private val clickerProcessor: ClickerProcessor,
    private val criticalProcessor: CriticalProcessor,
    private val sprintResetProcessor: SprintResetProcessor,
    private val rotationProcessor: AuraRotationProcessor,
    private val telemetry: AuraTelemetry? = null
) {
    fun shouldPrepareAttack(
        target: LivingEntity,
        attackRange: Double,
        clickMode: ClickMode,
        cps: Double,
        randomizeCps: Boolean,
        cpsSpread: Double,
        onlyCrits: Boolean,
        smartCrits: Boolean
    ): Boolean {
        if (!inGame) return false
        if (RotationUtil.getDistanceToBox(target) > attackRange) return false
        if (!clickerProcessor.isReadyToClick(clickMode, cps, randomizeCps, cpsSpread)) return false
        if (!criticalProcessor.isReadyForAttack(onlyCrits, smartCrits)) return false
        return true
    }

    fun tryAttack(
        target: LivingEntity,
        attackRange: Double,
        clickMode: ClickMode,
        cps: Double,
        randomizeCps: Boolean,
        cpsSpread: Double,
        onlyCrits: Boolean,
        smartCrits: Boolean,
        sprintResetMode: SprintResetMode,
        rayTrace: Boolean,
        throughWalls: Boolean,
        checkAimAngle: Boolean
    ): Boolean {
        if (!shouldPrepareAttack(target, attackRange, clickMode, cps, randomizeCps, cpsSpread, onlyCrits, smartCrits)) {
            return false
        }

        val localPlayer = mc.player ?: return false
        val currentGameMode = mc.gameMode ?: return false

        if (rayTrace) {
            if (!HittabilityCheck.isHittable(target, attackRange, throughWalls)) {
                return false
            }
        } else if (checkAimAngle && !rotationProcessor.isAimedAtTarget(target, 28.0f)) {
            return false
        }

        return executeSwing(target, clickMode, cps, randomizeCps, cpsSpread, onlyCrits, smartCrits, sprintResetMode)
    }

    /**
     * Performs the actual swing without any gate: callers that own their own
     * gating (e.g. the legit aura) use this after they decided to hit.
     */
    fun executeSwing(
        target: LivingEntity,
        clickMode: ClickMode,
        cps: Double,
        randomizeCps: Boolean,
        cpsSpread: Double,
        onlyCrits: Boolean,
        smartCrits: Boolean,
        sprintResetMode: SprintResetMode
    ): Boolean {
        if (!inGame) return false
        val localPlayer = mc.player ?: return false
        val currentGameMode = mc.gameMode ?: return false

        val isCritAttack = onlyCrits && criticalProcessor.isFallingForCrit()
        sprintResetProcessor.preAttack(sprintResetMode, forceStopSprint = isCritAttack)

        // AutoAxe / ShieldBreaker: switch to axe for 1 tick if target is blocking with shield
        if (ShieldBreakerModule.isEnabled()) {
            ShieldBreakerModule.onPreAttack(target)
        }

        val itemStack = localPlayer.getItemInHand(InteractionHand.MAIN_HAND)
        val swingAnimation = itemStack.attackAnimation

        if (clickMode == ClickMode.MODE_1_8) {
            localPlayer.swing(InteractionHand.MAIN_HAND, swingAnimation, false)
            sendPacket(ServerboundPunchPacket.INSTANCE)
            currentGameMode.attack(localPlayer, target)
        } else {
            currentGameMode.attack(localPlayer, target)
            localPlayer.swing(InteractionHand.MAIN_HAND, swingAnimation, false)
            sendPacket(ServerboundPunchPacket.INSTANCE)
        }

        if (ShieldBreakerModule.isEnabled()) {
            ShieldBreakerModule.onPostAttack(target)
        }

        if (NeuroAIModule.isEnabled()) {
            NeuroAIModule.onAttack(target)
        }

        sprintResetProcessor.postAttack(sprintResetMode)
        clickerProcessor.onAttackExecuted(clickMode, cps, randomizeCps, cpsSpread)

        // Baseline benchmark counters; the hit itself is confirmed a few ticks
        // later by observing the target's hurtTime (see AuraTelemetry).
        telemetry?.recordSwing(System.currentTimeMillis(), target.id, target.hurtTime)

        return true
    }
}
