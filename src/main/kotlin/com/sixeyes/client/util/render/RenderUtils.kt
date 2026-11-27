package com.sixeyes.client.util.render

import com.mojang.renderpearl.backend.opengl.GlTexture
import com.mojang.renderpearl.backend.opengl.GlTextureView
import com.sixeyes.client.render.texture.texture.GLTexture
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.rect.RectBorder
import com.sixeyes.client.util.render.rect.RectColors
import com.sixeyes.client.util.render.rect.RectCorners
import com.sixeyes.client.util.render.rect.RectRenderer
import com.sixeyes.client.util.render.rect.RectStyle
import com.sixeyes.client.util.render.rect.RectType
import com.sixeyes.client.util.render.rect.RectUv
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.PlayerFaceExtractor
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.client.resources.DefaultPlayerSkin
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.PlayerSkin
import org.joml.Matrix4f

object RenderUtils {
    var currentGraphics: GuiGraphicsExtractor? = null

    fun rect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Color4b,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            VulkanShapes.drawRect(gfx, x, y, width, height, color)
            return
        }

        val r = color.r / 255f
        val g = color.g / 255f
        val b = color.b / 255f
        val a = color.a / 255f

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = r, trG = g, trB = b, trA = a,
            tlR = r, tlG = g, tlB = b, tlA = a,
            brR = r, brG = g, brB = b, brA = a,
            blR = r, blG = g, blB = b, blA = a,
            radiusTl = 0f, radiusTr = 0f, radiusBr = 0f, radiusBl = 0f,
            pipeline = pipeline
        )
    }

    fun roundedRect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Color4b,
        radius: Float,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            VulkanShapes.drawRoundedRect(gfx, x, y, width, height, color, radius)
            return
        }

        val r = color.r / 255f
        val g = color.g / 255f
        val b = color.b / 255f
        val a = color.a / 255f

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = r, trG = g, trB = b, trA = a,
            tlR = r, tlG = g, tlB = b, tlA = a,
            brR = r, brG = g, brB = b, brA = a,
            blR = r, blG = g, blB = b, blA = a,
            radiusTl = radius, radiusTr = radius, radiusBr = radius, radiusBl = radius,
            pipeline = pipeline
        )
    }

    fun roundedRectWithBorder(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Color4b,
        radius: Float,
        borderWidth: Float,
        borderColor: Color4b,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            VulkanShapes.drawRoundedRectWithBorder(gfx, x, y, width, height, color, radius, borderWidth, borderColor)
            return
        }

        val r = color.r / 255f
        val g = color.g / 255f
        val b = color.b / 255f
        val a = color.a / 255f

        val bcR = borderColor.r / 255f
        val bcG = borderColor.g / 255f
        val bcB = borderColor.b / 255f
        val bcA = borderColor.a / 255f

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = r, trG = g, trB = b, trA = a,
            tlR = r, tlG = g, tlB = b, tlA = a,
            brR = r, brG = g, brB = b, brA = a,
            blR = r, blG = g, blB = b, blA = a,
            radiusTl = radius, radiusTr = radius, radiusBr = radius, radiusBl = radius,
            borderWidth = borderWidth,
            bcR = bcR, bcG = bcG, bcB = bcB, bcA = bcA,
            pipeline = pipeline
        )
    }

    fun customRoundedRect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Color4b,
        topLeft: Float,
        topRight: Float,
        bottomRight: Float,
        bottomLeft: Float,
        borderWidth: Float = 0f,
        borderColor: Color4b = Color4b.TRANSPARENT,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            VulkanShapes.drawCustom(
                gfx, x, y, width, height,
                topLeft, topRight, bottomRight, bottomLeft,
                color.argb, color.argb, color.argb, color.argb,
                borderWidth, borderColor.argb
            )
            return
        }

        val r = color.r / 255f
        val g = color.g / 255f
        val b = color.b / 255f
        val a = color.a / 255f

        val bcR = borderColor.r / 255f
        val bcG = borderColor.g / 255f
        val bcB = borderColor.b / 255f
        val bcA = borderColor.a / 255f

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = r, trG = g, trB = b, trA = a,
            tlR = r, tlG = g, tlB = b, tlA = a,
            brR = r, brG = g, brB = b, brA = a,
            blR = r, blG = g, blB = b, blA = a,
            radiusTl = topLeft, radiusTr = topRight, radiusBr = bottomRight, radiusBl = bottomLeft,
            borderWidth = borderWidth,
            bcR = bcR, bcG = bcG, bcB = bcB, bcA = bcA,
            pipeline = pipeline
        )
    }

    fun gradientRect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        topLeft: Color4b,
        topRight: Color4b,
        bottomRight: Color4b,
        bottomLeft: Color4b,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            VulkanShapes.drawGradientRect(gfx, x, y, width, height, topLeft, topRight, bottomRight, bottomLeft)
            return
        }

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = topRight.r / 255f, trG = topRight.g / 255f, trB = topRight.b / 255f, trA = topRight.a / 255f,
            tlR = topLeft.r / 255f, tlG = topLeft.g / 255f, tlB = topLeft.b / 255f, tlA = topLeft.a / 255f,
            brR = bottomRight.r / 255f, brG = bottomRight.g / 255f, brB = bottomRight.b / 255f, brA = bottomRight.a / 255f,
            blR = bottomLeft.r / 255f, blG = bottomLeft.g / 255f, blB = bottomLeft.b / 255f, blA = bottomLeft.a / 255f,
            radiusTl = 0f, radiusTr = 0f, radiusBr = 0f, radiusBl = 0f,
            pipeline = pipeline
        )
    }

    fun roundedGradientRect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        topLeft: Color4b,
        topRight: Color4b,
        bottomRight: Color4b,
        bottomLeft: Color4b,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            VulkanShapes.drawCustom(
                gfx, x, y, width, height,
                radius, radius, radius, radius,
                topLeft.argb, topRight.argb, bottomRight.argb, bottomLeft.argb,
                0f, 0
            )
            return
        }

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = topRight.r / 255f, trG = topRight.g / 255f, trB = topRight.b / 255f, trA = topRight.a / 255f,
            tlR = topLeft.r / 255f, tlG = topLeft.g / 255f, tlB = topLeft.b / 255f, tlA = topLeft.a / 255f,
            brR = bottomRight.r / 255f, brG = bottomRight.g / 255f, brB = bottomRight.b / 255f, brA = bottomRight.a / 255f,
            blR = bottomLeft.r / 255f, blG = bottomLeft.g / 255f, blB = bottomLeft.b / 255f, blA = bottomLeft.a / 255f,
            radiusTl = radius, radiusTr = radius, radiusBr = radius, radiusBl = radius,
            pipeline = pipeline
        )
    }

    fun texturedRect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        textureId: Int,
        tint: Color4b = Color4b.WHITE,
        mix: Float = 0f,
        alpha: Float = 1f,
        uv: RectUv = RectUv.DEFAULT,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            return
        }

        val r = tint.r / 255f
        val g = tint.g / 255f
        val b = tint.b / 255f
        val a = tint.a / 255f

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = r, trG = g, trB = b, trA = a,
            tlR = r, tlG = g, tlB = b, tlA = a,
            brR = r, brG = g, brB = b, brA = a,
            blR = r, blG = g, blB = b, blA = a,
            radiusTl = 0f, radiusTr = 0f, radiusBr = 0f, radiusBl = 0f,
            mix = mix,
            alpha = alpha,
            typeId = 1f,
            textureId = textureId,
            u0 = uv.u0, v0 = uv.v0, u1 = uv.u1, v1 = uv.v1,
            pipeline = pipeline
        )
    }

    fun texturedRect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        textureId: Int,
        tlColor: Color4b,
        trColor: Color4b,
        brColor: Color4b,
        blColor: Color4b,
        mix: Float = 0f,
        alpha: Float = 1f,
        uv: RectUv = RectUv.DEFAULT,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            return
        }

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = trColor.r / 255f, trG = trColor.g / 255f, trB = trColor.b / 255f, trA = trColor.a / 255f,
            tlR = tlColor.r / 255f, tlG = tlColor.g / 255f, tlB = tlColor.b / 255f, tlA = tlColor.a / 255f,
            brR = brColor.r / 255f, brG = brColor.g / 255f, brB = brColor.b / 255f, brA = brColor.a / 255f,
            blR = blColor.r / 255f, blG = blColor.g / 255f, blB = blColor.b / 255f, blA = blColor.a / 255f,
            radiusTl = 0f, radiusTr = 0f, radiusBr = 0f, radiusBl = 0f,
            mix = mix,
            alpha = alpha,
            typeId = 1f,
            textureId = textureId,
            u0 = uv.u0, v0 = uv.v0, u1 = uv.u1, v1 = uv.v1,
            pipeline = pipeline
        )
    }

    fun texturedRect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        texture: GLTexture,
        tint: Color4b = Color4b.WHITE,
        mix: Float = 0f,
        alpha: Float = 1f,
        uv: RectUv = RectUv.DEFAULT,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        texturedRect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            textureId = texture.texId,
            tint = tint,
            mix = mix,
            alpha = alpha,
            uv = uv,
            pipeline = pipeline
        )
    }

    fun texturedRect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        texture: GLTexture,
        tlColor: Color4b,
        trColor: Color4b,
        brColor: Color4b,
        blColor: Color4b,
        mix: Float = 0f,
        alpha: Float = 1f,
        uv: RectUv = RectUv.DEFAULT,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        texturedRect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            textureId = texture.texId,
            tlColor = tlColor,
            trColor = trColor,
            brColor = brColor,
            blColor = blColor,
            mix = mix,
            alpha = alpha,
            uv = uv,
            pipeline = pipeline
        )
    }

    fun getGlTextureId(identifier: Identifier): Int {
        val mc = runCatching { Minecraft.getInstance() }.getOrNull() ?: return -1
        val texManager = runCatching { mc.textureManager }.getOrNull() ?: return -1
        val texture = runCatching { texManager.getTexture(identifier) }.getOrNull() ?: return -1

        // 1. Check texture.texture (GpuTexture)
        val gpuTex = runCatching { texture.texture }.getOrNull()
            ?: runCatching {
                val m = texture.javaClass.methods.firstOrNull { it.name == "getTexture" && it.parameterCount == 0 }
                m?.isAccessible = true
                m?.invoke(texture)
            }.getOrNull()

        if (gpuTex != null) {
            if (gpuTex is GlTexture) {
                val id = gpuTex.glId()
                if (id > 0) return id
            }
            val id = runCatching {
                val m = gpuTex.javaClass.methods.firstOrNull { it.name == "glId" && it.parameterCount == 0 }
                m?.isAccessible = true
                (m?.invoke(gpuTex) as? Number)?.toInt()
            }.getOrNull()
            if (id != null && id > 0) return id

            val fieldId = runCatching {
                val f = gpuTex.javaClass.declaredFields.firstOrNull { it.name == "id" && it.type == Int::class.javaPrimitiveType }
                f?.isAccessible = true
                (f?.get(gpuTex) as? Number)?.toInt()
            }.getOrNull()
            if (fieldId != null && fieldId > 0) return fieldId
        }

        // 2. Check texture.textureView (GpuTextureView)
        val view = runCatching { texture.textureView }.getOrNull()
            ?: runCatching {
                val m = texture.javaClass.methods.firstOrNull { it.name == "getTextureView" && it.parameterCount == 0 }
                m?.isAccessible = true
                m?.invoke(texture)
            }.getOrNull()

        if (view != null) {
            if (view is GlTextureView) {
                val id = view.glId()
                if (id > 0) return id
            }
            val id = runCatching {
                val m = view.javaClass.methods.firstOrNull { it.name == "glId" && it.parameterCount == 0 }
                m?.isAccessible = true
                (m?.invoke(view) as? Number)?.toInt()
            }.getOrNull()
            if (id != null && id > 0) return id
        }

        // 3. Fallback check for getId / getGlId
        val fallbackId = runCatching {
            val m = texture.javaClass.methods.firstOrNull { (it.name == "getId" || it.name == "getGlId") && it.parameterCount == 0 }
            m?.isAccessible = true
            (m?.invoke(texture) as? Number)?.toInt()
        }.getOrNull()
        if (fallbackId != null && fallbackId > 0) return fallbackId

        return -1
    }

    fun drawPlayerFace(
        matrix: Matrix4f,
        skin: PlayerSkin,
        x: Float,
        y: Float,
        size: Float,
        radius: Float = 4f,
        alpha: Float = 1f
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            PlayerFaceExtractor.extractRenderState(gfx, skin, x.toInt(), y.toInt(), size.toInt())
            return
        }

        val skinPath = skin.body().texturePath()
        var texId = getGlTextureId(skinPath)
        if (texId <= 0) {
            texId = getGlTextureId(DefaultPlayerSkin.getDefaultTexture())
        }
        if (texId <= 0) {
            texId = getGlTextureId(Identifier.fromNamespaceAndPath("minecraft", "textures/entity/player/wide/steve.png"))
        }
        if (texId <= 0) {
            texId = getGlTextureId(Identifier.fromNamespaceAndPath("minecraft", "textures/entity/player/slim/alex.png"))
        }

        if (texId > 0) {
            val a = alpha.coerceIn(0f, 1f)

            // 1. Base head (u: 8..16, v: 8..16 on 64x64 skin)
            RectRenderer.emitDirect(
                matrix = matrix,
                x = x,
                y = y,
                width = size,
                height = size,
                trR = 1f, trG = 1f, trB = 1f, trA = 1f,
                tlR = 1f, tlG = 1f, tlB = 1f, tlA = 1f,
                brR = 1f, brG = 1f, brB = 1f, brA = 1f,
                blR = 1f, blG = 1f, blB = 1f, blA = 1f,
                radiusTl = radius, radiusTr = radius, radiusBr = radius, radiusBl = radius,
                mix = 0f,
                alpha = a,
                typeId = 1f,
                textureId = texId,
                u0 = 8f / 64f, v0 = 8f / 64f, u1 = 16f / 64f, v1 = 16f / 64f
            )

            // 2. Hat / Hair outer layer (u: 40..48, v: 8..16 on 64x64 skin)
            RectRenderer.emitDirect(
                matrix = matrix,
                x = x,
                y = y,
                width = size,
                height = size,
                trR = 1f, trG = 1f, trB = 1f, trA = 1f,
                tlR = 1f, tlG = 1f, tlB = 1f, tlA = 1f,
                brR = 1f, brG = 1f, brB = 1f, brA = 1f,
                blR = 1f, blG = 1f, blB = 1f, blA = 1f,
                radiusTl = radius, radiusTr = radius, radiusBr = radius, radiusBl = radius,
                mix = 0f,
                alpha = a,
                typeId = 1f,
                textureId = texId,
                u0 = 40f / 64f, v0 = 8f / 64f, u1 = 48f / 64f, v1 = 16f / 64f
            )
        } else {
            roundedRect(matrix, x, y, size, size, Color4b(40, 40, 45, (alpha * 200).toInt()), radius)
        }
    }

    fun drawPlayerFace(
        matrix: Matrix4f,
        player: AbstractClientPlayer?,
        x: Float,
        y: Float,
        size: Float,
        radius: Float = 4f,
        alpha: Float = 1f
    ) {
        val skin = player?.skin ?: DefaultPlayerSkin.getDefaultSkin()
        drawPlayerFace(matrix, skin, x, y, size, radius, alpha)
    }

    fun rect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        style: RectStyle,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            VulkanShapes.drawRect(gfx, x, y, width, height, style)
            return
        }

        RectRenderer.emit(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            style = style,
            pipeline = pipeline
        )
    }

    fun rect(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        colors: RectColors,
        corners: RectCorners = RectCorners.ZERO,
        border: RectBorder = RectBorder.NONE,
        mode: Float = 0f,
        textureId: Int = 0,
        mix: Float = 0f,
        alpha: Float = 1f,
        uv: RectUv = RectUv.DEFAULT,
        type: RectType = RectType.BASIC,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.GUI_RECT
    ) {
        val gfx = currentGraphics
        if (gfx != null) {
            VulkanShapes.drawCustom(
                gfx, x, y, width, height,
                corners.topLeft, corners.topRight, corners.bottomRight, corners.bottomLeft,
                colors.topLeft.argb, colors.topRight.argb, colors.bottomRight.argb, colors.bottomLeft.argb,
                border.width, border.color.argb
            )
            return
        }

        RectRenderer.emitDirect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            trR = colors.topRight.r / 255f, trG = colors.topRight.g / 255f, trB = colors.topRight.b / 255f, trA = colors.topRight.a / 255f,
            tlR = colors.topLeft.r / 255f, tlG = colors.topLeft.g / 255f, tlB = colors.topLeft.b / 255f, tlA = colors.topLeft.a / 255f,
            brR = colors.bottomRight.r / 255f, brG = colors.bottomRight.g / 255f, brB = colors.bottomRight.b / 255f, brA = colors.bottomRight.a / 255f,
            blR = colors.bottomLeft.r / 255f, blG = colors.bottomLeft.g / 255f, blB = colors.bottomLeft.b / 255f, blA = colors.bottomLeft.a / 255f,
            radiusTl = corners.topLeft, radiusTr = corners.topRight, radiusBr = corners.bottomRight, radiusBl = corners.bottomLeft,
            mix = mix,
            alpha = alpha,
            mode = mode,
            borderWidth = border.width,
            bcR = border.color.r / 255f, bcG = border.color.g / 255f, bcB = border.color.b / 255f, bcA = border.color.a / 255f,
            typeId = type.id,
            textureId = textureId,
            u0 = uv.u0, v0 = uv.v0, u1 = uv.u1, v1 = uv.v1,
            pipeline = pipeline
        )
    }

    fun line(
        matrix: Matrix4f,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        thickness: Float,
        color: Color4b,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.HUD_RECT
    ) {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = kotlin.math.hypot(dx, dy)
        if (len < 0.1f) return
        val angle = kotlin.math.atan2(dy, dx)
        val t = thickness.coerceAtLeast(0.5f)

        val gfx = currentGraphics
        if (gfx != null) {
            val pose = gfx.pose()
            pose.pushMatrix()
            pose.translate(x1, y1)
            pose.rotate(angle)
            VulkanShapes.drawRect(gfx, 0f, -t * 0.5f, len, t, color)
            pose.popMatrix()
            return
        }

        val lineMatrix = Matrix4f(matrix)
        lineMatrix.translate(x1, y1, 0f)
        lineMatrix.rotateZ(angle)
        rect(
            matrix = lineMatrix,
            x = 0f,
            y = -t * 0.5f,
            width = len,
            height = t,
            color = color,
            pipeline = pipeline
        )
    }

    fun cornerBox(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        thickness: Float,
        cornerLength: Float,
        color: Color4b,
        outline: Boolean = true,
        pipeline: ClientRenderPipeline = ClientRenderPipeline.HUD_RECT
    ) {
        if (!width.isFinite() || !height.isFinite() || !x.isFinite() || !y.isFinite() || width <= 0f || height <= 0f) return
        val maxCw = (width * 0.48f).coerceAtLeast(0f)
        val maxCh = (height * 0.48f).coerceAtLeast(0f)
        if (maxCw <= 0f || maxCh <= 0f) return

        val minCw = minOf(3f, maxCw)
        val minCh = minOf(3f, maxCh)
        val cw = (width * cornerLength).coerceIn(minCw, maxCw)
        val ch = (height * cornerLength).coerceIn(minCh, maxCh)
        val t = minOf(thickness.coerceAtLeast(1f), cw, ch)

        if (outline) {
            val outlineColor = Color4b(0, 0, 0, (color.a * 0.85f).toInt().coerceIn(0, 255))
            val ot = t + 2f

            // Top-Left
            rect(matrix, x - 1f, y - 1f, cw + 2f, ot, outlineColor, pipeline)
            rect(matrix, x - 1f, y - 1f, ot, ch + 2f, outlineColor, pipeline)

            // Top-Right
            rect(matrix, x + width - cw - 1f, y - 1f, cw + 2f, ot, outlineColor, pipeline)
            rect(matrix, x + width - t - 1f, y - 1f, ot, ch + 2f, outlineColor, pipeline)

            // Bottom-Left
            rect(matrix, x - 1f, y + height - t - 1f, cw + 2f, ot, outlineColor, pipeline)
            rect(matrix, x - 1f, y + height - ch - 1f, ot, ch + 2f, outlineColor, pipeline)

            // Bottom-Right
            rect(matrix, x + width - cw - 1f, y + height - t - 1f, cw + 2f, ot, outlineColor, pipeline)
            rect(matrix, x + width - t - 1f, y + height - ch - 1f, ot, ch + 2f, outlineColor, pipeline)
        }

        // Main colored segments
        // Top-Left
        rect(matrix, x, y, cw, t, color, pipeline)
        rect(matrix, x, y, t, ch, color, pipeline)

        // Top-Right
        rect(matrix, x + width - cw, y, cw, t, color, pipeline)
        rect(matrix, x + width - t, y, t, ch, color, pipeline)

        // Bottom-Left
        rect(matrix, x, y + height - t, cw, t, color, pipeline)
        rect(matrix, x, y + height - ch, t, ch, color, pipeline)

        // Bottom-Right
        rect(matrix, x + width - cw, y + height - t, cw, t, color, pipeline)
        rect(matrix, x + width - t, y + height - ch, t, ch, color, pipeline)
    }
}
