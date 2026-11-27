package com.sixeyes.module

import com.sixeyes.module.modules.combat.HitAuraModule.ClickMode
import com.sixeyes.module.modules.combat.legit.LegitAimPoint
import com.sixeyes.module.modules.combat.legit.LegitAuraConfigs
import com.sixeyes.module.modules.combat.legit.LegitAuraSettings
import com.sixeyes.module.modules.combat.legit.LegitClickMode
import com.sixeyes.module.modules.combat.legit.LegitPriority
import com.sixeyes.module.modules.combat.legit.toHitAuraClickMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LegitAuraConfigsTest {

    @Test
    fun millisecondsBecomeServerTicks() {
        assertEquals(3, LegitAuraConfigs.msToTicks(160.0))
        assertEquals(2, LegitAuraConfigs.msToTicks(120.0))
        assertEquals(0, LegitAuraConfigs.msToTicks(20.0))
        assertEquals(0, LegitAuraConfigs.msToTicks(-50.0))
        assertEquals(8, LegitAuraConfigs.msToTicks(400.0))
    }

    @Test
    fun percentBecomesFractionAndIsClamped() {
        assertEquals(0.22, LegitAuraConfigs.percentToFraction(22.0), 1e-9)
        assertEquals(0.0, LegitAuraConfigs.percentToFraction(-5.0), 1e-9)
        assertEquals(1.0, LegitAuraConfigs.percentToFraction(250.0), 1e-9)
        assertEquals(0.95, LegitAuraConfigs.percentToFraction(140.0, max = 0.95), 1e-9)
    }

    @Test
    fun defaultSettingsProduceThePlanNumbers() {
        val target = LegitAuraConfigs.targetConfig(LegitAuraSettings())

        assertEquals(90.0f, target.fovDeg)
        assertEquals(3, target.acquireTicks)
        assertEquals(2, target.reactionTicks)
        assertEquals(8, target.commitTicks)
        assertEquals(0.22f, target.switchMargin)
        assertEquals(6, target.switchDelayTicks)
        assertEquals(4.2, target.maxDistance, 1e-9)
        assertEquals(LegitPriority.DISTANCE, target.priority)
    }

    @Test
    fun targetAcquisitionStaysInsideThePlanWindow() {
        // 100-220 ms acquisition and reaction (plan section 3).
        for (ms in 100..220 step 10) {
            val ticks = LegitAuraConfigs.msToTicks(ms.toDouble())
            assertTrue(ticks in 2..4, "$ms ms became $ticks ticks")
        }
    }

    @Test
    fun reachVarianceAndMissChanceBecomeFractions() {
        val click = LegitAuraConfigs.clickConfig(
            LegitAuraSettings(reachVariancePercent = 15.0, missChancePercent = 3.0)
        )
        assertEquals(0.85f, click.reachVarianceMin, 1e-6f)
        assertEquals(0.03f, click.missChance, 1e-6f)
    }

    @Test
    fun reachVarianceIsClampedSoThePolicyNeverSeesAnInvalidValue() {
        val tooBig = LegitAuraConfigs.clickConfig(LegitAuraSettings(reachVariancePercent = 500.0))
        assertEquals(0.0f, tooBig.reachVarianceMin, 1e-6f)

        val negative = LegitAuraConfigs.clickConfig(LegitAuraSettings(reachVariancePercent = -50.0))
        assertEquals(1.0f, negative.reachVarianceMin, 1e-6f)
    }

    @Test
    fun aimConfigKeepsTrackBelowReplan() {
        val aim = LegitAuraConfigs.aimConfig(
            LegitAuraSettings(trackThresholdDeg = 3.0, retargetSubmitDeg = 12.0)
        )
        assertEquals(3.0f, aim.trackThresholdDeg)
        assertEquals(12.0f, aim.retargetSubmitDeg)
        assertTrue(aim.retargetSubmitDeg > aim.trackThresholdDeg, "replan must be looser than tracking")
    }

    @Test
    fun replanThresholdNeverDropsBelowTracking() {
        val aim = LegitAuraConfigs.aimConfig(
            LegitAuraSettings(trackThresholdDeg = 8.0, retargetSubmitDeg = 4.0)
        )
        assertEquals(8.0f, aim.retargetSubmitDeg)
    }

    @Test
    fun attackReachRespectsTheServerLimit() {
        assertEquals(3.0, LegitAuraConfigs.attackReach(LegitAuraSettings(attackRange = 4.5)), 1e-9)
        assertEquals(2.4, LegitAuraConfigs.attackReach(LegitAuraSettings(attackRange = 2.4)), 1e-9)
        assertEquals(1.0, LegitAuraConfigs.attackReach(LegitAuraSettings(attackRange = 0.2)), 1e-9)
    }

    @Test
    fun collectionFovAddsHysteresisAndCapsAt180() {
        assertEquals(102.0f, LegitAuraConfigs.collectionFov(LegitAuraSettings(fovDeg = 90.0f)))
        assertEquals(180.0f, LegitAuraConfigs.collectionFov(LegitAuraSettings(fovDeg = 180.0f)))
    }

    @Test
    fun clickModeMapsOntoTheSharedAttackPipeline() {
        assertEquals(ClickMode.MODE_1_9, LegitClickMode.MODE_1_9.toHitAuraClickMode())
        assertEquals(ClickMode.MODE_1_8, LegitClickMode.MODE_1_8.toHitAuraClickMode())
    }

    @Test
    fun critGateIsWaivedOnTheSwitchTick() {
        // Waiting for a crit on the tick the target changes reads as a robot (§6).
        assertEquals(true, LegitAuraConfigs.critGateOpen(targetChanged = true, critReady = false))
        assertEquals(true, LegitAuraConfigs.critGateOpen(targetChanged = true, critReady = true))
        assertEquals(true, LegitAuraConfigs.critGateOpen(targetChanged = false, critReady = true))
        assertEquals(false, LegitAuraConfigs.critGateOpen(targetChanged = false, critReady = false))
    }

    @Test
    fun aimPointSurvivesTheTransformation() {
        val aim = LegitAuraConfigs.aimConfig(LegitAuraSettings(aimPoint = LegitAimPoint.HEAD))
        assertEquals(LegitAimPoint.HEAD, aim.point)
    }
}
