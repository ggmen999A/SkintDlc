package com.sixeyes.client.gui.material

import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin

object HolidayAmbientRenderer {

    private class Snowflake(
        var x: Float,
        var y: Float,
        val speed: Float,
        val size: Float,
        val alpha: Float,
        val swaySpeed: Float,
        val swayAmp: Float,
        val seed: Float,
        val layer: Int // 0: background (small/slow), 1: midground, 2: foreground (large/fluffy)
    )

    private val random = Random(1225L)
    private var snowflakes: List<Snowflake>? = null
    private var lastScreenW = 0f
    private var lastScreenH = 0f
    private var lastSliderSoundTime = 0L

    private fun initSnowflakes(screenW: Float, screenH: Float) {
        val totalCount = 70
        snowflakes = List(totalCount) { i ->
            val layer = when {
                i < 30 -> 0
                i < 56 -> 1
                else -> 2
            }
            val (baseSpeed, baseSize, baseAlpha) = when (layer) {
                0 -> Triple(14f + random.nextFloat() * 18f, 1.2f + random.nextFloat() * 0.8f, 0.22f + random.nextFloat() * 0.25f)
                1 -> Triple(26f + random.nextFloat() * 32f, 2.2f + random.nextFloat() * 1.2f, 0.45f + random.nextFloat() * 0.35f)
                else -> Triple(48f + random.nextFloat() * 36f, 3.8f + random.nextFloat() * 1.6f, 0.70f + random.nextFloat() * 0.28f)
            }
            Snowflake(
                x = random.nextFloat() * screenW,
                y = random.nextFloat() * screenH,
                speed = baseSpeed,
                size = baseSize,
                alpha = baseAlpha,
                swaySpeed = 1.0f + random.nextFloat() * 2.2f,
                swayAmp = 8f + random.nextFloat() * 20f,
                seed = random.nextFloat() * 100f,
                layer = layer
            )
        }
        lastScreenW = screenW
        lastScreenH = screenH
    }

    /**
     * Renders gentle multi-layered falling snow particles across the screen with authentic winter depth.
     */
    fun renderSnowfall(matrix: Matrix4f, screenW: Float, screenH: Float, dt: Float) {
        if (screenW <= 10f || screenH <= 10f) return

        var flakes = snowflakes
        if (flakes == null || kotlin.math.abs(screenW - lastScreenW) > 100f || kotlin.math.abs(screenH - lastScreenH) > 100f) {
            initSnowflakes(screenW, screenH)
            flakes = snowflakes ?: return
        }

        val nowSec = (System.currentTimeMillis() % 1000000L) / 1000.0f
        val wind = sin((nowSec * 0.35f).toDouble()).toFloat() * 12f

        for (flake in flakes) {
            flake.y += flake.speed * dt
            if (flake.y > screenH + 12f) {
                flake.y = -8f
                flake.x = random.nextFloat() * screenW
            }

            val sway = sin((nowSec * flake.swaySpeed + flake.seed).toDouble()).toFloat() * flake.swayAmp
            val drawX = (flake.x + sway + wind * (flake.layer + 1) * 0.4f).coerceIn(0f, screenW)
            val flakeAlpha = (flake.alpha * 255).toInt().coerceIn(0, 255)

            if (flake.layer == 2) {
                // Foreground fluffy snowflake: soft glowing aura + crisp core
                val haloAlpha = (flakeAlpha * 0.35f).toInt().coerceIn(0, 255)
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = drawX - 1.2f,
                    y = flake.y - 1.2f,
                    width = flake.size + 2.4f,
                    height = flake.size + 2.4f,
                    color = Color4b(240, 248, 255, haloAlpha),
                    radius = (flake.size + 2.4f) * 0.5f,
                    pipeline = ClientRenderPipeline.LOW
                )
            }

            RenderUtils.roundedRect(
                matrix = matrix,
                x = drawX,
                y = flake.y,
                width = flake.size,
                height = flake.size,
                color = Color4b(255, 255, 255, flakeAlpha),
                radius = flake.size * 0.5f,
                pipeline = ClientRenderPipeline.LOW
            )
        }
    }

    /**
     * Renders procedural fluffy snowdrifts and hanging icicles along the top curved rim of a category panel.
     */
    fun renderPanelSnowCap(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        outerRadius: Float,
        alphaNorm: Float
    ) {
        if (alphaNorm <= 0.05f) return

        val snowWhite = Color4b(250, 253, 255, (245 * alphaNorm).toInt().coerceIn(0, 255))
        val snowShadow = Color4b(165, 210, 245, (135 * alphaNorm).toInt().coerceIn(0, 255))
        val snowHighlight = Color4b(255, 255, 255, (255 * alphaNorm).toInt().coerceIn(0, 255))
        val frostPad = Color4b(242, 248, 255, (215 * alphaNorm).toInt().coerceIn(0, 255))

        // 1. Base frosted snow foundation resting on the panel top rim
        RenderUtils.customRoundedRect(
            matrix = matrix,
            x = x - 0.5f,
            y = y - 2f,
            width = width + 1f,
            height = 4.5f,
            color = frostPad,
            topLeft = outerRadius + 1f,
            topRight = outerRadius + 1f,
            bottomRight = 1.5f,
            bottomLeft = 1.5f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 1b. Cool blueish underside depth shadow
        RenderUtils.roundedRect(
            matrix = matrix,
            x = x + 1.5f,
            y = y + 1.8f,
            width = width - 3f,
            height = 1.2f,
            color = snowShadow,
            radius = 0.6f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 2. Fluffy organic snowdrifts (overlapping puffy mounds of varying widths & heights)
        val moundDefs = arrayOf(
            // relX, relW, moundH — kept shallow so the category title stays clear
            Triple(0.00f, 0.17f, 4.6f),
            Triple(0.13f, 0.18f, 5.8f),
            Triple(0.27f, 0.16f, 4.3f),
            Triple(0.39f, 0.20f, 6.1f),
            Triple(0.55f, 0.16f, 4.5f),
            Triple(0.67f, 0.18f, 5.7f),
            Triple(0.81f, 0.19f, 4.8f)
        )

        for ((relX, relW, mH) in moundDefs) {
            val mX = x + width * relX
            val mW = width * relW
            val mY = y - mH * 0.45f

            // Shadow under mound
            RenderUtils.roundedRect(
                matrix = matrix,
                x = mX,
                y = mY + 1.2f,
                width = mW,
                height = mH,
                color = snowShadow,
                radius = mH * 0.5f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
            // Crisp snow body
            RenderUtils.roundedRect(
                matrix = matrix,
                x = mX,
                y = mY,
                width = mW,
                height = mH,
                color = snowWhite,
                radius = mH * 0.5f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
            // Delicate top highlight
            RenderUtils.roundedRect(
                matrix = matrix,
                x = mX + 1.5f,
                y = mY + 0.4f,
                width = (mW - 3f).coerceAtLeast(2f),
                height = 1.0f,
                color = snowHighlight,
                radius = 0.5f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        // 3. Hanging delicate icicles (сосульки)
        renderIcicle(matrix, x + 20f, y + 2f, length = 4.2f, width = 2.4f, alphaNorm)
        renderIcicle(matrix, x + width - 26f, y + 2f, length = 3.2f, width = 2.0f, alphaNorm)

        // 4. Subtle periodic crystalline sparkle on snow
        val timeSec = (System.currentTimeMillis() % 1000000L) / 1000.0f
        val sparklePhase = (sin((timeSec * 2.6f + x * 0.05f).toDouble()) * 0.5f + 0.5f).toFloat()
        if (sparklePhase > 0.65f) {
            val sparkA = (((sparklePhase - 0.65f) / 0.35f) * 255 * alphaNorm).toInt().coerceIn(0, 255)
            val sparkX = x + width * 0.48f
            val sparkY = y - 2.6f
            val sparkCol = Color4b(255, 255, 255, sparkA)
            // 4-pointed diamond glint
            RenderUtils.line(matrix, sparkX - 2.5f, sparkY, sparkX + 2.5f, sparkY, 1.0f, sparkCol, ClientRenderPipeline.WINDOW_RECT)
            RenderUtils.line(matrix, sparkX, sparkY - 2.5f, sparkX, sparkY + 2.5f, 1.0f, sparkCol, ClientRenderPipeline.WINDOW_RECT)
        }
    }

    private fun renderIcicle(
        matrix: Matrix4f,
        ix: Float,
        iy: Float,
        length: Float,
        width: Float,
        alphaNorm: Float
    ) {
        val iceTop = Color4b(200, 235, 255, (230 * alphaNorm).toInt().coerceIn(0, 255))
        val iceMid = Color4b(175, 220, 255, (160 * alphaNorm).toInt().coerceIn(0, 255))
        val iceTip = Color4b(185, 230, 255, (90 * alphaNorm).toInt().coerceIn(0, 255))

        val h1 = length * 0.45f
        val h2 = length * 0.35f
        val h3 = length * 0.20f

        // Top tier
        RenderUtils.roundedRect(
            matrix = matrix,
            x = ix - width * 0.5f,
            y = iy,
            width = width,
            height = h1,
            color = iceTop,
            radius = width * 0.35f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
        // Mid tier
        RenderUtils.roundedRect(
            matrix = matrix,
            x = ix - width * 0.35f,
            y = iy + h1 - 0.5f,
            width = width * 0.7f,
            height = h2,
            color = iceMid,
            radius = width * 0.25f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
        // Tip tier
        RenderUtils.roundedRect(
            matrix = matrix,
            x = ix - width * 0.2f,
            y = iy + h1 + h2 - 0.8f,
            width = width * 0.4f,
            height = h3,
            color = iceTip,
            radius = width * 0.15f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
    }

    private val retroBulbColors = arrayOf(
        UIColors.festiveRuby,
        UIColors.festiveGold,
        UIColors.festiveEmerald,
        Color4b(115, 205, 255, 255), // Arctic Cyan
        Color4b(255, 140, 50, 255),  // Amber Glow
        Color4b(220, 110, 235, 255)  // Festive Amethyst
    )

    /**
     * Renders a cozy twinkling retro garland along the top bar or screen edge with smooth catenary curves,
     * vintage C9 faceted light bulbs, inner filaments, and multi-layered warm Bloom.
     */
    fun renderGarland(matrix: Matrix4f, screenW: Float, topY: Float, alphaNorm: Float) {
        if (screenW <= 100f || alphaNorm <= 0.05f) return

        val swagWidth = 85f
        val swagCount = (screenW / swagWidth).toInt().coerceAtLeast(3)
        val actualSwagW = screenW / swagCount

        val wireAlpha = (95 * alphaNorm).toInt().coerceIn(0, 255)
        val wireColor = Color4b(34, 46, 38, wireAlpha)
        val timeSec = (System.currentTimeMillis() % 1000000L) / 1000.0f

        var bulbGlobalIndex = 0

        for (s in 0 until swagCount) {
            val xStart = s * actualSwagW
            val xEnd = (s + 1) * actualSwagW
            val sagMax = 5.2f

            // 1. Draw smooth catenary curve for wire using 12 interpolated segments
            val segments = 12
            var prevX = xStart
            var prevY = topY

            for (seg in 1..segments) {
                val u = seg.toFloat() / segments
                val curX = xStart + u * (xEnd - xStart)
                val sag = sin(u * PI).toFloat() * sagMax
                val curY = topY + sag

                RenderUtils.line(
                    matrix = matrix,
                    x1 = prevX,
                    y1 = prevY,
                    x2 = curX,
                    y2 = curY,
                    thickness = 1.15f,
                    color = wireColor,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
                prevX = curX
                prevY = curY
            }

            // 2. Place 3 vintage C9 bulbs along each swag arc
            val bulbsInSwag = 3
            for (b in 1..bulbsInSwag) {
                val u = b.toFloat() / (bulbsInSwag + 1)
                val bulbX = xStart + u * (xEnd - xStart)
                val sag = sin(u * PI).toFloat() * sagMax
                val bulbY = topY + sag

                bulbGlobalIndex++
                val baseCol = retroBulbColors[bulbGlobalIndex % retroBulbColors.size]

                // Micro pulse and gentle sway animation
                val pulse = (sin((timeSec * 3.2f + bulbGlobalIndex * 1.35f).toDouble()) * 0.32f + 0.68f).toFloat()
                val bulbA = (245 * pulse * alphaNorm).toInt().coerceIn(0, 255)
                val bulbCol = baseCol.with(a = bulbA)

                // Multi-pass warm Bloom glow
                val glowA1 = (45 * pulse * alphaNorm).toInt().coerceIn(0, 255)
                val glowA2 = (80 * pulse * alphaNorm).toInt().coerceIn(0, 255)

                if (glowA1 > 0) {
                    RenderUtils.roundedRect(
                        matrix = matrix,
                        x = bulbX - 6.5f,
                        y = bulbY - 2f,
                        width = 15f,
                        height = 17f,
                        color = baseCol.with(a = glowA1),
                        radius = 7.5f,
                        pipeline = ClientRenderPipeline.WINDOW_RECT
                    )
                }
                if (glowA2 > 0) {
                    RenderUtils.roundedRect(
                        matrix = matrix,
                        x = bulbX - 4f,
                        y = bulbY - 0.5f,
                        width = 10f,
                        height = 12f,
                        color = baseCol.with(a = glowA2),
                        radius = 5f,
                        pipeline = ClientRenderPipeline.WINDOW_RECT
                    )
                }

                // Vintage ribbed socket (dark green / antique brass)
                val socketA = (230 * alphaNorm).toInt().coerceIn(0, 255)
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = bulbX - 1.8f,
                    y = bulbY - 1.6f,
                    width = 3.6f,
                    height = 2.4f,
                    color = Color4b(38, 44, 40, socketA),
                    radius = 0.6f,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )

                // Faceted C9 glass bulb body (tapered teardrop)
                RenderUtils.customRoundedRect(
                    matrix = matrix,
                    x = bulbX - 2.2f,
                    y = bulbY + 0.8f,
                    width = 4.4f,
                    height = 6.4f,
                    color = bulbCol,
                    topLeft = 2.2f,
                    topRight = 2.2f,
                    bottomRight = 1.2f,
                    bottomLeft = 1.2f,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )

                // Radiant inner filament (warm glowing core)
                val filamentA = (235 * pulse * alphaNorm).toInt().coerceIn(0, 255)
                RenderUtils.line(
                    matrix = matrix,
                    x1 = bulbX,
                    y1 = bulbY + 1.6f,
                    x2 = bulbX,
                    y2 = bulbY + 4.2f,
                    thickness = 0.9f,
                    color = Color4b(255, 250, 215, filamentA),
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            }
        }
    }

    /**
     * Renders a soft icy frost vignette in the screen corners when ClickGUI is open.
     */
    fun renderFrostVignette(matrix: Matrix4f, screenW: Float, screenH: Float, alphaNorm: Float) {
        if (alphaNorm <= 0.05f) return
        val cornerSize = 75f
        val frostCol = Color4b(180, 220, 250, (30 * alphaNorm).toInt().coerceIn(0, 255))
        val clearCol = Color4b.TRANSPARENT

        // Top-Left corner frost
        RenderUtils.gradientRect(matrix, 0f, 0f, cornerSize, cornerSize, frostCol, clearCol, clearCol, clearCol, ClientRenderPipeline.LOW)
        // Top-Right corner frost
        RenderUtils.gradientRect(matrix, screenW - cornerSize, 0f, cornerSize, cornerSize, clearCol, frostCol, clearCol, clearCol, ClientRenderPipeline.LOW)
        // Bottom-Left corner frost
        RenderUtils.gradientRect(matrix, 0f, screenH - cornerSize, cornerSize, cornerSize, clearCol, clearCol, clearCol, frostCol, ClientRenderPipeline.LOW)
        // Bottom-Right corner frost
        RenderUtils.gradientRect(matrix, screenW - cornerSize, screenH - cornerSize, cornerSize, cornerSize, clearCol, clearCol, frostCol, clearCol, ClientRenderPipeline.LOW)
    }

    // --- Holiday Audio System ---

    fun playToggleSound(enabled: Boolean) {
        try {
            val sound = if (enabled) SoundEvents.NOTE_BLOCK_CHIME.value() else SoundEvents.NOTE_BLOCK_BELL.value()
            val pitch = if (enabled) 1.65f else 1.15f
            val volume = if (enabled) 0.65f else 0.55f
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(sound, pitch, volume))
        } catch (_: Exception) {}
    }

    fun playExpandSound() {
        try {
            Minecraft.getInstance().soundManager.play(
                SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.4f, 0.40f)
            )
        } catch (_: Exception) {}
    }

    fun playTabSound() {
        try {
            Minecraft.getInstance().soundManager.play(
                SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.35f, 0.45f)
            )
        } catch (_: Exception) {}
    }

    fun playSliderStepSound() {
        val now = System.currentTimeMillis()
        if (now - lastSliderSoundTime < 65L) return
        lastSliderSoundTime = now
        try {
            Minecraft.getInstance().soundManager.play(
                SimpleSoundInstance.forUI(SoundEvents.SNOW_STEP, 1.25f, 0.25f)
            )
        } catch (_: Exception) {}
    }
}
