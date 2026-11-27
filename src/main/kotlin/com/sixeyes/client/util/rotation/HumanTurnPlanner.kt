package com.sixeyes.client.util.rotation

import kotlin.math.hypot
import kotlin.math.ln1p
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Tuning of the human turn generator. [gcd] must be injected from the live
 * sensitivity (GCDUtil.getGCD()) by the caller; the default matches the vanilla
 * default sensitivity of 0.5.
 */
data class TurnConfig(
    val gcd: Float = 0.15f,
    val flickMaxDots: Int = MouseSimulator.DEFAULT_FLICK_CAP_DOTS,
    val trackMaxDots: Int = MouseSimulator.DEFAULT_TRACK_CAP_DOTS,
    val reactionMinTicks: Int = 2,
    val reactionMaxTicks: Int = 5,
    val turnTicksBase: Float = 1.8f,
    val turnTicksMin: Int = 3,
    val turnTicksMax: Int = 16,
    val accelExpMin: Float = 0.7f,
    val accelExpMax: Float = 1.1f,
    val decelExpMin: Float = 3.0f,
    val decelExpMax: Float = 5.5f,
    val arcFractionMin: Float = 0.05f,
    val arcFractionMax: Float = 0.16f,
    val overshootMinDeg: Float = 0.6f,
    val overshootMaxDeg: Float = 4.5f,
    val overshootChance: Float = 0.75f,
    val overshootMinDist: Float = 4.0f,
    val correctionMinTicks: Int = 1,
    val correctionMaxTicks: Int = 3,
    val settleTicks: Int = 5,
    val tremorAmplitudeDeg: Float = 0.14f,
    val tremorWavelengthTicks: Float = 3.0f,
    val settleToleranceDeg: Float = 1.2f,
    val speedFactor: Float = 1.0f
) {
    init {
        require(reactionMinTicks in 0..reactionMaxTicks)
        require(turnTicksMin in 1..turnTicksMax)
        require(correctionMinTicks in 1..correctionMaxTicks)
        require(gcd >= 0.0f)
    }
}

/**
 * A planned human turn: per-tick server rotations plus bookkeeping needed to
 * gate follow-up actions (attack, block place) on the aim having settled.
 */
class LegitPath internal constructor(
    val start: Rotation,
    val target: Rotation,
    val steps: List<Rotation>,
    val settleIndex: Int,
    val gcd: Float
) {
    var cursor = 0
        private set

    val remaining: Int get() = steps.size - cursor

    val isFinished: Boolean get() = cursor >= steps.size

    /** True once the settle step has been emitted. */
    val isSettled: Boolean get() = settleIndex >= 0 && cursor > settleIndex

    fun peek(): Rotation? = steps.getOrNull(cursor)

    fun poll(): Rotation? = if (isFinished) null else steps[cursor++]
}

/**
 * Generates multi-tick "legit" rotations: reaction delay, a curved ballistic
 * turn with an asymmetric speed profile, overshoot with corrective
 * sub-movements, and tremor around a personally offset aim point — all
 * quantized through the mouse simulator so every delta sits on the
 * sensitivity grid. Stateless; every call rolls a fresh per-turn personality
 * from [seed].
 */
class HumanTurnPlanner(private val config: TurnConfig) {

    fun plan(from: Rotation, to: Rotation, seed: Long = System.nanoTime()): LegitPath {
        val rng = Random(seed)

        val targetPitch = to.pitch.coerceIn(-90.0f, 90.0f)
        val dYaw = wrapDegrees(to.yaw - from.yaw)
        val dPitch = targetPitch - from.pitch
        val dist = hypot(dYaw, dPitch)

        val steps = mutableListOf<Rotation>()
        val reactionTicks = rng.nextInt(config.reactionMinTicks, config.reactionMaxTicks + 1)
        repeat(reactionTicks) {
            steps += Rotation(wrapDegrees(from.yaw), from.pitch)
        }

        val motionSamples = if (dist > config.gcd * 0.5f) {
            buildMotionSamples(from, dYaw, dPitch, dist, rng)
        } else {
            emptyList()
        }

        // Settle anchor: never converge on the exact ideal point, humans hold a
        // small personal offset and drift around it.
        val anchorYaw = from.yaw + dYaw + randIn(rng, -0.4f, 0.4f)
        val anchorPitch = (from.pitch + dPitch + randIn(rng, -0.3f, 0.3f)).coerceIn(-90.0f, 90.0f)
        val tremorAmp = config.tremorAmplitudeDeg * (0.7f + rng.nextFloat() * 0.6f)
        val yawNoise = SmoothNoise1D(seed + 11L, config.tremorWavelengthTicks)
        val pitchNoise = SmoothNoise1D(seed + 37L, config.tremorWavelengthTicks)
        val settleSamples = (0 until config.settleTicks).map { i ->
            Point(
                anchorYaw + yawNoise.sample(i.toFloat()) * tremorAmp,
                (anchorPitch + pitchNoise.sample(i.toFloat()) * tremorAmp).coerceIn(-90.0f, 90.0f)
            )
        }

        val samples = motionSamples + settleSamples
        val settleStart = motionSamples.size

        val yawQ = MouseSimulator.AxisQuantizer(config.gcd)
        val pitchQ = MouseSimulator.AxisQuantizer(config.gcd)
        var curYaw = from.yaw
        var curPitch = from.pitch

        for ((index, s) in samples.withIndex()) {
            val maxDots = if (index < settleStart) config.flickMaxDots else config.trackMaxDots
            curYaw += yawQ.step(s.yaw - curYaw, maxDots)
            curPitch = (curPitch + pitchQ.step(s.pitch - curPitch, maxDots)).coerceIn(-90.0f, 90.0f)
            steps += Rotation(wrapDegrees(curYaw), curPitch)
        }

        return LegitPath(
            start = Rotation(wrapDegrees(from.yaw), from.pitch),
            target = Rotation(wrapDegrees(to.yaw), targetPitch),
            steps = steps,
            settleIndex = reactionTicks + settleStart,
            gcd = config.gcd
        )
    }

    private fun buildMotionSamples(
        from: Rotation,
        dYaw: Float,
        dPitch: Float,
        dist: Float,
        rng: Random
    ): List<Point> {
        val endYaw = from.yaw + dYaw
        val endPitch = from.pitch + dPitch

        // Curved trajectory: control point pushed off the straight line by a
        // random fraction of the turn distance, so yaw and pitch evolve
        // correlated instead of independently eased.
        val arcFraction = lerp(config.arcFractionMin, config.arcFractionMax, rng.nextFloat()) *
            (if (rng.nextBoolean()) 1.0f else -1.0f)
        val ctrlYaw = from.yaw + dYaw / 2.0f - dPitch * arcFraction
        val ctrlPitch = from.pitch + dPitch / 2.0f + dYaw * arcFraction

        // Overshoot continues past the target along the final approach
        // direction, then a corrective sub-movement pulls back onto it.
        val overshoot = if (dist > config.overshootMinDist && rng.nextFloat() < config.overshootChance) {
            lerp(config.overshootMinDeg, config.overshootMaxDeg, rng.nextFloat())
        } else {
            0.0f
        }
        var ux = endYaw - ctrlYaw
        var uy = endPitch - ctrlPitch
        val ul = hypot(ux, uy)
        ux /= ul
        uy /= ul
        val aimYaw = endYaw + ux * overshoot
        val aimPitch = (endPitch + uy * overshoot).coerceIn(-90.0f, 90.0f)

        // Duration grows logarithmically with distance (Fitts-like) with a
        // per-turn personality, and is stretched until the peak per-tick demand
        // fits under the flick cap.
        var ticks = computeTurnTicks(dist, rng)
        val accel = lerp(config.accelExpMin, config.accelExpMax, rng.nextFloat())
        val decel = lerp(config.decelExpMin, config.decelExpMax, rng.nextFloat())
        var progress = MouseSimulator.turnProgress(ticks, accel, decel)
        val maxPerTickDeg = if (config.gcd > MouseSimulator.EPSILON) {
            config.flickMaxDots * config.gcd
        } else {
            Float.MAX_VALUE
        }
        while (MouseSimulator.maxStep(progress) * dist > maxPerTickDeg && ticks < config.turnTicksMax) {
            ticks++
            progress = MouseSimulator.turnProgress(ticks, accel, decel)
        }

        val samples = mutableListOf<Point>()
        for (p in progress) {
            val q = 1.0f - p
            samples += Point(
                q * q * from.yaw + 2.0f * q * p * ctrlYaw + p * p * aimYaw,
                (q * q * from.pitch + 2.0f * q * p * ctrlPitch + p * p * aimPitch).coerceIn(-90.0f, 90.0f)
            )
        }

        if (overshoot > 0.0f) {
            val corrTicks = rng.nextInt(config.correctionMinTicks, config.correctionMaxTicks + 1)
            val corr = MouseSimulator.turnProgress(corrTicks, 1.0f, 1.7f)
            for (p in corr) {
                samples += Point(
                    aimYaw + (endYaw - aimYaw) * p,
                    (aimPitch + (endPitch - aimPitch) * p).coerceIn(-90.0f, 90.0f)
                )
            }
        }
        return samples
    }

    private fun computeTurnTicks(dist: Float, rng: Random): Int {
        val personality = 0.85f + rng.nextFloat() * 0.3f
        val base = config.turnTicksBase * ln1p(dist.toDouble()).toFloat() * personality /
            config.speedFactor.coerceAtLeast(0.1f)
        return base.roundToInt().coerceIn(config.turnTicksMin, config.turnTicksMax)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun randIn(rng: Random, from: Float, until: Float): Float = from + rng.nextFloat() * (until - from)

    private fun wrapDegrees(angle: Float): Float {
        var d = angle % 360.0f
        if (d >= 180.0f) d -= 360.0f
        if (d < -180.0f) d += 360.0f
        return d
    }

    private data class Point(val yaw: Float, val pitch: Float)
}
