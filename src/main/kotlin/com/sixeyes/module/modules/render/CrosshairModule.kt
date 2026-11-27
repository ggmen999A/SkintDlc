package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.sound.ClientSounds
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket
import net.minecraft.world.entity.player.Player
import org.joml.Matrix4f
import sweetie.evaware.flora.api.Commando
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * CrosshairModule: Custom responsive crosshair with dynamic movement spread,
 * circular attack cooldown indicator, and animated hitmarkers with sound.
 */
object CrosshairModule : Module(
    name = "Crosshair",
    category = RENDER,
    description = "Custom dynamic crosshair with movement spread, cooldown arc and hitmarkers",
    subCategory = SubCategory.COSMETIC
) {
    enum class CrosshairStyle(val displayName: String) {
        CROSS_DOT("Cross Dot"),
        CROSS("Cross"),
        T_SHAPE("T-Shape"),
        DOT("Dot"),
        CIRCLE("Circle")
    }

    enum class ColorMode(val displayName: String) {
        THEME("Theme"),
        CUSTOM("Custom")
    }

    val style by enum(
        name = "Style",
        defaultValue = CrosshairStyle.CROSS_DOT,
        nameMapper = { it.displayName },
        description = "Geometry style of the crosshair"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = ColorMode.CUSTOM,
        nameMapper = { it.displayName },
        description = "Color mode: Client theme or Custom"
    )

    val color by color(
        name = "Color",
        value = Color4b.WHITE,
        description = "Main crosshair color in Custom mode",
        isVisible = { colorMode == ColorMode.CUSTOM }
    )

    val outline by boolean(
        name = "Outline",
        value = true,
        description = "Dark shadow outline around crosshair elements"
    )

    val length by number(
        name = "Length",
        value = 4.0,
        min = 1.0,
        max = 12.0,
        step = 0.5,
        precision = 1,
        unit = "px",
        description = "Length of each crosshair bar",
        isVisible = { style != CrosshairStyle.DOT }
    )

    val gap by number(
        name = "Gap",
        value = 2.5,
        min = 0.0,
        max = 10.0,
        step = 0.5,
        precision = 1,
        unit = "px",
        description = "Center gap distance",
        isVisible = { style != CrosshairStyle.DOT }
    )

    val thickness by number(
        name = "Thickness",
        value = 1.25,
        min = 0.5,
        max = 3.5,
        step = 0.25,
        precision = 2,
        unit = "px",
        description = "Thickness of crosshair lines"
    )

    val dynamic by boolean(
        name = "Dynamic Spread",
        value = true,
        description = "Expands gap during movement, jumping, and attack cooldown"
    )

    val cooldownRing by boolean(
        name = "Cooldown Arc",
        value = true,
        description = "Draws circular attack reload progress around crosshair"
    )

    val hitMarker by boolean(
        name = "Hit Marker",
        value = true,
        description = "Animated X indicator when damaging enemies"
    )

    val hitColor by color(
        name = "Hit Color",
        value = Color4b.fromHex("#FF453A"),
        description = "Color of the hitmarker animation",
        isVisible = { hitMarker }
    )

    val hitSound by boolean(
        name = "Hit Sound",
        value = true,
        description = "Play subtle hit audio cue",
        isVisible = { hitMarker }
    )

    private var lastHitTime = 0L
    private var smoothedSpread = 0f

    fun triggerHitmarker() {
        lastHitTime = System.currentTimeMillis()
        if (hitSound) {
            safeRun {
                ClientSounds.play(ClientSounds.ACTION_HIT, 1.2f, 0.75f)
            }
        }
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (!isEnabled() || !inGame) return
        val packet = event.packet
        if (packet is ClientboundHurtAnimationPacket) {
            safeRun {
                val targetEntity = level.getEntity(packet.id)
                val localPlayer = player
                if (targetEntity != null && targetEntity !== localPlayer) {
                    val dist = localPlayer.distanceTo(targetEntity)
                    if (dist <= 6.5) {
                        triggerHitmarker()
                    }
                }
            }
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled() || !inGame) return
        safeRun {
            val localPlayer = player
            val matrix = MatrixControl.matrix4fStack
            val guiW = mc.window.guiScaledWidth.toFloat()
            val guiH = mc.window.guiScaledHeight.toFloat()
            val cx = guiW * 0.5f
            val cy = guiH * 0.5f

            // Dynamic spread calculation
            val targetSpread = if (dynamic) {
                val speed = localPlayer.deltaMovement.horizontalDistance()
                val movementExtra = (speed * 14.0).toFloat().coerceIn(0f, 4.5f)
                val airExtra = if (!localPlayer.onGround()) 1.2f else 0f
                val cd = 1f - (localPlayer as Player).getAttackStrengthScale(0f)
                val cdExtra = cd * 2.5f
                movementExtra + airExtra + cdExtra
            } else {
                0f
            }

            smoothedSpread += (targetSpread - smoothedSpread) * 0.35f

            val baseGap = gap.toFloat() + smoothedSpread
            val t = thickness.toFloat()
            val len = length.toFloat()
            val mainColor = when (colorMode) {
                ColorMode.THEME -> M3Theme.currentPrimary
                ColorMode.CUSTOM -> color
            }

            when (style) {
                CrosshairStyle.CROSS_DOT, CrosshairStyle.CROSS, CrosshairStyle.T_SHAPE -> {
                    // Top
                    if (style != CrosshairStyle.T_SHAPE) {
                        drawBar(matrix, cx - t * 0.5f, cy - baseGap - len, t, len, mainColor, outline)
                    }
                    // Bottom
                    drawBar(matrix, cx - t * 0.5f, cy + baseGap, t, len, mainColor, outline)
                    // Left
                    drawBar(matrix, cx - baseGap - len, cy - t * 0.5f, len, t, mainColor, outline)
                    // Right
                    drawBar(matrix, cx + baseGap, cy - t * 0.5f, len, t, mainColor, outline)

                    if (style == CrosshairStyle.CROSS_DOT) {
                        drawDot(matrix, cx, cy, t * 0.9f + 0.4f, mainColor, outline)
                    }
                }
                CrosshairStyle.DOT -> {
                    val dotSize = (t * 1.6f).coerceAtLeast(1.5f)
                    drawDot(matrix, cx, cy, dotSize, mainColor, outline)
                }
                CrosshairStyle.CIRCLE -> {
                    val radius = baseGap + len * 0.5f
                    drawCircleOutline(matrix, cx, cy, radius, t, mainColor, outline)
                    drawDot(matrix, cx, cy, t * 0.8f, mainColor, outline)
                }
            }

            // Attack Cooldown Arc Ring
            if (cooldownRing) {
                val cdProgress = (localPlayer as Player).getAttackStrengthScale(0f)
                if (cdProgress < 0.99f) {
                    val cdRadius = baseGap + len + 3.0f
                    drawCooldownArc(matrix, cx, cy, cdRadius, cdProgress, mainColor)
                }
            }

            // Hitmarker X Animation
            if (hitMarker) {
                val hitElapsed = System.currentTimeMillis() - lastHitTime
                if (hitElapsed < 320L) {
                    val p = hitElapsed / 320f
                    val hitAlpha = ((1f - p * p) * 255f).toInt().coerceIn(0, 255)
                    val hitCol = hitColor.alpha(hitAlpha)
                    val hitGap = baseGap + 2.0f + p * 3.5f
                    val hitLen = 3.2f

                    drawHitmarkerArms(matrix, cx, cy, hitGap, hitLen, 1.2f, hitCol)
                }
            }
        }
    }

    private fun drawBar(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        col: Color4b,
        withOutline: Boolean
    ) {
        if (withOutline) {
            val outCol = Color4b(0, 0, 0, (col.a * 0.80f).toInt())
            RenderUtils.rect(matrix, x - 0.75f, y - 0.75f, w + 1.5f, h + 1.5f, outCol, ClientRenderPipeline.HUD_RECT)
        }
        RenderUtils.rect(matrix, x, y, w, h, col, ClientRenderPipeline.HUD_RECT)
    }

    private fun drawDot(
        matrix: Matrix4f,
        cx: Float,
        cy: Float,
        radius: Float,
        col: Color4b,
        withOutline: Boolean
    ) {
        val size = radius * 2f
        if (withOutline) {
            val outCol = Color4b(0, 0, 0, (col.a * 0.80f).toInt())
            val outRadius = radius + 0.75f
            RenderUtils.roundedRect(
                matrix, cx - outRadius, cy - outRadius, outRadius * 2f, outRadius * 2f, outCol, outRadius, ClientRenderPipeline.HUD_RECT
            )
        }
        RenderUtils.roundedRect(matrix, cx - radius, cy - radius, size, size, col, radius, ClientRenderPipeline.HUD_RECT)
    }

    private fun drawCircleOutline(
        matrix: Matrix4f,
        cx: Float,
        cy: Float,
        radius: Float,
        thickness: Float,
        col: Color4b,
        withOutline: Boolean
    ) {
        val segments = 24
        val angleStep = (2f * PI.toFloat()) / segments

        for (i in 0 until segments) {
            val a1 = i * angleStep
            val a2 = (i + 1) * angleStep
            val x1 = cx + cos(a1) * radius
            val y1 = cy + sin(a1) * radius
            val x2 = cx + cos(a2) * radius
            val y2 = cy + sin(a2) * radius

            if (withOutline) {
                val outCol = Color4b(0, 0, 0, (col.a * 0.75f).toInt())
                RenderUtils.line(matrix, x1, y1, x2, y2, thickness + 1.5f, outCol, ClientRenderPipeline.HUD_RECT)
            }
            RenderUtils.line(matrix, x1, y1, x2, y2, thickness, col, ClientRenderPipeline.HUD_RECT)
        }
    }

    private fun drawCooldownArc(
        matrix: Matrix4f,
        cx: Float,
        cy: Float,
        radius: Float,
        progress: Float,
        col: Color4b
    ) {
        val segments = (24 * progress).toInt().coerceAtLeast(2)
        val startAngle = -PI.toFloat() * 0.5f // 12 o'clock
        val totalSweep = 2f * PI.toFloat() * progress.coerceIn(0f, 1f)
        val angleStep = totalSweep / segments

        val arcCol = col.alpha((col.a * 0.85f).toInt())

        for (i in 0 until segments) {
            val a1 = startAngle + i * angleStep
            val a2 = startAngle + (i + 1) * angleStep
            val x1 = cx + cos(a1) * radius
            val y1 = cy + sin(a1) * radius
            val x2 = cx + cos(a2) * radius
            val y2 = cy + sin(a2) * radius

            RenderUtils.line(matrix, x1, y1, x2, y2, 1.25f, arcCol, ClientRenderPipeline.HUD_RECT)
        }
    }

    private fun drawHitmarkerArms(
        matrix: Matrix4f,
        cx: Float,
        cy: Float,
        gap: Float,
        len: Float,
        thick: Float,
        col: Color4b
    ) {
        val diag = 0.7071f // cos/sin 45 deg

        val g = gap * diag
        val l = (gap + len) * diag

        // Top-Right
        RenderUtils.line(matrix, cx + g, cy - g, cx + l, cy - l, thick, col, ClientRenderPipeline.HUD_RECT)
        // Top-Left
        RenderUtils.line(matrix, cx - g, cy - g, cx - l, cy - l, thick, col, ClientRenderPipeline.HUD_RECT)
        // Bottom-Right
        RenderUtils.line(matrix, cx + g, cy + g, cx + l, cy + l, thick, col, ClientRenderPipeline.HUD_RECT)
        // Bottom-Left
        RenderUtils.line(matrix, cx - g, cy + g, cx - l, cy + l, thick, col, ClientRenderPipeline.HUD_RECT)
    }
}
