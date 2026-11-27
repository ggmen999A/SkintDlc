package com.sixeyes.client.util.render.glow

import com.mojang.renderpearl.backend.opengl.GlTexture
import com.sixeyes.client.render.main.ChromaLoaders
import com.sixeyes.client.render.main.ChromaRenderer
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
import org.joml.Vector2f
import org.lwjgl.opengl.GL11

/**
 * GlowEngine: Unified 5-level Dual-Kawase Down/Up Mipmap FBO Pyramid.
 *
 * Provides lightning-fast, constant-time bloom, scene glow and reusable
 * Dual-Kawase texture blur for Liquid Glass, HUD blur and UI overlays.
 */
object GlowEngine {
    private val QUAD_FORMAT: VertexFormat = VertexFormat.builder()
        .element("UV0", VertexElementType.FLOAT, 2)
        .build()

    private var downProgram: GlProgram? = null
    private var downTextureUniform: SamplerUniform? = null
    private var downTexelSizeUniform: Vec2GlUniform? = null
    private var downThresholdUniform: FloatUniform? = null

    private var upProgram: GlProgram? = null
    private var upTextureUniform: SamplerUniform? = null
    private var upTexelSizeUniform: Vec2GlUniform? = null
    private var upRadiusUniform: FloatUniform? = null

    private var compositeProgram: GlProgram? = null
    private var compTextureUniform: SamplerUniform? = null
    private var compTightUniform: SamplerUniform? = null
    private var compWideUniform: SamplerUniform? = null
    private var compStrengthUniform: FloatUniform? = null
    private var compHaloUniform: FloatUniform? = null
    private var compSaturationUniform: FloatUniform? = null

    private var fullscreenQuad: Mesh? = null
    var loaded = false
        private set

    private const val LEVELS = 5
    private val downFbos = arrayOfNulls<CustomFramebuffer>(LEVELS)
    private val upFbos = arrayOfNulls<CustomFramebuffer>(LEVELS)
    private var compositeFbo: CustomFramebuffer? = null

    private var lastW = 0
    private var lastH = 0

    private val texelVec = Vector2f()

    fun load() {
        if (loaded) return
        val vshPath = "assets/sixeyes/shaders/core/blur/hud_blur.vsh"
        val downFshPath = "assets/sixeyes/shaders/core/post/scene_bloom_down.fsh"
        val upFshPath = "assets/sixeyes/shaders/core/post/scene_bloom_up.fsh"
        val compFshPath = "assets/sixeyes/shaders/core/post/glow_composite.fsh"

        downProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
            .name("glow_down")
            .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("glow-down-vsh", vshPath), ShaderType.Vertex)
            .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("glow-down-fsh", downFshPath), ShaderType.Fragment)
            .sampler("uTexture")
            .uniform("uTexelSize", UniformType.VEC2)
            .uniform("uThreshold", UniformType.FLOAT)
            .build()?.also { prog ->
                downTextureUniform = prog.getUniform("uTexture", UniformType.SAMPLER)
                downTexelSizeUniform = prog.getUniform("uTexelSize", UniformType.VEC2)
                downThresholdUniform = prog.getUniform("uThreshold", UniformType.FLOAT)
            }

        upProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
            .name("glow_up")
            .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("glow-up-vsh", vshPath), ShaderType.Vertex)
            .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("glow-up-fsh", upFshPath), ShaderType.Fragment)
            .sampler("uTexture")
            .uniform("uTexelSize", UniformType.VEC2)
            .uniform("uRadius", UniformType.FLOAT)
            .build()?.also { prog ->
                upTextureUniform = prog.getUniform("uTexture", UniformType.SAMPLER)
                upTexelSizeUniform = prog.getUniform("uTexelSize", UniformType.VEC2)
                upRadiusUniform = prog.getUniform("uRadius", UniformType.FLOAT)
            }

        compositeProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
            .name("glow_composite")
            .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("glow-comp-vsh", vshPath), ShaderType.Vertex)
            .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("glow-comp-fsh", compFshPath), ShaderType.Fragment)
            .sampler("uTexture")
            .sampler("uBloomTight")
            .sampler("uBloomWide")
            .uniform("uStrength", UniformType.FLOAT)
            .uniform("uHalo", UniformType.FLOAT)
            .uniform("uSaturation", UniformType.FLOAT)
            .build()?.also { prog ->
                compTextureUniform = prog.getUniform("uTexture", UniformType.SAMPLER)
                compTightUniform = prog.getUniform("uBloomTight", UniformType.SAMPLER)
                compWideUniform = prog.getUniform("uBloomWide", UniformType.SAMPLER)
                compStrengthUniform = prog.getUniform("uStrength", UniformType.FLOAT)
                compHaloUniform = prog.getUniform("uHalo", UniformType.FLOAT)
                compSaturationUniform = prog.getUniform("uSaturation", UniformType.FLOAT)
            }

        fullscreenQuad = ChromaRenderer.createMesh(DrawMode.QUADS, QUAD_FORMAT) { builder ->
            builder.vertex(-1f, -1f, 0f).element("UV0", VertexElementType.FLOAT, 0f, 0f)
            builder.vertex(-1f,  1f, 0f).element("UV0", VertexElementType.FLOAT, 0f, 1f)
            builder.vertex( 1f,  1f, 0f).element("UV0", VertexElementType.FLOAT, 1f, 1f)
            builder.vertex( 1f, -1f, 0f).element("UV0", VertexElementType.FLOAT, 1f, 0f)
        }?.makeStandalone()

        loaded = downProgram != null && upProgram != null && compositeProgram != null && fullscreenQuad != null
    }

    private fun ensureFbos(w: Int, h: Int) {
        if (lastW == w && lastH == h && downFbos[0] != null) return
        lastW = w
        lastH = h

        for (i in 0 until LEVELS) {
            val div = 1 shl (i + 1)
            val levelW = (w / div).coerceAtLeast(1)
            val levelH = (h / div).coerceAtLeast(1)

            val existingDown = downFbos[i]
            if (existingDown == null) {
                downFbos[i] = CustomFramebuffer("glow_down_$i", levelW, levelH, false)
            } else {
                existingDown.resize(levelW, levelH)
            }

            val existingUp = upFbos[i]
            if (existingUp == null) {
                upFbos[i] = CustomFramebuffer("glow_up_$i", levelW, levelH, false)
            } else {
                existingUp.resize(levelW, levelH)
            }
        }

        if (compositeFbo == null) {
            compositeFbo = CustomFramebuffer("glow_composite", w, h, false)
        } else {
            compositeFbo?.resize(w, h)
        }
    }

    /**
     * Renders multi-scale Dual Kawase bloom and tone maps into a composite texture.
     */
    fun renderBloom(
        sourceTex: GlTexture,
        width: Int,
        height: Int,
        strength: Float,
        halo: Float,
        spread: Float,
        saturation: Float,
        threshold: Float
    ): GlTexture? {
        if (!loaded || strength <= 0.001f) return null
        ensureFbos(width, height)
        val quad = fullscreenQuad ?: return null
        val dProg = downProgram ?: return null
        val uProg = upProgram ?: return null
        val cProg = compositeProgram ?: return null

        val wasScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
        if (wasScissor) GL11.glDisable(GL11.GL_SCISSOR_TEST)

        ChromaRenderer.disableBlend()

        // 1. Downsample passes (5 levels)
        var currentSource: GlTexture = sourceTex
        var currentW = width
        var currentH = height

        ChromaRenderer.setGlobalProgram(dProg)
        for (i in 0 until LEVELS) {
            val targetFbo = downFbos[i] ?: continue
            val targetW = targetFbo.colorTexture?.getWidth(0) ?: (width shr (i + 1))
            val targetH = targetFbo.colorTexture?.getHeight(0) ?: (height shr (i + 1))

            targetFbo.bind(true)
            downTextureUniform?.set(currentSource)
            downTexelSizeUniform?.set(texelVec.set(1f / currentW.toFloat(), 1f / currentH.toFloat()))
            downThresholdUniform?.set(if (i == 0) threshold else 0f)
            ChromaRenderer.draw(quad, false)

            currentSource = targetFbo.colorTexture as? GlTexture ?: break
            currentW = targetW
            currentH = targetH
        }

        // 2. Upsample passes for tight bloom (levels 3 -> 1)
        ChromaRenderer.setGlobalProgram(uProg)
        var upSource = downFbos[LEVELS - 2]?.colorTexture as? GlTexture ?: downFbos[0]?.colorTexture as? GlTexture ?: return null
        for (i in LEVELS - 3 downTo 0) {
            val targetFbo = upFbos[i] ?: continue
            val targetW = targetFbo.colorTexture?.getWidth(0) ?: (width shr (i + 1))
            val targetH = targetFbo.colorTexture?.getHeight(0) ?: (height shr (i + 1))

            targetFbo.bind(true)
            upTextureUniform?.set(upSource)
            upTexelSizeUniform?.set(texelVec.set(1f / targetW.toFloat(), 1f / targetH.toFloat()))
            upRadiusUniform?.set(spread)
            ChromaRenderer.draw(quad, false)

            upSource = targetFbo.colorTexture as? GlTexture ?: break
        }
        val tightBloomTex = upSource

        // 3. Wide halo from deep downsample level 4
        val wideBloomTex = downFbos[LEVELS - 1]?.colorTexture as? GlTexture ?: tightBloomTex

        // 4. Composite
        val outFbo = compositeFbo ?: return null
        outFbo.bind(true)
        ChromaRenderer.setGlobalProgram(cProg)
        compTextureUniform?.set(sourceTex)
        compTightUniform?.set(tightBloomTex)
        compWideUniform?.set(wideBloomTex)
        compStrengthUniform?.set(strength)
        compHaloUniform?.set(halo)
        compSaturationUniform?.set(saturation)
        ChromaRenderer.draw(quad, false)

        if (wasScissor) GL11.glEnable(GL11.GL_SCISSOR_TEST)

        return outFbo.colorTexture as? GlTexture
    }

    /**
     * Reusable ultra-fast Dual-Kawase blur for arbitrary textures (e.g. Liquid Glass / Menus).
     */
    fun blurTexture(
        sourceTex: GlTexture,
        width: Int,
        height: Int,
        passes: Int = 3,
        radius: Float = 2.0f
    ): GlTexture? {
        if (!loaded) return null
        val effPasses = passes.coerceIn(1, LEVELS)
        ensureFbos(width, height)
        val quad = fullscreenQuad ?: return null
        val dProg = downProgram ?: return null
        val uProg = upProgram ?: return null

        val wasScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
        if (wasScissor) GL11.glDisable(GL11.GL_SCISSOR_TEST)
        ChromaRenderer.disableBlend()

        var currentSource: GlTexture = sourceTex
        var currentW = width
        var currentH = height

        ChromaRenderer.setGlobalProgram(dProg)
        for (i in 0 until effPasses) {
            val targetFbo = downFbos[i] ?: continue
            val targetW = targetFbo.colorTexture?.getWidth(0) ?: (width shr (i + 1))
            val targetH = targetFbo.colorTexture?.getHeight(0) ?: (height shr (i + 1))

            targetFbo.bind(true)
            downTextureUniform?.set(currentSource)
            downTexelSizeUniform?.set(texelVec.set(1f / currentW.toFloat(), 1f / currentH.toFloat()))
            downThresholdUniform?.set(0f)
            ChromaRenderer.draw(quad, false)

            currentSource = targetFbo.colorTexture as? GlTexture ?: break
            currentW = targetW
            currentH = targetH
        }

        ChromaRenderer.setGlobalProgram(uProg)
        var upSource = currentSource
        for (i in effPasses - 2 downTo 0) {
            val targetFbo = upFbos[i] ?: continue
            val targetW = targetFbo.colorTexture?.getWidth(0) ?: (width shr (i + 1))
            val targetH = targetFbo.colorTexture?.getHeight(0) ?: (height shr (i + 1))

            targetFbo.bind(true)
            upTextureUniform?.set(upSource)
            upTexelSizeUniform?.set(texelVec.set(1f / targetW.toFloat(), 1f / targetH.toFloat()))
            upRadiusUniform?.set(radius)
            ChromaRenderer.draw(quad, false)

            upSource = targetFbo.colorTexture as? GlTexture ?: break
        }

        if (wasScissor) GL11.glEnable(GL11.GL_SCISSOR_TEST)
        return upSource
    }
}
