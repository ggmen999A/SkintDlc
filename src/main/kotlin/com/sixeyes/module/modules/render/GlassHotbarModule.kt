package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.title.Spring
import com.sixeyes.client.ui.widget.ChangeFlash
import com.sixeyes.client.ui.widget.GlassHudAnim
import com.sixeyes.client.ui.widget.GlassHudStyles
import com.sixeyes.client.ui.widget.HudSurface
import com.sixeyes.client.ui.widget.IdleFadeTracker
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.Module
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.entity.HumanoidArm
import kotlin.math.abs

/**
 * Liquid glass hotbar with smooth sliding spring selection lens and frosted glass cards.
 *
 * The glass card is bottom-center anchored and may grow up to 1.25x; item icons,
 * the selection lens and slot overlays stay anchored to the vanilla hotbar grid so
 * item pickup animations and tooltip math remain untouched.
 */
object GlassHotbarModule : Module(
    name = "GlassHotbar",
    category = RENDER,
    description = "Liquid glass hotbar with a flowing spring selection lens",
    subCategory = SubCategory.CLIENT
) {
    private const val SLOT = 20f
    private const val CARD_W = 182f
    private const val CARD_H = 22f
    private const val MAX_GROW = 1.25f
    private const val IDLE_TIMEOUT_MS = 3000L
    private const val IDLE_FADE_MS = 900L
    private const val IDLE_MIN_ALPHA = 0.45f
    private const val PICKUP_FLASH_MS = 550L

    val stretch by boolean(
        name = "Stretch",
        value = true,
        description = "Stretch selection lens horizontally during rapid slot transitions"
    )

    val accentSelection by boolean(
        name = "Accent Selection",
        value = true,
        description = "Tint selection lens with active theme accent color"
    )

    val roundedRadius by number(
        name = "Radius",
        value = 8.0,
        min = 2.0,
        max = 14.0,
        step = 1.0,
        precision = 0,
        description = "Corner radius of hotbar cards",
        isVisible = { useOwnStyle }
    )

    val offhandSlot by boolean(
        name = "Offhand Slot",
        value = true,
        description = "Render matching glass card for active offhand item"
    )

    val lensAlpha by number(
        name = "Lens Alpha",
        value = 75.0,
        min = 15.0,
        max = 220.0,
        step = 5.0,
        precision = 0,
        description = "Opacity of selection lens fill"
    )

    val scale by number(
        name = "Scale",
        value = 1.0,
        min = 1.0,
        max = 1.25,
        step = 0.05,
        precision = 2,
        description = "Card scale (grows upward from the bottom edge, icons stay vanilla)",
        isVisible = { useOwnStyle }
    )

    val useOwnStyle by boolean(
        name = "Use Own Style",
        value = true,
        description = "Use this module's radius/scale instead of the shared Glass HUD style"
    )

    val blurStrength by number(
        name = "Blur Strength",
        value = 1.0,
        min = 0.0,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "How strongly the frosted blur layer shows through",
        isVisible = { useOwnStyle }
    )

    val keybindHints by boolean(
        name = "Keybind Hints",
        value = false,
        description = "Show slot number (1-9) in the corner of each hotbar slot"
    )

    val idleFade by boolean(
        name = "Idle Fade",
        value = false,
        description = "Fade the selection lens out when the hotbar is not being used"
    )

    val durabilityAlert by boolean(
        name = "Durability Alert",
        value = false,
        description = "Pulse a red rim on the selected slot when its item is nearly broken"
    )

    val pickupFlash by boolean(
        name = "Pickup Flash",
        value = false,
        description = "Flash a slot with the theme accent when its contents change"
    )

    private val selection = Spring(0.0, 0.26, 0.74)
    private val idleTracker = IdleFadeTracker()
    private val slotFlash = ChangeFlash(PICKUP_FLASH_MS)
    private val lastSlotHashes = IntArray(9)
    private var slotsSeen = false
    private var placed = false
    private var lastSlot = -1

    override fun onEnable() {
        resetRuntimeState()
    }

    override fun onDisable() {
        resetRuntimeState()
    }

    override fun reset() {
        resetRuntimeState()
    }

    private fun resetRuntimeState() {
        placed = false
        lastSlot = -1
        slotsSeen = false
        java.util.Arrays.fill(lastSlotHashes, 0)
        slotFlash.clear()
        idleTracker.reset()
    }

    fun renderBackground(guiGraphics: GuiGraphicsExtractor, deltaTracker: DeltaTracker) {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val matrix = MatrixControl.matrix4fStack

        val style = GlassHudStyles.resolve(
            useOwn = useOwnStyle,
            ownRadius = roundedRadius,
            ownScale = scale,
            ownBlurStrength = blurStrength
        )
        // The hotbar card may only grow upward (1.0 .. 1.25): icons and the
        // selection lens remain on the vanilla grid.
        val s = style.scale.coerceIn(1f, MAX_GROW)
        val radius = style.radius

        val center = guiGraphics.guiWidth() / 2f
        val screenH = guiGraphics.guiHeight().toFloat()
        val cardX = center - (CARD_W * 0.5f) * s
        val cardY = screenH - CARD_H * s
        val cardW = CARD_W * s
        val cardH = CARD_H * s
        val vanillaX = center - CARD_W * 0.5f
        val vanillaY = screenH - CARD_H

        RenderUtils.currentGraphics = guiGraphics
        try {
            // 1. Draw 9-slot background glass card, bottom-center anchored
            HudSurface.draw(matrix, cardX, cardY, cardW, cardH, radius, style.alpha, style.blurStrength)

            // 2. Offhand container (if offhand item is present and option enabled)
            val offhandStack = player.offhandItem
            if (offhandSlot && !offhandStack.isEmpty) {
                val isLeft = player.mainArm.opposite == HumanoidArm.LEFT
                val offX = if (isLeft) cardX - 29f * s else cardX + cardW + 7f * s
                HudSurface.draw(matrix, offX, cardY, CARD_H * s, cardH, radius, style.alpha, style.blurStrength)
            }

            // 3. Sliding selection lens with Spring physics (vanilla grid)
            val slot = player.inventory.selectedSlot
            if (slot != lastSlot) {
                lastSlot = slot
                idleTracker.note()
            }
            if (!placed) {
                selection.snap(slot.toDouble())
                placed = true
            }

            val idleFactor = if (idleFade) {
                idleTracker.alphaFactor(IDLE_TIMEOUT_MS, IDLE_FADE_MS, IDLE_MIN_ALPHA)
            } else {
                1f
            }

            val position = selection.setTarget(slot.toDouble()).getFloat()
            val speed = if (stretch) minOf(8.0f, abs(selection.velocity().toFloat()) * 0.9f) else 0.0f
            val lensW = SLOT + speed
            val lensH = SLOT - speed * 0.25f
            val lensX = vanillaX + 1.0f + position * SLOT + (SLOT - lensW) / 2.0f
            val lensY = vanillaY + 1.0f + (SLOT - lensH) / 2.0f

            val accent = if (accentSelection) M3Theme.currentPrimary else UIColors.primary()
            val alphaVal = (lensAlpha.toInt().coerceIn(10, 255) * idleFactor).toInt().coerceIn(0, 255)
            val lensFill = if (accentSelection) {
                accent.alpha(alphaVal)
            } else {
                Color4b(255, 255, 255, (alphaVal * 0.55f).toInt())
            }

            val lensBorder = if (accentSelection) {
                accent.interpolateTo(Color4b.WHITE, 0.45).alpha((210 * idleFactor).toInt().coerceIn(0, 255))
            } else {
                Color4b(255, 255, 255, (175 * idleFactor).toInt().coerceIn(0, 255))
            }

            val lensRadius = (radius - 2f).coerceAtLeast(4f)

            // Draw selection lens body and glowing border
            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = lensX,
                y = lensY,
                width = lensW,
                height = lensH,
                color = lensFill,
                radius = lensRadius,
                borderWidth = 1.0f,
                borderColor = lensBorder,
                pipeline = ClientRenderPipeline.GUI_RECT
            )

            // Subtle top glass specular highlight on lens
            val highlightAlpha = (alphaVal * 0.4f).toInt().coerceIn(0, 90)
            if (highlightAlpha > 0) {
                RenderUtils.roundedGradientRect(
                    matrix = matrix,
                    x = lensX,
                    y = lensY,
                    width = lensW,
                    height = lensH * 0.5f,
                    radius = lensRadius,
                    topLeft = Color4b(255, 255, 255, highlightAlpha),
                    topRight = Color4b(255, 255, 255, highlightAlpha),
                    bottomRight = Color4b(255, 255, 255, 0),
                    bottomLeft = Color4b(255, 255, 255, 0),
                    pipeline = ClientRenderPipeline.GUI_RECT
                )
            }

            // 4. Durability alert: pulsing red rim on the selected slot
            if (durabilityAlert) {
                val held = player.inventory.getItem(slot)
                if (held.isDamageableItem && held.isDamaged && held.damageValue >= held.maxDamage * 0.9) {
                    val pulse = GlassHudAnim.pulse(System.nanoTime() / 1_000_000, 900L)
                    val rimAlpha = (70 + 130 * pulse).toInt().coerceIn(0, 255)
                    RenderUtils.roundedRectWithBorder(
                        matrix = matrix,
                        x = vanillaX + 1.0f + slot * SLOT,
                        y = vanillaY + 1.0f,
                        width = SLOT,
                        height = SLOT,
                        color = Color4b(255, 70, 70, 0),
                        radius = lensRadius,
                        borderWidth = 1.4f,
                        borderColor = Color4b(255, 70, 70, rimAlpha),
                        pipeline = ClientRenderPipeline.GUI_RECT
                    )
                }
            }

            // 5. Pickup flash: accent rim on slots whose contents changed
            if (pickupFlash) {
                detectSlotChanges(player)
                for (i in 0 until 9) {
                    val flashF = slotFlash.factor(i.toString())
                    if (flashF <= 0.001f) continue
                    val flashColor = accent.interpolateTo(Color4b.WHITE, 0.2)
                        .alpha((200 * flashF).toInt().coerceIn(0, 255))
                    RenderUtils.roundedRectWithBorder(
                        matrix = matrix,
                        x = vanillaX + 1.0f + i * SLOT,
                        y = vanillaY + 1.0f,
                        width = SLOT,
                        height = SLOT,
                        color = Color4b(255, 255, 255, 0),
                        radius = lensRadius,
                        borderWidth = 1.2f,
                        borderColor = flashColor,
                        pipeline = ClientRenderPipeline.GUI_RECT
                    )
                }
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    /**
     * Overlay pass invoked after vanilla item icons are extracted, so slot
     * number hints render on top of the item sprites.
     */
    fun renderOverlays(guiGraphics: GuiGraphicsExtractor, deltaTracker: DeltaTracker) {
        if (!keybindHints) return
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return

        val matrix = MatrixControl.matrix4fStack
        val center = guiGraphics.guiWidth() / 2f
        val screenH = guiGraphics.guiHeight().toFloat()
        val vanillaX = center - CARD_W * 0.5f
        val vanillaY = screenH - CARD_H

        val font = Fonts.google_sans_medium
        val size = 6f
        val selected = player.inventory.selectedSlot

        RenderUtils.currentGraphics = guiGraphics
        try {
            for (i in 0 until 9) {
                val label = (i + 1).toString()
                val w = font.width(label, size)
                val x = vanillaX + 1.0f + i * SLOT + SLOT - w - 1.5f
                val y = vanillaY + 1.0f + SLOT - size - 1.5f
                val color = if (i == selected) Color4b(255, 255, 255, 235) else Color4b(255, 255, 255, 140)
                font.drawString(matrix, label, x, y, size, color, false)
            }
        } finally {
            RenderUtils.currentGraphics = null
        }
    }

    private fun detectSlotChanges(player: net.minecraft.client.player.LocalPlayer) {
        val inv = player.inventory
        for (i in 0 until 9) {
            val stack = inv.getItem(i)
            val hash = if (stack.isEmpty) 0 else stack.hashCode()
            if (slotsSeen && hash != lastSlotHashes[i]) {
                slotFlash.trigger(i.toString())
            }
            lastSlotHashes[i] = hash
        }
        slotsSeen = true
    }
}
