package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.*
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import net.minecraft.client.player.LocalPlayer
import net.minecraft.tags.ItemTags
import net.minecraft.util.Mth
import net.minecraft.world.entity.AgeableMob
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ambient.AmbientCreature
import net.minecraft.world.entity.animal.Animal
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.entity.npc.Npc
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Items
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.exp

/**
 * Legit Frame-Rate Independent (FPS-based) AimAssist.
 *
 * Unlike tick-based auras that update at discrete 20 TPS intervals (every 50ms),
 * this AimAssist runs during render frames (OverlayRenderEvent), providing
 * ultra-smooth, high-refresh rate tracking (60 / 144 / 240+ FPS) without any micro-stutters.
 *
 * Uses:
 * - Real elapsed frame delta time (System.nanoTime)
 * - Frame-independent exponential ease-in / ease-out curves
 * - Sub-GCD accumulator to respect Minecraft mouse sensitivity and bypass anticheats
 * - Specialized Mace Smash Assist for falling crits
 */
object AimAssistModule : Module(
    name = "AimAssist",
    category = COMBAT,
    description = "Smooth frame-based aim assist tied to FPS rather than ticks",
    subCategory = SubCategory.LEGIT
) {
    enum class AimPoint(val displayName: String) {
        MULTIPOINT("Multipoint"),
        HEAD("Head"),
        CHEST("Chest"),
        NEAREST("Nearest");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): AimPoint =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: MULTIPOINT
        }
    }

    enum class TargetPriority(val displayName: String) {
        FOV("FOV"),
        DISTANCE("Distance"),
        HEALTH("Health");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): TargetPriority =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: FOV
        }
    }

    // Target filtering
    val targets by multiMode(
        name = "Targets",
        value = setOf("Players"),
        modes = listOf("Players", "Mobs", "Animals", "Invisibles"),
        description = "Entity types to aim at"
    )

    val priority by enum(
        name = "Priority",
        defaultValue = TargetPriority.FOV,
        nameMapper = { it.displayName },
        description = "Target selection priority"
    )

    val aimPoint by enum(
        name = "Aim Point",
        defaultValue = AimPoint.MULTIPOINT,
        nameMapper = { it.displayName },
        description = "Point on target hitbox to track"
    )

    val aimRange by number(
        name = "Range",
        value = 4.2,
        min = 1.0,
        max = 7.0,
        step = 0.1,
        precision = 1,
        unit = "m",
        description = "Maximum distance to assist aim"
    )

    val fov by number(
        name = "FOV",
        value = 70.0,
        min = 15.0,
        max = 180.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = "Field of view angle threshold"
    )

    // Smoothness & Speeds (FPS-based)
    val yawSpeed by number(
        name = "Yaw Speed",
        value = 4.5,
        min = 0.5,
        max = 20.0,
        step = 0.5,
        precision = 1,
        description = "Horizontal tracking speed"
    )

    val pitchSpeed by number(
        name = "Pitch Speed",
        value = 3.0,
        min = 0.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        description = "Vertical tracking speed (0 = disabled)"
    )

    val smoothness by number(
        name = "Smoothness",
        value = 5.0,
        min = 1.0,
        max = 15.0,
        step = 0.5,
        precision = 1,
        description = "Smoothing factor (higher = smoother / softer acceleration)"
    )

    val applyGcd by boolean(
        name = "GCD Fix",
        value = true,
        description = "Aligns rotations with mouse sensitivity grid (anticheat-safe)"
    )

    // Conditions
    val onlyClick by boolean(
        name = "Only Click",
        value = true,
        description = "Only assist when holding left mouse button"
    )

    val onlyWeapon by boolean(
        name = "Only Weapon",
        value = true,
        description = "Only assist when holding sword, axe, mace, or trident"
    )

    val throughWalls by boolean(
        name = "Through Walls",
        value = false,
        description = "Allow aiming through blocks"
    )

    val stopOnTarget by boolean(
        name = "Stop On Target",
        value = true,
        description = "Pause assist when crosshair is already on target hitbox"
    )

    // Mace PvP integration
    val maceAssist by boolean(
        name = "Mace Assist",
        value = true,
        description = "Boosts vertical tracking downwards onto head when falling with a Mace"
    )

    // Internal timing & sub-GCD state
    private var lastFrameTime: Long = 0L
    private var accumulatedYaw: Float = 0f
    private var accumulatedPitch: Float = 0f
    var currentTarget: LivingEntity? = null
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
        lastFrameTime = 0L
        accumulatedYaw = 0f
        accumulatedPitch = 0f
        currentTarget = null
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled()) return

        val now = System.nanoTime()
        if (lastFrameTime == 0L) {
            lastFrameTime = now
            return
        }

        // Delta time in seconds between rendered frames (clamped to handle lag spikes safely)
        val deltaSeconds = ((now - lastFrameTime) / 1_000_000_000.0).toFloat().coerceIn(0.0001f, 0.05f)
        lastFrameTime = now

        safeRun {
            // Do not aim while in any screen/menu
            if (currentScreen != null) {
                accumulatedYaw = 0f
                accumulatedPitch = 0f
                currentTarget = null
                return@safeRun
            }

            // Must hold attack button if Only Click is active
            if (onlyClick && !mc.options.keyAttack.isDown) {
                accumulatedYaw = 0f
                accumulatedPitch = 0f
                currentTarget = null
                return@safeRun
            }

            // Must hold valid weapon if Only Weapon is active
            if (onlyWeapon && !isHoldingWeapon(player)) {
                accumulatedYaw = 0f
                accumulatedPitch = 0f
                currentTarget = null
                return@safeRun
            }

            // Find best target in FOV and range
            val target = findTarget(player)
            currentTarget = target
            if (target == null) {
                accumulatedYaw = 0f
                accumulatedPitch = 0f
                return@safeRun
            }

            // If already looking directly at target's hitbox, let the player aim freely
            if (stopOnTarget && isCrosshairOnTarget(target)) {
                accumulatedYaw = 0f
                accumulatedPitch = 0f
                return@safeRun
            }

            val isMaceSmash = maceAssist && isFallingWithMace(player)

            // Calculate target position and rotation
            val targetPos = getAimPosition(player, target, aimPoint, isMaceSmash)
            val targetRot = RotationUtil.getRotationToVec(targetPos, player.eyePosition)

            val currentRot = Rotation(player.yRot, player.xRot)
            val dYaw = Mth.wrapDegrees(targetRot.yaw - currentRot.yaw)
            val dPitch = (targetRot.pitch - currentRot.pitch).coerceIn(-90.0f, 90.0f)

            // Dynamic speeds
            val activeYawSpeed = yawSpeed.toFloat()
            val activePitchSpeed = if (isMaceSmash) {
                // Boost pitch tracking speed during Mace fall to secure smash attack
                (pitchSpeed * 1.5).toFloat().coerceAtLeast(4.0f)
            } else {
                pitchSpeed.toFloat()
            }

            // Frame-independent exponential ease:
            // alpha = 1.0 - exp(-rate * deltaSeconds)
            val smoothFactor = smoothness.toFloat().coerceAtLeast(0.5f)
            val rate = (activeYawSpeed * 3.5f) / smoothFactor
            val alpha = (1.0f - exp(-rate * deltaSeconds * 12.0f)).coerceIn(0.01f, 1.0f)

            // Max rotational step allowed this frame (deg/sec clamped)
            val maxYawStep = activeYawSpeed * 25.0f * deltaSeconds
            val maxPitchStep = activePitchSpeed * 25.0f * deltaSeconds

            val desiredYawStep = (dYaw * alpha).coerceIn(-maxYawStep, maxYawStep)
            val desiredPitchStep = if (activePitchSpeed > 0f) {
                (dPitch * alpha).coerceIn(-maxPitchStep, maxPitchStep)
            } else {
                0.0f
            }

            // Apply rotation with Sub-GCD Accumulator
            if (applyGcd) {
                val gcd = GCDUtil.getGCD()
                if (gcd > 1e-5f) {
                    accumulatedYaw += desiredYawStep
                    accumulatedPitch += desiredPitchStep

                    val stepsYaw = (accumulatedYaw / gcd).toInt()
                    val stepsPitch = (accumulatedPitch / gcd).toInt()

                    if (stepsYaw != 0) {
                        val changeYaw = stepsYaw * gcd
                        player.yRot += changeYaw
                        accumulatedYaw -= changeYaw
                    }

                    if (stepsPitch != 0) {
                        val changePitch = stepsPitch * gcd
                        player.xRot = (player.xRot + changePitch).coerceIn(-90.0f, 90.0f)
                        accumulatedPitch -= changePitch
                    }
                } else {
                    player.yRot += desiredYawStep
                    player.xRot = (player.xRot + desiredPitchStep).coerceIn(-90.0f, 90.0f)
                }
            } else {
                player.yRot += desiredYawStep
                player.xRot = (player.xRot + desiredPitchStep).coerceIn(-90.0f, 90.0f)
            }
        }
    }

    private fun findTarget(localPlayer: LocalPlayer): LivingEntity? {
        val level = mc.level ?: return null
        val eyePos = localPlayer.eyePosition
        val playerRot = Rotation(localPlayer.yRot, localPlayer.xRot)
        val maxDist = aimRange
        val maxFov = fov.toFloat()

        var bestTarget: LivingEntity? = null
        var bestScore = Double.MAX_VALUE

        for (entity in level.entitiesForRendering()) {
            if (entity !is LivingEntity) continue
            if (!isValidTarget(entity, localPlayer, eyePos, playerRot, maxDist, maxFov)) continue

            val score = when (priority) {
                TargetPriority.FOV -> RotationUtil.getFovToEntity(entity, playerRot).toDouble()
                TargetPriority.DISTANCE -> RotationUtil.getDistanceToBox(entity, eyePos)
                TargetPriority.HEALTH -> entity.health.toDouble()
            }

            if (score < bestScore) {
                bestScore = score
                bestTarget = entity
            }
        }

        return bestTarget
    }

    private fun isValidTarget(
        entity: LivingEntity,
        localPlayer: LocalPlayer,
        eyePos: Vec3,
        playerRot: Rotation,
        maxDist: Double,
        maxFov: Float
    ): Boolean {
        if (entity === localPlayer) return false
        if (!entity.isAlive || entity.isRemoved || entity.health <= 0.0f) return false
        if (entity is ArmorStand || entity.isSpectator) return false
        if (entity is Player && AntiBotModule.isBot(entity)) return false

        if (entity is Player && FriendManager.isFriend(entity)) return false

        if (entity.isInvisible && !targets.contains("Invisibles")) return false

        val matchesType = when (entity) {
            is Player -> targets.contains("Players")
            is Enemy -> targets.contains("Mobs")
            is Animal, is AgeableMob, is AmbientCreature, is Npc -> targets.contains("Animals")
            is Mob -> if (entity.type.category.isFriendly) targets.contains("Animals") else targets.contains("Mobs")
            else -> false
        }
        if (!matchesType) return false

        val dist = RotationUtil.getDistanceToBox(entity, eyePos)
        if (dist > maxDist) return false

        if (!RotationUtil.isInFov(entity, maxFov, playerRot)) return false

        if (!throughWalls && !localPlayer.hasLineOfSight(entity)) return false

        return true
    }

    private fun getAimPosition(
        player: LocalPlayer,
        target: LivingEntity,
        mode: AimPoint,
        isMaceSmash: Boolean
    ): Vec3 {
        val box = target.box
        val eyePos = player.eyePosition

        // When falling for a Mace Smash attack, aim at upper torso/head (85% height) for high-impact hit registration
        if (isMaceSmash) {
            val y = box.minY + (box.maxY - box.minY) * 0.85
            val clampedX = eyePos.x.coerceIn(box.minX + 0.1, box.maxX - 0.1)
            val clampedZ = eyePos.z.coerceIn(box.minZ + 0.1, box.maxZ - 0.1)
            return Vec3(clampedX, y, clampedZ)
        }

        return when (mode) {
            AimPoint.HEAD -> {
                val y = box.minY + (box.maxY - box.minY) * 0.85
                Vec3(box.center.x, y, box.center.z)
            }
            AimPoint.CHEST -> {
                val y = box.minY + (box.maxY - box.minY) * 0.50
                Vec3(box.center.x, y, box.center.z)
            }
            AimPoint.NEAREST -> RotationUtil.getNearestPoint(eyePos, box, 0.05)
            AimPoint.MULTIPOINT -> RotationUtil.getMultipoint(eyePos, box, 0.75)
        }
    }

    private fun isCrosshairOnTarget(target: LivingEntity): Boolean {
        val hit = mc.hitResult
        return hit is EntityHitResult && hit.entity === target
    }

    private fun isHoldingWeapon(player: LocalPlayer): Boolean {
        val stack = player.mainHandItem
        if (stack.isEmpty) return false
        return stack.`is`(ItemTags.SWORDS) ||
               stack.`is`(ItemTags.AXES) ||
               stack.`is`(Items.MACE) ||
               stack.`is`(Items.TRIDENT)
    }

    private fun isFallingWithMace(player: LocalPlayer): Boolean {
        val stack = player.mainHandItem
        val hasMace = !stack.isEmpty && stack.`is`(Items.MACE)
        return hasMace && player.fallDistance > 1.0f && player.deltaMovement.y < 0.0
    }
}
