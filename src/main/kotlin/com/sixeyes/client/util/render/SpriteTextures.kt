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
import kotlin.math.roundToInt

/**
 * Loads bundled PNG sprites once via DynamicTexture so they can be drawn
 * identically on both OpenGL and Vulkan backends without GL-only TextureLoader state.
 */
object SpriteTextures {
    private const val SUBPIXEL_MULT = 16f

    private class LoadedSprite(
        val identifier: Identifier,
        val texture: DynamicTexture,
        var glId: Int = -1
    )

    private val sprites = HashMap<String, LoadedSprite>()
    private val missingPaths = HashSet<String>()
    private var nextId = 0

    fun normalizeAssetPath(path: String): String {
        val cleaned = path.trimStart('/')
        val prefix = "assets/$CLIENT_ID/"
        return if (cleaned.startsWith(prefix)) cleaned.removePrefix(prefix) else cleaned
    }

    fun isAvailable(path: String): Boolean = getOrLoad(path) != null

    fun getIdentifier(path: String): net.minecraft.resources.Identifier? = getOrLoad(path)?.identifier

    fun draw(
        matrix: Matrix4f,
        path: String,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        tint: Color4b = Color4b.WHITE,
        rotationDeg: Float = 0f,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.HUD_RECT
    ): Boolean {
        return drawCentered(
            matrix = matrix,
            path = path,
            centerX = x + width * 0.5f,
            centerY = y + height * 0.5f,
            width = width,
            height = height,
            tint = tint,
            rotationDeg = rotationDeg,
            pipeline = pipeline
        )
    }

    fun drawCentered(
        matrix: Matrix4f,
        path: String,
        centerX: Float,
        centerY: Float,
        width: Float,
        height: Float,
        tint: Color4b = Color4b.WHITE,
        rotationDeg: Float = 0f,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.HUD_RECT
    ): Boolean {
        if (width <= 0f || height <= 0f) return false
        if (!centerX.isFinite() || !centerY.isFinite() || !width.isFinite() || !height.isFinite()) return false
        if (tint.a <= 0) return true

        val entry = getOrLoad(path) ?: return false

        val gfx = RenderUtils.currentGraphics
        if (gfx != null) {
            val curScissor = gfx.scissorStack.peek()
            if (curScissor != null &&
                (curScissor.right() - curScissor.left() <= 0 || curScissor.bottom() - curScissor.top() <= 0)
            ) {
                return true
            }

            val pose = gfx.pose()
            pose.pushMatrix()
            pose.translate(centerX, centerY)
            if (rotationDeg != 0f) {
                pose.rotate(Math.toRadians(rotationDeg.toDouble()).toFloat())
            }
            val subScale = 1f / SUBPIXEL_MULT
            pose.scale(subScale, subScale)
            try {
                val x0 = (-width * 0.5f * SUBPIXEL_MULT).roundToInt()
                val x1 = (width * 0.5f * SUBPIXEL_MULT).roundToInt().coerceAtLeast(x0 + 1)
                val y0 = (-height * 0.5f * SUBPIXEL_MULT).roundToInt()
                val y1 = (height * 0.5f * SUBPIXEL_MULT).roundToInt().coerceAtLeast(y0 + 1)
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
            return true
        }

        val glId = resolveGlTextureId(entry)
        if (glId <= 0) return false

        if (rotationDeg != 0f) {
            val rotated = Matrix4f(matrix)
            rotated.translate(centerX, centerY, 0f)
            rotated.rotateZ(Math.toRadians(rotationDeg.toDouble()).toFloat())
            RenderUtils.texturedRect(
                matrix = rotated,
                x = -width * 0.5f,
                y = -height * 0.5f,
                width = width,
                height = height,
                textureId = glId,
                tint = tint,
                pipeline = pipeline
            )
        } else {
            RenderUtils.texturedRect(
                matrix = matrix,
                x = centerX - width * 0.5f,
                y = centerY - height * 0.5f,
                width = width,
                height = height,
                textureId = glId,
                tint = tint,
                pipeline = pipeline
            )
        }
        return true
    }

    @Synchronized
    private fun getOrLoad(rawPath: String): LoadedSprite? {
        val path = normalizeAssetPath(rawPath)
        sprites[path]?.let { return it }
        if (path in missingPaths) return null
        if (!RenderSystem.isOnRenderThread()) return null

        val fullPath = "assets/$CLIENT_ID/$path"
        val stream = fromAssets(fullPath)
        if (stream == null) {
            missingPaths.add(path)
            LOGGER.warn("Sprite texture asset not found: {}", fullPath)
            return null
        }

        return try {
            val nativeImage = stream.use { NativeImage.read(it) }
            val safeKey = path.lowercase().replace(Regex("[^a-z0-9_./-]"), "_")
            val id = Identifier.fromNamespaceAndPath(CLIENT_ID, "sprites/${nextId++}_$safeKey")
            val dyn = DynamicTexture({ "sprite_$safeKey" }, nativeImage)
            runCatching {
                dyn.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, false)
            }
            mc.textureManager.register(id, dyn)
            dyn.upload()

            val entry = LoadedSprite(id, dyn)
            sprites[path] = entry
            entry
        } catch (e: Exception) {
            missingPaths.add(path)
            LOGGER.error("Failed to load sprite texture: {}", fullPath, e)
            null
        }
    }

    @Synchronized
    private fun resolveGlTextureId(entry: LoadedSprite): Int {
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
}
