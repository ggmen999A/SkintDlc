package com.sixeyes.module.modules.combat.hitaura

import com.sixeyes.client.util.rotation.RayTraceUtil
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import net.minecraft.world.entity.Entity

/**
 * The "the server actually saw the crosshair on the target" rule shared by the
 * aura modules: the rotation of the current tick *and* the rotation of the
 * previous packet must both cross the hitbox, so a hit can never be registered
 * from an angle the server did not receive.
 */
object HittabilityCheck {

    /** Single-rotation ray/AABB test along [rotation]. */
    fun hitsBox(target: Entity, rotation: Rotation, range: Double, throughWalls: Boolean): Boolean =
        RayTraceUtil.isLookingAtEntity(
            target = target,
            rotation = rotation,
            range = range,
            throughWalls = throughWalls
        )

    /** Current and previous server rotation both on the hitbox. */
    fun isHittable(target: Entity, range: Double, throughWalls: Boolean): Boolean =
        hitsBox(target, RotationManager.getServerRotation(), range, throughWalls) &&
            hitsBox(target, RotationManager.getPreviousServerRotation(), range, throughWalls)
}
