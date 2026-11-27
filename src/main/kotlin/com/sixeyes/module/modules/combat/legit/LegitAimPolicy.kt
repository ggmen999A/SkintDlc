package com.sixeyes.module.modules.combat.legit

import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.client.util.rotation.SmoothNoise1D
import com.sixeyes.client.util.rotation.TurnConfig
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.random.Random

enum class LegitAimPoint(val displayName: String) {
    MULTIPOINT("Multipoint"),
    HEAD("Head"),
    CHEST("Chest");

    companion object {
        val names: List<String> = entries.map { it.displayName }

        fun fromName(name: String): LegitAimPoint =
            entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: MULTIPOINT
    }
}

/**
 * Tuning of the legit aim: where inside the hitbox the aura aims, how much the
 * personal offset drifts, and how the combat turn differs from scaffolding.
 */
data class LegitAimConfig(
    val point: LegitAimPoint = LegitAimPoint.MULTIPOINT,
    val boxInsetRatio: Double = 0.15,
    val headHeightFactor: Double = 0.85,
    val chestHeightFactor: Double = 0.55,
    val multipointHeightFactor: Double = 0.78,
    val verticalSpread: Double = 0.06,
    val personalOffsetDeg: Float = 0.3f,
    val personalDriftDeg: Float = 0.12f,
    val offsetWavelengthTicks: Float = 24.0f,
    val trackThresholdDeg: Float = 3.0f,
    /** A correction below this size is a short retarget; above it is a new move. */
    val retargetSubmitDeg: Float = 12.0f,
    val speedFactor: Float = 1.35f,
    val reactionMinTicks: Int = 1,
    val reactionMaxTicks: Int = 2,
    val settleTicks: Int = 3,
    val overshootChance: Float = 0.5f
) {
    init {
        require(boxInsetRatio in 0.0..0.45) { "boxInsetRatio must leave room inside the hitbox" }
        require(reactionMinTicks in 0..reactionMaxTicks)
        require(speedFactor > 0.0f)
    }
}

data class LegitAimSample(
    /** World-space point inside the hitbox the aura is looking at. */
    val aimPoint: Vec3,
    /** Rotation that looks exactly at [aimPoint], without any personal offset. */
    val idealRotation: Rotation,
    /** Ideal rotation plus the personal offset, reduced if needed to stay on the hitbox. */
    val rotation: Rotation,
    val yawOffset: Float,
    val pitchOffset: Float,
    /** True when the personal offset had to be reduced to keep the ray on the hitbox. */
    val offsetClamped: Boolean
)

/**
 * Aim policy of the legit aura.
 *
 * On every lock it samples a point inside the (inset) hitbox and a personal
 * angular offset; the offset then drifts slowly through 1D noise so two
 * consecutive targets never share the same relative aim. Every returned rotation
 * is geometrically guaranteed to still hit the hitbox — the retail ray trace in
 * the click policy remains the last line of defence.
 *
 * Pure Kotlin over [AABB]/[Vec3] math: no client state, deterministic per seed.
 */
class LegitAimPolicy(
    private val config: LegitAimConfig = LegitAimConfig(),
    private val seed: Long = 0L
) {
    var lockId: Int? = null
        private set

    val trackThresholdDeg: Float
        get() = config.trackThresholdDeg

    private var fractions = doubleArrayOf(0.5, 0.78, 0.5)
    private var baseYawOffset = 0.0f
    private var basePitchOffset = 0.0f
    private var lockTick = 0
    private var lockCounter = 0L

    private val yawNoise = SmoothNoise1D(seed + 101L, config.offsetWavelengthTicks)
    private val pitchNoise = SmoothNoise1D(seed + 733L, config.offsetWavelengthTicks)

    /** Samples a fresh aim point and a fresh personal offset for [targetId]. */
    fun onLock(targetId: Int, tick: Int = 0) {
        lockId = targetId
        lockTick = tick
        lockCounter++
        val rng = Random(seed * 31L + lockCounter * LOCK_SALT)

        val inset = config.boxInsetRatio
        val heightFactor = when (config.point) {
            LegitAimPoint.HEAD -> config.headHeightFactor
            LegitAimPoint.CHEST -> config.chestHeightFactor
            LegitAimPoint.MULTIPOINT -> config.multipointHeightFactor
        }

        fractions = doubleArrayOf(
            randRange(rng, inset, 1.0 - inset),
            (heightFactor + randRange(rng, -config.verticalSpread, config.verticalSpread))
                .coerceIn(inset, 1.0 - inset),
            randRange(rng, inset, 1.0 - inset)
        )
        baseYawOffset = randRange(rng, -config.personalOffsetDeg.toDouble(), config.personalOffsetDeg.toDouble()).toFloat()
        // Hands drift less vertically than horizontally.
        val pitchRange = config.personalOffsetDeg * 0.6f
        basePitchOffset = randRange(rng, -pitchRange.toDouble(), pitchRange.toDouble()).toFloat()
    }

    /**
     * Per-tick sample. Lazily locks onto [targetId] when the caller did not:
     * guards against a target switch that skipped [onLock].
     */
    fun sample(targetId: Int, box: AABB, eyePos: Vec3, tick: Int): LegitAimSample {
        if (lockId != targetId) onLock(targetId, tick)

        val aimPoint = Vec3(
            box.minX + (box.maxX - box.minX) * fractions[0],
            box.minY + (box.maxY - box.minY) * fractions[1],
            box.minZ + (box.maxZ - box.minZ) * fractions[2]
        )
        val ideal = RotationUtil.getRotationToVec(aimPoint, eyePos)

        val phase = (tick - lockTick).toFloat()
        val yawOffset = (baseYawOffset + yawNoise.sample(phase) * config.personalDriftDeg)
            .coerceIn(-config.personalOffsetDeg, config.personalOffsetDeg)
        val pitchOffset = (basePitchOffset + pitchNoise.sample(phase) * config.personalDriftDeg)
            .coerceIn(-config.personalOffsetDeg, config.personalOffsetDeg)

        var scale = 1.0f
        var clamped = false
        var applied = offsetRotation(ideal, yawOffset, pitchOffset)
        var attempts = 0
        while (!rotationHitsBox(eyePos, applied, box) && attempts < MAX_CLAMP_ATTEMPTS) {
            scale *= 0.5f
            applied = offsetRotation(ideal, yawOffset * scale, pitchOffset * scale)
            clamped = true
            attempts++
        }
        if (clamped && !rotationHitsBox(eyePos, applied, box)) {
            // Never leave the hitbox: fall back to the un-offset ideal rotation.
            scale = 0.0f
            applied = ideal
        }

        return LegitAimSample(
            aimPoint = aimPoint,
            idealRotation = ideal,
            rotation = applied,
            yawOffset = yawOffset * scale,
            pitchOffset = pitchOffset * scale,
            offsetClamped = clamped
        )
    }

    /** True when the target drifted far enough from the current path to replan. */
    fun shouldRetarget(currentPathTarget: Rotation, ideal: Rotation): Boolean =
        currentPathTarget.angleTo(ideal) > config.trackThresholdDeg

    /**
     * True when the current path must be replanned with the new reaction time
     * instead of being corrected in place: the drift is larger than
     * [thresholdDeg] (a genuinely new move, not a short correction).
     */
    fun shouldRetarget(currentPathTarget: Rotation, ideal: Rotation, thresholdDeg: Float): Boolean =
        currentPathTarget.angleTo(ideal) > thresholdDeg

    /** Combat turn: faster than scaffolding, with a short reaction window. */
    fun turnConfig(gcd: Float): TurnConfig = TurnConfig(
        gcd = gcd,
        speedFactor = config.speedFactor,
        reactionMinTicks = config.reactionMinTicks,
        reactionMaxTicks = config.reactionMaxTicks,
        overshootChance = config.overshootChance,
        settleTicks = config.settleTicks
    )

    /** Slab-method ray/AABB test along [rotation] from [eyePos]. */
    fun rotationHitsBox(eyePos: Vec3, rotation: Rotation, box: AABB): Boolean {
        val direction = rotation.toDirectionVec()
        val origins = doubleArrayOf(eyePos.x, eyePos.y, eyePos.z)
        val dirs = doubleArrayOf(direction.x, direction.y, direction.z)
        val mins = doubleArrayOf(box.minX, box.minY, box.minZ)
        val maxs = doubleArrayOf(box.maxX, box.maxY, box.maxZ)

        var tMin = 0.0
        var tMax = Double.MAX_VALUE
        for (axis in 0..2) {
            val dir = dirs[axis]
            if (abs(dir) < EPSILON) {
                if (origins[axis] < mins[axis] || origins[axis] > maxs[axis]) return false
                continue
            }
            var t1 = (mins[axis] - origins[axis]) / dir
            var t2 = (maxs[axis] - origins[axis]) / dir
            if (t1 > t2) {
                val swap = t1
                t1 = t2
                t2 = swap
            }
            tMin = maxOf(tMin, t1)
            tMax = minOf(tMax, t2)
            if (tMin > tMax) return false
        }
        return tMax >= 0.0
    }

    fun reset() {
        lockId = null
        lockCounter = 0L
        lockTick = 0
        fractions = doubleArrayOf(0.5, 0.78, 0.5)
        baseYawOffset = 0.0f
        basePitchOffset = 0.0f
    }

    private fun offsetRotation(ideal: Rotation, yawOffset: Float, pitchOffset: Float): Rotation =
        Rotation(
            ideal.yaw + yawOffset,
            (ideal.pitch + pitchOffset).coerceIn(-90.0f, 90.0f)
        )

    private fun randRange(rng: Random, from: Double, until: Double): Double =
        from + rng.nextDouble() * (until - from)

    private companion object {
        const val MAX_CLAMP_ATTEMPTS = 6
        const val LOCK_SALT = 0x9E3779B1L
        const val EPSILON = 1e-9
    }
}
