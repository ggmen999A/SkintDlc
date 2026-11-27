package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.SpriteTextures
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.ArrayDeque
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

object HitParticlesModule : Module(
    name = "HitParticles",
    category = RENDER,
    description = "Skint hit particles with realistic bounce physics, trails, and custom textures",
    subCategory = SubCategory.COSMETIC
) {
    enum class TextureMode(val displayName: String) {
        SPARK("Spark"),
        STAR("Star"),
        HEART("Heart"),
        DOLLAR("Dollar"),
        SNOWFLAKE("Snowflake"),
        GLOW("Glow"),
        BALL("Ball")
    }

    enum class PhysicsMode(val displayName: String) {
        DROP("Drop"),
        FLY("Fly")
    }

    enum class ColorMode(val displayName: String) {
        THEME("Theme"),
        CUSTOM("Custom")
    }

    // Skint BaseSettings
    val textureMode by enum(
        name = "Texture",
        defaultValue = TextureMode.SPARK,
        nameMapper = { it.displayName },
        description = "Particle texture mode"
    )

    val physics by enum(
        name = "Physics",
        defaultValue = PhysicsMode.DROP,
        nameMapper = { it.displayName },
        description = "Movement physics: Drop (gravity & block bounce) or Fly"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = ColorMode.THEME,
        nameMapper = { it.displayName },
        description = "Color mode: Theme gradient or Custom"
    )

    val customColor by color(
        name = "Color",
        value = Color4b(255, 80, 180, 255),
        description = "Custom particle color",
        isVisible = { colorMode == ColorMode.CUSTOM }
    )

    val motion by number(
        name = "Motion",
        value = 0.30,
        min = 0.1,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "Initial burst velocity spread"
    )

    val count by number(
        name = "Count",
        value = 25.0,
        min = 5.0,
        max = 80.0,
        step = 1.0,
        precision = 0,
        description = "Number of particles spawned per hit"
    )

    val size by number(
        name = "Size",
        value = 0.20,
        min = 0.05,
        max = 0.50,
        step = 0.01,
        precision = 2,
        description = "World size of particles"
    )

    val lifeTime by number(
        name = "Life Time",
        value = 14.0,
        min = 2.0,
        max = 60.0,
        step = 1.0,
        precision = 0,
        description = "Base particle lifetime in ticks"
    )

    val spawnDuration by number(
        name = "Spawn Duration",
        value = 10.0,
        min = 0.0,
        max = 30.0,
        step = 1.0,
        precision = 0,
        description = "Fade-in animation duration in ticks"
    )

    val dyingDuration by number(
        name = "Dying Duration",
        value = 12.0,
        min = 0.0,
        max = 30.0,
        step = 1.0,
        precision = 0,
        description = "Fade-out animation duration in ticks"
    )

    val rotate by boolean(
        name = "Rotate",
        value = true,
        description = "Rotate particles in flight"
    )

    val trail by boolean(
        name = "Trail",
        value = true,
        description = "Draw glowing movement trail behind each particle"
    )

    val trailLength by number(
        name = "Trail Length",
        value = 5.0,
        min = 1.0,
        max = 20.0,
        step = 1.0,
        precision = 0,
        description = "Number of segments in particle trail",
        isVisible = { trail }
    )

    private fun textureAssetPath(mode: TextureMode): String = when (mode) {
        TextureMode.SPARK -> "particles/spark_${Random.nextInt(1, 5)}.png"
        TextureMode.STAR -> "particles/star.png"
        TextureMode.HEART -> "particles/heart.png"
        TextureMode.DOLLAR -> "particles/dollar.png"
        TextureMode.SNOWFLAKE -> "particles/snowflake.png"
        TextureMode.GLOW -> "particles/glow.png"
        TextureMode.BALL -> "particles/ball.png"
    }

    private class EvaParticle(
        var prevX: Double,
        var prevY: Double,
        var prevZ: Double,
        var x: Double,
        var y: Double,
        var z: Double,
        var motionX: Double,
        var motionY: Double,
        var motionZ: Double,
        val index: Int,
        val texPath: String,
        val size: Float,
        val dropPhysics: Boolean,
        val rotating: Boolean,
        val maxLifeTicks: Int,
        val spawnTicks: Float,
        val dyingTicks: Float,
        val hasTrail: Boolean,
        val maxTrailLen: Int
    ) {
        var ageTicks: Int = 0
        var rotation: Float = Random.nextFloat() * 360f - 180f
        var prevRotation: Float = rotation
        private val spinDir: Float = if (Random.nextBoolean()) 1f else -1f
        val rotateSpeed: Float = 20f
        val trailPoints = ArrayDeque<Vec3>()

        // Quintic out easing
        fun getAlpha(): Float {
            val current = ageTicks.toFloat()

            return when {
                current < spawnTicks -> {
                    val t = (current / spawnTicks.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
                    1f - (1f - t).pow(5)
                }
                current < (spawnTicks + maxLifeTicks) -> 1.0f
                else -> {
                    val dieElapsed = current - (spawnTicks + maxLifeTicks)
                    val t = (dieElapsed / dyingTicks.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
                    (1f - t).pow(5)
                }
            }.coerceIn(0f, 1f)
        }

        fun update(level: Level): Boolean {
            ageTicks++

            prevX = x
            prevY = y
            prevZ = z

            val halfSize = size.toDouble() * 0.5

            // Vertical collision check: bounce off floor/ceiling cleanly
            val nextY = y + motionY
            if (motionY <= 0.0 && isSolidBlock(level, x, nextY - halfSize - 0.05, z)) {
                motionY = kotlin.math.abs(motionY) / 1.1
                motionX /= 1.1
                motionZ /= 1.1
            } else if (motionY > 0.0 && isSolidBlock(level, x, nextY + halfSize + 0.05, z)) {
                motionY = -motionY / 1.1
            } else {
                y = nextY
                if (dropPhysics) {
                    motionY -= 0.02
                }
            }

            // Separate X and Z wall collision probes so hitting one wall only reflects that axis
            val nextX = x + motionX
            val xSign = if (motionX >= 0.0) 1.0 else -1.0
            if (isSolidBlock(level, nextX + xSign * (halfSize + 0.04), y, z)) {
                motionX = -motionX * 0.85
            } else {
                x = nextX
            }

            val nextZ = z + motionZ
            val zSign = if (motionZ >= 0.0) 1.0 else -1.0
            if (isSolidBlock(level, x, y, nextZ + zSign * (halfSize + 0.04))) {
                motionZ = -motionZ * 0.85
            } else {
                z = nextZ
            }

            prevRotation = rotation
            rotation += spinDir * rotateSpeed

            // Natural air drag
            val scale = 1.1
            motionX /= scale
            motionY /= scale
            motionZ /= scale

            // Trail points
            if (hasTrail) {
                trailPoints.addFirst(Vec3(x, y, z))
                while (trailPoints.size > maxTrailLen) {
                    trailPoints.removeLast()
                }
            }

            val totalDurationTicks = spawnTicks + maxLifeTicks + dyingTicks
            return ageTicks >= totalDurationTicks
        }

        private fun isSolidBlock(level: Level, px: Double, py: Double, pz: Double): Boolean {
            val pos = BlockPos.containing(px, py, pz)
            val state = level.getBlockState(pos)
            if (state.isAir) return false
            val block = state.block
            if (block == Blocks.WATER || block == Blocks.LAVA) return false
            return state.isSolid
        }
    }

    private val particles = CopyOnWriteArrayList<EvaParticle>()

    override fun onEnable() {
        particles.clear()
    }

    override fun onDisable() {
        particles.clear()
    }

    override fun reset() {
        particles.clear()
    }

    fun onHit(target: LivingEntity) {
        if (!isEnabled()) return
        val num = count.toInt()
        val m = motion.toFloat()
        val pSize = size.toFloat()
        val baseLife = lifeTime.toInt()
        val spawnDur = spawnDuration.toFloat()
        val dyingDur = dyingDuration.toFloat()
        val isDrop = physics == PhysicsMode.DROP
        val isRot = rotate
        val hasTr = trail
        val trLen = trailLength.toInt()

        val tx = target.x
        val ty = target.y + target.bbHeight * 0.5
        val tz = target.z

        for (i in 0 until num) {
            val texPath = textureAssetPath(textureMode)

            val randLife = Random.nextInt(baseLife.coerceAtLeast(1) / 2, baseLife.coerceAtLeast(2) + 1)
            val vx = Random.nextDouble(-m.toDouble(), m.toDouble())
            val vy = Random.nextDouble(-m.toDouble(), m.toDouble())
            val vz = Random.nextDouble(-m.toDouble(), m.toDouble())

            particles.add(
                EvaParticle(
                    prevX = tx,
                    prevY = ty,
                    prevZ = tz,
                    x = tx + Random.nextDouble(-0.1, 0.1),
                    y = ty + Random.nextDouble(-0.1, 0.1),
                    z = tz + Random.nextDouble(-0.1, 0.1),
                    motionX = vx,
                    motionY = vy,
                    motionZ = vz,
                    index = particles.size + i,
                    texPath = texPath,
                    size = pSize,
                    dropPhysics = isDrop,
                    rotating = isRot,
                    maxLifeTicks = randLife,
                    spawnTicks = spawnDur,
                    dyingTicks = dyingDur,
                    hasTrail = hasTr,
                    maxTrailLen = trLen
                )
            )
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled() || particles.isEmpty()) return
        safeRun {
            val level = mc.level ?: return@safeRun
            particles.removeIf { it.update(level) }
        }
    }

    private fun resolveColor(index: Int, alpha: Float): Color4b {
        return when (colorMode) {
            ColorMode.CUSTOM -> customColor.alpha((customColor.a * alpha).toInt().coerceIn(0, 255))
            ColorMode.THEME -> {
                // Skint UIColors gradient(index * 90)
                val t = ((index * 90L + System.currentTimeMillis() * 0.2) % 360L) / 360.0
                val c1 = M3Theme.currentPrimary
                val c2 = M3Theme.currentSecondary
                val r = (c1.r * (1.0 - t) + c2.r * t).toInt().coerceIn(0, 255)
                val g = (c1.g * (1.0 - t) + c2.g * t).toInt().coerceIn(0, 255)
                val b = (c1.b * (1.0 - t) + c2.b * t).toInt().coerceIn(0, 255)
                Color4b(r, g, b, (255f * alpha).toInt().coerceIn(0, 255))
            }
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled() || !inGame || particles.isEmpty()) return
        safeRun {
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun
            val camPos = camera.position()
            val guiH = mc.window.guiScaledHeight.toFloat()

            val matrix = MatrixControl.matrix4fStack
            val partialTicks = event.partialTicks

            for (p in particles) {
                val alpha = p.getAlpha()
                if (alpha <= 0.02f) continue

                val interpX = p.prevX + (p.x - p.prevX) * partialTicks
                val interpY = p.prevY + (p.y - p.prevY) * partialTicks
                val interpZ = p.prevZ + (p.z - p.prevZ) * partialTicks

                val screen = ProjectionUtil.worldToScreen(interpX, interpY, interpZ) ?: continue
                val col = resolveColor(p.index, alpha)

                // 1. Render Skint Particle Trail
                if (p.hasTrail && p.trailPoints.size >= 2) {
                    var prevTrailScreen: org.joml.Vector3f? = screen
                    var step = 0
                    for (tp in p.trailPoints) {
                        val trailScreen = ProjectionUtil.worldToScreen(tp.x, tp.y, tp.z)
                        if (prevTrailScreen != null && trailScreen != null) {
                            val trailFade = (1f - (step.toFloat() / p.maxTrailLen.toFloat())).coerceIn(0.1f, 1f) * alpha
                            val trailColor = col.alpha((col.a * trailFade).toInt().coerceIn(0, 255))

                            RenderUtils.line(
                                matrix = matrix,
                                x1 = prevTrailScreen.x,
                                y1 = prevTrailScreen.y,
                                x2 = trailScreen.x,
                                y2 = trailScreen.y,
                                thickness = 1.5f * trailFade,
                                color = trailColor,
                                pipeline = ClientRenderPipeline.HUD_RECT
                            )
                        }
                        prevTrailScreen = trailScreen
                        step++
                    }
                }

                // 2. Render Particle Billboard Texture scaled cleanly by camera distance (OpenGL + Vulkan)
                val dx = interpX - camPos.x
                val dy = interpY - camPos.y
                val dz = interpZ - camPos.z
                val dist = sqrt(dx * dx + dy * dy + dz * dz).toFloat().coerceAtLeast(0.5f)
                val pixSize = (p.size * (guiH * 0.72f / dist) * alpha).coerceIn(1.5f, 128f)
                val interpRot = p.prevRotation + (p.rotation - p.prevRotation) * partialTicks

                SpriteTextures.drawCentered(
                    matrix = matrix,
                    path = p.texPath,
                    centerX = screen.x,
                    centerY = screen.y,
                    width = pixSize,
                    height = pixSize,
                    tint = col,
                    rotationDeg = if (p.rotating) interpRot else 0f,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )
            }
        }
    }
}
