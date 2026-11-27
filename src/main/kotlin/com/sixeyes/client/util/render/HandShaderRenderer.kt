package com.sixeyes.client.util.render

import com.mojang.blaze3d.pipeline.RenderTarget
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.textures.GpuTextureView
import com.mojang.renderpearl.backend.opengl.GlConst
import com.mojang.renderpearl.backend.opengl.GlStateManager
import com.mojang.renderpearl.backend.opengl.GlTexture
import com.sixeyes.client.extensions.CLIENT_ID
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.listener.listeners.RenderListener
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
import com.sixeyes.client.render.main.program.uniform.uniforms.Vec4GlUniform
import com.sixeyes.client.render.main.program.uniform.uniforms.sampler.SamplerUniform
import com.sixeyes.client.render.main.program.uniform.uniforms.sampler.SamplerUniformUploader
import com.sixeyes.client.render.main.vertex.DrawMode
import com.sixeyes.client.render.main.vertex.element.VertexElementType
import com.sixeyes.client.render.main.vertex.format.VertexFormat
import com.sixeyes.client.render.main.vertex.mesh.Mesh
import com.sixeyes.module.modules.render.HandShaderModule
import net.minecraft.world.entity.HumanoidArm
import org.joml.Vector2f
import org.joml.Vector4f
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GL33C
import org.slf4j.LoggerFactory
import java.util.function.BiConsumer

/**
 * HandShader 3.0 Rendering Engine:
 * - Dual Kawase Bloom Pyramid
 * - Screen-space Weapon Motion Trails (Blade Ribbon)
 * - Radial Screen-Space Godrays (Light Shafts)
 * - Smart Material Segmentation & 3D Fresnel
 * - Combat Kinetics & Dual-Wield Asymmetry
 * - Zero GPU stalls (no glReadPixels)
 */
object HandShaderRenderer {
    private val QUAD_FORMAT: VertexFormat = VertexFormat.builder()
        .element("UV0", VertexElementType.FLOAT, 2)
        .build()

    private val ZERO_CLEAR = Vector4f(0f, 0f, 0f, 0f)
    private val texelVec = Vector2f()
    private val centroidVec = Vector2f(0.72f, 0.70f)
    private val color1Vec = Vector4f()
    private val color2Vec = Vector4f()
    private val offColor1Vec = Vector4f()
    private val offColor2Vec = Vector4f()
    private val glintColorVec = Vector4f()
    private val params0Vec = Vector4f()
    private val params1Vec = Vector4f()
    private val params2Vec = Vector4f()
    private val params3Vec = Vector4f()
    private val params4Vec = Vector4f()
    private val combatVec = Vector4f()

    private const val SYNC_TEXTURE_UNIT = 11

    private val logger = LoggerFactory.getLogger("SixEyes/HandShader")

    // 1. Master Composite Program
    private var compositeProgram: GlProgram? = null
    private var compTextureUniform: SamplerUniform? = null
    private var compGlowUniform: SamplerUniform? = null
    private var compTrailUniform: SamplerUniform? = null
    private var compGodraysUniform: SamplerUniform? = null
    private var compTexelSizeUniform: Vec2GlUniform? = null
    private var compColor1Uniform: Vec4GlUniform? = null
    private var compColor2Uniform: Vec4GlUniform? = null
    private var compOffColor1Uniform: Vec4GlUniform? = null
    private var compOffColor2Uniform: Vec4GlUniform? = null
    private var compGlintColorUniform: Vec4GlUniform? = null
    private var compParams0Uniform: Vec4GlUniform? = null
    private var compParams1Uniform: Vec4GlUniform? = null
    private var compParams2Uniform: Vec4GlUniform? = null
    private var compParams3Uniform: Vec4GlUniform? = null
    private var compParams4Uniform: Vec4GlUniform? = null
    private var compCombatUniform: Vec4GlUniform? = null

    // 2. Dual Kawase Bloom Programs
    private var bloomDownProgram: GlProgram? = null
    private var downTextureUniform: SamplerUniform? = null
    private var downTexelSizeUniform: Vec2GlUniform? = null
    private var downThresholdUniform: FloatUniform? = null

    private var bloomUpProgram: GlProgram? = null
    private var upTextureUniform: SamplerUniform? = null
    private var upTexelSizeUniform: Vec2GlUniform? = null
    private var upRadiusUniform: FloatUniform? = null

    // 3. Weapon Motion Trail Program
    private var trailProgram: GlProgram? = null
    private var trailPrevUniform: SamplerUniform? = null
    private var trailCurrUniform: SamplerUniform? = null
    private var trailTexelSizeUniform: Vec2GlUniform? = null
    private var trailDecayUniform: FloatUniform? = null
    private var trailActiveUniform: FloatUniform? = null

    // 4. Godrays Program
    private var godraysProgram: GlProgram? = null
    private var godraysTextureUniform: SamplerUniform? = null
    private var godraysCentroidUniform: Vec2GlUniform? = null
    private var godraysDensityUniform: FloatUniform? = null
    private var godraysWeightUniform: FloatUniform? = null
    private var godraysDecayUniform: FloatUniform? = null
    private var godraysExposureUniform: FloatUniform? = null

    private var fullscreenQuad: Mesh? = null

    // Framebuffers
    private var handFbo: CustomFramebuffer? = null
    private var bloomFboHalf: CustomFramebuffer? = null
    private var bloomFboQuarter: CustomFramebuffer? = null
    private var bloomFboEighth: CustomFramebuffer? = null
    private var trailFboA: CustomFramebuffer? = null
    private var trailFboB: CustomFramebuffer? = null
    private var godraysFbo: CustomFramebuffer? = null

    private var lastW = 0
    private var lastH = 0
    private var lastGlowW = 0
    private var lastGlowH = 0
    private var lastTrailW = 0
    private var lastTrailH = 0
    private var lastGodraysW = 0
    private var lastGodraysH = 0

    private var trailPingPong = false
    private var loaded = false
    private var loadAttempted = false
    private var capturedThisFrame = false
    private var failSafeNoRedirect = false
    private var brokenLogged = false
    private var stateLogged = false

    private val forcedSamplerUploader: SamplerUniformUploader<GlTexture> = SamplerUniformUploader(
        BiConsumer<SamplerUniform, GlTexture> { uniform, texture ->
            bindSampler(uniform.samplerId, texture.glId())
        }
    )

    private val startTimeNs = System.nanoTime()

    fun beginFrame(mainTarget: RenderTarget) {
        capturedThisFrame = false
        HandRenderContext.updateKinetics()
    }

    fun resetFrameState() {
        failSafeNoRedirect = false
        stateLogged = false
        brokenLogged = false
    }

    fun load(): Boolean {
        if (loaded) return true
        if (loadAttempted) return false
        loadAttempted = true

        RenderListener.init()

        try {
            val basePath = "assets/$CLIENT_ID/shaders/core/hand"

            // 1. Master Composite Program
            compositeProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
                .name("hand_shader_composite")
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("hand-vsh", "$basePath/hand_shader.vsh"), ShaderType.Vertex)
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("hand-comp-fsh", "$basePath/hand_shader.fsh"), ShaderType.Fragment)
                .sampler("uTexture")
                .sampler("uGlowTexture")
                .sampler("uTrailTexture")
                .sampler("uGodraysTexture")
                .uniform("uTexelSize", UniformType.VEC2)
                .uniform("uColor1", UniformType.VEC4)
                .uniform("uColor2", UniformType.VEC4)
                .uniform("uOffColor1", UniformType.VEC4)
                .uniform("uOffColor2", UniformType.VEC4)
                .uniform("uGlintColor", UniformType.VEC4)
                .uniform("uParams0", UniformType.VEC4)
                .uniform("uParams1", UniformType.VEC4)
                .uniform("uParams2", UniformType.VEC4)
                .uniform("uParams3", UniformType.VEC4)
                .uniform("uParams4", UniformType.VEC4)
                .uniform("uCombat", UniformType.VEC4)
                .build()

            compositeProgram?.let { prog ->
                compTextureUniform = prog.getUniform("uTexture", UniformType.SAMPLER)
                compGlowUniform = prog.getUniform("uGlowTexture", UniformType.SAMPLER)
                compTrailUniform = prog.getUniform("uTrailTexture", UniformType.SAMPLER)
                compGodraysUniform = prog.getUniform("uGodraysTexture", UniformType.SAMPLER)
                compTexelSizeUniform = prog.getUniform("uTexelSize", UniformType.VEC2)
                compColor1Uniform = prog.getUniform("uColor1", UniformType.VEC4)
                compColor2Uniform = prog.getUniform("uColor2", UniformType.VEC4)
                compOffColor1Uniform = prog.getUniform("uOffColor1", UniformType.VEC4)
                compOffColor2Uniform = prog.getUniform("uOffColor2", UniformType.VEC4)
                compGlintColorUniform = prog.getUniform("uGlintColor", UniformType.VEC4)
                compParams0Uniform = prog.getUniform("uParams0", UniformType.VEC4)
                compParams1Uniform = prog.getUniform("uParams1", UniformType.VEC4)
                compParams2Uniform = prog.getUniform("uParams2", UniformType.VEC4)
                compParams3Uniform = prog.getUniform("uParams3", UniformType.VEC4)
                compParams4Uniform = prog.getUniform("uParams4", UniformType.VEC4)
                compCombatUniform = prog.getUniform("uCombat", UniformType.VEC4)
            }

            // 2. Dual Kawase Downsample Program
            bloomDownProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
                .name("hand_bloom_down")
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("bloom-down-vsh", "$basePath/hand_shader.vsh"), ShaderType.Vertex)
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("bloom-down-fsh", "$basePath/hand_bloom_down.fsh"), ShaderType.Fragment)
                .sampler("uTexture")
                .uniform("uTexelSize", UniformType.VEC2)
                .uniform("uThreshold", UniformType.FLOAT)
                .build()

            bloomDownProgram?.let { prog ->
                downTextureUniform = prog.getUniform("uTexture", UniformType.SAMPLER)
                downTexelSizeUniform = prog.getUniform("uTexelSize", UniformType.VEC2)
                downThresholdUniform = prog.getUniform("uThreshold", UniformType.FLOAT)
            }

            // 3. Dual Kawase Upsample Program
            bloomUpProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
                .name("hand_bloom_up")
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("bloom-up-vsh", "$basePath/hand_shader.vsh"), ShaderType.Vertex)
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("bloom-up-fsh", "$basePath/hand_bloom_up.fsh"), ShaderType.Fragment)
                .sampler("uTexture")
                .uniform("uTexelSize", UniformType.VEC2)
                .uniform("uRadius", UniformType.FLOAT)
                .build()

            bloomUpProgram?.let { prog ->
                upTextureUniform = prog.getUniform("uTexture", UniformType.SAMPLER)
                upTexelSizeUniform = prog.getUniform("uTexelSize", UniformType.VEC2)
                upRadiusUniform = prog.getUniform("uRadius", UniformType.FLOAT)
            }

            // 4. Weapon Motion Trail Program
            trailProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
                .name("hand_trail")
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("trail-vsh", "$basePath/hand_shader.vsh"), ShaderType.Vertex)
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("trail-fsh", "$basePath/hand_trail.fsh"), ShaderType.Fragment)
                .sampler("uPrevTrail")
                .sampler("uCurrentHand")
                .uniform("uTexelSize", UniformType.VEC2)
                .uniform("uDecay", UniformType.FLOAT)
                .uniform("uActive", UniformType.FLOAT)
                .build()

            trailProgram?.let { prog ->
                trailPrevUniform = prog.getUniform("uPrevTrail", UniformType.SAMPLER)
                trailCurrUniform = prog.getUniform("uCurrentHand", UniformType.SAMPLER)
                trailTexelSizeUniform = prog.getUniform("uTexelSize", UniformType.VEC2)
                trailDecayUniform = prog.getUniform("uDecay", UniformType.FLOAT)
                trailActiveUniform = prog.getUniform("uActive", UniformType.FLOAT)
            }

            // 5. Screen-Space Godrays Program
            godraysProgram = ChromaLoaders.IN_JAR.createProgramBuilder()
                .name("hand_godrays")
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("godrays-vsh", "$basePath/hand_shader.vsh"), ShaderType.Vertex)
                .shader(ChromaLoaders.IN_JAR.createGlslFileEntry("godrays-fsh", "$basePath/hand_godrays.fsh"), ShaderType.Fragment)
                .sampler("uTexture")
                .uniform("uHandCentroid", UniformType.VEC2)
                .uniform("uDensity", UniformType.FLOAT)
                .uniform("uWeight", UniformType.FLOAT)
                .uniform("uDecay", UniformType.FLOAT)
                .uniform("uExposure", UniformType.FLOAT)
                .build()

            godraysProgram?.let { prog ->
                godraysTextureUniform = prog.getUniform("uTexture", UniformType.SAMPLER)
                godraysCentroidUniform = prog.getUniform("uHandCentroid", UniformType.VEC2)
                godraysDensityUniform = prog.getUniform("uDensity", UniformType.FLOAT)
                godraysWeightUniform = prog.getUniform("uWeight", UniformType.FLOAT)
                godraysDecayUniform = prog.getUniform("uDecay", UniformType.FLOAT)
                godraysExposureUniform = prog.getUniform("uExposure", UniformType.FLOAT)
            }

            fullscreenQuad = ChromaRenderer.createMesh(DrawMode.QUADS, QUAD_FORMAT) { builder ->
                builder.vertex(-1f, -1f, 0f).element("UV0", VertexElementType.FLOAT, 0f, 0f)
                builder.vertex(-1f,  1f, 0f).element("UV0", VertexElementType.FLOAT, 0f, 1f)
                builder.vertex( 1f,  1f, 0f).element("UV0", VertexElementType.FLOAT, 1f, 1f)
                builder.vertex( 1f, -1f, 0f).element("UV0", VertexElementType.FLOAT, 1f, 0f)
            }?.makeStandalone()

            loaded = compositeProgram != null && bloomDownProgram != null && bloomUpProgram != null &&
                     trailProgram != null && godraysProgram != null && fullscreenQuad != null

            if (loaded) {
                logger.info("[HandShader 3.0] All shader pipelines initialized successfully")
            }
        } catch (t: Throwable) {
            logger.error("[HandShader 3.0] Failed to build shader pipelines: {}", t.message, t)
            loaded = false
        }

        return loaded
    }

    fun acquireHandColorView(mainTarget: RenderTarget): GpuTextureView? {
        if (failSafeNoRedirect || !HandShaderModule.shouldRender() || !load()) {
            return mainTarget.colorTextureView
        }

        val w = mainTarget.width
        val h = mainTarget.height
        if (w <= 0 || h <= 0) {
            return mainTarget.colorTextureView
        }

        ensureHandBuffer(w, h)
        val fbo = handFbo ?: return mainTarget.colorTextureView
        val handColorTex = fbo.colorTexture as? GlTexture ?: return mainTarget.colorTextureView
        val handColorView = fbo.colorTextureView ?: return mainTarget.colorTextureView

        if (handColorTex.isClosed || handColorTex.glId() <= 0) {
            return mainTarget.colorTextureView
        }

        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(handColorTex, ZERO_CLEAR)
        capturedThisFrame = true
        return handColorView
    }

    fun flushPendingComposite(mainTarget: RenderTarget) {
        compositeOntoMainTarget(mainTarget)
    }

    fun compositeOntoMainTarget(mainTarget: RenderTarget) {
        if (!capturedThisFrame) return
        capturedThisFrame = false

        val fbo = handFbo
        val handTex = fbo?.colorTexture as? GlTexture
        if (fbo == null || handTex == null || handTex.isClosed || handTex.glId() <= 0) {
            return disableRedirect("offscreen hand texture is unavailable")
        }

        val mainW = mainTarget.width
        val mainH = mainTarget.height
        if (mainW <= 0 || mainH <= 0) return

        val compProg = compositeProgram
        val quad = fullscreenQuad
        if (!loaded || compProg == null || quad == null) {
            fallbackBlit(mainTarget, fbo)
            return disableRedirect("shader program is unavailable")
        }

        val glowQuality = HandShaderModule.glowQuality
        val glowStrength = HandShaderModule.effectiveGlowStrength()
        val useGlow = glowQuality != HandShaderModule.GlowQuality.OFF && glowStrength > 0.005f
        val useTrails = HandShaderModule.weaponTrails
        val useGodrays = HandShaderModule.godrays

        val wasScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
        val scissorBox = IntArray(4)
        if (wasScissor) {
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox)
        }

        applyCompositeState()

        val (c1, c2) = HandShaderModule.resolveColors()
        val (off1, off2) = HandShaderModule.resolveOffhandColors()
        val glintC = HandShaderModule.glintColor
        val timeSec = ((System.nanoTime() - startTimeNs) * 1.0e-9).toFloat()
        val isLeftHandDominant = if (mc.player?.mainArm == HumanoidArm.LEFT) 1.0f else 0.0f
        val swingFactor = HandShaderModule.getSwingFactor()

        color1Vec.set(c1.r / 255f, c1.g / 255f, c1.b / 255f, 1f)
        color2Vec.set(c2.r / 255f, c2.g / 255f, c2.b / 255f, 1f)
        offColor1Vec.set(off1.r / 255f, off1.g / 255f, off1.b / 255f, 1f)
        offColor2Vec.set(off2.r / 255f, off2.g / 255f, off2.b / 255f, 1f)
        glintColorVec.set(glintC.r / 255f, glintC.g / 255f, glintC.b / 255f, 1f)

        params0Vec.set(
            timeSec,
            HandShaderModule.style.id.toFloat(),
            HandShaderModule.originalMix.toFloat().coerceIn(0f, 1f),
            HandShaderModule.alpha.toFloat().coerceIn(0.15f, 1f)
        )
        params1Vec.set(
            HandShaderModule.outlineStrength.toFloat().coerceIn(0f, 2.0f),
            glowStrength,
            HandShaderModule.shineStrength.toFloat().coerceIn(0f, 1.5f),
            HandShaderModule.speed.toFloat().coerceIn(0.1f, 3f)
        )
        params2Vec.set(
            HandShaderModule.renderMode.id.toFloat(),
            swingFactor,
            HandShaderModule.getDamageFactor(),
            2.5f
        )
        params3Vec.set(
            if (HandShaderModule.smartSegmentation) 1.0f else 0.0f,
            if (HandShaderModule.independentHands) 1.0f else 0.0f,
            HandShaderModule.offhandStyle.id.toFloat(),
            isLeftHandDominant
        )
        params4Vec.set(
            if (useTrails) HandShaderModule.trailStrength.toFloat() else 0.0f,
            if (useGodrays) HandShaderModule.godraysStrength.toFloat() else 0.0f,
            if (HandShaderModule.customGlint) HandShaderModule.glintMode.id.toFloat() else -1.0f,
            HandShaderModule.glintSpeed.toFloat()
        )
        combatVec.set(
            if (HandShaderModule.combatOverheat) HandRenderContext.comboHeat else 0.0f,
            if (HandShaderModule.critShockwave) HandRenderContext.critProgress else 1.0f,
            if (HandShaderModule.shieldBarrier && HandRenderContext.isShieldBlocking()) 1.0f else 0.0f,
            0.0f
        )

        var drewComposite = false
        var failure: Throwable? = null

        try {
            var activeGlowTex: GlTexture = handTex
            var activeTrailTex: GlTexture = handTex
            var activeGodraysTex: GlTexture = handTex

            // 1. Weapon Motion Trails (Ping-Pong accumulation)
            if (useTrails) {
                val halfW = (mainW / 2).coerceAtLeast(1)
                val halfH = (mainH / 2).coerceAtLeast(1)
                ensureTrailBuffers(halfW, halfH)

                val prevFbo = if (trailPingPong) trailFboA else trailFboB
                val currFbo = if (trailPingPong) trailFboB else trailFboA
                val prevTex = prevFbo?.colorTexture as? GlTexture
                val currTex = currFbo?.colorTexture as? GlTexture
                val prog = trailProgram

                if (prevFbo != null && currFbo != null && prevTex != null && currTex != null && prog != null) {
                    ChromaRenderer.disableBlend()
                    ChromaRenderer.setGlobalProgram(prog)
                    currFbo.bind(true)

                    trailPrevUniform?.set(forcedSamplerUploader, prevTex)
                    trailCurrUniform?.set(forcedSamplerUploader, handTex)
                    trailTexelSizeUniform?.set(texelVec.set(1f / halfW.toFloat(), 1f / halfH.toFloat()))
                    trailDecayUniform?.set(0.78f)
                    trailActiveUniform?.set(if (swingFactor > 0.01f) 1.0f else 0.0f)

                    ChromaRenderer.draw(quad, false)
                    activeTrailTex = currTex
                    trailPingPong = !trailPingPong
                }
            }

            // 2. Screen-Space Godrays
            if (useGodrays) {
                val qW = (mainW / 4).coerceAtLeast(1)
                val qH = (mainH / 4).coerceAtLeast(1)
                ensureGodraysBuffer(qW, qH)

                val gFbo = godraysFbo
                val gTex = gFbo?.colorTexture as? GlTexture
                val prog = godraysProgram

                if (gFbo != null && gTex != null && prog != null) {
                    ChromaRenderer.disableBlend()
                    ChromaRenderer.setGlobalProgram(prog)
                    gFbo.bind(true)

                    val centroidX = if (isLeftHandDominant > 0.5f) 0.28f else 0.72f
                    centroidVec.set(centroidX, 0.70f)

                    godraysTextureUniform?.set(forcedSamplerUploader, handTex)
                    godraysCentroidUniform?.set(centroidVec)
                    godraysDensityUniform?.set(0.85f)
                    godraysWeightUniform?.set(0.25f)
                    godraysDecayUniform?.set(0.92f)
                    godraysExposureUniform?.set(1.4f)

                    ChromaRenderer.draw(quad, false)
                    activeGodraysTex = gTex
                }
            }

            // 3. Dual Kawase Bloom Pyramid
            if (useGlow) {
                val halfW = (mainW / 2).coerceAtLeast(1)
                val halfH = (mainH / 2).coerceAtLeast(1)
                ensureGlowBuffers(halfW, halfH)

                val fboHalf = bloomFboHalf
                val fboQuarter = bloomFboQuarter
                val fboEighth = bloomFboEighth
                val texHalf = fboHalf?.colorTexture as? GlTexture
                val texQuarter = fboQuarter?.colorTexture as? GlTexture
                val texEighth = fboEighth?.colorTexture as? GlTexture

                val downProg = bloomDownProgram
                val upProg = bloomUpProgram

                if (fboHalf != null && fboQuarter != null && texHalf != null && texQuarter != null && downProg != null && upProg != null) {
                    ChromaRenderer.disableBlend()

                    // Downsample Pass 0: Full Hand -> Half-res with soft threshold
                    ChromaRenderer.setGlobalProgram(downProg)
                    fboHalf.bind(true)
                    downTextureUniform?.set(forcedSamplerUploader, handTex)
                    downTexelSizeUniform?.set(texelVec.set(1f / mainW.toFloat(), 1f / mainH.toFloat()))
                    downThresholdUniform?.set(0.08f)
                    ChromaRenderer.draw(quad, false)

                    // Downsample Pass 1: Half-res -> Quarter-res
                    fboQuarter.bind(true)
                    downTextureUniform?.set(forcedSamplerUploader, texHalf)
                    downTexelSizeUniform?.set(texelVec.set(1f / halfW.toFloat(), 1f / halfH.toFloat()))
                    downThresholdUniform?.set(0.0f)
                    ChromaRenderer.draw(quad, false)

                    val isHigh = glowQuality == HandShaderModule.GlowQuality.HIGH && fboEighth != null && texEighth != null
                    val radius = (HandShaderModule.glowRadius.toFloat() * 0.45f).coerceIn(0.8f, 8.0f)

                    if (isHigh) {
                        val eighthW = (halfW / 4).coerceAtLeast(1)
                        val eighthH = (halfH / 4).coerceAtLeast(1)

                        // Downsample Pass 2: Quarter-res -> Eighth-res
                        fboEighth.bind(true)
                        downTextureUniform?.set(forcedSamplerUploader, texQuarter)
                        downTexelSizeUniform?.set(texelVec.set(2f / halfW.toFloat(), 2f / halfH.toFloat()))
                        downThresholdUniform?.set(0.0f)
                        ChromaRenderer.draw(quad, false)

                        // Upsample Pass 0: Eighth-res -> Quarter-res (Additive)
                        ChromaRenderer.setGlobalProgram(upProg)
                        ChromaRenderer.applyBlend(SrcFactor.ONE, DstFactor.ONE, SrcFactor.ONE, DstFactor.ONE)
                        fboQuarter.bind(true)
                        upTextureUniform?.set(forcedSamplerUploader, texEighth)
                        upTexelSizeUniform?.set(texelVec.set(1f / eighthW.toFloat(), 1f / eighthH.toFloat()))
                        upRadiusUniform?.set(radius)
                        ChromaRenderer.draw(quad, false)
                    } else {
                        ChromaRenderer.setGlobalProgram(upProg)
                        ChromaRenderer.applyBlend(SrcFactor.ONE, DstFactor.ONE, SrcFactor.ONE, DstFactor.ONE)
                    }

                    // Upsample Pass 1: Quarter-res -> Half-res (Additive)
                    fboHalf.bind(true)
                    upTextureUniform?.set(forcedSamplerUploader, texQuarter)
                    upTexelSizeUniform?.set(texelVec.set(2f / halfW.toFloat(), 2f / halfH.toFloat()))
                    upRadiusUniform?.set(radius)
                    ChromaRenderer.draw(quad, false)

                    activeGlowTex = texHalf
                }
            }

            // 4. Master Composite Pass onto Main Render Target
            ChromaRenderer.bindFramebuffer(mainTarget)
            GlStateManager._viewport(0, 0, mainW, mainH)
            ChromaRenderer.applyBlend(
                SrcFactor.ONE,
                DstFactor.ONE_MINUS_SRC_ALPHA,
                SrcFactor.ZERO,
                DstFactor.ONE
            )

            ChromaRenderer.setGlobalProgram(compProg)
            compTextureUniform?.set(forcedSamplerUploader, handTex)
            compGlowUniform?.set(forcedSamplerUploader, activeGlowTex)
            compTrailUniform?.set(forcedSamplerUploader, activeTrailTex)
            compGodraysUniform?.set(forcedSamplerUploader, activeGodraysTex)

            compTexelSizeUniform?.set(texelVec.set(1f / mainW.toFloat(), 1f / mainH.toFloat()))
            compColor1Uniform?.set(color1Vec)
            compColor2Uniform?.set(color2Vec)
            compOffColor1Uniform?.set(offColor1Vec)
            compOffColor2Uniform?.set(offColor2Vec)
            compGlintColorUniform?.set(glintColorVec)
            compParams0Uniform?.set(params0Vec)
            compParams1Uniform?.set(params1Vec)
            compParams2Uniform?.set(params2Vec)
            compParams3Uniform?.set(params3Vec)
            compParams4Uniform?.set(params4Vec)
            compCombatUniform?.set(combatVec)

            ChromaRenderer.draw(quad, false)
            drewComposite = true
        } catch (t: Throwable) {
            failure = t
        } finally {
            for (u in 0..7) {
                GL33C.glBindSampler(u, 0)
                forceActiveTexture(u)
                GlStateManager._bindTexture(0)
            }
            forceActiveTexture(0)

            GlProgram.unbindActive()
            GL30.glBindVertexArray(0)
            ChromaRenderer.setGlobalProgram(null)
            ChromaRenderer.applyDefaultBlend()
            GlStateManager._depthMask(true)
            GlStateManager._enableDepthTest()
            GlStateManager._enableCull()
            ChromaRenderer.bindFramebuffer(mainTarget)

            if (wasScissor) {
                GlStateManager._enableScissorTest()
                GlStateManager._scissorBox(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3])
            } else {
                GlStateManager._disableScissorTest()
            }
        }

        if (failure != null) {
            fallbackBlit(mainTarget, fbo)
            disableRedirect("composite draw failed (${failure.javaClass.simpleName}: ${failure.message})")
            return
        }

        if (drewComposite && !stateLogged) {
            stateLogged = true
            logger.info(
                "[HandShader 3.0] Pipeline active {}x{} (Zero Stalls, Bloom={}, Trails={}, Godrays={})",
                mainW, mainH, useGlow, useTrails, useGodrays
            )
        }
    }

    private fun fallbackBlit(mainTarget: RenderTarget, fbo: CustomFramebuffer) {
        val colorView = mainTarget.colorTextureView ?: return
        val depthView = mainTarget.depthTextureView ?: return
        try {
            fbo.blitAndBlendToTexture(colorView, depthView)
        } catch (t: Throwable) {
            logger.warn("[HandShader] fallback blit failed: {}", t.toString())
        }
    }

    private fun disableRedirect(reason: String) {
        failSafeNoRedirect = true
        if (!brokenLogged) {
            brokenLogged = true
            logger.warn("[HandShader] redirection disabled to keep hand visible: {}", reason)
        }
    }

    private fun applyCompositeState() {
        for (u in 0..7) {
            GL33C.glBindSampler(u, 0)
        }
        GL11.glDisable(GL11.GL_SCISSOR_TEST)
        GlStateManager._disableScissorTest()
        GL11.glDisable(GL11.GL_DEPTH_TEST)
        GlStateManager._disableDepthTest()
        GL11.glDisable(GL11.GL_CULL_FACE)
        GlStateManager._disableCull()
        GlStateManager._depthMask(false)
        GL11.glColorMask(true, true, true, true)
        GlStateManager._colorMask(0xF)
    }

    private fun forceActiveTexture(unit: Int) {
        GlStateManager._activeTexture(GlConst.GL_TEXTURE0 + SYNC_TEXTURE_UNIT)
        GlStateManager._activeTexture(GlConst.GL_TEXTURE0 + unit)
    }

    private fun bindSampler(unit: Int, textureId: Int) {
        forceActiveTexture(unit)
        GL33C.glBindSampler(unit, 0)
        GlStateManager._bindTexture(0)
        GlStateManager._bindTexture(textureId)
    }

    private fun ensureHandBuffer(w: Int, h: Int) {
        if (handFbo == null) {
            handFbo = CustomFramebuffer("sixeyes_hand_shader", w, h, 0, false)
        } else if (lastW != w || lastH != h) {
            handFbo?.resize(w, h)
        } else {
            return
        }
        lastW = w
        lastH = h
        configureLinearTexture((handFbo?.colorTexture as? GlTexture)?.glId() ?: 0)
    }

    private fun ensureGlowBuffers(halfW: Int, halfH: Int) {
        val quarterW = (halfW / 2).coerceAtLeast(1)
        val quarterH = (halfH / 2).coerceAtLeast(1)
        val eighthW = (halfW / 4).coerceAtLeast(1)
        val eighthH = (halfH / 4).coerceAtLeast(1)

        if (bloomFboHalf == null || bloomFboQuarter == null || bloomFboEighth == null) {
            bloomFboHalf = CustomFramebuffer("sixeyes_bloom_half", halfW, halfH, 0, false)
            bloomFboQuarter = CustomFramebuffer("sixeyes_bloom_quarter", quarterW, quarterH, 0, false)
            bloomFboEighth = CustomFramebuffer("sixeyes_bloom_eighth", eighthW, eighthH, 0, false)
        } else if (lastGlowW != halfW || lastGlowH != halfH) {
            bloomFboHalf?.resize(halfW, halfH)
            bloomFboQuarter?.resize(quarterW, quarterH)
            bloomFboEighth?.resize(eighthW, eighthH)
        } else {
            return
        }

        lastGlowW = halfW
        lastGlowH = halfH
        configureLinearTexture((bloomFboHalf?.colorTexture as? GlTexture)?.glId() ?: 0)
        configureLinearTexture((bloomFboQuarter?.colorTexture as? GlTexture)?.glId() ?: 0)
        configureLinearTexture((bloomFboEighth?.colorTexture as? GlTexture)?.glId() ?: 0)
    }

    private fun ensureTrailBuffers(halfW: Int, halfH: Int) {
        if (trailFboA == null || trailFboB == null) {
            trailFboA = CustomFramebuffer("sixeyes_trail_a", halfW, halfH, 0, false)
            trailFboB = CustomFramebuffer("sixeyes_trail_b", halfW, halfH, 0, false)
        } else if (lastTrailW != halfW || lastTrailH != halfH) {
            trailFboA?.resize(halfW, halfH)
            trailFboB?.resize(halfW, halfH)
        } else {
            return
        }

        lastTrailW = halfW
        lastTrailH = halfH
        configureLinearTexture((trailFboA?.colorTexture as? GlTexture)?.glId() ?: 0)
        configureLinearTexture((trailFboB?.colorTexture as? GlTexture)?.glId() ?: 0)
    }

    private fun ensureGodraysBuffer(qW: Int, qH: Int) {
        if (godraysFbo == null) {
            godraysFbo = CustomFramebuffer("sixeyes_godrays", qW, qH, 0, false)
        } else if (lastGodraysW != qW || lastGodraysH != qH) {
            godraysFbo?.resize(qW, qH)
        } else {
            return
        }

        lastGodraysW = qW
        lastGodraysH = qH
        configureLinearTexture((godraysFbo?.colorTexture as? GlTexture)?.glId() ?: 0)
    }

    private fun configureLinearTexture(texId: Int) {
        if (texId <= 0) return
        forceActiveTexture(0)
        GL33C.glBindSampler(0, 0)
        GlStateManager._bindTexture(0)
        GlStateManager._bindTexture(texId)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE)
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0)
        GlStateManager._bindTexture(0)
    }
}
