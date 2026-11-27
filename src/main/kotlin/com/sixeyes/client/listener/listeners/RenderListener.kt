package com.sixeyes.client.listener.listeners

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.backend.opengl.GlDevice
import com.mojang.renderpearl.backend.opengl.GlStateManager
import com.mojang.renderpearl.frontend.FrontendGpuDevice
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.interfaces.IRenderable
import com.sixeyes.client.listener.Listener
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.render.main.ChromaLoaders
import com.sixeyes.client.render.main.ChromaRenderer
import com.sixeyes.client.render.main.blend.DstFactor
import com.sixeyes.client.render.main.blend.SrcFactor
import com.sixeyes.client.render.main.compile.GlShaderLibrary
import com.sixeyes.client.render.main.compile.GlobalChromaCompiler
import com.sixeyes.client.ui.widget.WidgetManager
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.HandShaderRenderer
import com.sixeyes.client.util.render.HudBlurRenderer
import com.sixeyes.client.util.render.glow.GlowEngine
import com.sixeyes.client.util.render.post.PostEffectsRenderer
import com.sixeyes.client.util.render.entity.EntityRenderCache
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.TextureLoader
import com.sixeyes.client.util.render.engine.Renderable
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.LayerControl
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.engine.dispatcher.RenderMetrics
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.client.util.render.font.MsdfTextRenderer
import com.sixeyes.client.util.render.rect.RectRenderer
import com.sixeyes.event.EventManager
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.modules.other.AuctionHelperModule
import com.sixeyes.module.modules.render.ClickGuiModule
import com.sixeyes.module.modules.render.InterfaceModule
import com.sixeyes.module.modules.render.TagsModule
import net.minecraft.client.DeltaTracker
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen

object RenderListener : Listener() {
    var loaded = false
        private set

    private var shaderLibsRegistered = false
    private var chromaInitialized = false
    private var cachedOpenGLActive: Boolean? = null

    @JvmField
    val ALL_GUI_PIPELINES = arrayOf(
        ClientRenderPipeline.LOW, ClientRenderPipeline.MEDIUM, ClientRenderPipeline.HIGH,
        ClientRenderPipeline.HUD_RECT, ClientRenderPipeline.HUD_SPECIAL, ClientRenderPipeline.HUD_TEXT,
        ClientRenderPipeline.GUI_RECT, ClientRenderPipeline.GUI_SPECIAL, ClientRenderPipeline.GUI_TEXT,
        ClientRenderPipeline.WINDOW_RECT, ClientRenderPipeline.WINDOW_SPECIAL, ClientRenderPipeline.WINDOW_TEXT,
        ClientRenderPipeline.POPUP_RECT, ClientRenderPipeline.POPUP_SPECIAL, ClientRenderPipeline.POPUP_TEXT,
        ClientRenderPipeline.FIRST_RECT, ClientRenderPipeline.FIRST_SPECIAL, ClientRenderPipeline.FIRST_TEXT
    )

    private val cachedOverlayEvent = OverlayRenderEvent()

    override fun init() {
        if (isOpenGLActive()) {
            ensureChromaInitialized()
            ensureShaderLibsRegistered()
        }
    }

    fun hookRender(partialTicks: Float, vararg pipelines: ClientRenderPipeline) {
        hookRenderArray(partialTicks, pipelines)
    }

    fun shouldRenderHud(): Boolean {
        if (!inGame) return false
        val currentScreen = mc.gui.screen()
        if (currentScreen == null) return true
        if (currentScreen is ChatScreen) return true
        if (currentScreen is com.sixeyes.client.gui.material.ClickGuiScreen) {
            return ClickGuiModule.showHud
        }
        return false
    }

    private fun shouldRenderInGameHud(): Boolean = shouldRenderHud()

    fun renderVulkanHud(guiGraphics: GuiGraphicsExtractor, deltaTracker: DeltaTracker) {
        if (M3Theme.isRainbow) M3Theme.update(0f)
        if (!inGame) return

        if (TagsModule.isEnabled()) {
            RenderUtils.currentGraphics = guiGraphics
            try {
                TagsModule.renderWithGraphics(deltaTracker.getGameTimeDeltaPartialTick(false))
            } finally {
                RenderUtils.currentGraphics = null
            }
        }

        if (!shouldRenderHud()) return

        if (isOpenGLActive()) {
            // Render ArmorWidget through GuiGraphicsExtractor on OpenGL too so equipment items & decorations draw cleanly.
            RenderUtils.currentGraphics = guiGraphics
            try {
                WidgetManager.renderArmorWidget(MatrixControl.matrix4fStack)
            } finally {
                RenderUtils.currentGraphics = null
            }
            return
        }

        val currentScreen = mc.gui.screen()
        RenderUtils.currentGraphics = guiGraphics
        try {
            val partialTicks = deltaTracker.getGameTimeDeltaPartialTick(false)
            val mouseX = InputListener.mouseX()
            val mouseY = InputListener.mouseY()

            EventManager.post(cachedOverlayEvent.update(partialTicks, mouseX, mouseY))
            WidgetManager.render(MatrixControl.matrix4fStack)
            NotificationManager.render(MatrixControl.matrix4fStack)
            if (currentScreen == null && InterfaceModule.showRenderMetrics) {
                renderMetricsOverlay()
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    fun renderVulkanScreenOverlay(guiGraphics: GuiGraphicsExtractor) {
        if (!shouldRenderHud()) return

        if (isOpenGLActive()) {
            RenderUtils.currentGraphics = guiGraphics
            try {
                WidgetManager.renderArmorWidget(MatrixControl.matrix4fStack)
            } finally {
                RenderUtils.currentGraphics = null
            }
            return
        }

        RenderUtils.currentGraphics = guiGraphics
        try {
            WidgetManager.render(MatrixControl.matrix4fStack)
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    fun isOpenGLActive(): Boolean {
        cachedOpenGLActive?.let { return it }

        val device = RenderSystem.tryGetDevice() ?: return false
        val detected = when {
            device is FrontendGpuDevice -> device.backend is GlDevice
            device is GlDevice -> true
            else -> {
                val backendName = runCatching {
                    val info = device.javaClass.getMethod("getDeviceInfo").invoke(device)
                    info?.javaClass?.getMethod("backendName")?.invoke(info)?.toString()
                }.getOrNull()
                backendName?.contains("OpenGL", ignoreCase = true)
                    ?: device.javaClass.simpleName.contains("Gl", ignoreCase = true)
            }
        }
        cachedOpenGLActive = detected
        return detected
    }

    fun hookRenderArray(partialTicks: Float, pipelines: Array<out ClientRenderPipeline>) {
        if (!isOpenGLActive()) return
        if (!inGame && mc.gui.screen() == null) return

        init()

        if (!loaded) {
            LayerControl.loadShaders(MsdfTextRenderer, RectRenderer)
            LayerControl.loadRender()
            HudBlurRenderer.load()
            HandShaderRenderer.load()
            GlowEngine.load()
            PostEffectsRenderer.load()

            TextureLoader.load()
            Fonts.preload()

            loaded = true
            return
        }

        val mouseX = InputListener.mouseX()
        val mouseY = InputListener.mouseY()

        RenderMetrics.onFrameStart()
        if (inGame) {
            EntityRenderCache.update(partialTicks)
        }

        MatrixControl.unscaledProjection()
        MatrixControl.reset()
        GlStateManager._disableDepthTest()

        ChromaRenderer.bindMainFramebuffer()
        ChromaRenderer.applyBlend(SrcFactor.SRC_ALPHA, DstFactor.ONE_MINUS_SRC_ALPHA, SrcFactor.ONE, DstFactor.ZERO)

        val currentScreen = mc.gui.screen()
        val shouldRenderHud = shouldRenderHud()
        HudBlurRenderer.beginFrame()
        if (shouldRenderHud) {
            if (InterfaceModule.isEnabled() && InterfaceModule.blur) {
                HudBlurRenderer.captureAndBlur(InterfaceModule.blurRadius.toFloat())
            }
            if (inGame) {
                EventManager.post(cachedOverlayEvent.update(partialTicks, mouseX, mouseY))
            }
            WidgetManager.render(MatrixControl.matrix4fStack)
        }
        if (currentScreen is IRenderable) {
            currentScreen.render(mouseX, mouseY)
        }
        if (inGame && currentScreen is AbstractContainerScreen<*>) {
            AuctionHelperModule.onOpenGlContainerRender(currentScreen)
        }

        NotificationManager.render(MatrixControl.matrix4fStack)

        if (currentScreen == null) {
            if (com.sixeyes.module.modules.render.ClickGuiModule.girlInGame) {
                val winW = mc.window.guiScaledWidth.toFloat()
                val winH = mc.window.guiScaledHeight.toFloat()
                com.sixeyes.client.gui.material.mascot.MascotRenderer.renderInGame(com.sixeyes.client.util.render.engine.controls.MatrixControl.matrix4fStack, winW, winH)
            }
            if (InterfaceModule.showRenderMetrics) {
                renderMetricsOverlay()
            }
        }

        LayerControl.flushPipelinesArray(pipelines)
        ChromaRenderer.endFrame()
        GlStateManager._enableDepthTest()
    }

    private var lastMetricsFps = -1
    private var lastMetricsDraws = -1
    private var lastMetricsVerts = -1
    private var lastMetricsIdx = -1
    private var lastMetricsFlushes = -1
    private var cachedMetricsText = ""

    private fun renderMetricsOverlay() {
        if (!InterfaceModule.isEnabled() || !InterfaceModule.showRenderMetrics) return
        val matrix = MatrixControl.matrix4fStack
        val screenW = mc.window.guiScaledWidth.toFloat()
        val screenH = mc.window.guiScaledHeight.toFloat()

        val fps = mc.fps
        val draws = RenderMetrics.lastDrawCalls
        val verts = RenderMetrics.lastVertices
        val idx = RenderMetrics.lastIndices
        val flushes = RenderMetrics.lastFlushes
        if (fps != lastMetricsFps || draws != lastMetricsDraws || verts != lastMetricsVerts || idx != lastMetricsIdx || flushes != lastMetricsFlushes) {
            lastMetricsFps = fps
            lastMetricsDraws = draws
            lastMetricsVerts = verts
            lastMetricsIdx = idx
            lastMetricsFlushes = flushes
            val ms = if (fps > 0) (100000 / fps) else 0
            val msInt = ms / 100
            val msFrac = ms % 100
            val frameMs = if (msFrac < 10) "$msInt.0$msFrac" else "$msInt.$msFrac"
            cachedMetricsText = "fps: $fps | frame: ${frameMs}ms | drawcalls: $draws | verts: $verts | idx: $idx | batches: $flushes/51"
        }

        Fonts.google_sans_regular.drawRightString(
            matrix = matrix,
            text = cachedMetricsText,
            rightX = screenW - 6f,
            y = screenH - 12f,
            size = 8.5f,
            color = Color4b(230, 224, 233, 230),
            shadow = true,
            pipeline = ClientRenderPipeline.HUD_TEXT
        )
    }

    private fun ensureShaderLibsRegistered() {
        if (shaderLibsRegistered) return
        GlobalChromaCompiler.registerShaderLibraries(
            registerShaderLib("shapes"),
            registerShaderLib("math_utils"),
            registerShaderLib("matrices"),
            registerShaderLib("scissor_check")
        )
        shaderLibsRegistered = true
    }

    private fun ensureChromaInitialized() {
        if (chromaInitialized) return
        if (ChromaRenderer.bufferIdGetter != null) {
            chromaInitialized = true
            return
        }

        ChromaRenderer.init(
            { glBuffer -> glBuffer.handle() },
            { mc.window.guiScale }
        )
        chromaInitialized = true
    }

    private fun registerShaderLib(file: String): GlShaderLibrary {
        return ChromaLoaders.IN_JAR.createShaderLibraryBuilder()
            .name(file)
            .library("${Renderable.SHADER_INCLUDE_PATH}$file.glsl")
            .build()
    }
}
