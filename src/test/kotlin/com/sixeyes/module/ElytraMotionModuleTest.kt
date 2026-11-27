package com.sixeyes.module

import com.sixeyes.event.events.PlayerMoveEvent
import com.sixeyes.module.modules.movement.ElytraMotionModule
import net.minecraft.world.entity.MoverType
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ElytraMotionModuleTest {

    @Test
    fun `shouldFreeze requires aura enabled, fall flying, target, and distance strictly less than threshold`() {
        val playerPos = Vec3(0.0, 100.0, 0.0)
        val closeTarget = Vec3(2.0, 100.0, 0.0)
        val exactEdgeTarget = Vec3(3.0, 100.0, 0.0)
        val farTarget = Vec3(3.1, 100.0, 0.0)

        assertTrue(
            ElytraMotionModule.shouldFreeze(
                playerPos = playerPos,
                targetPos = closeTarget,
                isFallFlying = true,
                auraEnabled = true,
                distance = 3.0
            )
        )

        assertFalse(
            ElytraMotionModule.shouldFreeze(
                playerPos = playerPos,
                targetPos = exactEdgeTarget,
                isFallFlying = true,
                auraEnabled = true,
                distance = 3.0
            )
        )

        assertFalse(
            ElytraMotionModule.shouldFreeze(
                playerPos = playerPos,
                targetPos = farTarget,
                isFallFlying = true,
                auraEnabled = true,
                distance = 3.0
            )
        )

        assertFalse(
            ElytraMotionModule.shouldFreeze(
                playerPos = playerPos,
                targetPos = closeTarget,
                isFallFlying = false,
                auraEnabled = true,
                distance = 3.0
            )
        )

        assertFalse(
            ElytraMotionModule.shouldFreeze(
                playerPos = playerPos,
                targetPos = closeTarget,
                isFallFlying = true,
                auraEnabled = false,
                distance = 3.0
            )
        )

        assertFalse(
            ElytraMotionModule.shouldFreeze(
                playerPos = playerPos,
                targetPos = null,
                isFallFlying = true,
                auraEnabled = true,
                distance = 3.0
            )
        )
    }

    @Test
    fun `onMove does not cancel or zero movement when not frozen or disabled`() {
        val initialMovement = Vec3(0.5, -0.1, 0.5)
        val event = PlayerMoveEvent(MoverType.SELF, initialMovement)

        ElytraMotionModule.onMove(event)

        assertFalse(event.cancel)
        assertEquals(initialMovement, event.movement)
    }
}
