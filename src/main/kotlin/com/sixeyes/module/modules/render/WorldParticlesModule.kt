package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.SpriteTextures
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.event.events.RenderWorldEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.render.trails.TrailColorMode
import com.sixeyes.module.modules.render.trails.TrailRenderSupport
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.util.Mth
import net.minecraft.world.level.Level
import org.joml.Quaternionfc
import org.joml.Vector3f
import sweetie.evaware.flora.api.Commando
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object WorldParticlesModule : Module(
    name = "WorldParticles",
    category = RENDER,
    description = "Spawns atmospheric 3D particles floating, falling, rising or orbiting around you in world space",
    subCategory = SubCategory.COSMETIC
) {
    private const val FULL_BRIGHT = 15728880
    private const val TICK_DT_SEC = 0.05f
    private const val TWO_PI = (PI * 2.0).toFloat()
    private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    private const val GLOW_TEXTURE = "particles/glow.png"

    enum class ParticleShape(val displayName: String, internal val textures: Array<String>) {
        FIREFLY("Firefly", arrayOf("particles/glow.png")),
        SNOWFLAKE("Snowflake", arrayOf("particles/snowflake.png")),
        SAKURA("Sakura", arrayOf("targetesp/sakura_petal.png")),
        SAKURA_FLOWER("Sakura Flower", arrayOf("targetesp/sakura.png")),
        STAR("Star", arrayOf("particles/star.png")),
        SPARK("Spark", arrayOf("particles/spark_1.png", "particles/spark_2.png", "particles/spark_3.png", "particles/spark_4.png")),
        HEART("Heart", arrayOf("particles/heart.png")),
        DOLLAR("Dollar", arrayOf("particles/dollar.png")),
        SHURIKEN("Shuriken", arrayOf("targetesp/shuriken.png")),
        ORB("Orb", emptyArray());

        override fun toString(): String = displayName
    }

    enum class PhysicsMode(val displayName: String) {
        FLOAT("Float"),
        FALL("Fall"),
        RISE("Rise"),
        ORBIT("Orbit");

        override fun toString(): String = displayName
    }

    enum class ColorMode(val displayName: String, internal val trailMode: TrailColorMode) {
        THEME("Theme", TrailColorMode.THEME),
        GRADIENT("Gradient", TrailColorMode.GRADIENT),
        CUSTOM("Custom", TrailColorMode.CUSTOM),
        RAINBOW("Rainbow", TrailColorMode.RAINBOW);

        override fun toString(): String = displayName
    }

    val shape by enum(
        name = "Shape",
        defaultValue = ParticleShape.FIREFLY,
        description = "Visual sprite or procedural glow orb style"
    )

    val physics by enum(
        name = "Physics",
        defaultValue = PhysicsMode.FLOAT,
        description = "Ambient movement behavior of particles"
    )

    val count by number(
        name = "Count",
        value = 85.0,
        min = 10.0,
        max = 250.0,
        step = 5.0,
        precision = 0,
        description = "Target number of active particles around you"
    )

    val spawnRadius by number(
        name = "Spawn Radius",
        value = 16.0,
        min = 4.0,
        max = 40.0,
        step = 1.0,
        precision = 0,
        unit = "m",
        description = "Horizontal spawn and activity radius around the player"
    )

    val heightSpread by number(
        name = "Height Spread",
        value = 10.0,
        min = 2.0,
        max = 24.0,
        step = 1.0,
        precision = 0,
        unit = "m",
        description = "Vertical spawn span around the player"
    )

    val size by number(
        name = "Size",
        value = 0.22,
        min = 0.05,
        max = 0.80,
        step = 0.01,
        precision = 2,
        unit = "m",
        description = "World-space radius of each particle"
    )

    val speed by number(
        name = "Speed",
        value = 1.0,
        min = 0.1,
        max = 3.0,
        step = 0.1,
        precision = 1,
        unit = "x",
        description = "Movement and drift speed multiplier"
    )

    val lifetime by number(
        name = "Lifetime",
        value = 5.5,
        min = 1.0,
        max = 15.0,
        step = 0.5,
        precision = 1,
        unit = "s",
        description = "Average lifespan of a particle"
    )

    val spinSpeed by number(
        name = "Spin Speed",
        value = 40.0,
        min = 0.0,
        max = 180.0,
        step = 5.0,
        precision = 0,
        unit = "deg",
        isVisible = { shape != ParticleShape.FIREFLY && shape != ParticleShape.ORB },
        description = "Billboard roll speed"
    )

    val glow by boolean(
        name = "Glow",
        value = true,
        description = "Render a soft emissive halo behind every particle"
    )

    val blockCollide by boolean(
        name = "Block Collide",
        value = true,
        description = "Bounce or rest gently against solid blocks instead of passing through terrain"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = ColorMode.THEME,
        description = "How particle colors are selected"
    )

    val primaryColor by color(
        name = "Color 1",
        value = Color4b(140, 215, 255, 225),
        isVisible = { colorMode == ColorMode.CUSTOM || colorMode == ColorMode.GRADIENT }
    )

    val secondaryColor by color(
        name = "Color 2",
        value = Color4b(235, 130, 255, 225),
        isVisible = { colorMode == ColorMode.GRADIENT }
    )

    val alpha by number(
        name = "Alpha",
        value = 0.85,
        min = 0.10,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "Overall particle opacity"
    )

    private class AmbientParticle(
        var x: Double,
        var y: Double,
        var z: Double,
        var prevX: Double,
        var prevY: Double,
        var prevZ: Double,
        var vx: Double,
        var vy: Double,
        var vz: Double,
        var ageSec: Float,
        val maxLifeSec: Float,
        var angleDeg: Float,
        var prevAngleDeg: Float,
        val angularVelDeg: Float,
        val sizeScale: Float,
        val phase: Float,
        val colorSeed: Float,
        val textureVariant: Int,
        var anchorX: Double,
        var anchorZ: Double,
        var orbitRadius: Double,
        var orbitAngle: Float
    )

    private data class RenderParticle(
        val relX: Float,
        val relY: Float,
        val relZ: Float,
        val radius: Float,
        val angleRad: Float,
        val alpha: Float,
        val pulse: Float,
        val color: Color4b,
        val texturePath: String?
    )

    private val particles = ArrayList<AmbientParticle>(256)
    private val probePos = BlockPos.MutableBlockPos()
    private var lastDimension: ResourceKey<Level>? = null
    private var lastShape: ParticleShape? = null

    private fun clearParticles(resetShape: Boolean = false) {
        synchronized(particles) {
            particles.clear()
        }
        lastDimension = null
        if (resetShape) {
            lastShape = shape
        }
    }

    override fun onEnable() {
        super.onEnable()
        clearParticles(resetShape = true)
    }

    override fun onDisable() {
        super.onDisable()
        clearParticles()
    }

    override fun reset() {
        super.reset()
        clearParticles()
    }

    override fun onWorldChange() {
        super.onWorldChange()
        clearParticles()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled() || !inGame) return
        safeRun {
            val level = mc.level ?: return@safeRun
            val player = mc.player ?: return@safeRun
            val dim = level.dimension()

            val currentShape = shape
            if (lastDimension != dim || lastShape != currentShape) {
                synchronized(particles) {
                    particles.clear()
                }
                lastDimension = dim
                lastShape = currentShape
            }

            val maxCount = count.toInt().coerceIn(10, 250)
            val radius = spawnRadius.toFloat().coerceAtLeast(4f)
            val vSpread = heightSpread.toFloat().coerceAtLeast(2f)
            val maxDistSq = (radius * 1.45f) * (radius * 1.45f)
            val speedMult = speed.toFloat().coerceAtLeast(0.05f)
            val mode = physics
            val collide = blockCollide
            val spin = spinSpeed.toFloat()

            synchronized(particles) {
                val it = particles.iterator()
                while (it.hasNext()) {
                    val p = it.next()
                    p.prevX = p.x
                    p.prevY = p.y
                    p.prevZ = p.z
                    p.prevAngleDeg = p.angleDeg
                    p.ageSec += TICK_DT_SEC

                    if (p.ageSec >= p.maxLifeSec) {
                        it.remove()
                        continue
                    }

                    val dx = (p.x - player.x).toFloat()
                    val dy = (p.y - (player.y + 1.0)).toFloat()
                    val dz = (p.z - player.z).toFloat()
                    if (dx * dx + dz * dz > maxDistSq || kotlin.math.abs(dy) > vSpread * 1.75f + 4f) {
                        it.remove()
                        continue
                    }

                    stepParticlePhysics(p, mode, speedMult, spin, collide, level)
                }

                val deficit = maxCount - particles.size
                if (deficit > 0) {
                    val spawnBudget = max(2, maxCount / 14).coerceAtMost(deficit)
                    for (i in 0 until spawnBudget) {
                        val spawned = trySpawnParticle(level, player.x, player.y + 1.0, player.z, radius, vSpread, mode, spin, currentShape)
                        if (spawned != null) {
                            particles.add(spawned)
                        }
                    }
                }
            }
        }
    }

    @Commando
    fun onRenderWorld(event: RenderWorldEvent) {
        if (!isEnabled() || !inGame) return
        safeRun {
            val cam = event.renderState.cameraRenderState
            if (!cam.initialized) return@safeRun
            val camPos = cam.pos
            val pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)
            val timeSec = (System.nanoTime() / 1_000_000_000.0).toFloat()

            val currentShape = shape
            val baseSize = size.toFloat()
            val masterAlpha = alpha.toFloat().coerceIn(0.05f, 1.0f)
            val cMode = colorMode.trailMode
            val c1 = primaryColor
            val c2 = secondaryColor
            val useSpin = currentShape != ParticleShape.FIREFLY && currentShape != ParticleShape.ORB
            val renderList = ArrayList<RenderParticle>(256)

            synchronized(particles) {
                if (particles.isEmpty()) return@safeRun
                for (p in particles) {
                    val wx = Mth.lerp(pt.toDouble(), p.prevX, p.x)
                    val wy = Mth.lerp(pt.toDouble(), p.prevY, p.y)
                    val wz = Mth.lerp(pt.toDouble(), p.prevZ, p.z)
                    val relX = (wx - camPos.x).toFloat()
                    val relY = (wy - camPos.y).toFloat()
                    val relZ = (wz - camPos.z).toFloat()

                    val distSq = relX * relX + relY * relY + relZ * relZ
                    if (distSq < 0.04f) continue
                    val nearFade = TrailRenderSupport.smoothstep(0.25f, 1.35f, sqrt(distSq))

                    val lifeFrac = ((p.ageSec + pt * TICK_DT_SEC) / p.maxLifeSec).coerceIn(0f, 1f)
                    val fadeIn = TrailRenderSupport.smoothstep(0f, 0.16f, lifeFrac)
                    val fadeOut = 1f - TrailRenderSupport.smoothstep(0.72f, 1.0f, lifeFrac)
                    val pulse = 0.72f + 0.28f * sin(timeSec * 2.8f + p.phase)
                    val effAlpha = (masterAlpha * fadeIn * fadeOut * nearFade * if (currentShape == ParticleShape.FIREFLY) pulse else 1f)
                        .coerceIn(0f, 1f)
                    if (effAlpha <= 0.01f) continue

                    val resolvedColor = TrailRenderSupport.resolveColor(
                        mode = cMode,
                        primaryColor = c1,
                        secondaryColor = c2,
                        phaseAngle = p.colorSeed * TWO_PI,
                        timeSec = timeSec * 0.6f,
                        saturation = 0.82f
                    )

                    val angleRad = if (useSpin) Mth.lerp(pt, p.prevAngleDeg, p.angleDeg) * DEG_TO_RAD else 0f
                    val texPath = currentShape.textures.getOrNull(p.textureVariant)

                    renderList.add(
                        RenderParticle(
                            relX = relX,
                            relY = relY,
                            relZ = relZ,
                            radius = baseSize * p.sizeScale * (0.75f + 0.25f * fadeIn),
                            angleRad = angleRad,
                            alpha = effAlpha,
                            pulse = pulse,
                            color = resolvedColor,
                            texturePath = texPath
                        )
                    )
                }
            }

            if (renderList.isEmpty()) return@safeRun

            submitParticleBatches(
                renderList = renderList,
                camOrientation = cam.orientation,
                useGlow = glow,
                shape = currentShape,
                collector = event.collector,
                poseStack = event.poseStack
            )
        }
    }

    private fun trySpawnParticle(
        level: Level,
        px: Double,
        py: Double,
        pz: Double,
        radius: Float,
        vSpread: Float,
        mode: PhysicsMode,
        spinDeg: Float,
        currentShape: ParticleShape
    ): AmbientParticle? {
        val baseLife = lifetime.toFloat().coerceAtLeast(1.0f)
        val textures = currentShape.textures
        val variant = if (textures.isNotEmpty()) Random.nextInt(textures.size) else 0

        for (attempt in 0 until 4) {
            val theta = Random.nextFloat() * TWO_PI
            val radial = sqrt(Random.nextFloat()) * radius
            val sx = px + cos(theta) * radial
            val sz = pz + sin(theta) * radial
            val yOffset = when (mode) {
                PhysicsMode.FALL -> Mth.lerp(Random.nextFloat(), -vSpread * 0.25f, vSpread * 1.15f)
                PhysicsMode.RISE -> Mth.lerp(Random.nextFloat(), -vSpread * 1.15f, vSpread * 0.25f)
                PhysicsMode.FLOAT, PhysicsMode.ORBIT -> Mth.lerp(Random.nextFloat(), -vSpread * 0.75f, vSpread * 0.9f)
            }
            val sy = py + yOffset

            if (isSolidAt(level, sx, sy, sz)) continue

            val (vx, vy, vz) = initialVelocity(mode, currentShape)
            val signSpin = if (Random.nextBoolean()) 1f else -1f
            val angularVel = if (spinDeg > 0f) signSpin * spinDeg * Mth.lerp(Random.nextFloat(), 0.55f, 1.35f) * TICK_DT_SEC else 0f
            val initialAngle = if (spinDeg > 0f) Random.nextFloat() * 360f else 0f
            val life = baseLife * Mth.lerp(Random.nextFloat(), 0.72f, 1.30f)

            return AmbientParticle(
                x = sx,
                y = sy,
                z = sz,
                prevX = sx,
                prevY = sy,
                prevZ = sz,
                vx = vx,
                vy = vy,
                vz = vz,
                ageSec = 0f,
                maxLifeSec = life,
                angleDeg = initialAngle,
                prevAngleDeg = initialAngle,
                angularVelDeg = angularVel,
                sizeScale = Mth.lerp(Random.nextFloat(), 0.68f, 1.32f),
                phase = Random.nextFloat() * TWO_PI,
                colorSeed = Random.nextFloat(),
                textureVariant = variant,
                anchorX = sx,
                anchorZ = sz,
                orbitRadius = Mth.lerp(Random.nextDouble(), 0.5, 2.2),
                orbitAngle = Random.nextFloat() * TWO_PI
            )
        }
        return null
    }

    private fun initialVelocity(mode: PhysicsMode, currentShape: ParticleShape): Triple<Double, Double, Double> {
        val hAngle = Random.nextFloat() * TWO_PI
        return when (mode) {
            PhysicsMode.FLOAT -> {
                val h = Mth.lerp(Random.nextDouble(), 0.008, 0.026)
                val vy = Mth.lerp(Random.nextDouble(), -0.012, 0.016)
                Triple(cos(hAngle) * h, vy, sin(hAngle) * h)
            }
            PhysicsMode.FALL -> {
                val flutter = if (currentShape == ParticleShape.SAKURA || currentShape == ParticleShape.SAKURA_FLOWER) 0.028 else 0.016
                val h = Mth.lerp(Random.nextDouble(), 0.004, flutter)
                val vy = -Mth.lerp(Random.nextDouble(), 0.026, 0.056)
                Triple(cos(hAngle) * h, vy, sin(hAngle) * h)
            }
            PhysicsMode.RISE -> {
                val h = Mth.lerp(Random.nextDouble(), 0.005, 0.020)
                val vy = Mth.lerp(Random.nextDouble(), 0.022, 0.054)
                Triple(cos(hAngle) * h, vy, sin(hAngle) * h)
            }
            PhysicsMode.ORBIT -> {
                val vy = Mth.lerp(Random.nextDouble(), -0.008, 0.012)
                Triple(0.0, vy, 0.0)
            }
        }
    }

    private fun stepParticlePhysics(
        p: AmbientParticle,
        mode: PhysicsMode,
        speedMult: Float,
        spinDeg: Float,
        collide: Boolean,
        level: Level
    ) {
        val t = p.ageSec * 1.4f + p.phase
        when (mode) {
            PhysicsMode.FLOAT -> {
                p.vx = p.vx * 0.965 + cos(t) * 0.0018 * speedMult
                p.vz = p.vz * 0.965 + sin(t * 0.87f) * 0.0018 * speedMult
                p.vy = p.vy * 0.96 + sin(t * 1.25f) * 0.0014 * speedMult
            }
            PhysicsMode.FALL -> {
                val targetFall = -0.040 * speedMult
                p.vy = Mth.lerp(0.08, p.vy, targetFall)
                p.vx = p.vx * 0.95 + cos(t * 1.3f) * 0.0022 * speedMult
                p.vz = p.vz * 0.95 + sin(t * 1.1f) * 0.0022 * speedMult
            }
            PhysicsMode.RISE -> {
                val targetRise = 0.036 * speedMult
                p.vy = Mth.lerp(0.08, p.vy, targetRise)
                p.vx = p.vx * 0.95 + cos(t * 1.8f) * 0.0020 * speedMult
                p.vz = p.vz * 0.95 + sin(t * 1.8f) * 0.0020 * speedMult
            }
            PhysicsMode.ORBIT -> {
                val angStep = (0.045f * speedMult) / p.orbitRadius.toFloat().coerceAtLeast(0.4f)
                p.orbitAngle += angStep
                val nextX = p.anchorX + cos(p.orbitAngle) * p.orbitRadius
                val nextZ = p.anchorZ + sin(p.orbitAngle) * p.orbitRadius
                p.vx = nextX - p.x
                p.vz = nextZ - p.z
                p.vy = sin(t * 1.6f) * 0.015 * speedMult
            }
        }

        val stepVx = if (mode == PhysicsMode.ORBIT) p.vx else p.vx * speedMult
        val stepVy = if (mode == PhysicsMode.ORBIT) p.vy else p.vy * speedMult
        val stepVz = if (mode == PhysicsMode.ORBIT) p.vz else p.vz * speedMult

        if (!collide) {
            p.x += stepVx
            p.y += stepVy
            p.z += stepVz
        } else {
            if (isSolidAt(level, p.x + stepVx, p.y, p.z)) {
                p.vx = -p.vx * 0.6
                if (mode == PhysicsMode.ORBIT) p.anchorX = p.x
            } else {
                p.x += stepVx
            }

            if (isSolidAt(level, p.x, p.y + stepVy, p.z)) {
                p.vy = if (mode == PhysicsMode.FALL && stepVy < 0.0) {
                    p.vx *= 0.8
                    p.vz *= 0.8
                    0.0
                } else {
                    -p.vy * 0.55
                }
            } else {
                p.y += stepVy
            }

            if (isSolidAt(level, p.x, p.y, p.z + stepVz)) {
                p.vz = -p.vz * 0.6
                if (mode == PhysicsMode.ORBIT) p.anchorZ = p.z
            } else {
                p.z += stepVz
            }
        }

        if (spinDeg > 0f) {
            p.angleDeg += p.angularVelDeg
        }
    }

    private fun isSolidAt(level: Level, x: Double, y: Double, z: Double): Boolean {
        probePos.set(floor(x).toInt(), floor(y).toInt(), floor(z).toInt())
        if (!level.isLoaded(probePos)) return false
        val state = level.getBlockState(probePos)
        if (state.isAir) return false
        return !state.getCollisionShape(level, probePos).isEmpty
    }

    private fun submitParticleBatches(
        renderList: List<RenderParticle>,
        camOrientation: Quaternionfc,
        useGlow: Boolean,
        shape: ParticleShape,
        collector: SubmitNodeCollector,
        poseStack: PoseStack
    ) {
        val right0 = camOrientation.transform(Vector3f(1f, 0f, 0f))
        val up0 = camOrientation.transform(Vector3f(0f, 1f, 0f))
        val toCam = Vector3f(right0).cross(up0).normalize()

        val glowId = if (useGlow) SpriteTextures.getIdentifier(GLOW_TEXTURE) else null
        val fallbackList = ArrayList<RenderParticle>()
        val texturedBatches = LinkedHashMap<Identifier, MutableList<RenderParticle>>(4)

        for (rp in renderList) {
            val id = rp.texturePath?.let { SpriteTextures.getIdentifier(it) }
            if (id != null && shape != ParticleShape.ORB) {
                texturedBatches.getOrPut(id) { ArrayList(64) }.add(rp)
            } else {
                fallbackList.add(rp)
            }
        }

        if (useGlow) {
            if (glowId != null && shape != ParticleShape.ORB) {
                poseStack.pushPose()
                collector.order(0).submitCustomGeometry(poseStack, RenderTypes.beaconBeam(glowId, true)) { pose, vc ->
                    for (rp in renderList) {
                        val haloAlpha = rp.alpha * (if (shape == ParticleShape.FIREFLY) 0.42f * rp.pulse else 0.30f)
                        emitBillboardSprite(
                            pose = pose,
                            vc = vc,
                            cx = rp.relX - toCam.x * 0.002f,
                            cy = rp.relY - toCam.y * 0.002f,
                            cz = rp.relZ - toCam.z * 0.002f,
                            right0 = right0,
                            up0 = up0,
                            halfSize = rp.radius * (if (shape == ParticleShape.FIREFLY) 2.25f else 1.85f),
                            angleRad = 0f,
                            color = rp.color,
                            alpha = haloAlpha
                        )
                    }
                }
                poseStack.popPose()
            } else if (fallbackList.isNotEmpty()) {
                poseStack.pushPose()
                collector.order(0).submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, vc ->
                    for (rp in fallbackList) {
                        emitRadialOrb(
                            pose = pose,
                            vc = vc,
                            cx = rp.relX,
                            cy = rp.relY,
                            cz = rp.relZ,
                            right0 = right0,
                            up0 = up0,
                            radius = rp.radius * 1.9f,
                            color = rp.color,
                            alpha = rp.alpha * 0.48f
                        )
                    }
                }
                poseStack.popPose()
            }
        }

        if (texturedBatches.isNotEmpty()) {
            val spriteOrder = collector.order(1)
            for ((texId, batch) in texturedBatches) {
                poseStack.pushPose()
                spriteOrder.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(texId, true)) { pose, vc ->
                    for (rp in batch) {
                        val coreTint = if (shape == ParticleShape.FIREFLY) mixTowardWhite(rp.color, 0.35f) else rp.color
                        emitBillboardSprite(
                            pose = pose,
                            vc = vc,
                            cx = rp.relX + toCam.x * 0.001f,
                            cy = rp.relY + toCam.y * 0.001f,
                            cz = rp.relZ + toCam.z * 0.001f,
                            right0 = right0,
                            up0 = up0,
                            halfSize = rp.radius,
                            angleRad = rp.angleRad,
                            color = coreTint,
                            alpha = rp.alpha
                        )
                    }
                }
                poseStack.popPose()
            }
        }

        if (fallbackList.isNotEmpty()) {
            poseStack.pushPose()
            collector.order(1).submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, vc ->
                for (rp in fallbackList) {
                    val coreColor = mixTowardWhite(rp.color, 0.45f)
                    emitRadialOrb(
                        pose = pose,
                        vc = vc,
                        cx = rp.relX + toCam.x * 0.001f,
                        cy = rp.relY + toCam.y * 0.001f,
                        cz = rp.relZ + toCam.z * 0.001f,
                        right0 = right0,
                        up0 = up0,
                        radius = rp.radius * 0.85f,
                        color = coreColor,
                        alpha = rp.alpha
                    )
                }
            }
            poseStack.popPose()
        }
    }

    private fun emitBillboardSprite(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        cx: Float,
        cy: Float,
        cz: Float,
        right0: Vector3f,
        up0: Vector3f,
        halfSize: Float,
        angleRad: Float,
        color: Color4b,
        alpha: Float
    ) {
        val aInt = (alpha * 255f).toInt().coerceIn(0, 255)
        if (aInt <= 1) return

        val cosA = if (angleRad != 0f) cos(angleRad) else 1f
        val sinA = if (angleRad != 0f) sin(angleRad) else 0f

        val rx = (right0.x * cosA + up0.x * sinA) * halfSize
        val ry = (right0.y * cosA + up0.y * sinA) * halfSize
        val rz = (right0.z * cosA + up0.z * sinA) * halfSize

        val ux = (-right0.x * sinA + up0.x * cosA) * halfSize
        val uy = (-right0.y * sinA + up0.y * cosA) * halfSize
        val uz = (-right0.z * sinA + up0.z * cosA) * halfSize

        val r = color.r
        val g = color.g
        val b = color.b

        emitSpriteVertex(pose, vc, cx + rx - ux, cy + ry - uy, cz + rz - uz, 1f, 1f, r, g, b, aInt)
        emitSpriteVertex(pose, vc, cx + rx + ux, cy + ry + uy, cz + rz + uz, 1f, 0f, r, g, b, aInt)
        emitSpriteVertex(pose, vc, cx - rx + ux, cy - ry + uy, cz - rz + uz, 0f, 0f, r, g, b, aInt)
        emitSpriteVertex(pose, vc, cx - rx - ux, cy - ry - uy, cz - rz - uz, 0f, 1f, r, g, b, aInt)
    }

    private fun emitSpriteVertex(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        x: Float,
        y: Float,
        z: Float,
        u: Float,
        v: Float,
        r: Int,
        g: Int,
        b: Int,
        a: Int
    ) {
        vc.addVertex(pose, x, y, z)
            .setColor(r, g, b, a)
            .setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(FULL_BRIGHT)
            .setNormal(pose, 0f, 1f, 0f)
    }

    private fun emitRadialOrb(
        pose: PoseStack.Pose,
        vc: VertexConsumer,
        cx: Float,
        cy: Float,
        cz: Float,
        right0: Vector3f,
        up0: Vector3f,
        radius: Float,
        color: Color4b,
        alpha: Float
    ) {
        val centerAlpha = (alpha * 255f).toInt().coerceIn(0, 255)
        if (centerAlpha <= 1) return

        val segments = 8
        val r = color.r
        val g = color.g
        val b = color.b

        for (i in 0 until segments) {
            val a0 = i.toFloat() * TWO_PI / segments
            val a1 = (i + 1).toFloat() * TWO_PI / segments
            val c0 = cos(a0) * radius
            val s0 = sin(a0) * radius
            val c1 = cos(a1) * radius
            val s1 = sin(a1) * radius

            val p1x = cx + right0.x * c0 + up0.x * s0
            val p1y = cy + right0.y * c0 + up0.y * s0
            val p1z = cz + right0.z * c0 + up0.z * s0

            val p2x = cx + right0.x * c1 + up0.x * s1
            val p2y = cy + right0.y * c1 + up0.y * s1
            val p2z = cz + right0.z * c1 + up0.z * s1

            vc.addVertex(pose, cx, cy, cz).setColor(r, g, b, centerAlpha)
            vc.addVertex(pose, p1x, p1y, p1z).setColor(r, g, b, 0)
            vc.addVertex(pose, p2x, p2y, p2z).setColor(r, g, b, 0)
            vc.addVertex(pose, cx, cy, cz).setColor(r, g, b, centerAlpha)
        }
    }

    private fun mixTowardWhite(color: Color4b, factor: Float): Color4b {
        val r = (color.r + (255 - color.r) * factor).toInt().coerceIn(0, 255)
        val g = (color.g + (255 - color.g) * factor).toInt().coerceIn(0, 255)
        val b = (color.b + (255 - color.b) * factor).toInt().coerceIn(0, 255)
        return Color4b(r, g, b, color.a)
    }
}
