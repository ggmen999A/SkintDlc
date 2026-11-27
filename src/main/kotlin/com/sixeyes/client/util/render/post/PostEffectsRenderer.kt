package com.sixeyes.client.util.render.post

import com.mojang.renderpearl.backend.opengl.GlConst
import com.mojang.renderpearl.backend.opengl.GlStateManager
import com.mojang.renderpearl.backend.opengl.GlTexture
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.render.main.ChromaLoaders
import com.sixeyes.client.render.main.ChromaRenderer
import com.sixeyes.client.render.main.buffer.framebuffer.CustomFramebuffer
import com.sixeyes.client.render.main.program.GlProgram
import com.sixeyes.client.render.main.program.shader.ShaderType
import com.sixeyes.client.render.main.program.uniform.UniformType
import com.sixeyes.client.render.main.program.uniform.uniforms.FloatUniform
import com.sixeyes.client.render.main.program.uniform.uniforms.sampler.SamplerUniform
import com.sixeyes.client.render.main.vertex.DrawMode
import com.sixeyes.client.render.main.vertex.element.VertexElementType
import com.sixeyes.client.render.main.vertex.format.VertexFormat
import com.sixeyes.client.render.main.vertex.mesh.Mesh
import com.sixeyes.client.util.render.glow.GlowEngine
import com.sixeyes.module.modules.render.BloomModule
import com.sixeyes.module.modules.render.ColorGradingModule
import com.sixeyes.module.modules.render.MotionBlurModule
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GL33C
import org.slf4j.LoggerFactory

/**
 * PostEffectsRenderer: High-performance post-processing pipeline for Minecraft 3D world.
 *
 * Fully GPU-accelerated:
 * 1. Global Multi-scale Bloom (GlowEngine Dual-Kawase)
 * 2. Temporal Motion Blur with zero stalls (Ping-Pong FBO history)
 * 3. Film Color Grading (contrast, vibrance, warmth, saturation)
 * 4. Runs immediately after renderLevel, keeping HUD & UI completely pristine!
 */
object PostEffectsRenderer {
    private val logger = LoggerFactory.getLogger("SixEyes/PostEffects")

    private val QUAD_FORMAT: VertexFormat = VertexFormat.builder()
        .element("UV0", VertexElementType.FLOAT, 2)
        .build()

    private var gradeProgram: GlProgram? = null
    private var gradeTexUniform: SamplerUniform? = null
    private var gradeHistoryUniform: SamplerUniform? = null
    private var gradeSatUniform: FloatUniform? = null
    private var gradeContrastUniform: FloatUniform? = null
    private var gradeVibranceUniform: FloatUniform? = null
    private var gradeExposureUniform: FloatUniform? = null
    private var gradeWarmthUniform: FloatUniform? = null
    private var gradeActiveUniform: FloatUniform? = null
    private var gradeMotionBlurUniform: FloatUniform? = null

    private var fullscreenQuad: Mesh? = null
    private var historyFboA: CustomFramebuffer? = null
    private var historyFboB: CustomFramebuffer? = null
    private var historyPingPong = false
    private var historyValid = false
    private var lastW = 0
    private var lastH = 0
    private var logStateOnce = false

    var loaded = false
        private set

    fun load() {
        if (loaded) return
        try {
            val vshPath = "assets/sixeyes/shaders/core/blur/hud_blur.vsh"
            val gradeFshPath = "assets/sixeyes/shaders/core/post/post_grade.fsh"

            gradeProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
                .name("post_grade")
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("post-grade-vsh", vshPath), ShaderType.Vertex)
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("post-grade-fsh", gradeFshPath), ShaderType.Fragment)
                .sampler("uTexture")
                .sampler("uHistory")
                .uniform("uSaturation", UniformType.FLOAT)
                .uniform("uContrast", UniformType.FLOAT)
                .uniform("uVibrance", UniformType.FLOAT)
                .uniform("uExposure", UniformType.FLOAT)
                .uniform("uWarmth", UniformType.FLOAT)
                .uniform("uGradeActive", UniformType.FLOAT)
                .uniform("uMotionBlur", UniformType.FLOAT)
                .build()?.also { prog ->
                    gradeTexUniform = prog.getUniform("uTexture", UniformType.SAMPLER)
                    gradeHistoryUniform = prog.getUniform("uHistory", UniformType.SAMPLER)
                    gradeSatUniform = prog.getUniform("uSaturation", UniformType.FLOAT)
                    gradeContrastUniform = prog.getUniform("uContrast", UniformType.FLOAT)
                    gradeVibranceUniform = prog.getUniform("uVibrance", UniformType.FLOAT)
                    gradeExposureUniform = prog.getUniform("uExposure", UniformType.FLOAT)
                    gradeWarmthUniform = prog.getUniform("uWarmth", UniformType.FLOAT)
                    gradeActiveUniform = prog.getUniform("uGradeActive", UniformType.FLOAT)
                    gradeMotionBlurUniform = prog.getUniform("uMotionBlur", UniformType.FLOAT)
                }

            fullscreenQuad = ChromaRenderer.createMesh(DrawMode.QUADS, QUAD_FORMAT) { builder ->
                builder.vertex(-1f, -1f, 0f).element("UV0", VertexElementType.FLOAT, 0f, 0f)
                builder.vertex(-1f,  1f, 0f).element("UV0", VertexElementType.FLOAT, 0f, 1f)
                builder.vertex( 1f,  1f, 0f).element("UV0", VertexElementType.FLOAT, 1f, 1f)
                builder.vertex( 1f, -1f, 0f).element("UV0", VertexElementType.FLOAT, 1f, 0f)
            }?.makeStandalone()

            loaded = gradeProgram != null && fullscreenQuad != null
            if (loaded) {
                logger.info("[PostEffects] Visual pipeline shaders initialized successfully")
            }
        } catch (t: Throwable) {
            logger.error("[PostEffects] Failed to initialize shaders: {}", t.message, t)
            loaded = false
        }
    }

    private fun ensureBuffers(w: Int, h: Int) {
        if (lastW != w || lastH != h) {
            lastW = w
            lastH = h
            historyValid = false

            if (historyFboA == null) {
                historyFboA = CustomFramebuffer("post_hist_a", w, h, false)
            } else {
                historyFboA?.resize(w, h)
            }

            if (historyFboB == null) {
                historyFboB = CustomFramebuffer("post_hist_b", w, h, false)
            } else {
                historyFboB?.resize(w, h)
            }
        }
    }

    fun applyPostProcessing() {
        if (!loaded) {
            load()
            if (!loaded) return
        }

        val bloomActive = BloomModule.isEnabled()
        val motionBlurActive = MotionBlurModule.isEnabled()
        val gradeActive = ColorGradingModule.isEnabled()

        if (!bloomActive && !motionBlurActive && !gradeActive) {
            historyValid = false
            return
        }

        val mainTarget = mc.gameRenderer.mainRenderTarget()
        val mainColorTex = mainTarget.colorTexture as? GlTexture ?: return
        val mainW = mainColorTex.getWidth(0)
        val mainH = mainColorTex.getHeight(0)
        if (mainW <= 0 || mainH <= 0 || mainColorTex.glId() <= 0) return

        ensureBuffers(mainW, mainH)
        val quad = fullscreenQuad ?: return
        val gProg = gradeProgram ?: return
        val fboA = historyFboA ?: return
        val fboB = historyFboB ?: return

        val wasScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
        val wasDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
        val wasCull = GL11.glIsEnabled(GL11.GL_CULL_FACE)

        try {
            if (wasScissor) GL11.glDisable(GL11.GL_SCISSOR_TEST)
            if (wasDepth) GlStateManager._disableDepthTest()
            if (wasCull) GlStateManager._disableCull()
            GlStateManager._depthMask(false)
            ChromaRenderer.disableBlend()

            // 1. Multi-scale Bloom (if active)
            var currentTex: GlTexture = mainColorTex
            if (bloomActive) {
                val bloomResult = GlowEngine.renderBloom(
                    sourceTex = mainColorTex,
                    width = mainW,
                    height = mainH,
                    strength = BloomModule.strength.toFloat() / 100f,
                    halo = BloomModule.halo.toFloat() / 100f,
                    spread = BloomModule.spread.toFloat() / 100f,
                    saturation = BloomModule.saturation.toFloat() / 100f,
                    threshold = BloomModule.threshold.toFloat()
                )
                if (bloomResult != null) {
                    currentTex = bloomResult
                }
            }

            // 2. Motion Blur & Color Grading with Ping-Pong history
            if (motionBlurActive || gradeActive) {
                val writeFbo = if (historyPingPong) fboA else fboB
                val readFbo = if (historyPingPong) fboB else fboA
                val readHistTex = (readFbo.colorTexture as? GlTexture) ?: currentTex

                val blurFactor = if (motionBlurActive && historyValid) MotionBlurModule.strengthFactor() else 0f

                writeFbo.bind(true)
                ChromaRenderer.setGlobalProgram(gProg)
                gradeTexUniform?.set(currentTex)
                gradeHistoryUniform?.set(readHistTex)
                gradeActiveUniform?.set(if (gradeActive) 1f else 0f)
                gradeMotionBlurUniform?.set(blurFactor)

                if (gradeActive) {
                    gradeSatUniform?.set(ColorGradingModule.effectiveSaturation)
                    gradeContrastUniform?.set(ColorGradingModule.effectiveContrast)
                    gradeVibranceUniform?.set(ColorGradingModule.effectiveVibrance)
                    gradeExposureUniform?.set(ColorGradingModule.effectiveExposure)
                    gradeWarmthUniform?.set(ColorGradingModule.effectiveWarmth)
                } else {
                    gradeSatUniform?.set(1f)
                    gradeContrastUniform?.set(1f)
                    gradeVibranceUniform?.set(0f)
                    gradeExposureUniform?.set(1f)
                    gradeWarmthUniform?.set(0f)
                }

                ChromaRenderer.draw(quad, false)

                // Current post-processed output is in writeFbo
                val finalTex = writeFbo.colorTexture as? GlTexture ?: currentTex

                // 3. Blit final result onto Minecraft mainRenderTarget
                ChromaRenderer.bindFramebuffer(mainTarget)
                GlStateManager._viewport(0, 0, mainW, mainH)
                ChromaRenderer.setGlobalProgram(gProg)
                gradeTexUniform?.set(finalTex)
                gradeHistoryUniform?.set(finalTex)
                gradeActiveUniform?.set(0f)
                gradeMotionBlurUniform?.set(0f)
                ChromaRenderer.draw(quad, false)

                historyPingPong = !historyPingPong
                historyValid = true
            } else if (bloomActive && currentTex != mainColorTex) {
                // Only bloom active: blit composite bloom onto mainRenderTarget
                ChromaRenderer.bindFramebuffer(mainTarget)
                GlStateManager._viewport(0, 0, mainW, mainH)
                ChromaRenderer.setGlobalProgram(gProg)
                gradeTexUniform?.set(currentTex)
                gradeHistoryUniform?.set(currentTex)
                gradeActiveUniform?.set(0f)
                gradeMotionBlurUniform?.set(0f)
                ChromaRenderer.draw(quad, false)
            }

            if (!logStateOnce) {
                logStateOnce = true
                logger.info("[PostEffects] Active at {}x{} (Bloom={}, MotionBlur={}, ColorGrading={})",
                    mainW, mainH, bloomActive, motionBlurActive, gradeActive)
            }
        } catch (t: Throwable) {
            logger.error("[PostEffects] Render error: {}", t.message, t)
        } finally {
            for (u in 0..3) {
                GL33C.glBindSampler(u, 0)
                GlStateManager._activeTexture(GlConst.GL_TEXTURE0 + u)
                GlStateManager._bindTexture(0)
            }
            GlStateManager._activeTexture(GlConst.GL_TEXTURE0)
            GlProgram.unbindActive()
            GL30.glBindVertexArray(0)
            ChromaRenderer.setGlobalProgram(null)
            ChromaRenderer.applyDefaultBlend()
            GlStateManager._depthMask(true)
            if (wasDepth) GlStateManager._enableDepthTest()
            if (wasCull) GlStateManager._enableCull()
            if (wasScissor) GlStateManager._enableScissorTest()
            ChromaRenderer.bindFramebuffer(mainTarget)
            GlStateManager._viewport(0, 0, mainW, mainH)
        }
    }
}
