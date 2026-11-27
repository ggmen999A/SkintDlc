package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.sound.ClientSounds
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import sweetie.evaware.flora.api.Commando
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * KillEffectsModule: Spawns spectacular visual effects upon eliminating targets
 * (Lightning Strike, Ascending Souls, Ground Shockwave, Blood/Spark Burst).
 */
object KillEffectsModule : Module(
    name = "KillEffects",
    category = RENDER,
    description = "Dramatic visual effects upon killing enemies: Lightning strikes, Ascending souls, Shockwaves",
    subCategory = SubCategory.COSMETIC
) {
    enum class EffectStyle(val displayName: String) {
        LIGHTNING("Lightning"),
        SOULS("Souls"),
        SHOCKWAVE("Shockwave"),
        BLOOD_BURST("Blood Burst")
    }

    val style by enum(
        name = "Style",
        defaultValue = EffectStyle.LIGHTNING,
        nameMapper = { it.displayName },
        description = "Type of kill visual effect"
    )

    val onlyPlayers by boolean(
        name = "Only Players",
        value = false,
        description = "Trigger kill effects only for player kills"
    )

    val playSound by boolean(
        name = "Sound",
        value = true,
        description = "Play audio cue when effect spawns"
    )

    val color by color(
        name = "Color",
        value = Color4b.fromHex("#D0BCFF"),
        description = "Main effect color (used for glow, souls and shockwave)"
    )

    val scale by number(
        name = "Scale",
        value = 1.0,
        min = 0.5,
        max = 2.0,
        step = 0.1,
        precision = 1,
        description = "Size multiplier of effect elements"
    )

    val duration by number(
        name = "Duration",
        value = 1.8,
        min = 0.5,
        max = 3.5,
        step = 0.1,
        precision = 1,
        unit = "s",
        description = "Lifetime of effect in seconds"
    )

    private class ActiveEffect(
        val x: Double,
        val y: Double,
        val z: Double,
        val height: Float,
        val style: EffectStyle,
        val seed: Long,
        val startTime: Long = System.currentTimeMillis()
    )

    private val effects = CopyOnWriteArrayList<ActiveEffect>()
    private val livingMap = ConcurrentHashMap<Int, Boolean>()

    override fun onDisable() {
        effects.clear()
        livingMap.clear()
    }

    fun spawnEffect(x: Double, y: Double, z: Double, height: Float = 1.8f) {
        val seed = Random().nextLong()
        effects.add(ActiveEffect(x, y, z, height, style, seed))
        if (effects.size > 10) {
            effects.removeAt(0)
        }

        if (playSound) {
            safeRun {
                val sound = when (style) {
                    EffectStyle.LIGHTNING -> ClientSounds.ACTION_BREAK
                    EffectStyle.SOULS -> ClientSounds.UI_PRESS
                    EffectStyle.SHOCKWAVE -> ClientSounds.ACTION_BREAK
                    EffectStyle.BLOOD_BURST -> ClientSounds.ACTION_HIT
                }
                ClientSounds.play(sound, 1.15f, 0.85f)
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled() || !inGame) return
        safeRun {
            val level = mc.level ?: return@safeRun
            val localPlayer = player

            val currentIds = HashSet<Int>()

            for (entity in level.entitiesForRendering()) {
                if (entity !is LivingEntity) continue
                if (entity === localPlayer) continue
                if (onlyPlayers && entity !is Player) continue

                currentIds.add(entity.id)
                val wasAlive = livingMap[entity.id] ?: true
                val isNowDead = !entity.isAlive || entity.deathTime > 0 || entity.health <= 0f

                if (wasAlive && isNowDead) {
                    // Entity just died! Check proximity to local player
                    val dist = localPlayer.distanceTo(entity)
                    if (dist <= 32.0) {
                        spawnEffect(entity.x, entity.y, entity.z, entity.bbHeight)
                    }
                }

                livingMap[entity.id] = !isNowDead
            }

            if (livingMap.size > 150) {
                livingMap.keys.retainAll(currentIds)
            }
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled() || !inGame || effects.isEmpty()) return
        safeRun {
            val now = System.currentTimeMillis()
            val totalDurMs = (duration * 1000.0).toLong().coerceAtLeast(300L)
            val matrix = MatrixControl.matrix4fStack
            val baseScale = scale.toFloat()

            effects.removeIf { now - it.startTime > totalDurMs }
            if (effects.isEmpty()) return@safeRun

            val effectCol = color

            for (effect in effects) {
                val progress = ((now - effect.startTime).toFloat() / totalDurMs.toFloat()).coerceIn(0f, 1f)
                val alphaProgress = (1f - progress).coerceIn(0f, 1f)
                val alphaByte = (alphaProgress * 255f).toInt()
                if (alphaByte <= 2) continue

                when (effect.style) {
                    EffectStyle.LIGHTNING -> {
                        renderLightning(matrix, effect, progress, alphaByte, effectCol, baseScale)
                    }
                    EffectStyle.SOULS -> {
                        renderSouls(matrix, effect, progress, alphaByte, effectCol, baseScale)
                    }
                    EffectStyle.SHOCKWAVE -> {
                        renderShockwave(matrix, effect, progress, alphaByte, effectCol, baseScale)
                    }
                    EffectStyle.BLOOD_BURST -> {
                        renderBloodBurst(matrix, effect, progress, alphaByte, baseScale)
                    }
                }
            }
        }
    }

    private fun renderLightning(
        matrix: org.joml.Matrix4f,
        effect: ActiveEffect,
        progress: Float,
        alphaByte: Int,
        baseColor: Color4b,
        scale: Float
    ) {
        // Bolt flashes intensely in the first 40% of duration, then fades out
        val boltAlpha = if (progress < 0.40f) 255 else ((1f - (progress - 0.40f) / 0.60f) * 255f).toInt().coerceIn(0, 255)
        if (boltAlpha <= 2) return

        val rng = Random(effect.seed)
        val boltHeight = 22.0 * scale
        val segments = 14

        var prevX = effect.x
        var prevY = effect.y + boltHeight
        var prevZ = effect.z

        val glowCol = baseColor.alpha((boltAlpha * 0.35f).toInt())
        val coreCol = Color4b(255, 255, 255, boltAlpha)

        val dy = boltHeight / segments

        for (i in 1..segments) {
            val nextY = effect.y + boltHeight - i * dy
            val jitter = if (i == segments) 0.0 else (rng.nextDouble() - 0.5) * 0.9 * scale
            val nextX = effect.x + jitter
            val nextZ = effect.z + (if (i == segments) 0.0 else (rng.nextDouble() - 0.5) * 0.9 * scale)

            val s1 = ProjectionUtil.worldToScreen(prevX, prevY, prevZ)
            val s2 = ProjectionUtil.worldToScreen(nextX, nextY, nextZ)

            if (s1 != null && s2 != null && s1.x.isFinite() && s2.x.isFinite()) {
                // Outer glow
                RenderUtils.line(matrix, s1.x, s1.y, s2.x, s2.y, 4.0f * scale, glowCol, ClientRenderPipeline.HUD_RECT)
                // Inner bright lightning core
                RenderUtils.line(matrix, s1.x, s1.y, s2.x, s2.y, 1.5f * scale, coreCol, ClientRenderPipeline.HUD_RECT)
            }

            prevX = nextX
            prevY = nextY
            prevZ = nextZ
        }

        // Ground flash ripple
        renderGroundRing(matrix, effect.x, effect.y, effect.z, radius = progress * 2.5f * scale, alphaByte = (boltAlpha * 0.5f).toInt(), color = baseColor)
    }

    private fun renderSouls(
        matrix: org.joml.Matrix4f,
        effect: ActiveEffect,
        progress: Float,
        alphaByte: Int,
        baseColor: Color4b,
        scale: Float
    ) {
        val soulCount = 12
        val rng = Random(effect.seed)

        for (i in 0 until soulCount) {
            val baseAngle = (i.toFloat() / soulCount) * (2f * PI.toFloat())
            val orbitSpeed = 2.5f + rng.nextFloat() * 2f
            val curAngle = baseAngle + progress * orbitSpeed

            val orbitRadius = (0.35f + progress * 0.8f + rng.nextFloat() * 0.2f) * scale
            val sx = effect.x + cos(curAngle.toDouble()) * orbitRadius
            val sz = effect.z + sin(curAngle.toDouble()) * orbitRadius
            val sy = effect.y + (progress * 3.2f + rng.nextFloat() * 0.3f) * scale

            val screen = ProjectionUtil.worldToScreen(sx, sy, sz) ?: continue
            if (!screen.x.isFinite() || !screen.y.isFinite()) continue

            val pAlpha = (alphaByte * (1f - progress * 0.5f)).toInt().coerceIn(0, 255)
            val soulCol = baseColor.alpha(pAlpha)
            val soulSize = (3.5f * (1f - progress * 0.4f) * scale).coerceAtLeast(1.5f)

            RenderUtils.roundedRect(
                matrix = matrix,
                x = screen.x - soulSize * 0.5f,
                y = screen.y - soulSize * 0.5f,
                width = soulSize,
                height = soulSize,
                color = soulCol,
                radius = soulSize * 0.5f,
                pipeline = ClientRenderPipeline.HUD_RECT
            )
        }
    }

    private fun renderShockwave(
        matrix: org.joml.Matrix4f,
        effect: ActiveEffect,
        progress: Float,
        alphaByte: Int,
        baseColor: Color4b,
        scale: Float
    ) {
        val currentRadius = (progress * 3.8f * scale).coerceAtLeast(0.1f)
        renderGroundRing(matrix, effect.x, effect.y + 0.05, effect.z, currentRadius, alphaByte, baseColor, thickness = 2.2f)
        if (progress > 0.15f) {
            val innerRadius = ((progress - 0.15f) * 2.8f * scale).coerceAtLeast(0.1f)
            renderGroundRing(matrix, effect.x, effect.y + 0.05, effect.z, innerRadius, (alphaByte * 0.6f).toInt(), baseColor, thickness = 1.4f)
        }
    }

    private fun renderBloodBurst(
        matrix: org.joml.Matrix4f,
        effect: ActiveEffect,
        progress: Float,
        alphaByte: Int,
        scale: Float
    ) {
        val particleCount = 18
        val rng = Random(effect.seed)
        val bloodRed = Color4b(235, 30, 30, alphaByte)

        for (i in 0 until particleCount) {
            val dirX = (rng.nextDouble() - 0.5) * 2.0
            val dirZ = (rng.nextDouble() - 0.5) * 2.0
            val initialSpeed = (1.5 + rng.nextDouble() * 2.0) * scale

            val px = effect.x + dirX * initialSpeed * progress
            val pz = effect.z + dirZ * initialSpeed * progress
            // Parabolic arc with gravity
            val py = effect.y + effect.height * 0.6 + (initialSpeed * 0.8 * progress) - (4.5 * progress * progress)

            val screen = ProjectionUtil.worldToScreen(px, py, pz) ?: continue
            if (!screen.x.isFinite() || !screen.y.isFinite()) continue

            val pSize = (2.8f * (1f - progress * 0.5f) * scale).coerceAtLeast(1.0f)
            RenderUtils.roundedRect(
                matrix = matrix,
                x = screen.x - pSize * 0.5f,
                y = screen.y - pSize * 0.5f,
                width = pSize,
                height = pSize,
                color = bloodRed,
                radius = pSize * 0.4f,
                pipeline = ClientRenderPipeline.HUD_RECT
            )
        }
    }

    private fun renderGroundRing(
        matrix: org.joml.Matrix4f,
        cx: Double,
        cy: Double,
        cz: Double,
        radius: Float,
        alphaByte: Int,
        color: Color4b,
        thickness: Float = 2.0f
    ) {
        if (alphaByte <= 2 || radius <= 0.05f) return
        val segments = 24
        val col = color.alpha(alphaByte)

        var prevScreen: org.joml.Vector3f? = null
        var firstScreen: org.joml.Vector3f? = null

        val angleStep = (2.0 * PI) / segments

        for (i in 0..segments) {
            val angle = i * angleStep
            val rx = cx + cos(angle) * radius
            val rz = cz + sin(angle) * radius
            val screen = ProjectionUtil.worldToScreen(rx, cy, rz)

            if (screen != null && screen.x.isFinite() && screen.y.isFinite()) {
                if (firstScreen == null) firstScreen = screen
                if (prevScreen != null) {
                    RenderUtils.line(matrix, prevScreen.x, prevScreen.y, screen.x, screen.y, thickness, col, ClientRenderPipeline.HUD_RECT)
                }
                prevScreen = screen
            } else {
                prevScreen = null
            }
        }

        if (prevScreen != null && firstScreen != null) {
            RenderUtils.line(matrix, prevScreen.x, prevScreen.y, firstScreen.x, firstScreen.y, thickness, col, ClientRenderPipeline.HUD_RECT)
        }
    }
}
