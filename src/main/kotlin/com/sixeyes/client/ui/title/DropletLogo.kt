package com.sixeyes.client.ui.title

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import kotlin.math.*

class DropletLogo(private val name: String) {
    companion object {
        const val ASPECT = 1.34f
        private const val FRAME_NANOS = 14_000_000L
    }

    private var texture: DynamicTexture? = null
    private var nativeImage: NativeImage? = null
    private var id: Identifier? = null
    private var width: Int = 0
    private var height: Int = 0
    private var coverage: FloatArray = FloatArray(0)
    private var below: FloatArray = FloatArray(0)
    private var above: FloatArray = FloatArray(0)
    private var surfaceFront: FloatArray = FloatArray(0)
    private var surfaceBack: FloatArray = FloatArray(0)
    private var bottom: Float = 0f
    private var top: Float = 0f
    private var lastPaint: Long = 0L
    private var lastLevel: Float = -1f
    private var lastColors: Int = 0

    fun draw(guiGraphics: GuiGraphicsExtractor, x: Float, y: Float, width: Float, level: Float, alpha: Float) {
        if (alpha <= 0.003f || width <= 1f) return
        val scale = Minecraft.getInstance().window.guiScale
        val pw = maxOf(8, (width * scale).roundToInt())
        val ph = (pw * ASPECT).roundToInt()
        ensure(pw, ph)

        val tex = texture ?: return
        val currentId = id ?: return

        val now = System.nanoTime()
        val colors = Theme.accent * 31 + Theme.accent2
        if (now - lastPaint >= FRAME_NANOS || abs(level - lastLevel) > 0.002f || colors != lastColors) {
            lastPaint = now
            lastLevel = level
            lastColors = colors
            paint(level.coerceIn(0f, 1f), Theme.time())
            tex.upload()
        }

        val px = (x * scale).roundToInt() / scale.toFloat()
        val py = (y * scale).roundToInt() / scale.toFloat()
        val dw = pw / scale
        val dh = ph / scale

        val color = Theme.fade(-1, alpha)
        guiGraphics.blit(
            RenderPipelines.GUI_TEXTURED,
            currentId,
            px.toInt(),
            py.toInt(),
            0f,
            0f,
            dw,
            dh,
            dw,
            dh,
            color
        )
    }

    fun close() {
        val currentId = id
        if (currentId != null) {
            Minecraft.getInstance().textureManager.release(currentId)
        }
        texture?.close()
        nativeImage?.close()
        texture = null
        nativeImage = null
        id = null
        width = 0
        height = 0
    }

    private fun ensure(pw: Int, ph: Int) {
        if (texture == null || pw != width || ph != height) {
            close()
            try {
                val img = NativeImage(NativeImage.Format.RGBA, pw, ph, false)
                val dyn = DynamicTexture({ "droplet_$name" }, img)
                val texId = Identifier.fromNamespaceAndPath("sixeyes", "dynamic/droplet_$name")
                Minecraft.getInstance().textureManager.register(texId, dyn)
                this.nativeImage = img
                this.texture = dyn
                this.id = texId
            } catch (e: Exception) {
                e.printStackTrace()
                this.texture = null
                this.nativeImage = null
                return
            }

            this.width = pw
            this.height = ph
            this.lastLevel = -1f
            prepare()
        }
    }

    private fun prepare() {
        val n = width * height
        coverage = FloatArray(n)
        below = FloatArray(n * 4)
        above = FloatArray(n * 4)
        surfaceFront = FloatArray(width)
        surfaceBack = FloatArray(width)

        val pad = maxOf(1.5f, width * 0.02f)
        val radius = width / 2.0f - pad
        val cx = width / 2.0f
        val cy = height - pad - radius
        val tipY = pad
        val round = width * 0.06f
        bottom = cy + radius
        top = tipY
        val innerRadius = radius - round
        val h = maxOf(cy - (tipY + round), innerRadius + 1.0f)
        val side = sqrt(h * h - innerRadius * innerRadius)
        val sinB = side / h
        val cosB = innerRadius / h
        val tangentX = innerRadius * sinB
        val tangentY = -innerRadius * cosB
        val dirX = tangentX / side
        val dirY = (tangentY + h) / side

        for (py in 0 until height) {
            for (px in 0 until width) {
                val x = abs(px + 0.5f - cx)
                val y = py + 0.5f - cy
                val inner: Float
                var nx: Float
                var ny: Float
                if (y > tangentY) {
                    val len = sqrt(x * x + y * y)
                    inner = len - innerRadius
                    nx = if (len > 0f) x / len else 0f
                    ny = if (len > 0f) y / len else 1f
                } else if (x * dirX + (y + h) * dirY < 0f) {
                    val dy = y + h
                    val len = sqrt(x * x + dy * dy)
                    inner = len
                    nx = if (len > 0f) x / len else 0f
                    ny = if (len > 0f) dy / len else -1f
                } else {
                    inner = x * dirY - (y + h) * dirX
                    nx = dirY
                    ny = -dirX
                }

                val sd = inner - round
                val cov = (0.5f - sd).coerceIn(0f, 1f)
                val i = py * width + px
                coverage[i] = cov
                if (cov > 0f) {
                    if (px + 0.5f < cx) {
                        nx = -nx
                    }
                    val depth = -sd
                    val t = ((py + 0.5f - top) / (bottom - top)).coerceIn(0f, 1f)
                    val bodyA = 0.13f - 0.06f * t
                    put(below, i, 1f * bodyA, 1f * bodyA, 1f * bodyA, bodyA)

                    var r = 0f
                    var g = 0f
                    var b = 0f
                    var a = 0f
                    val shade = ((1f - depth / (radius * 0.28f)).coerceIn(0f, 1f)).pow(2f) * maxOf(0f, ny) * 0.3f
                    a = over(a, shade)
                    r *= 1f - shade
                    g *= 1f - shade
                    b *= 1f - shade

                    val light = (0.3f + 0.7f * maxOf(0f, -(nx * 0.55f + ny * 0.83f))).coerceIn(0f, 1f)
                    val rimWidth = maxOf(0.8f, width * 0.012f)
                    val rimT = (depth - rimWidth * 0.9f) / rimWidth
                    val rim = exp(-rimT * rimT) * (0.22f + 0.58f * light)
                    r = r * (1f - rim) + rim
                    g = g * (1f - rim) + rim
                    b = b * (1f - rim) + rim
                    a = over(a, rim)

                    val sx = px + 0.5f - (cx - radius * 0.4f)
                    val sy = py + 0.5f - (cy - radius * 0.28f)
                    val cos = 0.82f
                    val sin = 0.57f
                    val u = (sx * cos + sy * sin) / (radius * 0.11f)
                    val v = (-sx * sin + sy * cos) / (radius * 0.27f)
                    val spec = ((1f - (u * u + v * v)).coerceIn(0f, 1f)).pow(1.6f) * 0.5f
                    r = r * (1f - spec) + spec
                    g = g * (1f - spec) + spec
                    b = b * (1f - spec) + spec
                    a = over(a, spec)
                    put(above, i, r, g, b, a)
                }
            }
        }
    }

    private fun over(dst: Float, src: Float): Float = src + dst * (1f - src)

    private fun put(layer: FloatArray, i: Int, r: Float, g: Float, b: Float, a: Float) {
        val o = i * 4
        layer[o] = r
        layer[o + 1] = g
        layer[o + 2] = b
        layer[o + 3] = a
    }

    private fun paint(level: Float, time: Float) {
        val img = nativeImage ?: return
        val eased = if (level <= 0f) 0f else if (level >= 1f) 1f else level.pow(0.85f)
        val surface = bottom - eased * (bottom - top)
        val amp = width * 0.03f * (minOf(eased, 1f - eased) * 7f).coerceIn(0f, 1f)
        val tau = (PI * 2).toFloat()

        for (px in 0 until width) {
            val x = (px + 0.5f) / width
            val w1 = sin(x * tau * 1.15f + time * 2.3f)
            val w2 = sin(x * tau * 2.1f - time * 1.7f + 1.3f)
            surfaceFront[px] = surface + amp * (0.65f * w1 + 0.35f * w2)
            surfaceBack[px] = surface - amp * 0.6f + amp * 0.7f * sin(x * tau * 0.9f - time * 1.9f + 2.4f)
        }

        val accent = Theme.accent
        val accent2 = Theme.accent2
        val topColor = Theme.lerpColor(accent, -1, 0.2f)
        val bottomColor = Theme.lerpColor(accent2, -16777216, 0.22f)
        val backColor = Theme.lerpColor(accent2, -1, 0.1f)
        val br = Theme.red(backColor) / 255.0f
        val bg = Theme.green(backColor) / 255.0f
        val bb = Theme.blue(backColor) / 255.0f
        val span = maxOf(1.0f, bottom - surface)

        for (py in 0 until height) {
            val y = py + 0.5f
            val t = ((y - surface) / span).coerceIn(0f, 1f)
            val liquid = Theme.lerpColor(topColor, bottomColor, t)
            val lr = Theme.red(liquid) / 255.0f
            val lg = Theme.green(liquid) / 255.0f
            val lb = Theme.blue(liquid) / 255.0f

            for (px in 0 until width) {
                val i = py * width + px
                val cov = coverage[i]
                if (cov > 0f) {
                    val o = i * 4
                    var r = below[o]
                    var g = below[o + 1]
                    var b = below[o + 2]
                    var a = below[o + 3]
                    val back = (y - surfaceBack[px] + 0.5f).coerceIn(0f, 1f) * 0.5f
                    if (back > 0f) {
                        r = br * back + r * (1f - back)
                        g = bg * back + g * (1f - back)
                        b = bb * back + b * (1f - back)
                        a = back + a * (1f - back)
                    }

                    val distance = y - surfaceFront[px]
                    val front = (distance + 0.5f).coerceIn(0f, 1f) * 0.94f
                    if (front > 0f) {
                        r = lr * front + r * (1f - front)
                        g = lg * front + g * (1f - front)
                        b = lb * front + b * (1f - front)
                        a = front + a * (1f - front)
                    }

                    if (eased > 0f && eased < 1f) {
                        val lineWidth = maxOf(0.9f, width * 0.011f)
                        val d = distance / lineWidth
                        val line = exp(-d * d) * 0.55f
                        r = line + r * (1f - line)
                        g = line + g * (1f - line)
                        b = line + b * (1f - line)
                        a = line + a * (1f - line)
                    }

                    val sa = above[o + 3]
                    r = above[o] + r * (1f - sa)
                    g = above[o + 1] + g * (1f - sa)
                    b = above[o + 2] + b * (1f - sa)
                    a = sa + a * (1f - sa)
                    a *= cov

                    if (a <= 0.002f) {
                        img.setPixelABGR(px, py, 0)
                    } else {
                        val inv = 1.0f / (a / cov)
                        val ir = minOf(255, (r * inv * 255.0f).roundToInt())
                        val ig = minOf(255, (g * inv * 255.0f).roundToInt())
                        val ib = minOf(255, (b * inv * 255.0f).roundToInt())
                        val ia = minOf(255, (a * 255.0f).roundToInt())
                        // setPixelABGR expects: ia << 24 | ib << 16 | ig << 8 | ir
                        img.setPixelABGR(px, py, (ia shl 24) or (ib shl 16) or (ig shl 8) or ir)
                    }
                }
            }
        }
    }
}
