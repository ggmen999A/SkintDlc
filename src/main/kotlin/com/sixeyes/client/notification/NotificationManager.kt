package com.sixeyes.client.notification

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.AnimFloat
import com.sixeyes.client.gui.material.M3Palette
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.listener.listeners.InputListener
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import org.joml.Matrix4f
import org.joml.Matrix4fStack
import java.util.concurrent.CopyOnWriteArrayList

enum class NotificationType {
    INFO, SUCCESS, WARNING, ERROR
}

class Notification internal constructor(
    val title: String,
    val message: String,
    val type: NotificationType,
    val durationMs: Long
) {
    internal val createdAt = System.currentTimeMillis()
    internal var deadline = createdAt + durationMs
    internal var exitStartedAt = -1L

    /** Measured on first render: final card width and the truncated message. */
    internal var width = 0f
    internal var displayMessage = message

    internal val yAnim = AnimFloat(Float.NaN, Float.NaN, 16f)

    internal val isExpired: Boolean
        get() = System.currentTimeMillis() >= deadline

    internal val isExiting: Boolean
        get() = exitStartedAt != -1L

    internal fun forceExpire() {
        if (!isExiting) {
            deadline = System.currentTimeMillis() - 1L
            exitStartedAt = System.currentTimeMillis()
        }
    }

    internal fun remainingRatio(): Float {
        val left = (deadline - System.currentTimeMillis()).toFloat()
        return (left / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
    }
}

object NotificationManager {
    private const val CARD_HEIGHT = 40f
    private const val CARD_MIN_WIDTH = 145f
    private const val CARD_MAX_WIDTH = 270f
    private const val EDGE_PADDING = 12f
    private const val CARD_GAP = 7f
    private const val MAX_VISIBLE = 5

    private const val ENTER_MS = 300f
    private const val EXIT_MS = 220f

    // Refined luminous palette
    private val SUCCESS_ACCENT = Color4b(78, 245, 160, 255)
    private val WARNING_ACCENT = Color4b(255, 198, 55, 255)
    private val ERROR_ACCENT = Color4b(255, 80, 105, 255)
    private val INFO_ACCENT = Color4b(110, 185, 255, 255)

    private val notifications = CopyOnWriteArrayList<Notification>()
    private var lastFrameTime = -1L

    fun show(title: String, message: String, type: NotificationType = NotificationType.INFO, durationMs: Long = 2500L) {
        val window = runCatching { mc.window }.getOrNull() ?: return
        val n = Notification(title, message, type, durationMs)
        notifications.add(n)
        com.sixeyes.client.ui.widget.overlay.IslandWidget.triggerAlert(
            title = title,
            subtitle = message,
            icon = when (type) {
                NotificationType.SUCCESS -> com.sixeyes.client.ui.title.LucideIcons.CHECK
                NotificationType.ERROR -> com.sixeyes.client.ui.title.LucideIcons.X
                NotificationType.WARNING -> com.sixeyes.client.ui.title.LucideIcons.ZAP
                NotificationType.INFO -> com.sixeyes.client.ui.title.LucideIcons.SPARKLES
            },
            color = accentColor(type, M3Theme.current),
            durationMs = durationMs
        )

        // Over the limit: gracefully retire the oldest instead of popping it away.
        while (notifications.count { !it.isExiting } > MAX_VISIBLE) {
            notifications.firstOrNull { !it.isExiting }?.forceExpire() ?: break
        }
    }

    fun info(title: String, message: String) = show(title, message, NotificationType.INFO)
    fun success(title: String, message: String) = show(title, message, NotificationType.SUCCESS)
    fun warn(title: String, message: String) = show(title, message, NotificationType.WARNING)
    fun error(title: String, message: String) = show(title, message, NotificationType.ERROR)

    fun render(matrix: Matrix4f) {
        if (notifications.isEmpty()) return
        val window = runCatching { mc.window }.getOrNull() ?: return
        val screenW = window.guiScaledWidth.toFloat()
        val screenH = window.guiScaledHeight.toFloat()
        if (screenW <= 0f || screenH <= 0f) return

        val now = System.currentTimeMillis()
        val dt = if (lastFrameTime < 0L) 0.016f else ((now - lastFrameTime) / 1000f).coerceIn(0.001f, 0.1f)
        lastFrameTime = now

        val mouseX = InputListener.mouseX().toFloat()
        val mouseY = InputListener.mouseY().toFloat()
        val palette = M3Theme.current

        var targetY = screenH - EDGE_PADDING - CARD_HEIGHT

        val toRemove = ArrayList<Notification>()
        for (notif in notifications) {
            if (notif.width <= 0f) {
                measure(notif)
            }
            val w = notif.width

            if (notif.yAnim.value.isNaN()) {
                notif.yAnim.setImmediate(targetY)
            }

            val restX = screenW - EDGE_PADDING - w
            val currentY = notif.yAnim.get()

            // Hovering freezes the countdown and highlights the card.
            val hovered = !notif.isExiting &&
                mouseX >= restX && mouseX <= restX + w &&
                mouseY >= currentY && mouseY <= currentY + CARD_HEIGHT
            if (hovered && !notif.isExpired) {
                notif.deadline += (dt * 1000f).toLong()
            }

            if (notif.isExpired && !notif.isExiting) {
                notif.exitStartedAt = now
            }

            if (notif.isExiting) {
                val exitT = ((now - notif.exitStartedAt) / EXIT_MS).coerceIn(0f, 1f)
                if (exitT >= 1f) {
                    toRemove.add(notif)
                    continue
                }
            }

            // Stack reflow animation.
            val cardY = notif.yAnim.update(targetY, dt)
            targetY -= CARD_HEIGHT + CARD_GAP

            // Enter slides in with a smooth cushioned curve, exit accelerates out.
            val enterT = ((now - notif.createdAt) / ENTER_MS).coerceIn(0f, 1f)
            val travel = w + EDGE_PADDING + 35f
            var offX = travel * (1f - easeOutBack(enterT))
            var alpha = (enterT * 1.8f).coerceIn(0f, 1f)

            if (notif.isExiting) {
                val exitT = ((now - notif.exitStartedAt) / EXIT_MS).coerceIn(0f, 1f)
                val exitEased = exitT * exitT
                offX += travel * exitEased
                alpha *= (1f - exitEased)
            }
            if (alpha <= 0.01f) continue

            val cardX = restX + offX

            // Subtle scale-pop on entry for premium tactile feel
            val stack = matrix as? Matrix4fStack
            val shouldScale = stack != null && enterT < 1f && !notif.isExiting
            if (shouldScale && stack != null) {
                val scale = 0.94f + 0.06f * enterT
                val centerX = cardX + w * 0.5f
                val centerY = cardY + CARD_HEIGHT * 0.5f
                stack.pushMatrix()
                stack.translate(centerX, centerY, 0f)
                stack.scale(scale, scale, 1f)
                stack.translate(-centerX, -centerY, 0f)
            }

            drawCard(matrix, notif, cardX, cardY, w, alpha, hovered, palette)

            if (shouldScale && stack != null) {
                stack.popMatrix()
            }
        }
        if (toRemove.isNotEmpty()) {
            notifications.removeAll(toRemove)
        }
    }

    private fun measure(notif: Notification) {
        val titleFont = Fonts.google_sans_bold
        val msgFont = Fonts.google_sans_medium
        val titleW = titleFont.width(notif.title, 9.2f)

        val textPad = 40f + 14f
        val maxTextW = CARD_MAX_WIDTH - textPad

        var msg = notif.message
        if (msgFont.width(msg, 8.0f) > maxTextW) {
            while (msg.isNotEmpty() && msgFont.width("$msg...", 8.0f) > maxTextW) {
                msg = msg.dropLast(1)
            }
            msg = "$msg..."
        }
        notif.displayMessage = msg

        val contentW = maxOf(titleW, msgFont.width(msg, 8.0f))
        notif.width = (textPad + contentW).coerceIn(CARD_MIN_WIDTH, CARD_MAX_WIDTH)
    }

    private fun drawCard(
        matrix: Matrix4f,
        notif: Notification,
        x: Float,
        y: Float,
        w: Float,
        alpha: Float,
        hovered: Boolean,
        palette: M3Palette
    ) {
        val accent = accentColor(notif.type, palette)
        val h = CARD_HEIGHT

        // 1. Soft ambient aura/glow behind card
        RenderUtils.roundedRect(
            matrix = matrix,
            x = x - 1.5f,
            y = y - 1.5f,
            width = w + 3f,
            height = h + 3f,
            color = accent.with(a = (15 * alpha).toInt()),
            radius = 9f,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // 2. Deep frosted glass background gradient
        val topGlass = Color4b(24, 22, 30, (238 * alpha).toInt())
        val botGlass = Color4b(15, 14, 20, (248 * alpha).toInt())
        RenderUtils.roundedGradientRect(
            matrix = matrix,
            x = x,
            y = y,
            width = w,
            height = h,
            radius = 8f,
            topLeft = topGlass,
            topRight = topGlass,
            bottomRight = botGlass,
            bottomLeft = botGlass,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // 3. Left-side radiant illumination
        RenderUtils.roundedGradientRect(
            matrix = matrix,
            x = x,
            y = y,
            width = 46f,
            height = h,
            radius = 8f,
            topLeft = accent.with(a = (28 * alpha).toInt()),
            topRight = Color4b.TRANSPARENT,
            bottomRight = Color4b.TRANSPARENT,
            bottomLeft = accent.with(a = (14 * alpha).toInt()),
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // 4. Hairline glass specular border
        val borderColor = if (hovered) {
            accent.with(a = (140 * alpha).toInt())
        } else {
            Color4b(255, 255, 255, (22 * alpha).toInt())
        }
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = x,
            y = y,
            width = w,
            height = h,
            color = Color4b.TRANSPARENT,
            radius = 8f,
            borderWidth = 1f,
            borderColor = borderColor,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        // 5. Stylized Icon Badge
        val badgeSize = 20f
        val badgeX = x + 10f
        val badgeY = y + (h - badgeSize) * 0.5f - 1f

        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = badgeX,
            y = badgeY,
            width = badgeSize,
            height = badgeSize,
            color = accent.with(a = (30 * alpha).toInt()),
            radius = 6f,
            borderWidth = 1f,
            borderColor = accent.with(a = (75 * alpha).toInt()),
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        drawIcon(
            matrix = matrix,
            type = notif.type,
            cx = badgeX + badgeSize * 0.5f,
            cy = badgeY + badgeSize * 0.5f,
            color = accent.fade(alpha)
        )

        // 6. Typography
        val textX = x + 38f

        // Title
        Fonts.google_sans_bold.drawString(
            matrix = matrix,
            text = notif.title,
            x = textX,
            y = y + 7f,
            size = 9.2f,
            color = Color4b(250, 250, 255, (255 * alpha).toInt()),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        // Message
        Fonts.google_sans_medium.drawString(
            matrix = matrix,
            text = notif.displayMessage,
            x = textX,
            y = y + 19.5f,
            size = 8.0f,
            color = Color4b(185, 185, 200, (215 * alpha).toInt()),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        // 7. Dynamic Countdown Progress Bar
        val trackX = x + 10f
        val trackW = w - 20f
        val trackY = y + h - 4.5f
        val trackH = 1.8f

        // Track background
        RenderUtils.roundedRect(
            matrix = matrix,
            x = trackX,
            y = trackY,
            width = trackW,
            height = trackH,
            color = Color4b(255, 255, 255, (14 * alpha).toInt()),
            radius = 1f,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        val ratio = notif.remainingRatio()
        if (ratio > 0.005f) {
            val fillW = (trackW * ratio).coerceAtLeast(2f)
            RenderUtils.roundedGradientRect(
                matrix = matrix,
                x = trackX,
                y = trackY,
                width = fillW,
                height = trackH,
                radius = 1f,
                topLeft = accent.with(a = (230 * alpha).toInt()),
                topRight = accent.with(a = (180 * alpha).toInt()),
                bottomRight = accent.with(a = (140 * alpha).toInt()),
                bottomLeft = accent.with(a = (190 * alpha).toInt()),
                pipeline = ClientRenderPipeline.POPUP_RECT
            )
        }
    }

    private fun accentColor(type: NotificationType, palette: M3Palette): Color4b = when (type) {
        NotificationType.INFO -> INFO_ACCENT
        NotificationType.SUCCESS -> SUCCESS_ACCENT
        NotificationType.WARNING -> WARNING_ACCENT
        NotificationType.ERROR -> ERROR_ACCENT
    }

    private fun drawIcon(
        matrix: Matrix4f,
        type: NotificationType,
        cx: Float,
        cy: Float,
        color: Color4b
    ) {
        val t = 1.4f
        val pipeline = ClientRenderPipeline.POPUP_RECT

        when (type) {
            NotificationType.SUCCESS -> {
                // Sleek checkmark
                RenderUtils.line(matrix, cx - 4.2f, cy + 0.2f, cx - 1.0f, cy + 3.6f, t, color, pipeline)
                RenderUtils.line(matrix, cx - 1.0f, cy + 3.6f, cx + 4.8f, cy - 3.2f, t, color, pipeline)
            }
            NotificationType.ERROR -> {
                // Diagonal cross
                val d = 3.6f
                RenderUtils.line(matrix, cx - d, cy - d, cx + d, cy + d, t, color, pipeline)
                RenderUtils.line(matrix, cx - d, cy + d, cx + d, cy - d, t, color, pipeline)
            }
            NotificationType.WARNING -> {
                // Clean exclamation mark
                RenderUtils.roundedRect(matrix, cx - 0.8f, cy - 4.5f, 1.6f, 5.2f, color, 0.8f, pipeline)
                RenderUtils.roundedRect(matrix, cx - 0.8f, cy + 2.4f, 1.6f, 1.6f, color, 0.8f, pipeline)
            }
            NotificationType.INFO -> {
                // Clean info 'i'
                RenderUtils.roundedRect(matrix, cx - 0.8f, cy - 4.2f, 1.6f, 1.6f, color, 0.8f, pipeline)
                RenderUtils.roundedRect(matrix, cx - 0.8f, cy - 1.2f, 1.6f, 5.2f, color, 0.8f, pipeline)
            }
        }
    }

    private fun easeOutBack(t: Float): Float {
        val c1 = 1.1f
        val c3 = c1 + 1f
        val x = t - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }

    private fun Color4b.fade(alpha: Float): Color4b =
        with(a = (a * alpha).toInt().coerceIn(0, 255))
}
