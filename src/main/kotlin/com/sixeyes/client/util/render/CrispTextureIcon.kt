package com.sixeyes.client.util.render

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.textures.FilterMode
import com.sixeyes.client.extensions.CLIENT_ID
import com.sixeyes.client.extensions.LOGGER
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.listener.listeners.RenderListener
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.other.fromAssets
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import org.joml.Matrix4f
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders a full-color PNG asset into HUD/GUI at the exact physical pixel size
 * using Lanczos-3 resampling and pixel-grid snapping so small icons remain crisp
 * on both OpenGL and Vulkan without mipmap/bilinear blurring.
 */
class CrispTextureIcon(
    private val assetRelativePath: String,
    private val keyPrefix: String
) {
    internal class SourcePixels(
        val width: Int,
        val height: Int,
        val premulR: FloatArray,
        val premulG: FloatArray,
        val premulB: FloatArray,
        val alpha: FloatArray
    )

    private class CachedEntry(
        val identifier: Identifier,
        val texture: DynamicTexture,
        var glId: Int = -1
    )

    private var sourceLoaded = false
    private var sourcePixels: SourcePixels? = null
    private var textureCounter = 0

    // Bounded LRU cache avoids unbounded GPU uploads if the user drags the HUD scale slider.
    private val cache = object : LinkedHashMap<Int, CachedEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, CachedEntry>): Boolean {
            if (size <= MAX_CACHED_SIZES) return false
            val entry = eldest.value
            runCatching { mc.textureManager.release(entry.identifier) }
            runCatching { entry.texture.close() }
            return true
        }
    }

    /**
     * Draws the icon at ([x], [y]) with square extent [size] in GUI coordinates.
     */
    fun draw(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        size: Float,
        tint: Color4b = Color4b.WHITE,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        if (size <= 0f) return

        val guiScale = mc.window.guiScale.coerceAtLeast(1)
        val targetPx = (size * guiScale).roundToInt().coerceIn(MIN_TEXTURE_PX, MAX_TEXTURE_PX)
        val entry = getOrCreateEntry(targetPx) ?: return

        val snappedX = (x * guiScale).roundToInt() / guiScale.toFloat()
        val snappedY = (y * guiScale).roundToInt() / guiScale.toFloat()
        val drawSize = targetPx / guiScale.toFloat()

        val gfx = RenderUtils.currentGraphics
        if (gfx != null) {
            val curScissor = gfx.scissorStack.peek()
            if (curScissor != null &&
                (curScissor.right() - curScissor.left() <= 0 || curScissor.bottom() - curScissor.top() <= 0)
            ) {
                return
            }

            // Scale pose so innerBlit integer coords align exactly with physical pixels at any guiScale.
            val invScale = (guiScale * SUBPIXEL_MULT).toFloat()
            val subScale = 1f / invScale
            val pose = gfx.pose()
            pose.pushMatrix()
            pose.scale(subScale, subScale)
            try {
                val x0 = (snappedX * invScale).roundToInt()
                val y0 = (snappedY * invScale).roundToInt()
                val x1 = x0 + targetPx * SUBPIXEL_MULT
                val y1 = y0 + targetPx * SUBPIXEL_MULT
                gfx.innerBlit(
                    RenderPipelines.GUI_TEXTURED,
                    entry.identifier,
                    x0, x1, y0, y1,
                    0f, 1f, 0f, 1f,
                    tint.argb
                )
            } finally {
                pose.popMatrix()
            }
            return
        }

        val glId = resolveGlTextureId(entry)
        if (glId <= 0) return

        RenderUtils.texturedRect(
            matrix = matrix,
            x = snappedX,
            y = snappedY,
            width = drawSize,
            height = drawSize,
            textureId = glId,
            tint = tint,
            pipeline = pipeline
        )
    }

    @Synchronized
    private fun getOrCreateEntry(targetPx: Int): CachedEntry? {
        cache[targetPx]?.let { return it }

        val src = loadSource() ?: return null
        val nativeImage = resampleToNativeImage(src, targetPx)
        val id = Identifier.fromNamespaceAndPath(CLIENT_ID, "hud/${keyPrefix}_${targetPx}_${textureCounter++}")
        val dyn = DynamicTexture({ "${keyPrefix}_$targetPx" }, nativeImage)
        runCatching {
            dyn.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, false)
        }
        mc.textureManager.register(id, dyn)
        dyn.upload()

        val entry = CachedEntry(id, dyn)
        cache[targetPx] = entry
        return entry
    }

    @Synchronized
    private fun resolveGlTextureId(entry: CachedEntry): Int {
        if (entry.glId > 0) return entry.glId

        val glId = RenderUtils.getGlTextureId(entry.identifier)
        if (glId > 0 && RenderListener.isOpenGLActive()) {
            try {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, glId)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE)
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0)
            } catch (_: Exception) {}
            entry.glId = glId
        }
        return glId
    }

    internal fun loadSource(): SourcePixels? {
        if (sourceLoaded) return sourcePixels
        sourceLoaded = true

        val fullPath = "assets/$CLIENT_ID/$assetRelativePath"
        return try {
            val stream = fromAssets(fullPath)
            if (stream == null) {
                LOGGER.warn("Crisp icon asset not found: {}", fullPath)
                return null
            }
            val bi = stream.use { ImageIO.read(it) } ?: return null
            val w = bi.width
            val h = bi.height
            val n = w * h
            val pR = FloatArray(n)
            val pG = FloatArray(n)
            val pB = FloatArray(n)
            val pA = FloatArray(n)

            for (y in 0 until h) {
                for (x in 0 until w) {
                    val argb = bi.getRGB(x, y)
                    val a = ((argb ushr 24) and 0xFF) / 255f
                    val i = y * w + x
                    pA[i] = a
                    pR[i] = (((argb ushr 16) and 0xFF) / 255f) * a
                    pG[i] = (((argb ushr 8) and 0xFF) / 255f) * a
                    pB[i] = ((argb and 0xFF) / 255f) * a
                }
            }
            sourcePixels = SourcePixels(w, h, pR, pG, pB, pA)
            sourcePixels
        } catch (e: Exception) {
            LOGGER.error("Failed to load crisp icon asset: {}", fullPath, e)
            null
        }
    }

    private fun resampleToNativeImage(src: SourcePixels, targetSize: Int): NativeImage {
        val abgrPixels = resampleToAbgr(src, targetSize)
        val nativeImage = NativeImage(NativeImage.Format.RGBA, targetSize, targetSize, false)
        for (y in 0 until targetSize) {
            val rowOff = y * targetSize
            for (x in 0 until targetSize) {
                nativeImage.setPixelABGR(x, y, abgrPixels[rowOff + x])
            }
        }
        return nativeImage
    }

    internal fun resampleToAbgr(src: SourcePixels, targetSize: Int): IntArray {
        val dstCount = targetSize * targetSize
        val srcW = src.width
        val srcH = src.height

        var outR: FloatArray
        var outG: FloatArray
        var outB: FloatArray
        var outA: FloatArray

        if (srcW == targetSize && srcH == targetSize) {
            outR = src.premulR.copyOf()
            outG = src.premulG.copyOf()
            outB = src.premulB.copyOf()
            outA = src.alpha.copyOf()
        } else {
            val scaleX = srcW.toFloat() / targetSize
            val scaleY = srcH.toFloat() / targetSize
            val filterScaleX = maxOf(1f, scaleX)
            val filterScaleY = maxOf(1f, scaleY)
            val radiusX = 3f * filterScaleX
            val radiusY = 3f * filterScaleY

            val tmpR = FloatArray(targetSize * srcH)
            val tmpG = FloatArray(targetSize * srcH)
            val tmpB = FloatArray(targetSize * srcH)
            val tmpA = FloatArray(targetSize * srcH)

            for (x in 0 until targetSize) {
                val cx = (x + 0.5f) * scaleX - 0.5f
                val minSx = maxOf(0, floor(cx - radiusX).toInt())
                val maxSx = minOf(srcW - 1, ceil(cx + radiusX).toInt())
                val weights = FloatArray(maxSx - minSx + 1)
                var wSum = 0f
                for (sx in minSx..maxSx) {
                    val wt = lanczos((sx - cx) / filterScaleX)
                    weights[sx - minSx] = wt
                    wSum += wt
                }
                val invSum = if (abs(wSum) > 1e-6f) 1f / wSum else 1f
                for (y in 0 until srcH) {
                    var r = 0f
                    var g = 0f
                    var b = 0f
                    var a = 0f
                    val rowOff = y * srcW
                    for (sx in minSx..maxSx) {
                        val wt = weights[sx - minSx] * invSum
                        val idx = rowOff + sx
                        r += src.premulR[idx] * wt
                        g += src.premulG[idx] * wt
                        b += src.premulB[idx] * wt
                        a += src.alpha[idx] * wt
                    }
                    val oIdx = y * targetSize + x
                    tmpR[oIdx] = r
                    tmpG[oIdx] = g
                    tmpB[oIdx] = b
                    tmpA[oIdx] = a
                }
            }

            outR = FloatArray(dstCount)
            outG = FloatArray(dstCount)
            outB = FloatArray(dstCount)
            outA = FloatArray(dstCount)

            for (y in 0 until targetSize) {
                val cy = (y + 0.5f) * scaleY - 0.5f
                val minSy = maxOf(0, floor(cy - radiusY).toInt())
                val maxSy = minOf(srcH - 1, ceil(cy + radiusY).toInt())
                val weights = FloatArray(maxSy - minSy + 1)
                var wSum = 0f
                for (sy in minSy..maxSy) {
                    val wt = lanczos((sy - cy) / filterScaleY)
                    weights[sy - minSy] = wt
                    wSum += wt
                }
                val invSum = if (abs(wSum) > 1e-6f) 1f / wSum else 1f
                val rowOff = y * targetSize
                for (x in 0 until targetSize) {
                    var r = 0f
                    var g = 0f
                    var b = 0f
                    var a = 0f
                    for (sy in minSy..maxSy) {
                        val wt = weights[sy - minSy] * invSum
                        val idx = sy * targetSize + x
                        r += tmpR[idx] * wt
                        g += tmpG[idx] * wt
                        b += tmpB[idx] * wt
                        a += tmpA[idx] * wt
                    }
                    val oIdx = rowOff + x
                    val clampedA = a.coerceIn(0f, 1f)
                    outR[oIdx] = r.coerceIn(0f, clampedA)
                    outG[oIdx] = g.coerceIn(0f, clampedA)
                    outB[oIdx] = b.coerceIn(0f, clampedA)
                    outA[oIdx] = clampedA
                }
            }

            val sharpen = if (targetSize <= 36) 0.22f else 0.10f
            val sR = FloatArray(dstCount)
            val sG = FloatArray(dstCount)
            val sB = FloatArray(dstCount)
            val sA = FloatArray(dstCount)

            for (y in 0 until targetSize) {
                for (x in 0 until targetSize) {
                    var nR = 0f
                    var nG = 0f
                    var nB = 0f
                    var nA = 0f
                    for (oy in -1..1) {
                        val ny = (y + oy).coerceIn(0, targetSize - 1)
                        val rowOff = ny * targetSize
                        for (ox in -1..1) {
                            if (ox == 0 && oy == 0) continue
                            val nx = (x + ox).coerceIn(0, targetSize - 1)
                            val nIdx = rowOff + nx
                            nR += outR[nIdx]
                            nG += outG[nIdx]
                            nB += outB[nIdx]
                            nA += outA[nIdx]
                        }
                    }
                    val i = y * targetSize + x
                    val inv8 = 0.125f
                    val na = (outA[i] + sharpen * 0.5f * (outA[i] - nA * inv8)).coerceIn(0f, 1f)
                    sA[i] = na
                    sR[i] = (outR[i] + sharpen * (outR[i] - nR * inv8)).coerceIn(0f, na)
                    sG[i] = (outG[i] + sharpen * (outG[i] - nG * inv8)).coerceIn(0f, na)
                    sB[i] = (outB[i] + sharpen * (outB[i] - nB * inv8)).coerceIn(0f, na)
                }
            }
            outR = sR
            outG = sG
            outB = sB
            outA = sA
        }

        val abgr = IntArray(dstCount)
        for (i in 0 until dstCount) {
            val a = outA[i]
            val ia = (a * 255f).roundToInt().coerceIn(0, 255)
            if (ia == 0) {
                abgr[i] = 0
            } else {
                val invA = 1f / a
                val ir = (outR[i] * invA * 255f).roundToInt().coerceIn(0, 255)
                val ig = (outG[i] * invA * 255f).roundToInt().coerceIn(0, 255)
                val ib = (outB[i] * invA * 255f).roundToInt().coerceIn(0, 255)
                abgr[i] = (ia shl 24) or (ib shl 16) or (ig shl 8) or ir
            }
        }
        return abgr
    }

    private fun lanczos(x: Float): Float {
        if (x == 0f) return 1f
        if (abs(x) >= 3f) return 0f
        val px = PI * x
        return ((sin(px) / px) * (sin(px / 3.0) / (px / 3.0))).toFloat()
    }

    companion object {
        private const val MAX_CACHED_SIZES = 8
        private const val MIN_TEXTURE_PX = 16
        private const val MAX_TEXTURE_PX = 256
        private const val SUBPIXEL_MULT = 8
    }
}
