package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.movementForward
import com.sixeyes.client.extensions.movementSideways
import com.sixeyes.client.util.inventory.QuickItemUseExecutor
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.event.events.PlayerMoveEvent
import com.sixeyes.module.Module
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.MoverType
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

object StrafeModule : Module(
    name = "Strafe",
    category = MOVEMENT,
    description = "Full directional air and ground strafing with Matrix and MetaHVH modes",
    subCategory = SubCategory.RAGE
) {
    enum class StrafeMode(val displayName: String) {
        DEFAULT("Default"),
        MATRIX("Matrix"),
        META_HVH("MetaHVH");

        override fun toString(): String = displayName
    }

    val mode by enum(
        name = "Mode",
        defaultValue = StrafeMode.DEFAULT,
        nameMapper = { it.displayName },
        description = "Strafe bypass mode"
    )

    val damageBoost by boolean(
        name = "Damage Boost",
        value = false,
        description = "Applies extra horizontal speed burst upon taking damage"
    )

    val boostSpeed by number(
        name = "Boost Speed",
        value = 0.7,
        min = 0.1,
        max = 5.0,
        step = 0.1,
        precision = 1,
        description = "Additional horizontal speed during damage boost",
        isVisible = { damageBoost }
    )

    private const val BASE_STRAFE_SPEED = 0.2873
    private const val MATRIX_BASE_SPEED = 0.25
    private const val MATRIX_JITTER_RANGE = 0.001
    private const val META_HVH_MULTIPLIER = 1.2
    private const val DAMAGE_BOOST_COOLDOWN_MS = 700L

    private val damageTimer = TimerUtil()
    var prevSpeed: Double = 0.0
        private set

    override fun onEnable() {
        resetState()
    }

    override fun onDisable() {
        resetState()
    }

    override fun reset() {
        resetState()
    }

    private fun resetState() {
        prevSpeed = 0.0
        damageTimer.setTime(DAMAGE_BOOST_COOLDOWN_MS)
    }

    @Commando
    fun onMove(event: PlayerMoveEvent) {
        if (!isEnabled() || event.moverType != MoverType.SELF) return

        safeRun {
            if (!canStrafe(player, level)) {
                prevSpeed = 0.0
                return@safeRun
            }

            val forward = player.input.movementForward
            val sideways = player.input.movementSideways
            if (hypot(forward, sideways) <= 1.0e-4f) {
                prevSpeed = 0.0
                return@safeRun
            }

            val speedAmp = player.getEffect(MobEffects.SPEED)?.let { it.amplifier + 1 } ?: 0
            val slowAmp = player.getEffect(MobEffects.SLOWNESS)?.let { it.amplifier + 1 } ?: 0
            val canSprint = player.foodData.foodLevel > 6 || player.abilities.mayfly || player.isCreative

            val baseSpeed = computeBaseSpeed(
                speedLevel = speedAmp,
                slownessLevel = slowAmp,
                canSprint = canSprint
            )

            val shouldBoost = mode != StrafeMode.MATRIX &&
                damageBoost &&
                player.hurtTime > 0 &&
                damageTimer.hasElapsed(DAMAGE_BOOST_COOLDOWN_MS)

            if (shouldBoost) {
                damageTimer.reset()
            }

            val targetSpeed = computeTargetSpeed(
                mode = mode,
                baseSpeed = baseSpeed,
                applyDamageBoost = shouldBoost,
                boostAmount = boostSpeed,
                matrixJitter = ThreadLocalRandom.current().nextDouble(MATRIX_JITTER_RANGE)
            )

            val yaw = RotationManager.getMovementYaw(player.yRot)
            val strafeVec = computeStrafeVector(yaw, forward, sideways, targetSpeed)

            event.movement = Vec3(strafeVec.x, event.movement.y, strafeVec.z)
            player.deltaMovement = Vec3(strafeVec.x, player.deltaMovement.y, strafeVec.z)
            prevSpeed = targetSpeed
        }
    }

    private fun canStrafe(player: LocalPlayer, level: ClientLevel): Boolean {
        val screen = currentScreen
        if (screen != null && !InventoryMoveModule.canMoveInScreen(screen)) return false
        if (QuickItemUseExecutor.isAnyMovementPaused()) return false
        if (FlightModule.isEnabled() || SpeedModule.isEnabled()) return false

        if (player.isDeadOrDying ||
            player.isSpectator ||
            player.abilities.flying ||
            player.isFallFlying ||
            player.isPassenger ||
            player.isSleeping
        ) {
            return false
        }

        // Prevent sneaking speed flags (including forced crouch under blocks and Shift key presses)
        if (player.isShiftKeyDown ||
            player.isCrouching ||
            mc.options.keyShift.isDown ||
            player.input.keyPresses.shift()
        ) {
            return false
        }

        if (player.isInWater ||
            player.isInLava ||
            player.isUnderWater ||
            player.onClimbable() ||
            player.isInPowderSnow ||
            MoveUtil.isInWeb()
        ) {
            return false
        }

        if (isOnSlowdownBlock(player, level)) {
            return false
        }

        if (player.isUsingItem && !NoSlowModule.shouldCancelSlowdown()) {
            return false
        }

        return true
    }

    private fun isOnSlowdownBlock(player: LocalPlayer, level: ClientLevel): Boolean {
        if (level.getBlockState(player.blockPosition()).block.speedFactor < 1.0f) {
            return true
        }
        if (!player.onGround()) return false

        val belowPos = BlockPos.containing(player.x, player.boundingBox.minY - 0.5000001, player.z)
        if (level.getBlockState(belowPos).block.speedFactor < 1.0f) {
            return player.getAttributeValue(Attributes.MOVEMENT_EFFICIENCY) <= 0.0
        }
        return false
    }

    internal fun computeBaseSpeed(
        speedLevel: Int,
        slownessLevel: Int,
        canSprint: Boolean
    ): Double {
        var speed = BASE_STRAFE_SPEED
        if (!canSprint) {
            speed /= 1.3
        }
        if (speedLevel > 0) {
            speed *= 1.0 + 0.2 * speedLevel
        }
        if (slownessLevel > 0) {
            speed *= (1.0 - 0.15 * slownessLevel).coerceAtLeast(0.1)
        }
        return speed
    }

    internal fun computeTargetSpeed(
        mode: StrafeMode,
        baseSpeed: Double,
        applyDamageBoost: Boolean,
        boostAmount: Double,
        matrixJitter: Double = 0.0
    ): Double {
        return when (mode) {
            StrafeMode.MATRIX -> {
                val matrixSpeed = MATRIX_BASE_SPEED - matrixJitter.coerceIn(0.0, MATRIX_JITTER_RANGE)
                minOf(matrixSpeed, baseSpeed)
            }
            StrafeMode.DEFAULT -> {
                if (applyDamageBoost) baseSpeed + boostAmount else baseSpeed
            }
            StrafeMode.META_HVH -> {
                val boosted = if (applyDamageBoost) baseSpeed + boostAmount else baseSpeed
                boosted * META_HVH_MULTIPLIER
            }
        }
    }

    internal fun computeStrafeVector(
        yawDegrees: Float,
        forward: Float,
        sideways: Float,
        speed: Double
    ): Vec3 {
        val length = hypot(forward.toDouble(), sideways.toDouble())
        if (length <= 1.0e-4 || speed <= 0.0) return Vec3.ZERO

        val normForward = forward / length
        val normSideways = sideways / length
        val rad = Math.toRadians(yawDegrees.toDouble())
        val sinYaw = sin(rad)
        val cosYaw = cos(rad)

        val x = (normSideways * cosYaw - normForward * sinYaw) * speed
        val z = (normSideways * sinYaw + normForward * cosYaw) * speed
        return Vec3(x, 0.0, z)
    }
}
