package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.isHudEditing
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.HudSurface
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.ui.widget.Widget
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import org.joml.Matrix4f

class ArmorWidget : Widget(260f, 380f) {
    override val name: String = "Armor"

    private val ARMOR_SLOTS = arrayOf(
        EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,
        EquipmentSlot.LEGS,
        EquipmentSlot.FEET
    )

    private val items = ArrayList<ItemStack>()

    override fun render(matrix: Matrix4f) {
        val player = mc.player ?: return
        updateItems()

        val isEditing = isHudEditing
        val hasItems = items.any { !it.isEmpty }
        if (!hasItems && !isEditing) return

        val x = draggable.x
        val y = draggable.y

        val itemSize = scaled(16f)
        val gap = scaled(3f)

        val screenW = mc.window.guiScaledWidth.toFloat()
        val longSide = (itemSize + gap) * 6f + gap
        val shortSide = itemSize + gap * 2f
        val threshold = longSide + gap

        val isVertical = x < threshold || x > screenW - threshold

        val currentWidth = if (isVertical) shortSide else longSide
        val currentHeight = if (isVertical) longSide else shortSide

        draggable.width = currentWidth
        draggable.height = currentHeight

        HudSurface.draw(matrix, x, y, currentWidth, currentHeight, scaled(5f))

        if (!hasItems && isEditing) {
            val font = Fonts.google_sans_medium
            val text = "Armor"
            val fontSize = scaled(7.5f)
            val iconSize = scaled(10.5f)
            val iconGap = scaled(4f)
            val textW = font.getWidth(text, fontSize)
            val totalW = iconSize + iconGap + textW
            val startX = x + (currentWidth - totalW) * 0.5f
            val centerY = y + currentHeight * 0.5f

            LucideIcons.draw(
                matrix = matrix,
                codepoint = LucideIcons.SHIELD,
                x = startX,
                y = centerY - iconSize * 0.5f,
                size = iconSize,
                color = UIColors.primary(180),
                pipeline = ClientRenderPipeline.GUI_RECT
            )
            font.drawString(
                matrix = matrix,
                text = text,
                x = startX + iconSize + iconGap,
                y = centerY - fontSize * 0.5f,
                size = fontSize,
                color = UIColors.textColor(180)
            )
            return
        }

        val gfx = RenderUtils.currentGraphics ?: return

        var currentX = x + gap
        var currentY = y + gap

        val scaleFactor = itemSize / 16f
        val needScale = kotlin.math.abs(scaleFactor - 1f) > 0.01f
        val pose = if (needScale) gfx.pose() else null

        for (item in items) {
            if (item.isEmpty) {
                val next = itemSize + gap
                if (isVertical) currentY += next else currentX += next
                continue
            }

            if (needScale && pose != null) {
                pose.pushMatrix()
                pose.translate(currentX, currentY)
                pose.scale(scaleFactor, scaleFactor)
                gfx.item(item, 0, 0)
                gfx.itemDecorations(mc.font, item, 0, 0)
                pose.popMatrix()
            } else {
                gfx.item(item, currentX.toInt(), currentY.toInt())
                gfx.itemDecorations(mc.font, item, currentX.toInt(), currentY.toInt())
            }

            if (item.isDamageableItem) {
                val maxDamage = item.maxDamage.toFloat()
                val currentDamage = item.damageValue.toFloat()
                val progress = ((maxDamage - currentDamage) / maxDamage).coerceIn(0f, 1f)
                val isCritical = progress < 0.20f
                val color = if (isCritical) {
                    UIColors.flashingColor(UIColors.negativeColor(), Color4b(255, 60, 60))
                } else {
                    UIColors.interpolate(UIColors.positiveColor(), UIColors.negativeColor(), 1f - progress)
                }
                val barH = scaled(2f)
                val barW = itemSize
                RenderUtils.roundedRect(matrix, currentX, currentY + itemSize - barH, barW * progress, barH, color, barH * 0.2f)
            }

            val next = itemSize + gap
            if (isVertical) currentY += next else currentX += next
        }
    }

    private fun updateItems() {
        items.clear()
        val player = mc.player ?: return
        items.add(player.mainHandItem)
        items.add(player.offhandItem)
        for (slot in ARMOR_SLOTS) {
            items.add(player.getItemBySlot(slot))
        }
    }
}
