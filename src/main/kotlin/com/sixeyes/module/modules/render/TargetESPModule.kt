package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.HitAuraModule
import com.sixeyes.module.modules.render.targetesp.TargetRenderContext
import com.sixeyes.module.modules.render.targetesp.TargetRenderer
import com.sixeyes.module.modules.render.targetesp.impl.*
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import sweetie.evaware.flora.api.Commando
import kotlin.math.exp

object TargetESPModule : Module(
    name = "TargetESP",
    category = RENDER,
    description = "Aesthetic 3D Target ESP: Ghosts, Crystals, Scanning Ring, Cubes, Ground Disc, Reticle",
    subCategory = SubCategory.COSMETIC
) {
    enum class Mode(val displayName: String) {
        GHOSTS("Ghosts"),
        CRYSTALS("Crystals"),
        SCANNING_RING("Scanning Ring"),
        CUBES("Cubes"),
        GROUND_DISC("Ground Disc"),
        RETICLE("Reticle"),
        COMBINED("Combined");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): Mode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: GHOSTS
        }
    }

    enum class ColorMode(val displayName: String) {
        CLIENT("Client"),
        CUSTOM("Custom"),
        HEALTH("Health"),
        RAINBOW("Rainbow");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): ColorMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: CLIENT
        }
    }

    enum class TargetSource(val displayName: String) {
        BOTH("Both"),
        HITAURA("HitAura"),
        CROSSHAIR("Crosshair");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): TargetSource =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: BOTH
        }
    }

    val mode by enum(
        name = "Mode",
        defaultValue = Mode.GHOSTS,
        nameMapper = { it.displayName },
        description = "Target visual presentation style"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = ColorMode.CLIENT,
        nameMapper = { it.displayName },
        description = "Coloring theme: Client gradient, Custom, Health, Rainbow"
    )

    val primaryColor by color(
        name = "Primary Color",
        value = Color4b.fromHex("#BE8DFF"),
        description = "Main accent color in Custom mode",
        isVisible = { colorMode == ColorMode.CUSTOM }
    )

    val secondaryColor by color(
        name = "Secondary Color",
        value = Color4b.fromHex("#A86CFF"),
        description = "Secondary gradient color in Custom mode",
        isVisible = { colorMode == ColorMode.CUSTOM }
    )

    val friendColor by color(
        name = "Friend Color",
        value = Color4b.fromHex("#55FF55"),
        description = "Accent color when target is a friend"
    )

    val targetSource by enum(
        name = "Target Source",
        defaultValue = TargetSource.BOTH,
        nameMapper = { it.displayName },
        description = "HitAura target, crosshair looking target or both"
    )

    val keepTime by number(
        name = "Keep Target",
        value = 2.5,
        min = 0.5,
        max = 5.0,
        step = 0.5,
        precision = 1,
        unit = "s",
        description = "Retention time after target leaves view before fading out"
    )

    val size by number(
        name = "Size",
        value = 1.0,
        min = 0.5,
        max = 2.5,
        step = 0.05,
        precision = 2,
        description = "Visual scale of effects and particles"
    )

    val speed by number(
        name = "Speed",
        value = 1.0,
        min = 0.2,
        max = 3.0,
        step = 0.1,
        precision = 1,
        description = "Animation and orbit speed multiplier"
    )

    val radius by number(
        name = "Radius",
        value = 1.0,
        min = 0.4,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Orbit and disc radius multiplier"
    )

    val particleCount by number(
        name = "Count",
        value = 4.0,
        min = 2.0,
        max = 8.0,
        step = 1.0,
        precision = 0,
        description = "Number of orbiting ghosts / crystals / cubes",
        isVisible = { mode == Mode.GHOSTS || mode == Mode.CRYSTALS || mode == Mode.CUBES || mode == Mode.COMBINED }
    )

    val trails by boolean(
        name = "Trails",
        value = true,
        description = "Luminous motion trails behind orbiting elements",
        isVisible = { mode == Mode.GHOSTS || mode == Mode.CRYSTALS || mode == Mode.CUBES || mode == Mode.COMBINED }
    )

    val groundGlow by boolean(
        name = "Ground Glow",
        value = true,
        description = "Subtle glowing ground disc beneath target's feet"
    )

    val maxDistance by number(
        name = "Max Distance",
        value = 32.0,
        min = 8.0,
        max = 64.0,
        step = 2.0,
        precision = 0,
        unit = "m",
        description = "Maximum distance to track targets"
    )

    // Renderer implementations
    private val renderers: Map<Mode, TargetRenderer> = mapOf(
        Mode.GHOSTS to GhostsTargetRenderer(),
        Mode.CRYSTALS to CrystalsTargetRenderer(),
        Mode.SCANNING_RING to ScanningRingRenderer(),
        Mode.CUBES to CubesTargetRenderer(),
        Mode.GROUND_DISC to GroundDiscRenderer(),
        Mode.RETICLE to ReticleTargetRenderer(),
        Mode.COMBINED to CombinedTargetRenderer()
    )
    private val standaloneGround = GroundDiscRenderer()

    // Smooth tracking state
    private var activeTarget: LivingEntity? = null
    private var lastRenderedTarget: LivingEntity? = null
    private var lastSeenTime: Long = 0L
    private var smoothX = 0.0
    private var smoothY = 0.0
    private var smoothZ = 0.0
    private var smoothWidth = 0.6f
    private var smoothHeight = 1.8f
    private var animAlpha = 0.0f
    private var lastFrameTime = System.currentTimeMillis()
    private var totalTime = 0.0f

    override fun onEnable() {
        reset()
    }

    override fun onDisable() {
        reset()
    }

    override fun reset() {
        animAlpha = 0f
        activeTarget = null
        lastRenderedTarget = null
        lastSeenTime = 0L
        renderers.values.forEach(TargetRenderer::reset)
        standaloneGround.reset()
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!inGame) return

        safeRun {
            val player = mc.player ?: return@safeRun
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun

            val now = System.currentTimeMillis()
            val dt = ((now - lastFrameTime).coerceIn(1L, 100L)) / 1000f
            lastFrameTime = now
            totalTime += dt

            // 1. Resolve Target Candidate
            val auraTarget = HitAuraModule.currentTarget
            val crosshairTarget = if (targetSource != TargetSource.HITAURA) {
                mc.crosshairPickEntity as? LivingEntity
            } else null

            val rawCandidate = when (targetSource) {
                TargetSource.HITAURA -> auraTarget
                TargetSource.CROSSHAIR -> crosshairTarget
                TargetSource.BOTH -> auraTarget ?: crosshairTarget
            }

            val validCandidate = if (rawCandidate != null && rawCandidate.isAlive && !rawCandidate.isRemoved &&
                rawCandidate !== player && !rawCandidate.isSpectator) {
                if (player.distanceTo(rawCandidate) <= maxDistance) rawCandidate else null
            } else null

            if (validCandidate != null) {
                activeTarget = validCandidate
                lastSeenTime = now
            } else {
                val current = activeTarget
                val keepDurationMs = (keepTime * 1000.0).toLong()
                if (current != null && (!current.isAlive || current.isRemoved ||
                        player.distanceTo(current) > maxDistance || now - lastSeenTime > keepDurationMs)) {
                    activeTarget = null
                }
            }

            val target = activeTarget
            val partialTicks = event.partialTicks.toDouble()

            // 2. Interpolate Position and Alpha (retain lastRenderedTarget during fade-out)
            if (target != null) {
                lastRenderedTarget = target
                val interpX = Mth.lerp(partialTicks, target.xo, target.x)
                val interpY = Mth.lerp(partialTicks, target.yo, target.y)
                val interpZ = Mth.lerp(partialTicks, target.zo, target.z)

                if (animAlpha < 0.05f) {
                    smoothX = interpX
                    smoothY = interpY
                    smoothZ = interpZ
                    smoothWidth = target.bbWidth
                    smoothHeight = target.bbHeight
                } else {
                    val followFactor = (1.0 - exp(-dt.toDouble() * 18.0)).coerceIn(0.0, 1.0)
                    smoothX += (interpX - smoothX) * followFactor
                    smoothY += (interpY - smoothY) * followFactor
                    smoothZ += (interpZ - smoothZ) * followFactor
                    smoothWidth += (target.bbWidth - smoothWidth) * followFactor.toFloat()
                    smoothHeight += (target.bbHeight - smoothHeight) * followFactor.toFloat()
                }

                animAlpha = (animAlpha + dt * 5.0f).coerceIn(0f, 1f)
            } else {
                animAlpha = (animAlpha - dt * 3.5f).coerceIn(0f, 1f)
                val fadingTarget = lastRenderedTarget
                if (fadingTarget != null && !fadingTarget.isRemoved && animAlpha > 0.005f) {
                    val interpX = Mth.lerp(partialTicks, fadingTarget.xo, fadingTarget.x)
                    val interpY = Mth.lerp(partialTicks, fadingTarget.yo, fadingTarget.y)
                    val interpZ = Mth.lerp(partialTicks, fadingTarget.zo, fadingTarget.z)
                    val followFactor = (1.0 - exp(-dt.toDouble() * 18.0)).coerceIn(0.0, 1.0)
                    smoothX += (interpX - smoothX) * followFactor
                    smoothY += (interpY - smoothY) * followFactor
                    smoothZ += (interpZ - smoothZ) * followFactor
                }
            }

            val renderTarget = target ?: lastRenderedTarget
            if (animAlpha <= 0.005f || renderTarget == null) {
                if (lastRenderedTarget != null) {
                    lastRenderedTarget = null
                    renderers.values.forEach(TargetRenderer::reset)
                    standaloneGround.reset()
                }
                return@safeRun
            }

            // 3. Resolve Colors
            val (col1, col2) = resolveColors(renderTarget)

            val matrix = MatrixControl.matrix4fStack

            val ctx = TargetRenderContext(
                matrix = matrix,
                target = renderTarget,
                centerX = smoothX,
                centerY = smoothY,
                centerZ = smoothZ,
                width = smoothWidth,
                height = smoothHeight,
                animAlpha = animAlpha,
                primaryColor = col1,
                secondaryColor = col2,
                dt = dt,
                time = totalTime,
                size = size.toFloat(),
                speed = speed.toFloat(),
                radius = radius.toFloat(),
                trails = trails,
                particleCount = particleCount.toInt()
            )

            // Optional standalone ground glow if not already part of mode
            if (groundGlow && mode != Mode.GROUND_DISC && mode != Mode.COMBINED) {
                standaloneGround.render(ctx.copy(animAlpha = animAlpha * 0.65f))
            }

            // Render selected mode
            val renderer = renderers[mode] ?: renderers[Mode.GHOSTS]
            renderer?.render(ctx)
        }
    }

    private fun resolveColors(target: LivingEntity): Pair<Color4b, Color4b> {
        if (FriendManager.isFriend(target)) {
            return Pair(friendColor, friendColor)
        }

        return when (colorMode) {
            ColorMode.CLIENT -> {
                Pair(M3Theme.currentPrimary, M3Theme.currentSecondary)
            }

            ColorMode.CUSTOM -> {
                Pair(primaryColor, secondaryColor)
            }

            ColorMode.HEALTH -> {
                val maxHp = target.maxHealth.coerceAtLeast(1f)
                val hp = target.health.coerceIn(0f, maxHp)
                val pct = hp / maxHp
                val r = ((1f - pct) * 240f + 30f).toInt().coerceIn(0, 255)
                val g = (pct * 230f + 25f).toInt().coerceIn(0, 255)
                val b = 60
                val healthCol = Color4b(r, g, b, 255)
                Pair(healthCol, healthCol)
            }

            ColorMode.RAINBOW -> {
                val hue1 = (totalTime * 0.25f) % 1.0f
                val hue2 = (hue1 + 0.15f) % 1.0f
                Pair(colorFromHsv(hue1), colorFromHsv(hue2))
            }
        }
    }

    private fun colorFromHsv(hue: Float): Color4b {
        val h = (hue - Mth.floor(hue)) * 6.0f
        val f = h - Mth.floor(h)
        val p = 0.2f
        val q = 1.0f - 0.8f * f
        val t = 0.2f + 0.8f * f

        val (r, g, b) = when (h.toInt()) {
            0 -> Triple(1.0f, t, p)
            1 -> Triple(q, 1.0f, p)
            2 -> Triple(p, 1.0f, t)
            3 -> Triple(p, q, 1.0f)
            4 -> Triple(t, p, 1.0f)
            else -> Triple(1.0f, p, q)
        }
        return Color4b((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt(), 255)
    }
}
