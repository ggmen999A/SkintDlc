package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.other.NameProtectModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.tags.FluidTags
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.arrow.AbstractArrow
import net.minecraft.world.entity.projectile.arrow.ThrownTrident
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle
import net.minecraft.world.item.BowItem
import net.minecraft.world.item.CrossbowItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import sweetie.evaware.flora.api.Commando
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

object PredictionsModule : Module(
    name = "Predictions",
    category = RENDER,
    description = "Predicts trajectories and landing points for pearls, arrows, potions, and tridents",
    subCategory = SubCategory.ESP
) {
    val activeProjectiles by boolean(
        name = "Active Projectiles",
        value = true,
        description = "Predict landing trajectories of thrown projectiles currently in the air"
    )

    val heldPreview by boolean(
        name = "Held Preview",
        value = true,
        description = "Preview trajectory of the pearl, bow, potion, or trident in your hands"
    )

    val projectTypes by multiMode(
        name = "Types",
        value = setOf("Pearls", "Arrows", "Potions", "Tridents"),
        modes = listOf("Pearls", "Arrows", "Potions", "Tridents", "Other"),
        description = "Which projectile types to simulate"
    )

    val showLabels by boolean(
        name = "Landing Labels",
        value = true,
        description = "Show flight time & owner badge at the predicted landing spot"
    )

    val lineWidth by number(
        name = "Line Width",
        value = 1.6,
        min = 0.75,
        max = 4.0,
        step = 0.25,
        precision = 2,
        description = "Thickness of trajectory lines"
    )

    val useThemeColor by boolean(
        name = "Theme Color",
        value = false,
        description = "Use the current M3 theme accent instead of type-specific colors"
    )

    val pearlColor by color(
        name = "Pearl Color",
        value = Color4b(190, 95, 255, 235),
        isVisible = { !useThemeColor },
        description = "Trajectory color for Ender Pearls"
    )

    val arrowColor by color(
        name = "Arrow Color",
        value = Color4b(255, 195, 70, 230),
        isVisible = { !useThemeColor },
        description = "Trajectory color for Arrows & Tridents"
    )

    val potionColor by color(
        name = "Potion Color",
        value = Color4b(90, 215, 255, 230),
        isVisible = { !useThemeColor },
        description = "Trajectory color for Splash & Lingering Potions"
    )

    private const val MAX_SIMULATION_TICKS = 150
    private const val DEG_TO_RAD = (Math.PI / 180.0)

    internal data class PhysicsProfile(
        val gravity: Double,
        val airDrag: Double,
        val waterDrag: Double,
        val arrowOrder: Boolean
    )

    private data class SimulationResult(
        val points: List<Vec3>,
        val landingPoint: Vec3?,
        val flightTicks: Int,
        val hitEntity: Boolean
    )

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled() || !inGame) return
        safeRun {
            val level = mc.level ?: return@safeRun
            val localPlayer = mc.player ?: return@safeRun
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun

            val partialTicks = event.partialTicks

            if (activeProjectiles) {
                for (entity in level.entitiesForRendering()) {
                    renderActiveProjectile(level, entity, partialTicks)
                }
            }

            if (heldPreview && !localPlayer.isSpectator) {
                renderHeldPreview(level, localPlayer, partialTicks)
            }
        }
    }

    private fun renderActiveProjectile(level: ClientLevel, entity: Entity, partialTicks: Float) {
        val (typeKey, profile, baseColor) = when (entity) {
            is ThrownEnderpearl -> Triple(
                "Pearls",
                PhysicsProfile(gravity = 0.03, airDrag = 0.99, waterDrag = 0.80, arrowOrder = false),
                resolveColor(pearlColor)
            )
            is ThrownTrident -> Triple(
                "Tridents",
                PhysicsProfile(gravity = 0.05, airDrag = 0.99, waterDrag = 0.99, arrowOrder = true),
                resolveColor(arrowColor)
            )
            is AbstractArrow -> Triple(
                "Arrows",
                PhysicsProfile(gravity = 0.05, airDrag = 0.99, waterDrag = 0.60, arrowOrder = true),
                resolveColor(arrowColor)
            )
            is AbstractThrownPotion -> Triple(
                "Potions",
                PhysicsProfile(gravity = 0.05, airDrag = 0.99, waterDrag = 0.80, arrowOrder = false),
                resolveColor(potionColor)
            )
            is ThrownExperienceBottle -> Triple(
                "Other",
                PhysicsProfile(gravity = 0.07, airDrag = 0.99, waterDrag = 0.80, arrowOrder = false),
                resolveColor(potionColor)
            )
            is Snowball, is ThrownEgg -> Triple(
                "Other",
                PhysicsProfile(gravity = 0.03, airDrag = 0.99, waterDrag = 0.80, arrowOrder = false),
                resolveColor(arrowColor)
            )
            else -> return
        }

        if (!projectTypes.contains(typeKey)) return

        // Skip stationary arrows/tridents already embedded in blocks
        if (entity is AbstractArrow && entity.deltaMovement.lengthSqr() < 1e-4 && entity.tickCount > 1) {
            return
        }

        val startPos = Vec3(
            Mth.lerp(partialTicks.toDouble(), entity.xo, entity.x),
            Mth.lerp(partialTicks.toDouble(), entity.yo, entity.y),
            Mth.lerp(partialTicks.toDouble(), entity.zo, entity.z)
        )
        val sim = simulateTrajectory(level, startPos, entity.deltaMovement, profile, checkEntities = entity !is ThrownEnderpearl)
        if (sim.points.size < 2) return

        val owner = (entity as? net.minecraft.world.entity.projectile.Projectile)?.owner
        val ownerName = owner?.let {
            if (it is Player && it !== mc.player) {
                val raw = it.name.string
                if (NameProtectModule.isEnabled() && NameProtectModule.hideInTags) {
                    NameProtectModule.protectName(raw)
                } else {
                    raw
                }
            } else null
        }

        val color = if (entity is ThrownEnderpearl && owner is Player && FriendManager.isFriend(owner)) {
            Color4b(90, 255, 130, 235)
        } else {
            baseColor
        }

        val label = if (showLabels && sim.landingPoint != null) {
            val sec = sim.flightTicks / 20.0
            val timeStr = String.format(Locale.US, "%.1fs", sec)
            when {
                ownerName != null -> "$ownerName • $timeStr"
                entity is ThrownEnderpearl -> "Pearl • $timeStr"
                else -> timeStr
            }
        } else null

        drawTrajectory(sim, color, label, isPreview = false)
    }

    private fun renderHeldPreview(level: ClientLevel, localPlayer: Player, partialTicks: Float) {
        val (stack, isMainHand) = findPreviewStack(localPlayer) ?: return

        val params = resolveHeldItemParams(localPlayer, stack) ?: return
        if (!projectTypes.contains(params.typeKey)) return

        val yaw = Mth.lerp(partialTicks, localPlayer.yRotO, localPlayer.yRot)
        val pitch = Mth.lerp(partialTicks, localPlayer.xRotO, localPlayer.xRot)

        val eyePos = localPlayer.getEyePosition(partialTicks)
        val spawnPos = Vec3(eyePos.x, eyePos.y - 0.1, eyePos.z)

        // Slight visual right/left offset only for the first drawn point so arc emerges neatly from the hand
        val yawRad = yaw * DEG_TO_RAD
        val handSign = if (isMainHand) 1.0 else -1.0
        val visualOffset = Vec3(
            -cos(yawRad) * 0.16 * handSign,
            -0.04,
            -sin(yawRad) * 0.16 * handSign
        )

        val initVel = computeInitialVelocity(
            yaw = yaw,
            pitch = pitch,
            pitchOffset = params.pitchOffset,
            speed = params.speed,
            shooterVel = localPlayer.deltaMovement,
            shooterOnGround = localPlayer.onGround()
        )

        val sim = simulateTrajectory(level, spawnPos, initVel, params.profile, checkEntities = true)
        if (sim.points.size < 2) return

        val adjustedPoints = ArrayList<Vec3>(sim.points.size)
        adjustedPoints.add(sim.points[0].add(visualOffset))
        for (i in 1 until sim.points.size) {
            // Smoothly blend visual hand offset back to true physics arc over the first 4 ticks
            if (i <= 3) {
                val t = 1.0 - (i / 4.0)
                adjustedPoints.add(sim.points[i].add(visualOffset.scale(t)))
            } else {
                adjustedPoints.add(sim.points[i])
            }
        }

        val visualSim = sim.copy(points = adjustedPoints)
        val label = if (showLabels && visualSim.landingPoint != null) {
            String.format(Locale.US, "%.1fs", visualSim.flightTicks / 20.0)
        } else null

        drawTrajectory(visualSim, resolveColor(params.baseColor), label, isPreview = true)
    }

    private data class HeldItemParams(
        val typeKey: String,
        val speed: Double,
        val pitchOffset: Float,
        val profile: PhysicsProfile,
        val baseColor: Color4b
    )

    private fun findPreviewStack(player: Player): Pair<ItemStack, Boolean>? {
        if (player.isUsingItem) {
            val active = player.useItem
            if (active.`is`(Items.BOW) || active.`is`(Items.TRIDENT)) {
                return active to (player.usedItemHand == net.minecraft.world.InteractionHand.MAIN_HAND)
            }
        }
        val main = player.mainHandItem
        if (isPassivePreviewItem(main)) return main to true
        val off = player.offhandItem
        if (isPassivePreviewItem(off)) return off to false
        return null
    }

    private fun isPassivePreviewItem(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        return stack.`is`(Items.ENDER_PEARL) ||
            stack.`is`(Items.SPLASH_POTION) ||
            stack.`is`(Items.LINGERING_POTION) ||
            stack.`is`(Items.EXPERIENCE_BOTTLE) ||
            stack.`is`(Items.SNOWBALL) ||
            stack.`is`(Items.EGG) ||
            (stack.`is`(Items.CROSSBOW) && CrossbowItem.isCharged(stack))
    }

    private fun resolveHeldItemParams(player: Player, stack: ItemStack): HeldItemParams? {
        return when {
            stack.`is`(Items.ENDER_PEARL) -> HeldItemParams(
                typeKey = "Pearls",
                speed = 1.5,
                pitchOffset = 0f,
                profile = PhysicsProfile(0.03, 0.99, 0.80, arrowOrder = false),
                baseColor = pearlColor
            )
            stack.`is`(Items.SPLASH_POTION) || stack.`is`(Items.LINGERING_POTION) -> HeldItemParams(
                typeKey = "Potions",
                speed = 0.5,
                pitchOffset = -20f,
                profile = PhysicsProfile(0.05, 0.99, 0.80, arrowOrder = false),
                baseColor = potionColor
            )
            stack.`is`(Items.EXPERIENCE_BOTTLE) -> HeldItemParams(
                typeKey = "Other",
                speed = 0.7,
                pitchOffset = -20f,
                profile = PhysicsProfile(0.07, 0.99, 0.80, arrowOrder = false),
                baseColor = potionColor
            )
            stack.`is`(Items.SNOWBALL) || stack.`is`(Items.EGG) -> HeldItemParams(
                typeKey = "Other",
                speed = 1.5,
                pitchOffset = 0f,
                profile = PhysicsProfile(0.03, 0.99, 0.80, arrowOrder = false),
                baseColor = arrowColor
            )
            stack.`is`(Items.BOW) -> {
                if (!player.isUsingItem || player.useItem !== stack) return null
                val power = BowItem.getPowerForTime(player.ticksUsingItem)
                if (power < 0.1f) return null
                HeldItemParams(
                    typeKey = "Arrows",
                    speed = (power * 3.0f).toDouble(),
                    pitchOffset = 0f,
                    profile = PhysicsProfile(0.05, 0.99, 0.60, arrowOrder = true),
                    baseColor = arrowColor
                )
            }
            stack.`is`(Items.CROSSBOW) -> {
                if (!CrossbowItem.isCharged(stack)) return null
                val charged = stack.get(DataComponents.CHARGED_PROJECTILES)
                val hasFirework = charged?.contains(Items.FIREWORK_ROCKET) == true
                if (hasFirework) return null
                HeldItemParams(
                    typeKey = "Arrows",
                    speed = 3.15,
                    pitchOffset = 0f,
                    profile = PhysicsProfile(0.05, 0.99, 0.60, arrowOrder = true),
                    baseColor = arrowColor
                )
            }
            stack.`is`(Items.TRIDENT) -> {
                if (!player.isUsingItem || player.useItem !== stack || player.ticksUsingItem < 10) return null
                HeldItemParams(
                    typeKey = "Tridents",
                    speed = 2.5,
                    pitchOffset = 0f,
                    profile = PhysicsProfile(0.05, 0.99, 0.99, arrowOrder = true),
                    baseColor = arrowColor
                )
            }
            else -> null
        }
    }

    internal fun computeInitialVelocity(
        yaw: Float,
        pitch: Float,
        pitchOffset: Float,
        speed: Double,
        shooterVel: Vec3,
        shooterOnGround: Boolean
    ): Vec3 {
        val dirX = -sin(yaw * DEG_TO_RAD) * cos(pitch * DEG_TO_RAD)
        val dirY = -sin((pitch + pitchOffset) * DEG_TO_RAD)
        val dirZ = cos(yaw * DEG_TO_RAD) * cos(pitch * DEG_TO_RAD)

        val norm = Vec3(dirX, dirY, dirZ).normalize().scale(speed)
        return Vec3(
            norm.x + shooterVel.x,
            norm.y + if (shooterOnGround) 0.0 else shooterVel.y,
            norm.z + shooterVel.z
        )
    }

    internal fun stepPhysics(pos: Vec3, vel: Vec3, inWater: Boolean, profile: PhysicsProfile): Pair<Vec3, Vec3> {
        val drag = if (inWater) profile.waterDrag else profile.airDrag
        return if (profile.arrowOrder) {
            val nextPos = pos.add(vel)
            val nextVel = vel.scale(drag).add(0.0, -profile.gravity, 0.0)
            nextPos to nextVel
        } else {
            // ThrowableProjectile: applyGravity -> applyInertia -> move
            val afterGrav = vel.add(0.0, -profile.gravity, 0.0)
            val nextVel = afterGrav.scale(drag)
            val nextPos = pos.add(nextVel)
            nextPos to nextVel
        }
    }

    private fun simulateTrajectory(
        level: ClientLevel,
        startPos: Vec3,
        startVel: Vec3,
        profile: PhysicsProfile,
        checkEntities: Boolean
    ): SimulationResult {
        val points = ArrayList<Vec3>(48)
        points.add(startPos)

        var pos = startPos
        var vel = startVel
        var landingPoint: Vec3? = null
        var hitEntity = false
        var ticks = 0

        val localPlayer = mc.player
        val collisionContext = CollisionContext.empty()

        for (tick in 1..MAX_SIMULATION_TICKS) {
            ticks = tick
            val inWater = level.getFluidState(BlockPos.containing(pos)).`is`(FluidTags.WATER)

            val (stepNextPos, stepNextVel) = stepPhysics(pos, vel, inWater, profile)

            val blockHit = level.clip(
                ClipContext(pos, stepNextPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, collisionContext)
            )

            var bestHitPos = if (blockHit.type != HitResult.Type.MISS) blockHit.location else null
            var bestDistSqr = bestHitPos?.distanceToSqr(pos) ?: Double.MAX_VALUE

            if (checkEntities) {
                for (entity in level.entitiesForRendering()) {
                    if (entity === localPlayer || !entity.isAlive || !entity.isPickable) continue
                    val box = entity.boundingBox.inflate(0.3)
                    val clip = box.clip(pos, bestHitPos ?: stepNextPos)
                    if (clip.isPresent) {
                        val d = pos.distanceToSqr(clip.get())
                        if (d < bestDistSqr) {
                            bestDistSqr = d
                            bestHitPos = clip.get()
                            hitEntity = true
                        }
                    }
                }
            }

            if (bestHitPos != null) {
                points.add(bestHitPos)
                landingPoint = bestHitPos
                break
            }

            points.add(stepNextPos)
            pos = stepNextPos
            vel = stepNextVel
            if (pos.y < level.minY - 16) break
        }

        return SimulationResult(points, landingPoint, ticks, hitEntity)
    }

    private fun resolveColor(base: Color4b): Color4b {
        return if (useThemeColor) M3Theme.current.primary.with(a = base.a) else base
    }

    private fun drawTrajectory(
        sim: SimulationResult,
        color: Color4b,
        label: String?,
        isPreview: Boolean
    ) {
        val matrix = MatrixControl.matrix4fStack
        val thickness = lineWidth.toFloat()
        val lineAlpha = if (isPreview) (color.a * 0.78f).toInt().coerceIn(40, 255) else color.a
        val drawColor = color.with(a = lineAlpha)
        val shadowColor = Color4b(0, 0, 0, (lineAlpha * 0.35f).toInt())

        var prevScreen = ProjectionUtil.worldToScreen(sim.points[0])
        for (i in 1 until sim.points.size) {
            val curScreen = ProjectionUtil.worldToScreen(sim.points[i])
            if (prevScreen != null && curScreen != null) {
                RenderUtils.line(
                    matrix = matrix,
                    x1 = prevScreen.x,
                    y1 = prevScreen.y,
                    x2 = curScreen.x,
                    y2 = curScreen.y,
                    thickness = thickness + 1.4f,
                    color = shadowColor,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )
                RenderUtils.line(
                    matrix = matrix,
                    x1 = prevScreen.x,
                    y1 = prevScreen.y,
                    x2 = curScreen.x,
                    y2 = curScreen.y,
                    thickness = thickness,
                    color = drawColor,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )
            }
            prevScreen = curScreen
        }

        val hit = sim.landingPoint ?: return
        val markerColor = if (sim.hitEntity) Color4b(255, 85, 85, 240) else color

        // 3D flat landing ring (diamond/octagon) projected onto screen
        val r = 0.32
        val corners = listOf(
            Vec3(hit.x + r, hit.y + 0.03, hit.z),
            Vec3(hit.x, hit.y + 0.03, hit.z + r),
            Vec3(hit.x - r, hit.y + 0.03, hit.z),
            Vec3(hit.x, hit.y + 0.03, hit.z - r)
        )
        val projectedCorners = corners.map { ProjectionUtil.worldToScreen(it) }
        for (i in corners.indices) {
            val a = projectedCorners[i] ?: continue
            val b = projectedCorners[(i + 1) % corners.size] ?: continue
            RenderUtils.line(
                matrix = matrix,
                x1 = a.x,
                y1 = a.y,
                x2 = b.x,
                y2 = b.y,
                thickness = thickness + 0.5f,
                color = markerColor,
                pipeline = ClientRenderPipeline.HUD_RECT
            )
        }

        val hitScreen = ProjectionUtil.worldToScreen(hit.add(0.0, 0.2, 0.0)) ?: return
        if (label != null) {
            val font = Fonts.google_sans_medium
            val fontSize = 8.5f
            val padX = 5.0f
            val padY = 2.5f
            val textW = font.width(label, fontSize)
            val boxW = textW + padX * 2f
            val boxH = fontSize + padY * 2f
            val bx = hitScreen.x - boxW * 0.5f
            val by = hitScreen.y - boxH - 4f
            val palette = M3Theme.current

            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = bx,
                y = by,
                width = boxW,
                height = boxH,
                color = palette.surface.with(a = 215),
                radius = 3.5f,
                borderWidth = 0.8f,
                borderColor = markerColor.with(a = 175),
                pipeline = ClientRenderPipeline.HUD_RECT
            )
            font.drawString(
                matrix = matrix,
                text = label,
                x = bx + padX,
                y = by + padY,
                size = fontSize,
                color = palette.onSurface,
                shadow = false,
                pipeline = ClientRenderPipeline.HUD_TEXT
            )
        }
    }
}
