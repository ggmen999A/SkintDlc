package com.sixeyes.client.ui.title

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.textures.FilterMode
import com.sixeyes.client.listener.listeners.RenderListener
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import org.joml.Matrix4f
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.Path2D
import java.awt.geom.PathIterator
import java.awt.image.BufferedImage
import java.util.concurrent.ConcurrentHashMap

object LucideIcons {
    // Navigation & Common
    const val GAMEPAD = 57759
    const val PLAY_DEMO = 57660
    const val GLOBE = 57764
    const val CROWN = 57480
    const val PUZZLE = 57641
    const val SETTINGS = 57684
    const val LANGUAGES = 57598
    const val ACCESSIBILITY = 58007
    const val POWER = 57664
    const val SPARKLES = 58386 // 0xE412
    const val X = 57778
    const val CHECK = 57452
    const val LAYERS = 58665
    const val REFRESH = 57672

    // Category & GUI
    const val SWORDS = 58036 // 0xE2B4
    const val SWORD = 58035  // 0xE2B3
    const val ZAP = 57780    // 0xE1B4
    const val EYE = 57530    // 0xE0BA
    const val USER = 57759   // 0xE19F
    const val USERS = 57764  // 0xE1A4
    const val SLIDERS = 58010 // 0xE29A (sliders-horizontal)
    const val SEARCH = 57681 // 0xE151
    const val PALETTE = 57821 // 0xE1DD
    const val FOLDER = 57559 // 0xE0D7
    const val KEYBOARD = 57988 // 0xE284
    const val KEY = 57597    // 0xE0FD
    const val CHEVRON_DOWN = 57453 // 0xE06D
    const val CHEVRON_RIGHT = 57455 // 0xE06F

    // HUD & Overlays
    const val FLASK = 57557  // 0xE0D5 (flask-conical)
    const val DROPLET = 57524 // 0xE0B4
    const val SHIELD = 57688 // 0xE158
    const val SHIELD_ALERT = 57854 // 0xE1FE
    const val TIMER = 57824  // 0xE1E0
    const val HOURGLASS = 58006 // 0xE296
    const val TARGET = 57728 // 0xE180
    const val CROSSHAIR = 57516 // 0xE0AC
    const val CPU = 57513    // 0xE0A9
    const val ACTIVITY = 57400 // 0xE038
    const val GAUGE = 57791  // 0xE1BF
    const val MAP_PIN = 57617 // 0xE111
    const val COMPASS = 57499 // 0xE09B
    const val HEART = 57586  // 0xE0F2
    const val HEART_FILL = 57587 // 0xE0F3 filled heart

    private val cachedIcons = ConcurrentHashMap<Int, Identifier>()
    private val cachedGlIds = ConcurrentHashMap<Int, Int>()
    private var baseFont: Font? = null
    private var fontLoadAttempted = false

    private fun loadFont(): Font? {
        if (fontLoadAttempted) return baseFont
        fontLoadAttempted = true
        return try {
            val stream = LucideIcons::class.java.getResourceAsStream("/assets/angelvisuals/fonts/lucide.ttf")
            if (stream != null) {
                baseFont = Font.createFont(Font.TRUETYPE_FONT, stream)
                baseFont
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    @Synchronized
    fun getIconTexture(codepoint: Int): Identifier? {
        val existing = cachedIcons[codepoint]
        if (existing != null) return existing

        return try {
            val font = loadFont() ?: return null
            // 64x64 texture is optimal for GUI scale: avoids severe downsampling artifacts
            val textureSize = 64
            val bi = BufferedImage(textureSize, textureSize, BufferedImage.TYPE_INT_ARGB)
            val g2d = bi.createGraphics()
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g2d.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            g2d.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)

            val derived = font.deriveFont(Font.PLAIN, 100f)
            val glyphCodepoint = if (codepoint == HEART_FILL) HEART else codepoint
            val str = String(Character.toChars(glyphCodepoint))
            val gv = derived.createGlyphVector(g2d.fontRenderContext, str)
            val rawShape = gv.outline

            val shape: Shape = if (codepoint == HEART_FILL) {
                val it = rawShape.getPathIterator(null)
                val contours = ArrayList<Path2D.Float>()
                var current: Path2D.Float? = null
                val coords = FloatArray(6)
                while (!it.isDone) {
                    val type = it.currentSegment(coords)
                    if (type == PathIterator.SEG_MOVETO) {
                        current = Path2D.Float()
                        contours.add(current)
                        current.moveTo(coords[0], coords[1])
                    } else if (current != null) {
                        when (type) {
                            PathIterator.SEG_LINETO -> current.lineTo(coords[0], coords[1])
                            PathIterator.SEG_QUADTO -> current.quadTo(coords[0], coords[1], coords[2], coords[3])
                            PathIterator.SEG_CUBICTO -> current.curveTo(coords[0], coords[1], coords[2], coords[3], coords[4], coords[5])
                            PathIterator.SEG_CLOSE -> current.closePath()
                        }
                    }
                    it.next()
                }
                contours.maxByOrNull { it.bounds2D.width * it.bounds2D.height } ?: rawShape
            } else {
                rawShape
            }

            val bounds = shape.bounds2D

            // Target visual size occupies 88% of the box (tight padding for maximum readability)
            val targetSize = textureSize * 0.88
            val maxDim = maxOf(bounds.width, bounds.height).coerceAtLeast(1.0)
            val scale = targetSize / maxDim

            g2d.translate(
                (textureSize - bounds.width * scale) * 0.5 - bounds.x * scale,
                (textureSize - bounds.height * scale) * 0.5 - bounds.y * scale
            )
            g2d.scale(scale, scale)
            g2d.color = Color.WHITE
            g2d.fill(shape)
            // Stroke dilation ensures strokes stay solid and bold at small UI scale (never sub-pixel or pixelated)
            g2d.stroke = BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g2d.draw(shape)
            g2d.dispose()

            val nativeImage = NativeImage(NativeImage.Format.RGBA, textureSize, textureSize, false)
            for (y in 0 until textureSize) {
                for (x in 0 until textureSize) {
                    val argb = bi.getRGB(x, y)
                    val a = (argb ushr 24) and 0xFF
                    val pixel = (a shl 24) or 0x00FFFFFF
                    nativeImage.setPixelABGR(x, y, pixel)
                }
            }

            val id = Identifier.fromNamespaceAndPath("sixeyes", "icons/lucide_$codepoint")
            val dyn = DynamicTexture({ "lucide_$codepoint" }, nativeImage)
            // Ensure linear filter on RenderPearl sampler
            runCatching {
                dyn.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, false)
            }
            Minecraft.getInstance().textureManager.register(id, dyn)
            dyn.upload()

            cachedIcons[codepoint] = id
            id
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    @Synchronized
    fun getGlTextureId(codepoint: Int): Int {
        val cached = cachedGlIds[codepoint]
        if (cached != null && cached > 0) return cached

        val id = getIconTexture(codepoint) ?: return -1
        val glId = RenderUtils.getGlTextureId(id)

        if (glId > 0 && RenderListener.isOpenGLActive()) {
            try {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, glId)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE)
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0)
            } catch (_: Exception) {}
            cachedGlIds[codepoint] = glId
        }
        return glId
    }

    /**
     * Unified vector icon draw call for OpenGL & Vulkan pipelines.
     * Guaranteed crisp, solid, and non-blurry at any GUI scale.
     */
    fun draw(
        matrix: Matrix4f,
        codepoint: Int,
        x: Float,
        y: Float,
        size: Float,
        color: Color4b = Color4b.WHITE,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        if (size <= 0f) return

        val gfx = RenderUtils.currentGraphics
        if (gfx != null) {
            drawIcon(gfx, codepoint, x + size * 0.5f, y + size * 0.5f, size, color.argb)
            return
        }

        val glId = getGlTextureId(codepoint)
        if (glId <= 0) return

        RenderUtils.texturedRect(
            matrix = matrix,
            x = x,
            y = y,
            width = size,
            height = size,
            textureId = glId,
            tint = color,
            pipeline = pipeline
        )
    }

    fun drawCentered(
        matrix: Matrix4f,
        codepoint: Int,
        centerX: Float,
        centerY: Float,
        size: Float,
        color: Color4b = Color4b.WHITE,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        draw(matrix, codepoint, centerX - size * 0.5f, centerY - size * 0.5f, size, color, pipeline)
    }

    /**
     * Legacy blit method used by TitleScreen, PauseScreen, etc.
     */
    fun drawIcon(
        guiGraphics: GuiGraphicsExtractor,
        codepoint: Int,
        centerX: Float,
        centerY: Float,
        size: Float,
        color: Int = 0xFFFFFFFF.toInt()
    ) {
        val tex = getIconTexture(codepoint) ?: return
        val x = (centerX - size * 0.5f).toInt()
        val y = (centerY - size * 0.5f).toInt()
        val s = size.toInt().coerceAtLeast(1)

        guiGraphics.innerBlit(
            RenderPipelines.GUI_TEXTURED,
            tex,
            x,
            x + s,
            y,
            y + s,
            0f,
            1f,
            0f,
            1f,
            color
        )
    }
}
