package com.sixeyes.module.modules.combat.legit

import kotlin.random.Random

/**
 * Candidate as seen by the target policy. Type/friend/invisibility filtering and
 * line-of-sight already happened in the caller; the policy owns FOV hysteresis,
 * reaction delay, commitment and switching.
 */
data class LegitTargetCandidate(
    val id: Int,
    val distance: Double,
    val angle: Float,
    val health: Float = 20.0f,
    val hurtTime: Int = 0,
    val armor: Int = 0
)

enum class LegitPriority(val displayName: String) {
    DISTANCE("Distance"),
    HEALTH("Health"),
    FOV("FOV"),
    HURT_TIME("HurtTime"),
    ARMOR("Armor");

    data class Weights(
        val distance: Float,
        val angle: Float,
        val health: Float,
        val hurt: Float,
        val armor: Float
    )

    /** Score weights; lower weighted score means a better target. */
    val weights: Weights
        get() = when (this) {
            DISTANCE -> Weights(distance = 1.0f, angle = 0.30f, health = 0.10f, hurt = 0.10f, armor = 0.10f)
            FOV -> Weights(distance = 0.35f, angle = 1.0f, health = 0.10f, hurt = 0.10f, armor = 0.10f)
            HEALTH -> Weights(distance = 0.50f, angle = 0.20f, health = 1.0f, hurt = 0.10f, armor = 0.10f)
            HURT_TIME -> Weights(distance = 0.60f, angle = 0.20f, health = 0.10f, hurt = 1.0f, armor = 0.10f)
            ARMOR -> Weights(distance = 0.60f, angle = 0.20f, health = 0.10f, hurt = 0.10f, armor = 1.0f)
        }

    companion object {
        val names: List<String> = entries.map { it.displayName }

        fun fromName(name: String): LegitPriority =
            entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: DISTANCE
    }
}

/**
 * Human-like target policy: a candidate must survive an acquisition window plus a
 * reaction delay before it becomes the locked target, the lock is protected by a
 * commitment period and a hysteresis bonus, and switching requires a clearly
 * better candidate and a randomized pause.
 *
 * Pure Kotlin and deterministic per seed: one [update] call per client tick.
 */
class LegitTargetPolicy(
    private val config: LegitTargetConfig = LegitTargetConfig(),
    seed: Long = 0L
) {
    enum class State { IDLE, ACQUIRING, LOCKED, RELEASING }

    var state: State = State.IDLE
        private set
    var targetId: Int? = null
        private set

    val isLocked: Boolean
        get() = state == State.LOCKED

    /** FOV the caller should collect candidates with: base FOV plus hysteresis. */
    val collectionFovDeg: Float
        get() = config.fovDeg + config.fovHysteresisDeg

    private val random = Random(seed)
    private var candidateId: Int? = null
    private var acquireTicksLeft: Int = 0
    private var reactionTicksLeft: Int = NOT_ARMED
    private var releaseTicksLeft: Int = 0
    private var commitTicksLeft: Int = 0
    private var switchBlockedUntilTick: Long = 0L
    private var tick: Long = 0L

    fun update(candidates: List<LegitTargetCandidate>): LegitTargetDecision {
        tick++
        return when (state) {
            State.IDLE -> stepIdle(candidates)
            State.ACQUIRING -> stepAcquiring(candidates)
            State.LOCKED -> stepLocked(candidates)
            State.RELEASING -> stepReleasing(candidates)
        }
    }

    /**
     * Weighted score of a candidate; lower is better. Exposed so callers and
     * tests can inspect the ordering the policy uses.
     */
    fun scoreOf(candidate: LegitTargetCandidate, locked: Boolean = false): Float {
        val weights = config.priority.weights
        val distance = (candidate.distance / config.maxDistance).toFloat().coerceIn(0.0f, 1.0f)
        val angle = (candidate.angle / 180.0f).coerceIn(0.0f, 1.0f)
        val health = (candidate.health / 20.0f).coerceIn(0.0f, 1.0f)
        val hurt = (candidate.hurtTime / 10.0f).coerceIn(0.0f, 1.0f)
        val armor = (candidate.armor / 25.0f).coerceIn(0.0f, 1.0f)

        var score = weights.distance * distance +
            weights.angle * angle +
            weights.health * health +
            weights.hurt * hurt +
            weights.armor * armor
        score += entityNoise(candidate.id)
        if (locked) {
            score *= 1.0f - config.hysteresis.coerceIn(0.0f, 0.9f)
        }
        return score
    }

    fun reset() {
        state = State.IDLE
        targetId = null
        candidateId = null
        acquireTicksLeft = 0
        reactionTicksLeft = NOT_ARMED
        releaseTicksLeft = 0
        commitTicksLeft = 0
        switchBlockedUntilTick = 0L
        tick = 0L
    }

    private fun stepIdle(candidates: List<LegitTargetCandidate>): LegitTargetDecision {
        val best = candidates
            .filter { it.angle <= config.fovDeg }
            .minByOrNull { scoreOf(it) }
            ?: return LegitTargetDecision(null, State.IDLE)

        candidateId = best.id
        acquireTicksLeft = config.acquireTicks
        reactionTicksLeft = NOT_ARMED
        state = State.ACQUIRING
        return LegitTargetDecision(null, State.ACQUIRING)
    }

    private fun stepAcquiring(candidates: List<LegitTargetCandidate>): LegitTargetDecision {
        val candidate = candidates.firstOrNull { it.id == candidateId && it.angle <= config.fovDeg }
        if (candidate == null) {
            // The candidate vanished mid-reaction: the person "lost" it and must
            // re-detect. No partial credit for the elapsed delay.
            candidateId = null
            acquireTicksLeft = 0
            reactionTicksLeft = NOT_ARMED
            state = State.IDLE
            return LegitTargetDecision(null, State.IDLE)
        }

        if (acquireTicksLeft > 0) {
            acquireTicksLeft--
            if (acquireTicksLeft > 0) {
                return LegitTargetDecision(null, State.ACQUIRING)
            }
        }

        if (reactionTicksLeft == NOT_ARMED) {
            reactionTicksLeft = config.reactionTicks +
                random.nextInt(0, config.reactionJitterTicks + 1)
        }
        reactionTicksLeft--
        if (reactionTicksLeft > 0) {
            return LegitTargetDecision(null, State.ACQUIRING)
        }

        targetId = candidate.id
        candidateId = null
        reactionTicksLeft = NOT_ARMED
        commitTicksLeft = config.commitTicks
        switchBlockedUntilTick = tick + switchDelay()
        state = State.LOCKED
        return LegitTargetDecision(candidate.id, State.LOCKED, acquiredThisTick = true)
    }

    private fun stepLocked(candidates: List<LegitTargetCandidate>): LegitTargetDecision {
        val locked = candidates.firstOrNull { it.id == targetId }
        if (locked == null || locked.angle > collectionFovDeg) {
            val lost = targetId
            targetId = null
            releaseTicksLeft = config.releaseTicks
            state = State.RELEASING
            return LegitTargetDecision(null, State.RELEASING, lostId = lost)
        }

        if (commitTicksLeft > 0) {
            commitTicksLeft--
            return LegitTargetDecision(locked.id, State.LOCKED)
        }
        if (tick < switchBlockedUntilTick) {
            return LegitTargetDecision(locked.id, State.LOCKED)
        }

        val best = candidates
            .filter { it.id != locked.id && it.angle <= config.fovDeg }
            .minByOrNull { scoreOf(it) }

        if (best != null) {
            val currentScore = scoreOf(locked, locked = true)
            val threshold = currentScore * (1.0f - config.switchMargin.coerceIn(0.0f, 0.95f))
            if (scoreOf(best) < threshold) {
                val previous = locked.id
                targetId = best.id
                commitTicksLeft = config.commitTicks
                switchBlockedUntilTick = tick + switchDelay()
                return LegitTargetDecision(
                    best.id,
                    State.LOCKED,
                    acquiredThisTick = true,
                    switchedFrom = previous
                )
            }
        }

        return LegitTargetDecision(locked.id, State.LOCKED)
    }

    private fun stepReleasing(candidates: List<LegitTargetCandidate>): LegitTargetDecision {
        if (releaseTicksLeft > 0) {
            releaseTicksLeft--
            return LegitTargetDecision(null, State.RELEASING)
        }
        state = State.IDLE
        return stepIdle(candidates)
    }

    private fun switchDelay(): Long =
        (config.switchDelayTicks + random.nextInt(0, config.switchDelayJitterTicks + 1)).toLong()

    /**
     * Deterministic per-entity jitter so two equally good targets do not flicker
     * on every tick, while still breaking ties in a non-obvious way.
     */
    private fun entityNoise(id: Int): Float {
        val amplitude = config.noiseAmplitude
        if (amplitude <= 0.0f) return 0.0f

        var hash = id * NOISE_MULTIPLIER
        hash = hash xor (hash ushr 16)
        hash *= NOISE_MULTIPLIER
        hash = hash xor (hash ushr 13)
        val unit = (hash and Int.MAX_VALUE).toFloat() / Int.MAX_VALUE.toFloat()
        return (unit * 2.0f - 1.0f) * amplitude
    }

    private companion object {
        /** Sentinel: the reaction countdown has not been armed yet. */
        const val NOT_ARMED = -1
        val NOISE_MULTIPLIER = 0x9E3779B1.toInt()
    }
}

data class LegitTargetConfig(
    val fovDeg: Float = 90.0f,
    val fovHysteresisDeg: Float = 12.0f,
    val acquireTicks: Int = 2,
    val reactionTicks: Int = 2,
    val reactionJitterTicks: Int = 1,
    val commitTicks: Int = 8,
    val switchDelayTicks: Int = 7,
    val switchDelayJitterTicks: Int = 2,
    val switchMargin: Float = 0.22f,
    val hysteresis: Float = 0.15f,
    val noiseAmplitude: Float = 0.02f,
    val releaseTicks: Int = 3,
    val maxDistance: Double = 6.0,
    val priority: LegitPriority = LegitPriority.DISTANCE
)

data class LegitTargetDecision(
    val targetId: Int?,
    val state: LegitTargetPolicy.State,
    val acquiredThisTick: Boolean = false,
    val switchedFrom: Int? = null,
    val lostId: Int? = null
)
