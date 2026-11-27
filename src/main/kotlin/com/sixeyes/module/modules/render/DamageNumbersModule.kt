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
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.other.HealthResolverModule
import net.minecraft.world.entity.LivingEntity
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * 3D Floating Combat Text: Renders smooth animated damage numbers, critical strike
 * indicators and healing popups floating above damaged entities.
 */
object DamageNumbersModule : Module(
    name = "DamageNumbers",
    category = RENDER,
    description = "Aesthetic 3D animated damage popups and crit indicators above hit entities",
    subCategory = SubCategory.COSMETIC
) {
    enum class Style(val displayName: String) {
        PILL("Pill"),
        TEXT_ONLY("Text Only"),
        GLOW("Glow")
    }

    enum class ColorMode(val displayName: String) {
        THEME("Theme"),
        DYNAMIC("Dynamic (Crit/Normal)"),
        CUSTOM("Custom")
    }

    val style by enum(
        name = "Style",
        defaultValue = Style.PILL,
        nameMapper = { it.displayName },
        description = "Visual presentation style: rounded frosted pill, clean text or glowing"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = ColorMode.DYNAMIC,
        nameMapper = { it.displayName },
        description = "Coloring mode for numbers"
    )

    val customColor by color(
        name = "Color",
        value = Color4b.fromHex("#FFD60A"),
        description = "Base text color in Custom mode",
        isVisible = { colorMode == ColorMode.CUSTOM }
    )

    val critColor by color(
        name = "Crit Color",
        value = Color4b.fromHex("#FF453A"),
        description = "Accent color for critical hits and high burst damage"
    )

    val healColor by color(
        name = "Heal Color",
        value = Color4b.fromHex("#30D158"),
        description = "Color for health recovery / absorption popups"
    )

    val scale by number(
        name = "Scale",
        value = 1.0,
        min = 0.5,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Size multiplier for floating numbers"
    )

    val duration by number(
        name = "Duration",
        value = 1.2,
        min = 0.5,
        max = 3.0,
        step = 0.1,
        precision = 1,
        unit = "s",
        description = "Duration each number floats in seconds"
    )

    val showHeals by boolean(
        name = "Show Heals",
        value = true,
        description = "Display green healing numbers (+HP) when entities recover"
    )

    val showSelf by boolean(
        name = "Show Self",
        value = false,
        description = "Display damage numbers when the local player takes damage"
    )

    val maxDistance by number(
        name = "Max Distance",
        value = 48.0,
        min = 16.0,
        max = 96.0,
        step = 8.0,
        precision = 0,
        unit = "m",
        description = "Maximum distance to spawn damage numbers"
    )

    private class DamagePopup(
        val x: Double,
        val y: Double,
        val z: Double,
        val text: String,
        val isCrit: Boolean,
        val isHeal: Boolean,
        val startTime: Long = System.currentTimeMillis()
    )

    private val popups = CopyOnWriteArrayList<DamagePopup>()
    private val prevHealthMap = ConcurrentHashMap<Int, Float>()

    override fun onDisable() {
        popups.clear()
        prevHealthMap.clear()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled() || !inGame) return
        safeRun {
            val currentLevel = mc.level ?: return@safeRun
            val localPlayer = player

            val activeIds = HashSet<Int>()

            for (entity in currentLevel.entitiesForRendering()) {
                if (entity !is LivingEntity) continue
                if (!showSelf && entity === localPlayer) continue

                val dist = localPlayer.distanceTo(entity)
                if (dist > maxDistance) continue

                activeIds.add(entity.id)
                val curHp = HealthResolverModule.getTotalHealth(entity)
                val prevHp = prevHealthMap[entity.id]

                if (prevHp != null) {
                    val diff = prevHp - curHp

                    // Entity took notable damage
                    if (diff >= 0.25f) {
                        val isCrit = (localPlayer.fallDistance > 0f && !localPlayer.onGround() && entity.hurtTime >= 8) || diff >= 10f
                        val sign = if (isCrit) "CRIT " else "-"
                        val text = "$sign%.1f".format(diff)

                        val ox = (Random.nextFloat() - 0.5) * 0.45
                        val oy = entity.bbHeight.toDouble() * 0.85 + (Random.nextFloat() * 0.25)
                        val oz = (Random.nextFloat() - 0.5) * 0.45

                        popups.add(
                            DamagePopup(
                                x = entity.x + ox,
                                y = entity.y + oy,
                                z = entity.z + oz,
                                text = text,
                                isCrit = isCrit,
                                isHeal = false
                            )
                        )
                    } else if (diff <= -1.0f && showHeals) {
                        // Entity healed / absorbed
                        val text = "+%.1f".format(-diff)
                        val ox = (Random.nextFloat() - 0.5) * 0.35
                        val oy = entity.bbHeight.toDouble() * 0.85 + 0.1
                        val oz = (Random.nextFloat() - 0.5) * 0.35

                        popups.add(
                            DamagePopup(
                                x = entity.x + ox,
                                y = entity.y + oy,
                                z = entity.z + oz,
                                text = text,
                                isCrit = false,
                                isHeal = true
                            )
                        )
                    }
                }

                prevHealthMap[entity.id] = curHp
            }

            // Cleanup stale entities no longer tracked
            if (prevHealthMap.size > 120) {
                prevHealthMap.keys.retainAll(activeIds)
            }
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled() || !inGame || popups.isEmpty()) return
        safeRun {
            val now = System.currentTimeMillis()
            val totalDurMs = (duration * 1000.0).toLong().coerceAtLeast(200L)
            val matrix = MatrixControl.matrix4fStack
            val baseScale = scale.toFloat()

            // Remove expired popups
            popups.removeIf { now - it.startTime > totalDurMs }
            if (popups.isEmpty()) return@safeRun

            val font = Fonts.google_sans_semi

            for (popup in popups) {
                val elapsed = (now - popup.startTime).toFloat()
                val progress = (elapsed / totalDurMs.toFloat()).coerceIn(0f, 1f)

                // Smooth physical rise: upward decelerating motion
                val riseHeight = sin(progress * (PI * 0.5)).toFloat() * 0.75f
                val currentWorldY = popup.y + riseHeight

                val screen = ProjectionUtil.worldToScreen(popup.x, currentWorldY, popup.z) ?: continue
                if (!screen.x.isFinite() || !screen.y.isFinite()) continue

                // Pop-in bounce in first 18% of life, then stable
                val popScale = if (progress < 0.18f) {
                    val p = progress / 0.18f
                    1.0f + 0.40f * (1f - p)
                } else {
                    1.0f
                }

                // Smooth fade out in the last 30% of lifetime
                val alphaProgress = if (progress > 0.70f) {
                    (1f - (progress - 0.70f) / 0.30f).coerceIn(0f, 1f)
                } else {
                    1.0f
                }
                val alphaByte = (alphaProgress * 255f).toInt().coerceIn(0, 255)
                if (alphaByte <= 2) continue

                // Color resolution
                val baseTextColor = when (colorMode) {
                    ColorMode.THEME -> M3Theme.currentPrimary
                    ColorMode.CUSTOM -> customColor
                    ColorMode.DYNAMIC -> {
                        when {
                            popup.isHeal -> healColor
                            popup.isCrit -> critColor
                            else -> Color4b.fromHex("#FFD60A")
                        }
                    }
                }
                val textColor = baseTextColor.alpha(alphaByte)

                val fontSize = 8.5f * baseScale * popScale
                val textW = font.getWidth(popup.text, fontSize)
                val textH = fontSize

                val cx = screen.x
                val cy = screen.y

                val drawX = cx - textW * 0.5f
                val drawY = cy - textH * 0.5f

                if (style == Style.PILL) {
                    val padX = 3.5f * baseScale
                    val padY = 2.0f * baseScale
                    val pillW = textW + padX * 2f
                    val pillH = textH + padY * 2f
                    val pillX = cx - pillW * 0.5f
                    val pillY = cy - pillH * 0.5f
                    val pillRadius = pillH * 0.45f

                    // Frosted dark pill background
                    val pillBg = Color4b(18, 20, 26, (alphaByte * 0.65f).toInt())
                    RenderUtils.roundedRect(
                        matrix = matrix,
                        x = pillX,
                        y = pillY,
                        width = pillW,
                        height = pillH,
                        color = pillBg,
                        radius = pillRadius,
                        pipeline = ClientRenderPipeline.HUD_RECT
                    )

                    // Accent border if critical strike
                    if (popup.isCrit) {
                        val borderCol = critColor.alpha((alphaByte * 0.70f).toInt())
                        RenderUtils.roundedRectWithBorder(
                            matrix = matrix,
                            x = pillX,
                            y = pillY,
                            width = pillW,
                            height = pillH,
                            color = Color4b.TRANSPARENT,
                            radius = pillRadius,
                            borderWidth = 0.8f,
                            borderColor = borderCol,
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                    }
                } else if (style == Style.GLOW) {
                    // Soft glow behind text
                    val glowCol = textColor.alpha((alphaByte * 0.25f).toInt())
                    font.drawString(matrix, popup.text, drawX - 1f, drawY, fontSize, glowCol)
                    font.drawString(matrix, popup.text, drawX + 1f, drawY, fontSize, glowCol)
                    font.drawString(matrix, popup.text, drawX, drawY - 1f, fontSize, glowCol)
                    font.drawString(matrix, popup.text, drawX, drawY + 1f, fontSize, glowCol)
                }

                // Render main text
                font.drawString(matrix, popup.text, drawX, drawY, fontSize, textColor)
            }
        }
    }
}
