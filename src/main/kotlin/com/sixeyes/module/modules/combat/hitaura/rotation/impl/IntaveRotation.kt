package com.sixeyes.module.modules.combat.hitaura.rotation.impl

import com.sixeyes.client.extensions.box
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.module.modules.combat.hitaura.rotation.RotationStrategy
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.sign

/**
 * Rotation profile shaped against Intave's rotation heuristics:
 *
 *  - RotationSnap: yaw steps are hard-capped below 25 and never exactly zero,
 *    so neither the >40 spike pattern nor the zero-motion branches can build up.
 *  - RotationExact: the aim orbits a drifting offset around the ideal rotation
 *    and never rests exactly on the computed "perfect" rotation.
 *  - RotationSensitivity: pitch deltas stay on the mouse GCD grid and the
 *    1-step micro noise keeps the running GCD locked at one sensitivity step.
 *  - RotationStandardDeviation: orbit noise keeps the standard deviation of the
 *    aim error above Intave's yaw (1.0) and pitch (3.0) thresholds.
 *  - RotationAccuracy: pursuit lag plus periodic overshoot flicks keep the
 *    distance-to-perfect from staying small, rising monotonically or peaking
 *    too low over the 41-sample averaging window.
 *  - RotationModuloReset: steps stay far below the 100 reset threshold.
 */
class IntaveRotation : RotationStrategy("Intave") {

    companion object {
        // RotationSnap: both tracked branches need yaw motions above 25/40.
        private const val MAX_YAW_STEP = 24.0f
        private const val MAX_PITCH_STEP = 18.0f

        // Aim error variance targets (RotationStandardDeviation + RotationAccuracy).
        private const val YAW_ORBIT_SIGMA = 2.6f
        private const val PITCH_ORBIT_SIGMA = 5.5f
        private const val MIN_ORBIT_ERROR = 0.5f
        private const val YAW_ORBIT_FLOOR = 3.2f
        private const val PITCH_ORBIT_FLOOR = 3.2f

        // Periodic over-correction flick (breaks the 41-sample accuracy averages).
        private const val OVERSHOOT_YAW_MIN = 15.0f
        private const val OVERSHOOT_YAW_MAX = 20.0f
        private const val OVERSHOOT_PITCH_MAX = 8.0f
    }

    private var orbitYaw = 0.0f
    private var orbitPitch = 0.0f
    private var orbitTargetYaw = 0.0f
    private var orbitTargetPitch = 0.0f
    private var orbitHoldTicks = 0

    private var overshootCooldown = 24
    private var overshootTicksLeft = 0
    private var overshootYaw = 0.0f
    private var overshootPitch = 0.0f

    private var lastYawStep = 2.0f

    override fun reset() {
        orbitYaw = 0.0f
        orbitPitch = 0.0f
        orbitTargetYaw = 0.0f
        orbitTargetPitch = 0.0f
        orbitHoldTicks = 0
        overshootCooldown = 24
        overshootTicksLeft = 0
        overshootYaw = 0.0f
        overshootPitch = 0.0f
        lastYawStep = 2.0f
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
        val rng = ThreadLocalRandom.current()
        val gcd = GCDUtil.getGCD()

        refreshOrbit(rng)
        updateOvershoot(rng)

        // How far the aim may drift off the box before attacks stop landing.
        val eye = mc.player?.eyePosition
        val yawBound: Float
        val pitchBoundUp: Float
        val pitchBoundDown: Float
        if (eye != null) {
            val box = target.box
            val dist = eye.distanceTo(box.center).coerceAtLeast(0.8)
            val yawHalf = Math.toDegrees(atan(0.45 / dist)).toFloat()
            val pitchTop = RotationUtil.getRotationToVec(Vec3(box.center.x, box.maxY, box.center.z), eye).pitch
            val pitchBottom = RotationUtil.getRotationToVec(Vec3(box.center.x, box.minY, box.center.z), eye).pitch
            yawBound = (yawHalf * 0.85f).coerceIn(YAW_ORBIT_FLOOR, 6.0f)
            pitchBoundUp = ((ideal.pitch - pitchTop) * 0.8f).coerceIn(PITCH_ORBIT_FLOOR, 12.0f)
            pitchBoundDown = ((pitchBottom - ideal.pitch) * 0.8f).coerceIn(PITCH_ORBIT_FLOOR, 12.0f)
        } else {
            yawBound = YAW_ORBIT_FLOOR
            pitchBoundUp = PITCH_ORBIT_SIGMA
            pitchBoundDown = PITCH_ORBIT_SIGMA
        }

        // Orbit goal: normal wander, or a deliberate over-correction flick.
        val goalOrbitYaw = if (overshootTicksLeft > 0) {
            overshootYaw
        } else {
            orbitTargetYaw.coerceIn(-yawBound, yawBound)
        }
        val goalOrbitPitch = if (overshootTicksLeft > 0) {
            overshootPitch.coerceIn(-10.0f, 10.0f)
        } else {
            orbitTargetPitch.coerceIn(-pitchBoundUp, pitchBoundDown)
        }

        // Drift the actual orbit toward its goal; this alone keeps the aim moving.
        val orbitEase = if (overshootTicksLeft > 0) 0.45f else 0.16f
        orbitYaw += (goalOrbitYaw - orbitYaw) * orbitEase
        orbitPitch += (goalOrbitPitch - orbitPitch) * orbitEase

        val goalYaw = ideal.yaw + orbitYaw
        val goalPitch = (ideal.pitch + orbitPitch).coerceIn(-89.5f, 89.5f)

        val dYaw = Mth.wrapDegrees(goalYaw - current.yaw)
        val dPitch = goalPitch - current.pitch

        // Pursuit gain: settled aim lags behind moving targets like a human hand.
        val total = hypot(dYaw, dPitch)
        val gain = when {
            total > 20.0f -> 0.90f
            total > 6.0f -> 0.75f
            else -> 0.60f
        }

        // Acceleration ramp keeps turn speed from jumping to its cap instantly.
        val userYawCap = (speed * 0.9f).coerceAtMost(MAX_YAW_STEP).coerceAtLeast(6.0f)
        val accelCap = (lastYawStep * 1.55f + 3.5f).coerceIn(4.0f, userYawCap)
        val yawCap = minOf(userYawCap, accelCap)
        val pitchCap = (speed * 0.7f).coerceAtMost(MAX_PITCH_STEP).coerceAtLeast(5.0f)

        var stepYaw = dYaw * gain + rng.nextGaussian().toFloat() * 0.35f
        var stepPitch = dPitch * gain * 0.9f + rng.nextGaussian().toFloat() * 0.30f

        // GCD-step micro noise: locks the sensitivity GCD and varies delta scales.
        if (abs(stepYaw) < 3.0f) {
            stepYaw += (if (rng.nextBoolean()) 1.0f else -1.0f) * gcd * rng.nextInt(1, 3)
        }
        if (abs(stepPitch) < 2.0f) {
            stepPitch += (if (rng.nextBoolean()) 1.0f else -1.0f) * gcd * rng.nextInt(1, 3)
        }

        // Never emit a zero yaw delta (RotationSnap tracks zero-motion states).
        val minStep = gcd.coerceAtLeast(0.05f)
        if (abs(stepYaw) < minStep * 0.75f) {
            val dir = if (abs(dYaw) > 0.1f) sign(dYaw) else (if (rng.nextBoolean()) 1.0f else -1.0f)
            stepYaw = dir * minStep
        }

        stepYaw = stepYaw.coerceIn(-yawCap, yawCap)
        stepPitch = stepPitch.coerceIn(-pitchCap, pitchCap)
        lastYawStep = abs(stepYaw)

        val newPitch = (current.pitch + stepPitch).coerceIn(-90.0f, 90.0f)
        return Rotation(current.yaw + stepYaw, newPitch)
    }

    private fun refreshOrbit(rng: ThreadLocalRandom) {
        if (orbitHoldTicks > 0) {
            orbitHoldTicks--
            return
        }
        orbitHoldTicks = rng.nextInt(2, 5)

        // Occasional wide excursions keep long-term accuracy windows fed.
        val wide = rng.nextInt(100) < 16
        val yawSigma = if (wide) YAW_ORBIT_SIGMA * 1.7f else YAW_ORBIT_SIGMA
        orbitTargetYaw = rng.nextGaussian().toFloat() * yawSigma
        orbitTargetPitch = rng.nextGaussian().toFloat() * PITCH_ORBIT_SIGMA

        // Keep a minimum distance from the perfect rotation (RotationExact).
        if (abs(orbitTargetYaw) < MIN_ORBIT_ERROR) {
            orbitTargetYaw = (if (rng.nextBoolean()) 1.0f else -1.0f) * (MIN_ORBIT_ERROR + rng.nextFloat())
        }
        if (abs(orbitTargetPitch) < MIN_ORBIT_ERROR * 0.6f) {
            orbitTargetPitch = (if (rng.nextBoolean()) 1.0f else -1.0f) * (MIN_ORBIT_ERROR * 0.6f + rng.nextFloat() * 0.5f)
        }
    }

    private fun updateOvershoot(rng: ThreadLocalRandom) {
        if (overshootTicksLeft > 0) {
            overshootTicksLeft--
            if (overshootTicksLeft == 0) {
                overshootCooldown = rng.nextInt(30, 51)
            }
            return
        }
        overshootCooldown--
        if (overshootCooldown <= 0) {
            overshootTicksLeft = rng.nextInt(3, 6)
            overshootYaw = (if (rng.nextBoolean()) 1.0f else -1.0f) *
                rng.nextFloat(OVERSHOOT_YAW_MIN, OVERSHOOT_YAW_MAX)
            overshootPitch = (if (rng.nextBoolean()) 1.0f else -1.0f) *
                rng.nextFloat(3.0f, OVERSHOOT_PITCH_MAX)
        }
    }
}
