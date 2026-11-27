package com.sixeyes.client.gui.material.mascot

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.textures.FilterMode
import com.sixeyes.client.extensions.CLIENT_ID
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.listener.listeners.RenderListener
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.SpriteTextures
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.module.modules.render.ClickGuiModule
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import org.joml.Matrix4f
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import java.io.File
import java.io.FileInputStream
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import kotlin.math.sin

object MascotRenderer {

    private const val BUNDLED_GIRL_PATH = "textures/mascots/girl.png"
    private val mascotsDir = File(mc.gameDirectory, "config/sixeyes/mascots")

    var customX: Float? = null
    var customY: Float? = null
    private var isDragging = false
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f

    // GIF animation frame cache
    private class GifFrame(val dynTexture: DynamicTexture, val identifier: Identifier, var glId: Int = -1, val delayMs: Long = 100L)
    private var cachedGifFrames: List<GifFrame>? = null
    private var lastGifFileTimestamp = 0L
    private var gifStartTime = System.currentTimeMillis()

    // Custom external file cache
    private var cachedCustomTexture: DynamicTexture? = null
    private var cachedCustomIdentifier: Identifier? = null
    private var cachedCustomGlId = -1
    private var lastCustomFileTimestamp = 0L

    init {
        ensureDirectory()
    }

    private fun ensureDirectory() {
        try {
            if (!mascotsDir.exists()) {
                mascotsDir.mkdirs()
                val readme = File(mascotsDir, "README.txt")
                if (!readme.exists()) {
                    readme.writeText(
                        "SixEyes Mascot Folder\n" +
                        "Place your custom 'girl.png' or 'girl.gif' or any .png/.gif file here.\n" +
                        "Select 'Girl.gif' or 'Custom' in ClickGUI settings to display it!\n"
                    )
                }
            }
        } catch (_: Exception) {}
    }

    fun isHovered(mouseX: Double, mouseY: Double, screenW: Float, screenH: Float): Boolean {
        if (ClickGuiModule.girlSetting == ClickGuiModule.GirlSetting.NONE) return false
        val (renderX, renderY, renderW, renderH) = getBounds(screenW, screenH)
        return mouseX >= renderX && mouseX <= renderX + renderW &&
                mouseY >= renderY && mouseY <= renderY + renderH
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int, screenW: Float, screenH: Float): Boolean {
        if (button != 0 || ClickGuiModule.girlSetting == ClickGuiModule.GirlSetting.NONE) return false
        if (isHovered(mouseX, mouseY, screenW, screenH)) {
            val (renderX, renderY, _, _) = getBounds(screenW, screenH)
            isDragging = true
            dragOffsetX = (mouseX - renderX).toFloat()
            dragOffsetY = (mouseY - renderY).toFloat()
            return true
        }
        return false
    }

    fun mouseReleased(button: Int): Boolean {
        if (button == 0 && isDragging) {
            isDragging = false
            return true
        }
        return false
    }

    fun mouseDragged(mouseX: Double, mouseY: Double, screenW: Float, screenH: Float): Boolean {
        if (isDragging) {
            val scale = ClickGuiModule.girlScale.toFloat().coerceIn(0.4f, 1.8f)
            val baseW = 160f * scale
            val baseH = 214f * scale
            val newX = (mouseX.toFloat() - dragOffsetX).coerceIn(0f, screenW - baseW)
            val newY = (mouseY.toFloat() - dragOffsetY).coerceIn(0f, screenH - baseH)
            customX = newX
            customY = newY
            return true
        }
        return false
    }

    fun getBounds(screenW: Float, screenH: Float): FloatArray {
        val scale = ClickGuiModule.girlScale.toFloat().coerceIn(0.4f, 1.8f)
        val width = 160f * scale
        val height = 214f * scale
        val x = customX ?: (screenW - width - 12f)
        val y = customY ?: (screenH - height)
        return floatArrayOf(x, y, width, height)
    }

    fun resetPosition() {
        customX = null
        customY = null
    }

    fun render(matrix: Matrix4f, screenW: Float, screenH: Float, openProgress: Float, dt: Float) {
        val setting = ClickGuiModule.girlSetting
        if (setting == ClickGuiModule.GirlSetting.NONE) return
        if (openProgress <= 0.01f) return

        val (baseX, baseY, width, height) = getBounds(screenW, screenH)

        // Subtle idle breathing sway
        val time = System.currentTimeMillis() * 0.002
        val swayY = if (ClickGuiModule.girlBreathing) (sin(time) * 4f).toFloat() else 0f
        val swayRot = if (ClickGuiModule.girlBreathing) (sin(time * 0.7) * 0.4f).toFloat() else 0f

        val finalY = baseY + swayY
        val alphaProgress = (ClickGuiModule.girlAlpha * openProgress).toInt().coerceIn(0, 255)
        val tint = Color4b(255, 255, 255, alphaProgress)

        when (setting) {
            ClickGuiModule.GirlSetting.GIRL_PNG -> {
                // First check if user put custom girl.png in mascots folder, otherwise use bundled girl.png
                val userGirl = File(mascotsDir, "girl.png")
                if (userGirl.exists()) {
                    drawExternalImage(matrix, userGirl, baseX, finalY, width, height, tint, swayRot)
                } else {
                    SpriteTextures.draw(
                        matrix = matrix,
                        path = BUNDLED_GIRL_PATH,
                        x = baseX,
                        y = finalY,
                        width = width,
                        height = height,
                        tint = tint,
                        rotationDeg = swayRot,
                        pipeline = ClientRenderPipeline.HUD_RECT
                    )
                }
            }
            ClickGuiModule.GirlSetting.GIRL_GIF -> {
                val gifFile = File(mascotsDir, "girl.gif")
                if (gifFile.exists()) {
                    drawGif(matrix, gifFile, baseX, finalY, width, height, tint, swayRot)
                } else {
                    // Fallback to PNG if no girl.gif
                    SpriteTextures.draw(
                        matrix = matrix,
                        path = BUNDLED_GIRL_PATH,
                        x = baseX,
                        y = finalY,
                        width = width,
                        height = height,
                        tint = tint,
                        rotationDeg = swayRot,
                        pipeline = ClientRenderPipeline.HUD_RECT
                    )
                }
            }
            ClickGuiModule.GirlSetting.CUSTOM -> {
                val files = mascotsDir.listFiles { f ->
                    val name = f.name.lowercase()
                    name.endsWith(".png") || name.endsWith(".gif") || name.endsWith(".jpg")
                }
                val chosen = files?.firstOrNull()
                if (chosen != null) {
                    if (chosen.name.lowercase().endsWith(".gif")) {
                        drawGif(matrix, chosen, baseX, finalY, width, height, tint, swayRot)
                    } else {
                        drawExternalImage(matrix, chosen, baseX, finalY, width, height, tint, swayRot)
                    }
                } else {
                    // Fallback to bundled girl
                    SpriteTextures.draw(
                        matrix = matrix,
                        path = BUNDLED_GIRL_PATH,
                        x = baseX,
                        y = finalY,
                        width = width,
                        height = height,
                        tint = tint,
                        rotationDeg = swayRot,
                        pipeline = ClientRenderPipeline.HUD_RECT
                    )
                }
            }
            ClickGuiModule.GirlSetting.NONE -> {}
        }
    }

    fun renderInGame(matrix: Matrix4f, screenW: Float, screenH: Float) {
        if (!ClickGuiModule.girlInGame) return
        if (mc.gui.screen() is com.sixeyes.client.gui.material.ClickGuiScreen) return
        render(matrix, screenW, screenH, 1f, 0.016f)
    }

    private fun drawExternalImage(
        matrix: Matrix4f,
        file: File,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        tint: Color4b,
        rotationDeg: Float
    ) {
        val lastMod = file.lastModified()
        if (cachedCustomTexture == null || lastMod != lastCustomFileTimestamp) {
            loadCustomImage(file, lastMod)
        }

        val id = cachedCustomIdentifier ?: return
        val entryGlId = cachedCustomGlId

        val gfx = RenderUtils.currentGraphics
        if (gfx != null) {
            val pose = gfx.pose()
            pose.pushMatrix()
            pose.translate(x + width * 0.5f, y + height * 0.5f)
            if (rotationDeg != 0f) {
                pose.rotate(Math.toRadians(rotationDeg.toDouble()).toFloat())
            }
            val subScale = 1f / 16f
            pose.scale(subScale, subScale)
            try {
                val x0 = (-width * 0.5f * 16f).roundToInt()
                val x1 = (width * 0.5f * 16f).roundToInt().coerceAtLeast(x0 + 1)
                val y0 = (-height * 0.5f * 16f).roundToInt()
                val y1 = (height * 0.5f * 16f).roundToInt().coerceAtLeast(y0 + 1)
                gfx.innerBlit(
                    RenderPipelines.GUI_TEXTURED,
                    id,
                    x0, x1, y0, y1,
                    0f, 1f, 0f, 1f,
                    tint.argb
                )
            } finally {
                pose.popMatrix()
            }
            return
        }

        if (entryGlId > 0) {
            if (rotationDeg != 0f) {
                val rotated = Matrix4f(matrix)
                rotated.translate(x + width * 0.5f, y + height * 0.5f, 0f)
                rotated.rotateZ(Math.toRadians(rotationDeg.toDouble()).toFloat())
                RenderUtils.texturedRect(
                    matrix = rotated,
                    x = -width * 0.5f,
                    y = -height * 0.5f,
                    width = width,
                    height = height,
                    textureId = entryGlId,
                    tint = tint,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )
            } else {
                RenderUtils.texturedRect(
                    matrix = matrix,
                    x = x,
                    y = y,
                    width = width,
                    height = height,
                    textureId = entryGlId,
                    tint = tint,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )
            }
        }
    }

    private fun loadCustomImage(file: File, lastMod: Long) {
        try {
            cachedCustomTexture?.close()
            FileInputStream(file).use { stream ->
                val nativeImage = NativeImage.read(stream)
                val id = Identifier.fromNamespaceAndPath(CLIENT_ID, "mascot_custom_${System.currentTimeMillis()}")
                val dyn = DynamicTexture({ "mascot_custom" }, nativeImage)
                runCatching {
                    dyn.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, false)
                }
                mc.textureManager.register(id, dyn)
                dyn.upload()
                cachedCustomTexture = dyn
                cachedCustomIdentifier = id
                lastCustomFileTimestamp = lastMod

                val glId = RenderUtils.getGlTextureId(id)
                if (glId > 0 && RenderListener.isOpenGLActive()) {
                    runCatching {
                        GL11.glBindTexture(GL11.GL_TEXTURE_2D, glId)
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR)
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR)
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE)
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE)
                        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0)
                    }
                }
                cachedCustomGlId = glId
            }
        } catch (_: Exception) {}
    }

    private fun drawGif(
        matrix: Matrix4f,
        file: File,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        tint: Color4b,
        rotationDeg: Float
    ) {
        val lastMod = file.lastModified()
        if (cachedGifFrames == null || lastMod != lastGifFileTimestamp) {
            loadGifFrames(file, lastMod)
        }

        val frames = cachedGifFrames
        if (frames.isNullOrEmpty()) {
            drawExternalImage(matrix, file, x, y, width, height, tint, rotationDeg)
            return
        }

        // Calculate active frame based on total cycle duration
        val totalDuration = frames.sumOf { it.delayMs }.coerceAtLeast(100L)
        val elapsed = (System.currentTimeMillis() - gifStartTime) % totalDuration
        var curMs = 0L
        var activeFrame = frames.first()
        for (frame in frames) {
            curMs += frame.delayMs
            if (elapsed <= curMs) {
                activeFrame = frame
                break
            }
        }

        val id = activeFrame.identifier
        val glId = activeFrame.glId

        val gfx = RenderUtils.currentGraphics
        if (gfx != null) {
            val pose = gfx.pose()
            pose.pushMatrix()
            pose.translate(x + width * 0.5f, y + height * 0.5f)
            if (rotationDeg != 0f) {
                pose.rotate(Math.toRadians(rotationDeg.toDouble()).toFloat())
            }
            val subScale = 1f / 16f
            pose.scale(subScale, subScale)
            try {
                val x0 = (-width * 0.5f * 16f).roundToInt()
                val x1 = (width * 0.5f * 16f).roundToInt().coerceAtLeast(x0 + 1)
                val y0 = (-height * 0.5f * 16f).roundToInt()
                val y1 = (height * 0.5f * 16f).roundToInt().coerceAtLeast(y0 + 1)
                gfx.innerBlit(
                    RenderPipelines.GUI_TEXTURED,
                    id,
                    x0, x1, y0, y1,
                    0f, 1f, 0f, 1f,
                    tint.argb
                )
            } finally {
                pose.popMatrix()
            }
            return
        }

        if (glId > 0) {
            RenderUtils.texturedRect(
                matrix = matrix,
                x = x,
                y = y,
                width = width,
                height = height,
                textureId = glId,
                tint = tint,
                pipeline = ClientRenderPipeline.HUD_RECT
            )
        }
    }

    private fun loadGifFrames(file: File, lastMod: Long) {
        try {
            cachedGifFrames?.forEach { it.dynTexture.close() }
            val readers = ImageIO.getImageReadersByFormatName("gif")
            if (!readers.hasNext()) return
            val reader = readers.next()
            val stream = ImageIO.createImageInputStream(file)
            reader.setInput(stream)

            val count = reader.getNumImages(true)
            val list = mutableListOf<GifFrame>()

            for (i in 0 until count) {
                val bImg = reader.read(i)
                val fw = bImg.width
                val fh = bImg.height
                val nativeImage = NativeImage(NativeImage.Format.RGBA, fw, fh, false)

                for (py in 0 until fh) {
                    for (px in 0 until fw) {
                        val rgb = bImg.getRGB(px, py)
                        val a = (rgb shr 24) and 0xFF
                        val r = (rgb shr 16) and 0xFF
                        val g = (rgb shr 8) and 0xFF
                        val b = rgb and 0xFF
                        val abgr = (a shl 24) or (b shl 16) or (g shl 8) or r
                        nativeImage.setPixelABGR(px, py, abgr)
                    }
                }

                val id = Identifier.fromNamespaceAndPath(CLIENT_ID, "mascot_gif_${System.currentTimeMillis()}_$i")
                val dyn = DynamicTexture({ "mascot_gif_$i" }, nativeImage)
                runCatching {
                    dyn.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, false)
                }
                mc.textureManager.register(id, dyn)
                dyn.upload()

                val glId = RenderUtils.getGlTextureId(id)
                list.add(GifFrame(dyn, id, glId, 100L))
            }

            reader.dispose()
            stream.close()

            cachedGifFrames = list
            lastGifFileTimestamp = lastMod
            gifStartTime = System.currentTimeMillis()
        } catch (_: Exception) {}
    }
}
