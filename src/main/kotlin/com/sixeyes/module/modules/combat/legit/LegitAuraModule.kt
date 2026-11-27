package com.sixeyes.module.modules.combat.legit

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.util.combat.AuraTelemetry
import com.sixeyes.client.util.inventory.QuickItemUseExecutor
import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.MoveFixMode
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationStats
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.AutoGAppleModule
import com.sixeyes.module.modules.combat.HitAuraModule
import com.sixeyes.module.modules.combat.HitAuraModule.SprintResetMode
import com.sixeyes.module.modules.combat.hitaura.AttackExecutor
import com.sixeyes.module.modules.combat.hitaura.AuraRotationProcessor
import com.sixeyes.module.modules.combat.hitaura.ClickerProcessor
import com.sixeyes.module.modules.combat.hitaura.CriticalProcessor
import com.sixeyes.module.modules.combat.hitaura.SprintResetProcessor
import net.minecraft.world.entity.LivingEntity
import sweetie.evaware.flora.api.Commando

/**
 * LegitAura — a human-like combat aura built from the three pure policies
 * (`LegitTargetPolicy`, `LegitAimPolicy`, `LegitClickPolicy`): slow reaction and
 * target acquisition, personal aim offsets, and a click rhythm that only swings
 * once the server has actually seen the crosshair on the hitbox.
 *
 * See `legit-aura-plan.md` for the full design.
 */
object LegitAuraModule : Module(
    name = "LegitAura",
    category = COMBAT,
    description = "Human-like aura: reaction, personal aim offsets and gated clicks",
    subCategory = SubCategory.LEGIT
) {
    /** Rotation samples kept per session for the rotation acceptance metrics. */
    private const val TRACE_LIMIT = 240

    // Targets / priority / FOV
    val targets by multiMode(
        name = "Targets",
        value = setOf("Players", "Mobs", "Naked"),
        modes = listOf("Players", "Mobs", "Animals", "Invisibles", "Naked"),
        description = ""
    )
    val priority by enum(
        name = "Priority",
        defaultValue = LegitPriority.DISTANCE,
        nameMapper = { it.displayName },
        description = ""
    )
    val fov by number(
        name = "FOV",
        value = 90.0,
        min = 15.0,
        max = 180.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = ""
    )

    // Ranges and visibility
    val aimRange by number(
        name = "Aim Range",
        value = 4.2,
        min = 1.0,
        max = 8.0,
        step = 0.05,
        precision = 2,
        unit = "m",
        description = ""
    )
    val attackRange by number(
        name = "Attack Range",
        value = 3.0,
        min = 1.0,
        max = 4.5,
        step = 0.05,
        precision = 2,
        unit = "m",
        description = ""
    )
    val strictLos by boolean(
        name = "Strict LOS",
        value = false,
        description = "Only hit when the target is visible; off = through walls"
    )

    // Rotations
    val moveFix by enum(
        name = "Move Fix",
        defaultValue = MoveFixMode.SILENT,
        nameMapper = { it.displayName },
        description = ""
    )
    val gcdFix by boolean(
        name = "GCD Fix",
        value = true,
        description = ""
    )
    val aimPoint by enum(
        name = "Aim Point",
        defaultValue = LegitAimPoint.MULTIPOINT,
        nameMapper = { it.displayName },
        description = ""
    )
    val trackThreshold by number(
        name = "Track Threshold",
        value = 3.0,
        min = 0.5,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "°",
        description = "Aim drift that triggers a corrective retarget"
    )
    val retargetSubmit by number(
        name = "Replan Threshold",
        value = 12.0,
        min = 2.0,
        max = 45.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = "Aim jump that replans the path with a fresh reaction"
    )

    // Target acquisition
    val acquire by number(
        name = "Acquire",
        value = 160.0,
        min = 50.0,
        max = 400.0,
        step = 10.0,
        precision = 0,
        unit = "ms",
        description = "How long a candidate must stay in FOV before it is noticed"
    )
    val reaction by number(
        name = "Reaction",
        value = 120.0,
        min = 50.0,
        max = 400.0,
        step = 10.0,
        precision = 0,
        unit = "ms",
        description = "Delay between noticing a target and starting to turn"
    )
    val commit by number(
        name = "Commit",
        value = 8.0,
        min = 0.0,
        max = 30.0,
        step = 1.0,
        precision = 0,
        unit = "t",
        description = "Ticks during which the lock cannot be switched"
    )
    val switchMargin by number(
        name = "Switch Margin",
        value = 22.0,
        min = 0.0,
        max = 60.0,
        step = 1.0,
        precision = 0,
        unit = "%",
        description = "How much better a candidate must be to steal the lock"
    )
    val switchDelay by number(
        name = "Switch Delay",
        value = 320.0,
        min = 150.0,
        max = 800.0,
        step = 10.0,
        precision = 0,
        unit = "ms",
        description = "Minimum time between target switches"
    )

    // Clicks
    val clickMode by enum(
        name = "Click Mode",
        defaultValue = LegitClickMode.MODE_1_9,
        nameMapper = { it.displayName },
        description = ""
    )
    val requiredDwell by number(
        name = "Aim Dwell",
        value = 2.0,
        min = 1.0,
        max = 10.0,
        step = 1.0,
        precision = 0,
        unit = "t",
        description = "Ticks the aim must hold before a swing during a fast turn"
    )
    val reachVariance by number(
        name = "Reach Variance",
        value = 15.0,
        min = 0.0,
        max = 40.0,
        step = 1.0,
        precision = 0,
        unit = "%",
        description = "Random reduction of the effective reach"
    )
    val missChance by number(
        name = "Miss Chance",
        value = 3.0,
        min = 0.0,
        max = 10.0,
        step = 0.5,
        precision = 1,
        unit = "%",
        description = "Chance of a short hesitation before a valid swing"
    )
    val onlyCrits by boolean(
        name = "Only Crits",
        value = true,
        description = ""
    )
    val smartCrits by boolean(
        name = "Smart Crits",
        value = true,
        description = "",
        isVisible = { onlyCrits }
    )
    val sprintReset by enum(
        name = "Sprint Reset",
        defaultValue = SprintResetMode.LEGIT,
        nameMapper = { it.displayName },
        description = ""
    )

    // Shared attack pipeline, own instances so HitAura and LegitAura never mix state.
    private val criticalProcessor = CriticalProcessor()
    private val clickerProcessor = ClickerProcessor()
    private val sprintResetProcessor = SprintResetProcessor()

    val telemetry = AuraTelemetry(label = "LegitAura")

    private val attackExecutor = AttackExecutor(
        clickerProcessor = clickerProcessor,
        criticalProcessor = criticalProcessor,
        sprintResetProcessor = sprintResetProcessor,
        rotationProcessor = AuraRotationProcessor(),
        telemetry = telemetry
    )

    private val controller = LegitAuraController(
        attackExecutor = attackExecutor,
        criticalProcessor = criticalProcessor,
        sprintResetProcessor = sprintResetProcessor
    )

    val currentTarget: LivingEntity?
        get() = controller.currentTarget

    /** Last click gate of the aura, for the HUD. */
    val lastGate: LegitClickGate
        get() = controller.lastGate

    /** Rotation trace of the active locks, for the rotation acceptance metrics. */
    private val rotationTrace = ArrayDeque<Rotation>()

    fun rotationStats(): RotationStats = RotationStats.of(rotationTrace.toList(), GCDUtil.getGCD())

    /** Legit metrics plus the shared swing counters and rotation summary. */
    fun statsSnapshot(): LegitAuraStats.Snapshot =
        controller.stats.snapshot(telemetry.snapshot(), rotationStats().summary())

    /**
     * Acceptance criteria of `legit-aura-plan.md` §7 against the current session.
     * The `SMOOTH` baseline is taken from the last finished HitAura sample: with
     * the two runs back to back it is exactly the number the plan compares
     * against, and it is absent while HitAura is still running.
     */
    fun acceptance(): List<LegitCriterion> = LegitAcceptanceCriteria.check(
        stats = statsSnapshot(),
        rotations = rotationStats(),
        smoothHitRate = baselineHitRate(),
        burstMode18 = clickMode == LegitClickMode.MODE_1_8
    )

    private fun baselineHitRate(): Float? {
        if (HitAuraModule.isEnabled()) return null
        val snapshot = HitAuraModule.telemetry.snapshot()
        return if (snapshot.swings > 0) snapshot.hitRate else null
    }

    fun shouldPreventSprint(): Boolean {
        if (!isEnabled()) return false
        return controller.isResettingSprint
    }

    override fun onEnable() {
        reset()
        telemetry.reset()
    }

    override fun onWorldChange() {
        super.onWorldChange()
        telemetry.reset()
    }

    override fun onDisable() {
        reset()
    }

    override fun reset() {
        controller.reset()
        clickerProcessor.reset()
        rotationTrace.clear()
        RotationManager.resetImmediate()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            telemetry.advanceTick { id -> (level.getEntity(id) as? LivingEntity)?.hurtTime }

            if (player.isDeadOrDying) {
                controller.reset()
                return@safeRun
            }

            if (AutoGAppleModule.shouldPauseAura() || QuickItemUseExecutor.isAnyBusy()) {
                return@safeRun
            }

            if (shouldPreventSprint()) {
                player.isSprinting = false
            }

            if (currentScreen != null) {
                return@safeRun
            }

            val settings = currentSettings()
            val context = LegitAuraTickContext(
                settings = settings,
                allowedTargets = targets,
                throughWalls = !strictLos,
                moveFix = moveFix,
                gcd = gcdFix,
                onlyCrits = onlyCrits,
                smartCrits = smartCrits,
                sprintReset = sprintReset,
                nowMs = System.currentTimeMillis()
            )
            controller.onTick(context)

            if (controller.currentTarget != null) {
                rotationTrace.addLast(RotationManager.getServerRotation())
                while (rotationTrace.size > TRACE_LIMIT) rotationTrace.removeFirst()
            }
        }
    }

    /** Current settings, packed into the pure [LegitAuraSettings] value. */
    private fun currentSettings(): LegitAuraSettings = LegitAuraSettings(
        priority = priority,
        fovDeg = fov.toFloat(),
        aimRange = aimRange,
        attackRange = attackRange,
        acquireMs = acquire,
        reactionMs = reaction,
        commitTicks = commit.toInt(),
        switchMarginPercent = switchMargin,
        switchDelayMs = switchDelay,
        aimPoint = aimPoint,
        trackThresholdDeg = trackThreshold,
        retargetSubmitDeg = retargetSubmit,
        clickMode = clickMode,
        requiredDwellTicks = requiredDwell.toInt(),
        reachVariancePercent = reachVariance,
        missChancePercent = missChance
    )
}
