package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.mojang.blaze3d.platform.NativeImage
import com.sixeyes.client.extensions.CLIENT_ID
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.listener.listeners.RenderListener
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.LinearDynamicTexture
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.AntiBotModule
import com.sixeyes.module.modules.other.HealthResolverModule
import com.sixeyes.module.modules.render.PointerGeometry.ArrowStyle
import com.sixeyes.module.modules.render.PointerGeometry.SpriteLayer
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ambient.AmbientCreature
import net.minecraft.world.entity.animal.Animal
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.entity.player.Player
import org.joml.Matrix4f
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import sweetie.evaware.flora.api.Commando
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object PointersModule : Module(
    name = "Pointers",
    category = RENDER,
    description = "Draws smooth directional SDF arrows around the crosshair pointing toward nearby players & entities",
    subCategory = SubCategory.ESP
) {
    enum class ColorMode(val displayName: String) {
        THEME("Theme"),
        CUSTOM("Custom"),
        DISTANCE("Distance"),
        HEALTH("Health");

        override fun toString(): String = displayName
    }

    val targets by multiMode(
        name = "Targets",
        value = setOf("Players"),
        modes = listOf("Players", "Invisibles", "Mobs", "Animals", "Items"),
        description = "Entity types to point toward"
    )

    val style by enum(
        name = "Style",
        defaultValue = ArrowStyle.DELTA,
        nameMapper = { it.displayName },
        description = "Visual geometry style for directional arrows"
    )

    val radius by number(
        name = "Radius",
        value = 60.0,
        min = 24.0,
        max = 150.0,
        step = 1.0,
        precision = 0,
        description = "Orbit radius around the crosshair in pixels"
    )

    val size by number(
        name = "Arrow Size",
        value = 10.0,
        min = 5.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        description = "Directional arrow scale"
    )

    val maxDistance by number(
        name = "Max Distance",
        value = 96.0,
        min = 16.0,
        max = 256.0,
        step = 4.0,
        precision = 0,
        description = "Maximum tracking distance in blocks"
    )

    val onlyOffscreen by boolean(
        name = "Only Offscreen",
        value = false,
        description = "Hide pointers for targets currently inside the screen"
    )

    val fadeInView by boolean(
        name = "Fade In View",
        value = true,
        description = "Smoothly fade pointers that are near the center of your view"
    )

    val glow by boolean(
        name = "Glow",
        value = true,
        description = "Soft radial halo behind each pointer"
    )

    val pulseClose by boolean(
        name = "Proximity Pulse",
        value = true,
        description = "Gently pulse pointers when a player or enemy is within close range"
    )

    val showDistance by boolean(
        name = "Show Distance",
        value = true,
        description = "Show distance tag beside each pointer"
    )

    val showName by boolean(
        name = "Show Name",
        value = false,
        description = "Show target name inside the pointer badge"
    )

    val showHealth by boolean(
        name = "Show Health",
        value = false,
        description = "Show a compact health bar on living target badges"
    )

    val colorMode by enum(
        name = "Color Mode",
        defaultValue = ColorMode.THEME,
        nameMapper = { it.displayName },
        description = "How pointer colors are chosen"
    )

    val customColor by color(
        name = "Color",
        value = Color4b(130, 195, 255, 240),
        description = "Custom pointer color"
    )

    val friendColor by color(
        name = "Friend Color",
        value = Color4b(90, 235, 175, 245),
        description = "Color used for friends"
    )

    private class SpriteEntry(
        val identifier: Identifier,
        val texture: LinearDynamicTexture,
        var glId: Int = -1
    )

    private class TrackedTarget(
        var smoothYaw: Float,
        var presence: Float = 0f,
        var targetPresence: Float = 1f,
        var threatFactor: Float = 0f,
        var lastDist: Float = 0f,
        var lastName: String = "",
        var lastHpProgress: Float = -1f,
        var lastColor: Color4b = Color4b.WHITE,
        var seenThisFrame: Boolean = true
    )

    private val spriteCache = HashMap<String, SpriteEntry>(12)
    private val trackedTargets = HashMap<Int, TrackedTarget>(32)
    private var lastFrameNs = 0L

    override fun onDisable() {
        trackedTargets.clear()
        lastFrameNs = 0L
    }

    @Commando
    fun onOverlayRender(@Suppress("UNUSED_PARAMETER") event: OverlayRenderEvent) = safeRun {
        val player = mc.player ?: return@safeRun
        val level = mc.level ?: return@safeRun
        if (!inGame) return@safeRun

        val nowNs = System.nanoTime()
        val dt = if (lastFrameNs == 0L) {
            1f / 60f
        } else {
            ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.0005f, 0.05f)
        }
        lastFrameNs = nowNs

        val camera = mc.gameRenderer.mainCamera()
        val camPos = camera.position()
        val camYaw = camera.yRot()

        val guiW = mc.window.guiScaledWidth.toFloat()
        val guiH = mc.window.guiScaledHeight.toFloat()
        val cx = guiW * 0.5f
        val cy = guiH * 0.5f

        val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
        val maxDist = maxDistance.toFloat()
        val baseRadius = radius.toFloat().coerceAtMost(min(cx, cy) - 18f).coerceAtLeast(20f)
        val baseArrowSize = size.toFloat()

        for (state in trackedTargets.values) {
            state.seenThisFrame = false
        }

        for (entity in level.entitiesForRendering()) {
            if (!shouldTrack(entity, player)) continue

            val interpX = Mth.lerp(partialTick.toDouble(), entity.xo, entity.x)
            val interpY = Mth.lerp(partialTick.toDouble(), entity.yo, entity.y) + entity.bbHeight * 0.5
            val interpZ = Mth.lerp(partialTick.toDouble(), entity.zo, entity.z)

            val dx = (interpX - camPos.x).toFloat()
            val dy = (interpY - camPos.y).toFloat()
            val dz = (interpZ - camPos.z).toFloat()
            val dist = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
            if (dist > maxDist || dist < 0.75f) continue

            var viewFactor = 1f
            if (onlyOffscreen || fadeInView) {
                val screenPos = ProjectionUtil.worldToScreen(interpX, interpY, interpZ)
                if (screenPos != null && screenPos.z in 0f..1f) {
                    val pad = 16f
                    val inBounds = screenPos.x in -pad..(guiW + pad) && screenPos.y in -pad..(guiH + pad)
                    if (inBounds) {
                        if (onlyOffscreen) continue
                        if (fadeInView) {
                            val normDx = (screenPos.x - cx) / max(1f, cx)
                            val normDy = (screenPos.y - cy) / max(1f, cy)
                            val radial = kotlin.math.sqrt(normDx * normDx + normDy * normDy)
                            viewFactor = Mth.clamp((radial - 0.12f) / 0.78f, 0.16f, 1f)
                        }
                    }
                }
            }

            val targetYaw = Math.toDegrees(atan2(-dx.toDouble(), dz.toDouble())).toFloat()
            val relYaw = Mth.wrapDegrees(targetYaw - camYaw)
            val baseColor = resolveColor(entity, dist)
            val isThreatEntity = (entity is Player && !FriendManager.isFriend(entity)) || entity is Enemy
            val targetThreat = if (pulseClose && isThreatEntity && dist <= CLOSE_THREAT_DISTANCE) {
                (1f - dist / CLOSE_THREAT_DISTANCE).coerceIn(0f, 1f)
            } else {
                0f
            }

            val hpProgress = if (entity is LivingEntity) {
                HealthResolverModule.getHealthProgress(entity).coerceIn(0f, 1f)
            } else {
                -1f
            }

            val existing = trackedTargets[entity.id]
            if (existing == null) {
                trackedTargets[entity.id] = TrackedTarget(
                    smoothYaw = relYaw,
                    presence = 0.02f,
                    targetPresence = viewFactor,
                    threatFactor = targetThreat,
                    lastDist = dist,
                    lastName = formatTargetName(entity),
                    lastHpProgress = hpProgress,
                    lastColor = baseColor,
                    seenThisFrame = true
                )
            } else {
                existing.smoothYaw = PointerGeometry.stepAngleDeg(existing.smoothYaw, relYaw, dt, speed = 22f)
                existing.targetPresence = viewFactor
                existing.threatFactor = PointerGeometry.damp(existing.threatFactor, targetThreat, dt, speed = 10f)
                existing.lastDist = dist
                existing.lastName = formatTargetName(entity)
                existing.lastHpProgress = hpProgress
                existing.lastColor = baseColor
                existing.seenThisFrame = true
            }
        }

        val pulseTime = (nowNs / 1_000_000_000.0) * 6.5
        val toRemove = ArrayList<Int>(8)

        for ((id, state) in trackedTargets) {
            val targetAlpha = if (state.seenThisFrame) state.targetPresence else 0f
            val fadeSpeed = if (state.seenThisFrame) 14f else 11f
            state.presence = PointerGeometry.damp(state.presence, targetAlpha, dt, fadeSpeed)

            if (!state.seenThisFrame && state.presence <= 0.015f) {
                toRemove.add(id)
                continue
            }
            if (state.presence <= 0.02f) continue

            val pulseWave = (sin(pulseTime).toFloat() * 0.5f + 0.5f) * state.threatFactor
            val scaleAnim = (0.74f + 0.26f * state.presence.coerceIn(0f, 1f)) * (1f + 0.10f * pulseWave)
            val effectiveArrowSize = baseArrowSize * scaleAnim
            val effectiveRadius = baseRadius + pulseWave * 2.5f

            val rad = state.smoothYaw * (PI.toFloat() / 180f)
            val (dirX, dirY) = PointerGeometry.directionForYawDeg(state.smoothYaw)
            val px = cx + dirX * effectiveRadius
            val py = cy + dirY * effectiveRadius

            val alphaMul = state.presence.coerceIn(0f, 1f)
            val drawColor = applyAlpha(state.lastColor, alphaMul)

            drawStyledArrow(
                px = px,
                py = py,
                rad = rad,
                arrowSize = effectiveArrowSize,
                color = drawColor,
                alphaMul = alphaMul,
                pulseWave = pulseWave
            )

            val wantHealth = showHealth && state.lastHpProgress >= 0f
            if (showDistance || showName || wantHealth) {
                drawTargetBadge(
                    cx = cx,
                    cy = cy,
                    px = px,
                    py = py,
                    dirX = dirX,
                    dirY = dirY,
                    effectiveRadius = effectiveRadius,
                    arrowSize = effectiveArrowSize,
                    dist = state.lastDist,
                    name = state.lastName,
                    hpProgress = if (wantHealth) state.lastHpProgress else -1f,
                    accentColor = drawColor,
                    alphaMul = alphaMul,
                    guiW = guiW,
                    guiH = guiH
                )
            }
        }

        for (id in toRemove) {
            trackedTargets.remove(id)
        }
    }

    private fun shouldTrack(entity: Entity, localPlayer: Player): Boolean {
        if (entity === localPlayer || !entity.isAlive) return false
        if (entity is LivingEntity && AntiBotModule.isBot(entity)) return false
        if (entity.isInvisible && !targets.contains("Invisibles")) return false

        return when (entity) {
            is Player -> targets.contains("Players")
            is ItemEntity -> targets.contains("Items")
            is Enemy -> targets.contains("Mobs")
            is Animal, is AmbientCreature -> targets.contains("Animals")
            is Mob -> targets.contains("Mobs")
            else -> false
        }
    }

    private fun formatTargetName(entity: Entity): String {
        val raw = entity.name.string.trim()
        return if (raw.length <= 12) raw else raw.take(11) + "…"
    }

    private fun resolveColor(entity: Entity, dist: Float): Color4b {
        if (entity is Player && FriendManager.isFriend(entity)) {
            return friendColor
        }
        if (entity is ItemEntity) {
            return Color4b(120, 210, 255, 230)
        }
        return when (colorMode) {
            ColorMode.THEME -> M3Theme.current.primary.with(a = 240)
            ColorMode.CUSTOM -> customColor
            ColorMode.DISTANCE -> {
                val t = (dist / maxDistance.toFloat()).coerceIn(0f, 1f).toDouble()
                Color4b(255, 92, 92, 240).interpolateTo(Color4b(92, 230, 150, 235), t)
            }

            ColorMode.HEALTH -> {
                if (entity is LivingEntity) {
                    val hp = HealthResolverModule.getHealthProgress(entity).coerceIn(0f, 1f).toDouble()
                    Color4b(255, 82, 82, 240).interpolateTo(Color4b(96, 235, 140, 240), hp)
                } else {
                    M3Theme.current.primary.with(a = 240)
                }
            }
        }
    }

    private fun applyAlpha(color: Color4b, mul: Float): Color4b {
        val alpha = (color.a * mul.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return color.with(a = alpha)
    }

    private fun drawStyledArrow(
        px: Float,
        py: Float,
        rad: Float,
        arrowSize: Float,
        color: Color4b,
        alphaMul: Float,
        pulseWave: Float
    ) {
        val activeStyle = style
        // Sprite SDF occupies ~[-0.75..0.75] of the texture quad, leaving room for crisp outlines without edge clipping.
        val spriteExtent = arrowSize * 2.15f

        if (glow) {
            val glowAlpha = ((0.26f + 0.18f * pulseWave) * color.a * alphaMul).roundToInt().coerceIn(0, 255)
            if (glowAlpha > 2) {
                val glowEntry = getOrCreateSprite(null, SpriteLayer.GLOW)
                drawSprite(
                    entry = glowEntry,
                    px = px,
                    py = py,
                    drawSize = spriteExtent * 1.48f,
                    rad = rad,
                    tint = color.with(a = glowAlpha)
                )
            }
        }

        val outlineAlpha = (205f * alphaMul).roundToInt().coerceIn(0, 255)
        if (outlineAlpha > 2) {
            val outlineEntry = getOrCreateSprite(activeStyle, SpriteLayer.OUTLINE)
            drawSprite(
                entry = outlineEntry,
                px = px,
                py = py,
                drawSize = spriteExtent,
                rad = rad,
                tint = Color4b(8, 10, 16, outlineAlpha)
            )
        }

        val fillEntry = getOrCreateSprite(activeStyle, SpriteLayer.FILL)
        drawSprite(
            entry = fillEntry,
            px = px,
            py = py,
            drawSize = spriteExtent,
            rad = rad,
            tint = color
        )
    }

    private fun drawTargetBadge(
        cx: Float,
        cy: Float,
        px: Float,
        py: Float,
        dirX: Float,
        dirY: Float,
        effectiveRadius: Float,
        arrowSize: Float,
        dist: Float,
        name: String,
        hpProgress: Float,
        accentColor: Color4b,
        alphaMul: Float,
        guiW: Float,
        guiH: Float
    ) {
        val badgeAlpha = alphaMul.coerceIn(0f, 1f)
        if (badgeAlpha <= 0.04f) return

        val font = Fonts.google_sans_medium
        val fontSize = 7.5f
        val distText = "${dist.roundToInt()}m"

        val label = when {
            showName && showDistance -> "$name $distText"
            showName -> name
            showDistance -> distText
            else -> ""
        }

        val hasText = label.isNotEmpty()
        val hasHealthBar = hpProgress >= 0f

        val textW = if (hasText) font.getWidth(label, fontSize) else 0f
        val padX = 3.5f
        val padY = if (hasText) 1.75f else 1.5f
        val barHeight = if (hasHealthBar) 2.2f else 0f
        val barGap = if (hasText && hasHealthBar) 1.5f else 0f

        val badgeW = max(if (hasHealthBar) 22f else 14f, textW + padX * 2f)
        val badgeH = (if (hasText) fontSize + padY * 2f else padY * 2f) + barGap + barHeight

        val placement = PointerGeometry.computeBadgePlacement(
            centerX = cx,
            centerY = cy,
            arrowX = px,
            arrowY = py,
            dirX = dirX,
            dirY = dirY,
            effectiveRadius = effectiveRadius,
            arrowVisualHalf = arrowSize * 0.85f,
            badgeWidth = badgeW,
            badgeHeight = badgeH,
            screenWidth = guiW,
            screenHeight = guiH
        )

        val bx = placement.x
        val by = placement.y

        val bgAlpha = (165f * badgeAlpha).roundToInt().coerceIn(0, 255)
        val borderAlpha = (110f * badgeAlpha).roundToInt().coerceIn(0, 255)
        RenderUtils.roundedRectWithBorder(
            matrix = MatrixControl.matrix4fStack,
            x = bx,
            y = by,
            width = badgeW,
            height = badgeH,
            radius = 3.2f,
            color = Color4b(10, 12, 18, bgAlpha),
            borderWidth = 0.75f,
            borderColor = accentColor.with(a = borderAlpha),
            pipeline = ClientRenderPipeline.HUD_RECT
        )

        if (hasText) {
            val textAlpha = (238f * badgeAlpha).roundToInt().coerceIn(0, 255)
            val textColor = Color4b(244, 247, 255, textAlpha)
            val tx = bx + (badgeW - textW) * 0.5f
            val ty = by + padY
            font.drawString(
                matrix = MatrixControl.matrix4fStack,
                text = label,
                x = tx,
                y = ty,
                size = fontSize,
                color = textColor,
                shadow = true,
                pipeline = ClientRenderPipeline.HUD_TEXT
            )
        }

        if (hasHealthBar) {
            val innerW = (badgeW - padX * 2f).coerceAtLeast(4f)
            val barX = bx + padX
            val barY = by + badgeH - padY - barHeight
            val fillW = (innerW * hpProgress).coerceAtLeast(1.5f)
            val hpColor = Color4b(255, 82, 82, 235)
                .interpolateTo(Color4b(94, 232, 142, 235), hpProgress.toDouble())
                .with(a = (230f * badgeAlpha).roundToInt().coerceIn(0, 255))

            RenderUtils.roundedRect(
                matrix = MatrixControl.matrix4fStack,
                x = barX,
                y = barY,
                width = innerW,
                height = barHeight,
                radius = 1.0f,
                color = Color4b(255, 255, 255, (38f * badgeAlpha).roundToInt().coerceIn(0, 255)),
                pipeline = ClientRenderPipeline.HUD_RECT
            )
            RenderUtils.roundedRect(
                matrix = MatrixControl.matrix4fStack,
                x = barX,
                y = barY,
                width = fillW,
                height = barHeight,
                radius = 1.0f,
                color = hpColor,
                pipeline = ClientRenderPipeline.HUD_RECT
            )
        }
    }

    private fun getOrCreateSprite(style: ArrowStyle?, layer: SpriteLayer): SpriteEntry {
        val key = if (layer == SpriteLayer.GLOW) {
            "glow"
        } else {
            "${style?.name?.lowercase()}_${layer.name.lowercase()}"
        }
        spriteCache[key]?.let { return it }

        val sizePx = PointerGeometry.DEFAULT_TEXTURE_SIZE
        val pixels = PointerGeometry.rasterizeAbgr(
            style = style ?: ArrowStyle.DELTA,
            layer = layer,
            sizePx = sizePx
        )
        val image = NativeImage(NativeImage.Format.RGBA, sizePx, sizePx, false)
        for (y in 0 until sizePx) {
            val rowOff = y * sizePx
            for (x in 0 until sizePx) {
                image.setPixelABGR(x, y, pixels[rowOff + x])
            }
        }

        val identifier = Identifier.fromNamespaceAndPath(CLIENT_ID, "hud/pointer_$key")
        val dyn = LinearDynamicTexture({ "pointer_$key" }, image)
        mc.textureManager.register(identifier, dyn)
        dyn.upload()

        val entry = SpriteEntry(identifier, dyn)
        spriteCache[key] = entry
        return entry
    }

    private fun resolveGlTextureId(entry: SpriteEntry): Int {
        if (entry.glId > 0) return entry.glId

        val glId = RenderUtils.getGlTextureId(entry.identifier)
        if (glId > 0 && RenderListener.isOpenGLActive()) {
            val prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D)
            try {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, glId)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE)
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE)
            } finally {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex)
            }
            entry.glId = glId
        }
        return glId
    }

    private fun drawSprite(
        entry: SpriteEntry,
        px: Float,
        py: Float,
        drawSize: Float,
        rad: Float,
        tint: Color4b
    ) {
        if (drawSize <= 0f || tint.a <= 0) return

        val gfx = RenderUtils.currentGraphics
        if (gfx != null) {
            val curScissor = gfx.scissorStack.peek()
            if (curScissor != null &&
                (curScissor.right() - curScissor.left() <= 0 || curScissor.bottom() - curScissor.top() <= 0)
            ) {
                return
            }

            val pose = gfx.pose()
            val invScale = VULKAN_SUBPIXEL_MULT
            val subScale = 1f / invScale
            val halfScaled = (drawSize * 0.5f * invScale).roundToInt()

            pose.pushMatrix()
            pose.translate(px, py)
            pose.rotate(rad)
            pose.scale(subScale, subScale)
            try {
                gfx.innerBlit(
                    RenderPipelines.GUI_TEXTURED,
                    entry.identifier,
                    -halfScaled, halfScaled, -halfScaled, halfScaled,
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

        val matrix = Matrix4f(MatrixControl.matrix4fStack)
        matrix.translate(px, py, 0f)
        matrix.rotateZ(rad)
        val half = drawSize * 0.5f

        RenderUtils.texturedRect(
            matrix = matrix,
            x = -half,
            y = -half,
            width = drawSize,
            height = drawSize,
            textureId = glId,
            tint = tint,
            pipeline = ClientRenderPipeline.HUD_RECT
        )
    }

    private const val CLOSE_THREAT_DISTANCE = 12f
    private const val VULKAN_SUBPIXEL_MULT = 64f
}
