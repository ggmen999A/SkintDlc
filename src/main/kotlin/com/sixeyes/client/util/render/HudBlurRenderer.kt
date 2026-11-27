package com.sixeyes.client.util.render

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.textures.FilterMode
import com.mojang.renderpearl.backend.opengl.GlConst
import com.mojang.renderpearl.backend.opengl.GlStateManager
import com.mojang.renderpearl.backend.opengl.GlTexture
import com.sixeyes.client.extensions.CLIENT_ID
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.render.main.ChromaLoaders
import com.sixeyes.client.render.main.ChromaRenderer
import com.sixeyes.client.render.main.blend.DstFactor
import com.sixeyes.client.render.main.blend.SrcFactor
import com.sixeyes.client.render.main.buffer.framebuffer.CustomFramebuffer
import com.sixeyes.client.render.main.program.GlProgram
import com.sixeyes.client.render.main.program.shader.ShaderType
import com.sixeyes.client.render.main.program.uniform.UniformType
import com.sixeyes.client.render.main.program.uniform.uniforms.FloatUniform
import com.sixeyes.client.render.main.program.uniform.uniforms.Vec2GlUniform
import com.sixeyes.client.render.main.program.uniform.uniforms.sampler.SamplerUniform
import com.sixeyes.client.render.main.vertex.DrawMode
import com.sixeyes.client.render.main.vertex.element.VertexElementType
import com.sixeyes.client.render.main.vertex.format.VertexFormat
import com.sixeyes.client.render.main.vertex.mesh.Mesh
import com.sixeyes.module.modules.other.OptimizerModule
import net.minecraft.client.gui.render.TextureSetup
import org.joml.Vector2f
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL30

/**
 * Captures the OpenGL main framebuffer prior to HUD rendering and runs a
 * half-resolution downsample + separable 9-tap Gaussian blur into a persistent
 * ping-pong pair of [CustomFramebuffer]s.
 */
object HudBlurRenderer {
    private val QUAD_FORMAT: VertexFormat = VertexFormat.builder()
        .element("UV0", VertexElementType.FLOAT, 2)
        .build()

    private var program: GlProgram? = null
    private var textureUniform: SamplerUniform? = null
    private var texelSizeUniform: Vec2GlUniform? = null
    private var directionUniform: Vec2GlUniform? = null
    private var radiusUniform: FloatUniform? = null
    private var passModeUniform: FloatUniform? = null

    private var fullscreenQuad: Mesh? = null
    private var fboA: CustomFramebuffer? = null
    private var fboB: CustomFramebuffer? = null
    private var lastW = 0
    private var lastH = 0
    private var loaded = false
    private var cachedTexId = 0
    private var cachedRadius = -1f
    private var lastCaptureTimeNs = 0L

    private val texelVec = Vector2f()
    private val dirVec = Vector2f()

    var blurredTextureId: Int = 0
        private set

    var capturedThisFrame: Boolean = false
        private set

    private var cachedSetup: TextureSetup? = null
    private var cachedSetupTexId = 0

    fun isReady(): Boolean = loaded && capturedThisFrame && blurredTextureId > 0

    fun beginFrame() {
        capturedThisFrame = false
        blurredTextureId = 0
    }

    /**
     * Texture setup for deferred GUI render states that sample the blur result.
     * The GUI path extracts elements before the blur is captured in a frame, so
     * the setup refers to the previous capture (one frame of latency) which is
     * the same trade-off the FAST TTL cache already makes for widgets.
     */
    fun blurTextureSetup(): TextureSetup? {
        val fbo = fboA ?: return null
        val tex = fbo.colorTexture as? GlTexture ?: return null
        val glId = tex.glId()
        if (glId <= 0) return null
        if (cachedSetupTexId != glId || cachedSetup == null) {
            val view = runCatching { fbo.colorTextureView }.getOrNull() ?: return null
            val sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, false)
            cachedSetup = TextureSetup.singleTexture(view, sampler)
            cachedSetupTexId = glId
        }
        return cachedSetup
    }

    fun load() {
        if (loaded) return

        val basePath = "assets/$CLIENT_ID/shaders/core/blur/hud_blur"
        val builtProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
            .name("hud_blur")
            .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("hud_blur-vertex", "$basePath.vsh"), ShaderType.Vertex)
            .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("hud_blur-fragment", "$basePath.fsh"), ShaderType.Fragment)
            .sampler("uTexture")
            .uniform("uTexelSize", UniformType.VEC2)
            .uniform("uDirection", UniformType.VEC2)
            .uniform("uRadius", UniformType.FLOAT)
            .uniform("uPassMode", UniformType.FLOAT)
            .build()

        program = builtProgram
        textureUniform = builtProgram.getUniform("uTexture", UniformType.SAMPLER)
        texelSizeUniform = builtProgram.getUniform("uTexelSize", UniformType.VEC2)
        directionUniform = builtProgram.getUniform("uDirection", UniformType.VEC2)
        radiusUniform = builtProgram.getUniform("uRadius", UniformType.FLOAT)
        passModeUniform = builtProgram.getUniform("uPassMode", UniformType.FLOAT)

        fullscreenQuad = ChromaRenderer.createMesh(DrawMode.QUADS, QUAD_FORMAT) { builder ->
            builder.vertex(-1f, -1f, 0f).element("UV0", VertexElementType.FLOAT, 0f, 0f)
            builder.vertex(-1f,  1f, 0f).element("UV0", VertexElementType.FLOAT, 0f, 1f)
            builder.vertex( 1f,  1f, 0f).element("UV0", VertexElementType.FLOAT, 1f, 1f)
            builder.vertex( 1f, -1f, 0f).element("UV0", VertexElementType.FLOAT, 1f, 0f)
        }?.makeStandalone()

        loaded = program != null && fullscreenQuad != null
    }

    fun captureAndBlur(radius: Float) {
        beginFrame()
        if (!loaded || radius <= 0.1f) return

        val prog = program ?: return
        val quad = fullscreenQuad ?: return
        val blurMode = OptimizerModule.activeHudBlurMode()
        if (blurMode == OptimizerModule.HudBlurMode.OFF) return

        val mainTarget = mc.gameRenderer.mainRenderTarget()
        val mainColorTex = mainTarget.colorTexture as? GlTexture ?: return
        val mainW = mainColorTex.getWidth(0)
        val mainH = mainColorTex.getHeight(0)
        if (mainW <= 0 || mainH <= 0 || mainColorTex.glId() <= 0) return

        val fastBlur = blurMode == OptimizerModule.HudBlurMode.FAST
        val divisor = if (fastBlur) 4 else 2
        val targetW = (mainW / divisor).coerceAtLeast(1)
        val targetH = (mainH / divisor).coerceAtLeast(1)
        if (fastBlur && cachedTexId > 0 && lastW == targetW && lastH == targetH && kotlin.math.abs(cachedRadius - radius) < 0.5f) {
            val now = System.nanoTime()
            if (now - lastCaptureTimeNs < 50_000_000L) {
                blurredTextureId = cachedTexId
                capturedThisFrame = true
                return
            }
        }
        ensureBuffers(targetW, targetH)

        val a = fboA ?: return
        val b = fboB ?: return
        val texA = a.colorTexture as? GlTexture ?: return
        val texB = b.colorTexture as? GlTexture ?: return

        val wasScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
        if (wasScissor) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST)
        }
        ChromaRenderer.disableBlend()
        ChromaRenderer.setGlobalProgram(prog)

        try {
            // Pass 1: 4-tap box downsample from main framebuffer into fboA
            a.bind(true)
            textureUniform?.set(mainColorTex)
            texelSizeUniform?.set(texelVec.set(1f / mainW.toFloat(), 1f / mainH.toFloat()))
            directionUniform?.set(dirVec.set(0f, 0f))
            radiusUniform?.set(0f)
            passModeUniform?.set(0f)
            ChromaRenderer.draw(quad, false)

            val invHalfW = 1f / targetW.toFloat()
            val invHalfH = 1f / targetH.toFloat()

            // Pass 2 & 3: separable H -> V (always ends in fboA)
            if (radius > 8f && !fastBlur) {
                val pass1Radius = (radius * 0.22f).coerceAtLeast(0.8f)
                val pass2Radius = (radius * 0.36f).coerceAtLeast(1.2f)
                drawSeparablePass(texA, b, 1f, 0f, pass1Radius, invHalfW, invHalfH, quad)
                drawSeparablePass(texB, a, 0f, 1f, pass1Radius, invHalfW, invHalfH, quad)
                drawSeparablePass(texA, b, 1f, 0f, pass2Radius, invHalfW, invHalfH, quad)
                drawSeparablePass(texB, a, 0f, 1f, pass2Radius, invHalfW, invHalfH, quad)
            } else {
                val passRadius = (radius * if (fastBlur) 0.42f else 0.35f).coerceAtLeast(0.6f)
                drawSeparablePass(texA, b, 1f, 0f, passRadius, invHalfW, invHalfH, quad)
                drawSeparablePass(texB, a, 0f, 1f, passRadius, invHalfW, invHalfH, quad)
            }

            blurredTextureId = texA.glId()
            capturedThisFrame = blurredTextureId > 0
            cachedTexId = blurredTextureId
            cachedRadius = radius
            lastCaptureTimeNs = System.nanoTime()
        } finally {
            val samplerUnit = textureUniform?.samplerId ?: 1
            GlStateManager._activeTexture(GlConst.GL_TEXTURE0 + samplerUnit)
            GlStateManager._bindTexture(0)
            GlStateManager._activeTexture(GlConst.GL_TEXTURE0)
            GlStateManager._bindTexture(0)

            GlProgram.unbindActive()
            GL30.glBindVertexArray(0)
            ChromaRenderer.setGlobalProgram(null)
            ChromaRenderer.bindMainFramebuffer()
            GlStateManager._viewport(0, 0, mainW, mainH)
            ChromaRenderer.applyBlend(
                SrcFactor.SRC_ALPHA,
                DstFactor.ONE_MINUS_SRC_ALPHA,
                SrcFactor.ONE,
                DstFactor.ZERO
            )
            if (wasScissor) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST)
            }
        }
    }

    private fun drawSeparablePass(
        srcTex: GlTexture,
        dstFbo: CustomFramebuffer,
        dirX: Float,
        dirY: Float,
        passRadius: Float,
        invW: Float,
        invH: Float,
        quad: Mesh
    ) {
        dstFbo.bind(true)
        textureUniform?.set(srcTex)
        texelSizeUniform?.set(texelVec.set(invW, invH))
        directionUniform?.set(dirVec.set(dirX, dirY))
        radiusUniform?.set(passRadius)
        passModeUniform?.set(1f)
        ChromaRenderer.draw(quad, false)
    }

    private fun ensureBuffers(targetW: Int, targetH: Int) {
        if (fboA == null || fboB == null) {
            fboA = CustomFramebuffer("sixeyes_hud_blur_a", targetW, targetH, false)
            fboB = CustomFramebuffer("sixeyes_hud_blur_b", targetW, targetH, false)
        } else if (lastW != targetW || lastH != targetH) {
            fboA?.resize(targetW, targetH)
            fboB?.resize(targetW, targetH)
        } else {
            return
        }

        lastW = targetW
        lastH = targetH
        cachedTexId = 0
        configureLinearTexture((fboA?.colorTexture as? GlTexture)?.glId() ?: 0)
        configureLinearTexture((fboB?.colorTexture as? GlTexture)?.glId() ?: 0)
    }

    private fun configureLinearTexture(texId: Int) {
        if (texId <= 0) return
        GlStateManager._activeTexture(GlConst.GL_TEXTURE0)
        GlStateManager._bindTexture(texId)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE)
        GlStateManager._bindTexture(0)
    }
}
