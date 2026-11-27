package com.sixeyes.client.ui.widget.overlay

import com.sixeyes.client.extensions.isHudEditing
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.AnimationUtil
import com.sixeyes.client.ui.widget.HudEditorScreen
import com.sixeyes.client.ui.widget.HudSurface
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.ui.widget.Widget
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.module.modules.combat.HitAuraModule
import com.sixeyes.module.modules.other.HealthResolverModule
import com.sixeyes.module.modules.other.NameProtectModule
import com.sixeyes.module.modules.render.InterfaceModule
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import org.joml.Matrix4f
import kotlin.math.abs

class TargetInfoWidget : Widget(250f, 220f) {
    override val name: String = "Target info"

    private val showAnimation = AnimationUtil()
    private var healthAnimation = 1f
    private var ghostHealthAnimation = 1f
    private var target: LivingEntity? = null
    private var renderedEquipmentThisFrame = false

    override fun render(matrix: Matrix4f) {
        renderedEquipmentThisFrame = false
        update()
        val pretendTarget = getTarget()
        if (pretendTarget != null) {
            target = pretendTarget
        }

        val curTarget = target
        if (showAnimation.value <= 0.01 || curTarget == null) return

        val healthProgress = HealthResolverModule.getHealthProgress(curTarget).coerceIn(0f, 1f)
        healthAnimation += (healthProgress - healthAnimation) * 0.35f
        if (healthProgress < ghostHealthAnimation) {
            ghostHealthAnimation += (healthProgress - ghostHealthAnimation) * 0.12f
        } else {
            ghostHealthAnimation = healthProgress
        }

        val anim = showAnimation.value.toFloat()
        val fullAlpha = (anim * 255f).toInt().coerceIn(0, 255)

        when (InterfaceModule.targetHudStyle.lowercase()) {
            "minimal capsule", "minimal", "capsule" -> renderMinimalCapsule(matrix, curTarget, healthProgress, fullAlpha, anim)
            "cyberpunk neon", "cyberpunk", "neon" -> renderCyberpunkNeon(matrix, curTarget, healthProgress, fullAlpha, anim)
            else -> renderMaterial3Bento(matrix, curTarget, healthProgress, fullAlpha, anim)
        }
    }

    private fun renderMaterial3Bento(
        matrix: Matrix4f,
        curTarget: LivingEntity,
        healthProgress: Float,
        fullAlpha: Int,
        anim: Float
    ) {
        val x = draggable.x
        val y = draggable.y
        val margin = scaled(4.5f)
        val headSize = scaled(24f)
        val headRadius = scaled(4f)

        val width = scaled(158f)
        val height = scaled(50f)
        val cardRadius = scaled(5f)

        // 1. Frosted Glass Surface Card
        HudSurface.draw(matrix, x, y, width, height, cardRadius, fullAlpha)

        // 2. Avatar
        val headX = x + margin
        val headY = y + margin
        renderAvatar(matrix, curTarget, headX, headY, headSize, headRadius, anim, fullAlpha)

        // 3. Name & Badges
        val textStartX = headX + headSize + scaled(4.5f)
        val truncatedName = getTargetDisplayName(curTarget, scaled(58f), scaled(7.2f))
        val nameFontSize = scaled(7.2f)
        val nameY = y + margin + scaled(1f)
        mediumFont.drawString(matrix, truncatedName, textStartX, nameY, nameFontSize, UIColors.textColor(fullAlpha))

        // Distance & Win/Loss comparison
        val dist = mc.player?.distanceTo(curTarget) ?: 0f
        val distText = "%.1fm".format(dist)
        val badgeFontSize = scaled(5.8f)
        val distW = mediumFont.getWidth(distText, badgeFontSize)
        val distBadgeX = textStartX + mediumFont.getWidth(truncatedName, nameFontSize) + scaled(3.5f)
        val distPadX = scaled(2.5f)
        val distPadY = scaled(1.2f)
        val distBadgeW = distW + distPadX * 2f
        val distBadgeH = badgeFontSize + distPadY * 2f

        RenderUtils.roundedRect(
            matrix = matrix,
            x = distBadgeX,
            y = nameY + (nameFontSize - distBadgeH) * 0.5f,
            width = distBadgeW,
            height = distBadgeH,
            color = UIColors.textColor((fullAlpha * 0.12f).toInt()),
            radius = scaled(2f)
        )
        mediumFont.drawString(matrix, distText, distBadgeX + distPadX, nameY + (nameFontSize - badgeFontSize) * 0.5f, badgeFontSize, UIColors.inactiveTextColor(fullAlpha))

        // Winning / Losing HP diff tag
        val myHp = mc.player?.let { HealthResolverModule.getTotalHealth(it) } ?: 20f
        val hpDiff = myHp - HealthResolverModule.getTotalHealth(curTarget)
        val winText = if (hpDiff >= 0.5f) "+%.0f".format(hpDiff) else if (hpDiff <= -0.5f) "%.0f".format(hpDiff) else ""
        if (winText.isNotEmpty()) {
            val winW = semiBoldFont.getWidth(winText, badgeFontSize)
            val winBadgeW = winW + distPadX * 2f
            val winBadgeX = distBadgeX + distBadgeW + scaled(2.5f)
            val winBg = if (hpDiff > 0f) UIColors.positiveColor((fullAlpha * 0.20f).toInt()) else UIColors.negativeColor((fullAlpha * 0.20f).toInt())
            val winTextCol = if (hpDiff > 0f) UIColors.positiveColor(fullAlpha) else UIColors.negativeColor(fullAlpha)
            RenderUtils.roundedRect(
                matrix = matrix,
                x = winBadgeX,
                y = nameY + (nameFontSize - distBadgeH) * 0.5f,
                width = winBadgeW,
                height = distBadgeH,
                color = winBg,
                radius = scaled(2f)
            )
            semiBoldFont.drawString(matrix, winText, winBadgeX + distPadX, nameY + (nameFontSize - badgeFontSize) * 0.5f, badgeFontSize, winTextCol)
        }

        // HP Heart + Number
        val hpTotal = HealthResolverModule.getTotalHealth(curTarget)
        val healthText = "%.1fHP".format(hpTotal)
        val healthFontSize = scaled(6.5f)
        val hpTextW = semiBoldFont.getWidth(healthText, healthFontSize)
        val heartSize = scaled(8f)
        val heartGap = scaled(2.5f)
        val hpBlockW = heartSize + heartGap + hpTextW
        val hpStartX = x + width - margin - hpBlockW

        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.HEART_FILL,
            x = hpStartX,
            y = nameY + (healthFontSize - heartSize) * 0.5f,
            size = heartSize,
            color = UIColors.negativeColor(fullAlpha),
            pipeline = ClientRenderPipeline.GUI_RECT
        )
        semiBoldFont.drawString(matrix, healthText, hpStartX + heartSize + heartGap, nameY, healthFontSize, UIColors.textColor(fullAlpha))

        // 4. Health Bar (Track + Ghost Damage + Main Bar)
        val barX = textStartX
        val barY = nameY + nameFontSize + scaled(3.5f)
        val barW = (x + width - margin) - barX
        val barH = scaled(4.5f)
        val barRound = barH * 0.35f

        // Track background
        RenderUtils.roundedRect(matrix, barX, barY, barW, barH, UIColors.backgroundBlur(fullAlpha), barRound)

        // Ghost damage trail
        val ghostW = (barW * ghostHealthAnimation.coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (ghostW > 0.5f) {
            RenderUtils.roundedRect(
                matrix = matrix,
                x = barX,
                y = barY,
                width = ghostW,
                height = barH,
                color = Color4b(255, 210, 210, (fullAlpha * 0.75f).toInt()),
                radius = barRound
            )
        }

        // Main health bar with adaptive responsive coloring
        val currentBarW = (barW * healthAnimation.coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (currentBarW > 0.5f) {
            val color1 = when {
                healthProgress > 0.55f -> UIColors.positiveColor(fullAlpha)
                healthProgress > 0.25f -> UIColors.middleColor(fullAlpha)
                else -> UIColors.negativeColor(fullAlpha)
            }
            val color2 = UIColors.gradient(90, fullAlpha)
            RenderUtils.roundedGradientRect(
                matrix = matrix,
                x = barX,
                y = barY,
                width = currentBarW,
                height = barH,
                radius = barRound,
                topLeft = color1,
                topRight = color2,
                bottomRight = color2,
                bottomLeft = color1
            )
        }

        // 5. Equipment Slot Outlines & Durability
        val slotSize = scaled(13f)
        val slotGap = scaled(2.5f)
        val equipStartX = textStartX
        val equipY = barY + barH + scaled(4f)
        val items = getTargetItems(curTarget)

        for (i in 0 until 6) {
            val slotX = equipStartX + i * (slotSize + slotGap)
            val item = items.getOrElse(i) { ItemStack.EMPTY }

            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = slotX,
                y = equipY,
                width = slotSize,
                height = slotSize,
                color = UIColors.textColor((fullAlpha * 0.08f).toInt()),
                radius = scaled(2.5f),
                borderWidth = 0.5f,
                borderColor = UIColors.textColor((fullAlpha * 0.22f).toInt()),
                pipeline = ClientRenderPipeline.GUI_RECT
            )

            if (item.isEmpty) {
                val ghostIcon = when (i) {
                    0 -> LucideIcons.CROWN
                    1 -> LucideIcons.SHIELD
                    2 -> LucideIcons.LAYERS
                    3 -> LucideIcons.COMPASS
                    4 -> LucideIcons.SWORD
                    else -> LucideIcons.SHIELD
                }
                val ghostSize = slotSize * 0.55f
                val gx = slotX + (slotSize - ghostSize) * 0.5f
                val gy = equipY + (slotSize - ghostSize) * 0.5f
                LucideIcons.draw(
                    matrix = matrix,
                    codepoint = ghostIcon,
                    x = gx,
                    y = gy,
                    size = ghostSize,
                    color = UIColors.textColor((fullAlpha * 0.14f).toInt()),
                    pipeline = ClientRenderPipeline.GUI_RECT
                )
            }

            if (!item.isEmpty && item.isDamageableItem) {
                val maxDmg = item.maxDamage.toFloat()
                val curDmg = item.damageValue.toFloat()
                val durProgress = if (maxDmg > 0f) ((maxDmg - curDmg) / maxDmg).coerceIn(0f, 1f) else 1f
                val durColor = UIColors.interpolate(UIColors.positiveColor(fullAlpha), UIColors.negativeColor(fullAlpha), 1f - durProgress)
                val barH2 = scaled(1.5f)
                val durW = (slotSize - 2f) * durProgress
                RenderUtils.roundedRect(matrix, slotX + 1f, equipY + slotSize - barH2 - 1f, durW, barH2, durColor, 0.4f)
            }
        }

        if (RenderUtils.currentGraphics != null) {
            renderEquipment(matrix)
        }

        draggable.width = width
        draggable.height = height
    }

    private fun renderMinimalCapsule(
        matrix: Matrix4f,
        curTarget: LivingEntity,
        healthProgress: Float,
        fullAlpha: Int,
        anim: Float
    ) {
        val x = draggable.x
        val y = draggable.y
        val width = scaled(132f)
        val height = scaled(26f)
        val radius = height * 0.5f
        val pad = scaled(3f)

        HudSurface.draw(matrix, x, y, width, height, radius, fullAlpha)

        // Mini Avatar
        val headSize = height - pad * 2f
        val headX = x + pad
        val headY = y + pad
        renderAvatar(matrix, curTarget, headX, headY, headSize, headSize * 0.5f, anim, fullAlpha)

        // Name
        val textStartX = headX + headSize + scaled(4f)
        val truncatedName = getTargetDisplayName(curTarget, scaled(55f), scaled(6.5f))
        val nameFontSize = scaled(6.5f)
        val nameY = y + scaled(3.5f)
        mediumFont.drawString(matrix, truncatedName, textStartX, nameY, nameFontSize, UIColors.textColor(fullAlpha))

        // HP Text
        val hpTotal = HealthResolverModule.getTotalHealth(curTarget)
        val healthText = "%.1f".format(hpTotal)
        val healthFontSize = scaled(6.5f)
        val hpW = semiBoldFont.getWidth(healthText, healthFontSize)
        val hpX = x + width - scaled(7f) - hpW
        semiBoldFont.drawString(matrix, healthText, hpX, nameY, healthFontSize, UIColors.primary(fullAlpha))

        // Slim Health Bar at bottom
        val barX = textStartX
        val barY = y + height - scaled(5.5f)
        val barW = (x + width - scaled(7f)) - barX
        val barH = scaled(2.8f)
        val barRound = barH * 0.5f

        RenderUtils.roundedRect(matrix, barX, barY, barW, barH, UIColors.backgroundBlur(fullAlpha), barRound)

        val ghostW = (barW * ghostHealthAnimation.coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (ghostW > 0.5f) {
            RenderUtils.roundedRect(matrix, barX, barY, ghostW, barH, Color4b(255, 200, 200, (fullAlpha * 0.65f).toInt()), barRound)
        }

        val curW = (barW * healthAnimation.coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (curW > 0.5f) {
            val col1 = if (healthProgress > 0.4f) UIColors.positiveColor(fullAlpha) else UIColors.negativeColor(fullAlpha)
            val col2 = UIColors.primary(fullAlpha)
            RenderUtils.roundedGradientRect(matrix, barX, barY, curW, barH, barRound, col1, col2, col2, col1)
        }

        draggable.width = width
        draggable.height = height
    }

    private fun renderCyberpunkNeon(
        matrix: Matrix4f,
        curTarget: LivingEntity,
        healthProgress: Float,
        fullAlpha: Int,
        anim: Float
    ) {
        val x = draggable.x
        val y = draggable.y
        val width = scaled(160f)
        val height = scaled(46f)
        val neonColor = UIColors.primary(fullAlpha)
        val cyberBg = Color4b(10, 12, 18, (fullAlpha * 0.92f).toInt())

        // Cyber background card with neon border
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            color = cyberBg,
            radius = scaled(3f),
            borderWidth = 1f,
            borderColor = neonColor
        )

        // Top Cyber Accent Header: "TARGET ACQUIRED"
        val headerFontSize = scaled(5f)
        semiBoldFont.drawString(matrix, "● TARGET ACQUIRED", x + scaled(6f), y + scaled(4f), headerFontSize, neonColor)

        // Distance & Ping
        val dist = mc.player?.distanceTo(curTarget) ?: 0f
        val distText = "DIST: %.1fm".format(dist)
        val distW = mediumFont.getWidth(distText, headerFontSize)
        mediumFont.drawString(matrix, distText, x + width - distW - scaled(6f), y + scaled(4f), headerFontSize, UIColors.inactiveTextColor(fullAlpha))

        // Avatar
        val pad = scaled(5f)
        val headSize = scaled(22f)
        val headX = x + pad
        val headY = y + scaled(14f)
        renderAvatar(matrix, curTarget, headX, headY, headSize, 2f, anim, fullAlpha)

        // Name
        val textStartX = headX + headSize + scaled(5f)
        val nameFontSize = scaled(7.5f)
        val nameY = headY + scaled(1f)
        val truncatedName = getTargetDisplayName(curTarget, scaled(70f), nameFontSize)
        semiBoldFont.drawString(matrix, truncatedName, textStartX, nameY, nameFontSize, UIColors.textColor(fullAlpha))

        // HP Percentage & Value
        val hpTotal = HealthResolverModule.getTotalHealth(curTarget)
        val pct = (healthProgress * 100f).toInt()
        val hpText = "$pct% [${"%.1f".format(hpTotal)}]"
        val hpFontSize = scaled(6f)
        val hpW = semiBoldFont.getWidth(hpText, hpFontSize)
        semiBoldFont.drawString(matrix, hpText, x + width - hpW - pad, nameY, hpFontSize, neonColor)

        // Segmented Cyber Health Bar
        val barX = textStartX
        val barY = headY + nameFontSize + scaled(3.5f)
        val barW = (x + width - pad) - barX
        val barH = scaled(5.5f)

        RenderUtils.rect(matrix, barX, barY, barW, barH, Color4b(20, 25, 35, fullAlpha))

        val curW = (barW * healthAnimation.coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (curW > 0.5f) {
            val barCol = if (healthProgress > 0.35f) neonColor else UIColors.negativeColor(fullAlpha)
            RenderUtils.rect(matrix, barX, barY, curW, barH, barCol)
        }

        // Draw cyber notch separators across health bar
        val notches = 6
        for (n in 1 until notches) {
            val notchX = barX + n * (barW / notches)
            RenderUtils.rect(matrix, notchX - 0.5f, barY, 1f, barH, Color4b(5, 8, 12, (fullAlpha * 0.85f).toInt()))
        }

        draggable.width = width
        draggable.height = height
    }

    private fun renderAvatar(
        matrix: Matrix4f,
        curTarget: LivingEntity,
        headX: Float,
        headY: Float,
        headSize: Float,
        headRadius: Float,
        anim: Float,
        fullAlpha: Int
    ) {
        if (curTarget is Player) {
            val playerTarget = curTarget as? AbstractClientPlayer
            RenderUtils.drawPlayerFace(matrix, playerTarget, headX, headY, headSize, headRadius, anim)
        } else {
            RenderUtils.roundedRect(matrix, headX, headY, headSize, headSize, UIColors.textColor((fullAlpha * 0.12f).toInt()), headRadius)
            val headFontSize = headSize * 0.75f
            semiBoldFont.drawString(
                matrix,
                "?",
                headX + headSize / 2f - semiBoldFont.getWidth("?", headFontSize) / 2f,
                headY + headSize / 2f - headFontSize / 2f,
                headFontSize,
                UIColors.textColor(fullAlpha)
            )
        }
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = headX,
            y = headY,
            width = headSize,
            height = headSize,
            color = Color4b.TRANSPARENT,
            radius = headRadius,
            borderWidth = 0.6f,
            borderColor = UIColors.textColor((fullAlpha * 0.25f).toInt()),
            pipeline = ClientRenderPipeline.GUI_RECT
        )
    }

    private fun getTargetDisplayName(curTarget: LivingEntity, maxW: Float, fontSize: Float): String {
        val rawName = if (NameProtectModule.isEnabled() && NameProtectModule.hideInTargetHud) {
            NameProtectModule.protectName(curTarget.name.string)
        } else {
            curTarget.name.string
        }
        return if (mediumFont.getWidth(rawName, fontSize) > maxW) {
            rawName.take(9) + "…"
        } else {
            rawName
        }
    }

    fun renderEquipment(matrix: Matrix4f) {
        if (renderedEquipmentThisFrame) return
        if (InterfaceModule.targetHudStyle.equals("Minimal Capsule", ignoreCase = true)) return
        val curTarget = target ?: return
        if (showAnimation.value <= 0.05) return

        val gfx = RenderUtils.currentGraphics ?: return
        renderedEquipmentThisFrame = true

        val margin = scaled(4.5f)
        val headSize = scaled(24f)
        val textStartX = draggable.x + margin + headSize + scaled(4.5f)
        val nameFontSize = scaled(7.2f)
        val nameY = draggable.y + margin + scaled(1f)
        val barH = scaled(4.5f)
        val barY = nameY + nameFontSize + scaled(3.5f)
        val slotSize = scaled(13f)
        val slotGap = scaled(2.5f)
        val equipStartX = textStartX
        val equipY = barY + barH + scaled(4f)

        val items = getTargetItems(curTarget)
        val scaleFactor = slotSize / 16f
        val needScale = abs(scaleFactor - 1f) > 0.01f
        val pose = if (needScale) gfx.pose() else null

        for (i in 0 until 6) {
            val item = items.getOrElse(i) { ItemStack.EMPTY }
            if (item.isEmpty) continue

            val slotX = equipStartX + i * (slotSize + slotGap)
            if (needScale && pose != null) {
                pose.pushMatrix()
                pose.translate(slotX, equipY)
                pose.scale(scaleFactor, scaleFactor)
                gfx.item(item, 0, 0)
                gfx.itemDecorations(mc.font, item, 0, 0)
                pose.popMatrix()
            } else {
                gfx.item(item, slotX.toInt(), equipY.toInt())
                gfx.itemDecorations(mc.font, item, slotX.toInt(), equipY.toInt())
            }
        }
    }

    private fun getTargetItems(target: LivingEntity): List<ItemStack> {
        val list = ArrayList<ItemStack>(6)
        list.add(target.getItemBySlot(EquipmentSlot.HEAD))
        list.add(target.getItemBySlot(EquipmentSlot.CHEST))
        list.add(target.getItemBySlot(EquipmentSlot.LEGS))
        list.add(target.getItemBySlot(EquipmentSlot.FEET))
        list.add(target.mainHandItem)
        list.add(target.offhandItem)
        return list
    }

    private fun update() {
        showAnimation.update()
        showAnimation.run(if (getTarget() != null) 1.0 else 0.0, duration, easing)
    }

    private fun getTarget(): LivingEntity? {
        if (HitAuraModule.isEnabled() && HitAuraModule.currentTarget != null) {
            return HitAuraModule.currentTarget
        }
        if (isHudEditing || HudEditorScreen.isDummyActive) {
            return mc.player
        }
        return null
    }
}
