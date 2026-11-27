package com.sixeyes.module.modules.combat.legit

import com.sixeyes.client.extensions.box
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.MoveFixMode
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.client.util.rotation.TurnConfig
import com.sixeyes.module.modules.combat.HitAuraModule.SprintResetMode
import com.sixeyes.module.modules.combat.hitaura.AttackExecutor
import com.sixeyes.module.modules.combat.hitaura.CriticalProcessor
import com.sixeyes.module.modules.combat.hitaura.HittabilityCheck
import com.sixeyes.module.modules.combat.hitaura.SprintResetProcessor
import com.sixeyes.module.modules.combat.hitaura.TargetSelector
import com.sixeyes.module.modules.other.HealthResolverModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.LivingEntity

/** Everything a single legit-aura tick needs from the module and the client. */
data class LegitAuraTickContext(
    val settings: LegitAuraSettings,
    val allowedTargets: Set<String>,
    val throughWalls: Boolean,
    val moveFix: MoveFixMode,
    val gcd: Boolean,
    val onlyCrits: Boolean,
    val smartCrits: Boolean,
    val sprintReset: SprintResetMode,
    val nowMs: Long
)

/**
 * Per-tick orchestration of the legit aura: collect candidates → target policy →
 * aim sample → rotation path → click gates → swing. All decisions live in the
 * pure policies; this class only wires them to the client.
 *
 * The rotation contract mirrors the LEGIT branch of HitAura: every tick the
 * active path is retargeted, and a fresh path is submitted when there is none —
 * so a finished path never leaves the camera to drift back and the target is
 * kept under the crosshair.
 */
class LegitAuraController(
    private val attackExecutor: AttackExecutor,
    private val criticalProcessor: CriticalProcessor,
    private val sprintResetProcessor: SprintResetProcessor,
    private val seed: Long = 0L
) {
    private val selector = TargetSelector()

    private var targetConfig = LegitTargetConfig()
    private var aimConfig = LegitAimConfig()
    private var clickConfig = LegitClickConfig()

    private var targetPolicy = LegitTargetPolicy(targetConfig, seed)
    private var aimPolicy = LegitAimPolicy(aimConfig, seed)
    private var clickPolicy = LegitClickPolicy(clickConfig, seed)

    var currentTarget: LivingEntity? = null
        private set

    /** Legit-specific analytics (time-to-lock, aim error, switches). */
    val stats = LegitAuraStats()

    /** Last click gate, for the HUD/debug. */
    var lastGate: LegitClickGate = LegitClickGate.HITBOX
        private set

    private var tick: Int = 0
    private var lastLockId: Int? = null
    private var contactTick: Int? = null
    private var lockTick: Int = 0

    /** True while the aura is deliberately keeping the player from sprinting. */
    val isResettingSprint: Boolean
        get() = sprintResetProcessor.isResettingSprint()

    fun reset() {
        selector.reset()
        targetPolicy.reset()
        aimPolicy.reset()
        clickPolicy.reset()
        sprintResetProcessor.reset()
        stats.reset()
        currentTarget = null
        lastLockId = null
        contactTick = null
        lockTick = 0
        lastGate = LegitClickGate.HITBOX
        tick = 0
    }

    /** Runs one tick; returns true when the aura swung this tick. */
    fun onTick(context: LegitAuraTickContext): Boolean {
        if (!inGame) {
            reset()
            return false
        }
        val player = mc.player ?: return false
        val level = mc.level ?: return false

        tick++
        sprintResetProcessor.onTick()

        val settings = context.settings
        reconfigure(
            LegitAuraConfigs.targetConfig(settings),
            LegitAuraConfigs.aimConfig(settings),
            LegitAuraConfigs.clickConfig(settings)
        )

        val reach = LegitAuraConfigs.attackReach(settings)
        val candidates = collectCandidates(level, settings, context)
        // First FOV contact starts the time-to-lock measurement.
        if (candidates.isEmpty()) {
            contactTick = null
        } else if (contactTick == null) {
            contactTick = tick
        }

        val decision = targetPolicy.update(candidates)

        val target = decision.targetId?.let { id -> level.getEntity(id) as? LivingEntity }
        if (target == null) {
            currentTarget = null
            lastLockId = null
            // No target to keep: the current path finishes and RotationManager
            // returns the camera on its own.
            return false
        }

        if (decision.switchedFrom != null) {
            stats.recordSwitch(context.nowMs)
        }
        if (decision.acquiredThisTick) {
            lockTick = tick
        }

        currentTarget = target
        if (decision.acquiredThisTick || aimPolicy.lockId != target.id) {
            aimPolicy.onLock(target.id, tick)
        }
        val sample = aimPolicy.sample(target.id, target.box, player.eyePosition, tick)

        aimAt(sample, context)

        val currentRot = RotationManager.getServerRotation()
        val previousRot = RotationManager.getPreviousServerRotation()
        val targetChanged = lastLockId != target.id
        lastLockId = target.id

        val clickContext = LegitClickContext(
            nowMs = context.nowMs,
            attackStrengthScale = player.getAttackStrengthScale(0.5f),
            distance = RotationUtil.getDistanceToBox(target),
            reach = reach,
            currentHitsBox = HittabilityCheck.hitsBox(target, currentRot, reach, context.throughWalls),
            previousHitsBox = HittabilityCheck.hitsBox(target, previousRot, reach, context.throughWalls),
            aimSpeedDegPerTick = previousRot.angleTo(currentRot),
            // Do not hold the swing waiting for a crit on the switch tick (plan §6).
            critReady = LegitAuraConfigs.critGateOpen(
                targetChanged = targetChanged,
                critReady = criticalProcessor.isReadyForAttack(context.onlyCrits, context.smartCrits)
            ),
            targetChanged = targetChanged
        )

        val result = clickPolicy.decide(clickContext)
        lastGate = result.gate
        if (!result.click) return false

        val nearest = RotationUtil.getNearestPoint(player.eyePosition, target.box)
        val aimError = RotationUtil.getRotationToVec(nearest, player.eyePosition).angleTo(currentRot)
        stats.recordClick(
            nowMs = context.nowMs,
            ticksToLock = contactTick?.let { tick - it },
            aimErrorDeg = aimError,
            ticksSinceLock = tick - lockTick
        )
        contactTick = null

        return attackExecutor.executeSwing(
            target = target,
            clickMode = settings.clickMode.toHitAuraClickMode(),
            cps = DEFAULT_CPS,
            randomizeCps = false,
            cpsSpread = 0.0,
            onlyCrits = context.onlyCrits,
            smartCrits = context.smartCrits,
            sprintResetMode = context.sprintReset
        )
    }

    private fun aimAt(sample: LegitAimSample, context: LegitAuraTickContext) {
        val turnConfig = aimPolicy.turnConfig(GCDUtil.getGCD())
        val path = RotationManager.getActivePath()

        // A large jump from the planned target is a new movement, not a
        // correction: replan with the combat reaction window.
        if (path != null &&
            aimPolicy.shouldRetarget(path.target, sample.idealRotation, configRetargetSubmitDeg)
        ) {
            submitPath(sample, context, turnConfig)
            return
        }

        if (!RotationManager.retargetPath(sample.rotation, aimPolicy.trackThresholdDeg)) {
            submitPath(sample, context, turnConfig)
        }
    }

    private fun submitPath(
        sample: LegitAimSample,
        context: LegitAuraTickContext,
        turnConfig: TurnConfig
    ) {
        RotationManager.submitPath(
            target = sample.rotation,
            moveFix = context.moveFix,
            gcd = context.gcd,
            postPathHoldTicks = POST_PATH_HOLD_TICKS,
            clientLook = false,
            config = turnConfig
        )
    }

    private fun collectCandidates(
        level: ClientLevel,
        settings: LegitAuraSettings,
        context: LegitAuraTickContext
    ): List<LegitTargetCandidate> {
        val fov = LegitAuraConfigs.collectionFov(settings)
        val aimRange = settings.aimRange
        val out = ArrayList<LegitTargetCandidate>()
        for (entity in level.entitiesForRendering()) {
            if (entity !is LivingEntity) continue
            if (!selector.isValidTarget(entity, aimRange, fov, context.allowedTargets, context.throughWalls)) {
                continue
            }
            out += LegitTargetCandidate(
                id = entity.id,
                distance = RotationUtil.getDistanceToBox(entity),
                angle = RotationUtil.getFovToEntity(entity),
                health = HealthResolverModule.getTotalHealth(entity),
                hurtTime = entity.hurtTime,
                armor = entity.armorValue
            )
        }
        return out
    }

    /**
     * Rebuilds a policy only when its settings actually changed, so an unchanged
     * config keeps the reaction/commit/cadence state across ticks.
     */
    private fun reconfigure(
        target: LegitTargetConfig,
        aim: LegitAimConfig,
        click: LegitClickConfig
    ) {
        if (target != targetConfig) {
            targetConfig = target
            targetPolicy = LegitTargetPolicy(target, seed)
        }
        if (aim != aimConfig) {
            aimConfig = aim
            aimPolicy = LegitAimPolicy(aim, seed)
        }
        if (click != clickConfig) {
            clickConfig = click
            clickPolicy = LegitClickPolicy(click, seed)
        }
    }

    private val configRetargetSubmitDeg: Float
        get() = aimConfig.retargetSubmitDeg

    private companion object {
        const val POST_PATH_HOLD_TICKS = 2
        const val DEFAULT_CPS = 10.0
    }
}
