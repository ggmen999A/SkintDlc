package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.event.events.PlayerJumpEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.event.events.RenderWorldEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.render.jumpcircle.CircleStyle
import com.sixeyes.module.modules.render.jumpcircle.CircleTrigger
import com.sixeyes.module.modules.render.jumpcircle.JumpCircleInstance
import com.sixeyes.module.modules.render.jumpcircle.JumpCircleRenderConfig
import com.sixeyes.module.modules.render.jumpcircle.JumpCircleRenderer
import com.sixeyes.module.modules.render.trails.MovementTrailRenderConfig
import com.sixeyes.module.modules.render.trails.MovementTrailRenderer
import com.sixeyes.module.modules.render.trails.TrailColorMode
import com.sixeyes.module.modules.render.trails.TrailHeight
import com.sixeyes.module.modules.render.trails.TrailNode
import com.sixeyes.module.modules.render.trails.TrailStyle
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.ResourceKey
import net.minecraft.util.Mth
import net.minecraft.world.level.Level
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sqrt

object TrailsModule : Module(
    name = "Trails",
    category = RENDER,
    description = "Aesthetic 3D movement trails and splash circles upon jumping/landing",
    subCategory = SubCategory.COSMETIC
) {
    private const val MAX_ACTIVE_CIRCLES = 24
    private const val SPAWN_DEBOUNCE_MS = 75L
    private const val MIN_TRAIL_SAMPLE_DIST = 0.09
    private const val TELEPORT_RESET_DIST = 6.0

    // Jump Circles settings
    val jumpCircles by boolean(
        name = "Jump Circles",
        value = true,
        description = "Splash ripple circles upon jumping or landing"
    )

    internal val circleStyle by enum(
        name = "Circle Style",
        defaultValue = CircleStyle.RING,
        nameMapper = { it.displayName },
        description = "3D visual shape of jump circles",
        isVisible = { jumpCircles }
    )

    internal val circleTrigger by enum(
        name = "Circle Trigger",
        defaultValue = CircleTrigger.BOTH,
        nameMapper = { it.displayName },
        description = "When jump circles spawn: on Jump, Landing, or Both",
        isVisible = { jumpCircles }
    )

    internal val circleColorMode by enum(
        name = "Circle Color Mode",
        defaultValue = TrailColorMode.GRADIENT,
        nameMapper = { it.displayName },
        description = "Color mode for jump circles",
        isVisible = { jumpCircles }
    )

    val circleColor by color(
        name = "Circle Color",
        value = Color4b.fromHex("#D0BCFF"),
        description = "Primary color of jump ripples",
        isVisible = {
            jumpCircles &&
                (circleColorMode == TrailColorMode.CUSTOM || circleColorMode == TrailColorMode.GRADIENT)
        }
    )

    val circleSecondaryColor by color(
        name = "Circle Secondary Color",
        value = Color4b.fromHex("#79D5FF"),
        description = "Secondary gradient color of jump ripples",
        isVisible = { jumpCircles && circleColorMode == TrailColorMode.GRADIENT }
    )

    val circleMaxRadius by number(
        name = "Circle Radius",
        value = 1.6,
        min = 0.5,
        max = 3.5,
        step = 0.1,
        precision = 1,
        description = "Maximum radius of the splash circle",
        isVisible = { jumpCircles }
    )

    val circleDuration by number(
        name = "Circle Lifetime",
        value = 1000.0,
        min = 300.0,
        max = 3000.0,
        step = 50.0,
        precision = 0,
        unit = "ms",
        description = "Duration in milliseconds for circle to expand and fade",
        isVisible = { jumpCircles }
    )

    val circleThickness by number(
        name = "Circle Thickness",
        value = 0.12,
        min = 0.04,
        max = 0.40,
        step = 0.02,
        precision = 2,
        description = "Ring band width in blocks",
        isVisible = { jumpCircles }
    )

    val circleSpin by number(
        name = "Circle Spin",
        value = 1.2,
        min = 0.0,
        max = 4.0,
        step = 0.1,
        precision = 1,
        description = "Rotation and gradient flow speed",
        isVisible = { jumpCircles }
    )

    val circleGlow by boolean(
        name = "Circle Glow",
        value = true,
        description = "Soft radial bloom halo around circles",
        isVisible = { jumpCircles }
    )

    val circleInnerFill by boolean(
        name = "Inner Fill",
        value = false,
        description = "Translucent gradient fill inside the circle",
        isVisible = { jumpCircles }
    )

    // Movement Trails settings
    val trails by boolean(
        name = "Movement Trails",
        value = true,
        description = "Draw glowing 3D movement trail behind player"
    )

    internal val trailStyle by enum(
        name = "Trail Style",
        defaultValue = TrailStyle.RIBBON,
        nameMapper = { it.displayName },
        description = "3D visual style of the movement trail",
        isVisible = { trails }
    )

    internal val trailHeight by enum(
        name = "Trail Height",
        defaultValue = TrailHeight.WAIST,
        nameMapper = { it.displayName },
        description = "Vertical anchor along player height",
        isVisible = { trails }
    )

    internal val trailColorMode by enum(
        name = "Trail Color Mode",
        defaultValue = TrailColorMode.GRADIENT,
        nameMapper = { it.displayName },
        description = "Color mode for movement trail",
        isVisible = { trails }
    )

    val trailColor by color(
        name = "Trail Color",
        value = Color4b.fromHex("#BE8DFF"),
        description = "Primary color of the movement trail",
        isVisible = {
            trails &&
                (trailColorMode == TrailColorMode.CUSTOM || trailColorMode == TrailColorMode.GRADIENT)
        }
    )

    val trailSecondaryColor by color(
        name = "Trail Secondary Color",
        value = Color4b.fromHex("#79D5FF"),
        description = "Secondary gradient color of the movement trail",
        isVisible = { trails && trailColorMode == TrailColorMode.GRADIENT }
    )

    val trailDuration by number(
        name = "Trail Lifetime",
        value = 900.0,
        min = 200.0,
        max = 3000.0,
        step = 50.0,
        precision = 0,
        unit = "ms",
        description = "How long trail segments remain before fading out",
        isVisible = { trails }
    )

    val trailLength by number(
        name = "Trail Points",
        value = 48.0,
        min = 8.0,
        max = 160.0,
        step = 4.0,
        precision = 0,
        description = "Maximum number of trail segments kept behind player",
        isVisible = { trails }
    )

    val trailThickness by number(
        name = "Trail Thickness",
        value = 1.5,
        min = 0.4,
        max = 4.0,
        step = 0.1,
        precision = 1,
        description = "Width or size multiplier of the 3D trail",
        isVisible = { trails }
    )

    val trailSmooth by boolean(
        name = "Trail Smoothing",
        value = true,
        description = "Catmull-Rom spline smoothing on corners and jumps",
        isVisible = { trails }
    )

    val trailGlow by boolean(
        name = "Trail Glow",
        value = true,
        description = "Soft feathered glow aura around the trail",
        isVisible = { trails }
    )

    val trailFirstPerson by boolean(
        name = "First Person",
        value = true,
        description = "Render trail in first-person view (fades smoothly near camera)",
        isVisible = { trails }
    )

    private val circles = CopyOnWriteArrayList<JumpCircleInstance>()
    private val trailNodes = ArrayList<TrailNode>()

    private var groundInitialized = false
    private var wasOnGround = false
    private var airTicks = 0
    private var maxAirFallDistance = 0.0
    private var jumpedThisAirborne = false
    private var lastJumpSpawnMs = 0L
    private var lastLandSpawnMs = 0L
    private var spawnCounter = 0

    private var lastDimension: ResourceKey<Level>? = null
    private var trailCumulativeDist = 0.0

    override fun onEnable() {
        reset()
    }

    override fun onDisable() {
        reset()
    }

    override fun reset() {
        circles.clear()
        synchronized(trailNodes) {
            trailNodes.clear()
            trailCumulativeDist = 0.0
            lastDimension = null
        }
        groundInitialized = false
        wasOnGround = false
        airTicks = 0
        maxAirFallDistance = 0.0
        jumpedThisAirborne = false
        lastJumpSpawnMs = 0L
        lastLandSpawnMs = 0L
    }

    @Commando
    fun onJump(event: PlayerJumpEvent) {
        if (!isEnabled() || !jumpCircles) return
        if (circleTrigger == CircleTrigger.LANDING) return

        safeRun {
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastJumpSpawnMs < SPAWN_DEBOUNCE_MS) return@safeRun
            lastJumpSpawnMs = nowMs
            jumpedThisAirborne = true

            val pos = player.position()
            val y = resolveGroundY(level, pos.x, pos.y, pos.z)
            spawnCircle(pos.x, y, pos.z, isLanding = false)
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return
        safeRun {
            val nowMs = System.currentTimeMillis()
            val nowNs = System.nanoTime()

            if (!trails) {
                synchronized(trailNodes) {
                    if (trailNodes.isNotEmpty()) {
                        trailNodes.clear()
                        trailCumulativeDist = 0.0
                    }
                }
            }

            if (jumpCircles) {
                circles.removeIf { it.isExpired(nowNs) }

                val onGround = player.onGround()
                if (!groundInitialized) {
                    wasOnGround = onGround
                    airTicks = 0
                    maxAirFallDistance = 0.0
                    jumpedThisAirborne = false
                    groundInitialized = true
                } else {
                    val suppressed = player.isInWater ||
                        player.isInLava ||
                        player.onClimbable() ||
                        player.abilities.flying ||
                        player.isFallFlying

                    if (!onGround) {
                        if (suppressed) {
                            airTicks = 0
                            maxAirFallDistance = 0.0
                            jumpedThisAirborne = false
                        } else {
                            airTicks++
                            maxAirFallDistance = max(maxAirFallDistance, player.fallDistance)
                        }
                    } else {
                        if (!wasOnGround && !suppressed && circleTrigger != CircleTrigger.JUMP) {
                            val meaningfulLanding = maxAirFallDistance > 0.75 ||
                                airTicks >= 5 ||
                                (jumpedThisAirborne && airTicks >= 3)
                            if (meaningfulLanding && nowMs - lastLandSpawnMs >= SPAWN_DEBOUNCE_MS) {
                                lastLandSpawnMs = nowMs
                                val pos = player.position()
                                val y = resolveGroundY(level, pos.x, pos.y, pos.z)
                                spawnCircle(pos.x, y, pos.z, isLanding = true)
                            }
                        }
                        airTicks = 0
                        maxAirFallDistance = 0.0
                        jumpedThisAirborne = false
                    }
                    wasOnGround = onGround
                }
            }
        }
    }

    @Commando
    fun onWorldRender(event: RenderWorldEvent) {
        if (!isEnabled() || !inGame) return

        if (jumpCircles && circles.isNotEmpty()) {
            val circleConfig = JumpCircleRenderConfig(
                style = circleStyle,
                colorMode = circleColorMode,
                primaryColor = circleColor,
                secondaryColor = circleSecondaryColor,
                thickness = circleThickness.toFloat(),
                spinSpeed = circleSpin.toFloat(),
                glow = circleGlow,
                innerFill = circleInnerFill
            )
            JumpCircleRenderer.render(
                circles = circles,
                config = circleConfig,
                renderState = event.renderState,
                collector = event.collector,
                poseStack = event.poseStack
            )
        }

        if (trails) {
            safeRun {
                val nowNs = System.nanoTime()
                val partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)
                val renderPath = sampleAndSnapshotTrail(level, player.getPosition(partialTicks), player.isAlive && !player.isRemoved, nowNs)
                if (renderPath.size < 2) return@safeRun

                val trailConfig = MovementTrailRenderConfig(
                    style = trailStyle,
                    height = trailHeight,
                    colorMode = trailColorMode,
                    primaryColor = trailColor,
                    secondaryColor = trailSecondaryColor,
                    durationMs = trailDuration.toFloat(),
                    thicknessScale = trailThickness.toFloat(),
                    smooth = trailSmooth,
                    glow = trailGlow,
                    firstPerson = trailFirstPerson,
                    playerBbHeight = player.bbHeight
                )
                MovementTrailRenderer.render(
                    nodes = renderPath,
                    config = trailConfig,
                    renderState = event.renderState,
                    collector = event.collector,
                    poseStack = event.poseStack
                )
            }
        }
    }

    private fun sampleAndSnapshotTrail(
        level: ClientLevel,
        livePos: net.minecraft.world.phys.Vec3,
        canEmit: Boolean,
        nowNs: Long
    ): List<TrailNode> {
        val durationNs = (trailDuration * 1_000_000.0).toLong().coerceAtLeast(100_000_000L)
        val maxPts = trailLength.toInt().coerceAtLeast(8)
        val dim = level.dimension()

        synchronized(trailNodes) {
            if (lastDimension != null && lastDimension != dim) {
                trailNodes.clear()
                trailCumulativeDist = 0.0
            }
            lastDimension = dim

            while (trailNodes.isNotEmpty() && nowNs - trailNodes[0].createdNs > durationNs) {
                trailNodes.removeAt(0)
            }

            if (canEmit) {
                val last = trailNodes.lastOrNull()
                if (last == null) {
                    trailNodes.add(TrailNode(livePos.x, livePos.y, livePos.z, nowNs, trailCumulativeDist))
                } else {
                    val dist = dist3D(livePos.x - last.x, livePos.y - last.y, livePos.z - last.z)
                    if (dist > TELEPORT_RESET_DIST) {
                        trailNodes.clear()
                        trailCumulativeDist = 0.0
                        trailNodes.add(TrailNode(livePos.x, livePos.y, livePos.z, nowNs, 0.0))
                    } else if (dist >= MIN_TRAIL_SAMPLE_DIST) {
                        trailCumulativeDist += dist
                        trailNodes.add(TrailNode(livePos.x, livePos.y, livePos.z, nowNs, trailCumulativeDist))
                    }
                }
            }

            while (trailNodes.size > maxPts) {
                trailNodes.removeAt(0)
            }

            if (trailNodes.isEmpty()) return emptyList()

            val snapshot = ArrayList<TrailNode>(trailNodes.size + 1)
            snapshot.addAll(trailNodes)

            if (canEmit) {
                val last = trailNodes.last()
                val tipDist = dist3D(livePos.x - last.x, livePos.y - last.y, livePos.z - last.z)
                if (tipDist > 0.012 && tipDist <= TELEPORT_RESET_DIST) {
                    snapshot.add(
                        TrailNode(
                            livePos.x,
                            livePos.y,
                            livePos.z,
                            nowNs,
                            trailCumulativeDist + tipDist
                        )
                    )
                }
            }
            return snapshot
        }
    }

    private fun spawnCircle(x: Double, y: Double, z: Double, isLanding: Boolean) {
        val nowNs = System.nanoTime()
        val spinPhase = (spawnCounter++ % 8) * (PI / 4.0).toFloat()
        circles.add(
            JumpCircleInstance(
                x = x,
                y = y,
                z = z,
                startTimeNs = nowNs,
                maxRadius = circleMaxRadius.toFloat(),
                durationMs = circleDuration.toFloat(),
                isLanding = isLanding,
                initialSpinRad = spinPhase
            )
        )
        while (circles.size > MAX_ACTIVE_CIRCLES) {
            circles.removeAt(0)
        }
    }

    private fun resolveGroundY(level: ClientLevel, x: Double, y: Double, z: Double): Double {
        val bx = Mth.floor(x)
        val bz = Mth.floor(z)
        val baseY = Mth.floor(y - 0.01)
        var bestY: Double? = null

        for (dy in 1 downTo -1) {
            val pos = BlockPos(bx, baseY + dy, bz)
            val state = level.getBlockState(pos)
            if (state.isAir) continue
            val shape = state.getCollisionShape(level, pos)
            if (shape.isEmpty) continue

            val localMaxY = shape.max(Direction.Axis.Y)
            if (!localMaxY.isFinite()) continue
            val candidateY = pos.y + localMaxY
            if (candidateY in (y - 0.55)..(y + 0.12)) {
                if (bestY == null || candidateY > bestY) {
                    bestY = candidateY
                }
            }
        }
        return (bestY ?: y) + 0.014
    }

    private fun dist3D(dx: Double, dy: Double, dz: Double): Double = sqrt(dx * dx + dy * dy + dz * dz)
}
