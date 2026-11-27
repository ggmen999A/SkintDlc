package com.sixeyes.module.modules.combat.hitaura.rotation.impl

import com.sixeyes.client.ai.NeuroRuntime
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.module.modules.combat.hitaura.rotation.RotationStrategy
import net.minecraft.world.entity.LivingEntity

/**
 * Neuro v2 rotation strategy powered by PyTorch GRU network.
 */
class NeuroRotation : RotationStrategy("Neuro", keepTicks = 1) {

    override fun reset() {
        NeuroRuntime.getInstance().reset()
    }

    override fun calculate(
        current: Rotation,
        ideal: Rotation,
        deltaYaw: Float,
        deltaPitch: Float,
        totalAngle: Float,
        target: LivingEntity,
        speed: Float,
        tickCounter: Int
    ): Rotation {
        return NeuroRuntime.getInstance().process(target, current, ideal)
    }
}
