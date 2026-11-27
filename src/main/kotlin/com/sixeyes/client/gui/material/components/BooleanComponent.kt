package com.sixeyes.client.gui.material.components

import com.sixeyes.client.gui.material.AnimFloat
import com.sixeyes.client.gui.material.HolidayAmbientRenderer
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.ClickGuiModule
import com.sixeyes.module.setting.BooleanSetting
import net.minecraft.client.Minecraft
import com.sixeyes.client.util.sound.ClientSounds
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f

class BooleanComponent(private val boolSetting: BooleanSetting) : SettingComponent(boolSetting) {
    private val toggleAnim = AnimFloat(if (boolSetting.value) 1f else 0f, if (boolSetting.value) 1f else 0f, 16f)

    override fun render(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        mouseX: Int,
        mouseY: Int,
        dt: Float
    ): Float {
        this.x = x
        this.y = y
        this.width = width
        this.height = 18f

        val palette = M3Theme.current
        val toggleProgress = toggleAnim.update(if (boolSetting.value) 1f else 0f, dt)
        val switchW = 24f
        val switchH = 14f
        val switchX = x + width - switchW - 2f
        val switchY = y + (height - switchH) * 0.5f
        val maxTextW = switchX - (x + 2f) - 6f

        val fitted = fitText(boolSetting.name, maxTextW, baseSize = 10f, minSize = 8f)
        Fonts.google_sans_regular.drawString(
            matrix = matrix,
            text = fitted.text,
            x = x + 2f,
            y = switchY + (switchH - fitted.size) * 0.5f - 1.5f,
            size = fitted.size,
            color = palette.onSurface,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        val retroNewYear = UIColors.isRetroNewYear
        val offTrackColor = if (retroNewYear) Color4b(40, 44, 42, 255) else Color4b(54, 50, 64, 255)
        val onTrackColor = if (retroNewYear) UIColors.festiveRuby else UIColors.activeAccent()
        val trackColor = offTrackColor.interpolateTo(onTrackColor, toggleProgress.toDouble())
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = switchX,
            y = switchY,
            width = switchW,
            height = switchH,
            color = trackColor,
            radius = switchH * 0.5f,
            borderWidth = if (retroNewYear) 0.8f else 0f,
            borderColor = if (retroNewYear) {
                val borderA = (50 + 130 * toggleProgress).toInt().coerceIn(0, 255)
                UIColors.festiveGold.with(a = borderA)
            } else Color4b.TRANSPARENT,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val offThumbDiameter = 8f
        val onThumbDiameter = 10f
        val thumbDiameter = offThumbDiameter + (onThumbDiameter - offThumbDiameter) * toggleProgress
        val trackCapRadius = switchH * 0.5f
        val leftCapCenterX = switchX + trackCapRadius
        val rightCapCenterX = switchX + switchW - trackCapRadius
        val thumbCenterX = leftCapCenterX + (rightCapCenterX - leftCapCenterX) * toggleProgress
        val thumbCenterY = switchY + trackCapRadius
        val thumbX = thumbCenterX - thumbDiameter * 0.5f
        val thumbY = thumbCenterY - thumbDiameter * 0.5f

        val offThumbColor = if (retroNewYear) Color4b(130, 138, 132, 255) else palette.outline
        val onThumbColor = if (retroNewYear) UIColors.festiveGold else Color4b(34, 30, 39, 255)
        val thumbColor = offThumbColor.interpolateTo(onThumbColor, toggleProgress.toDouble())
        RenderUtils.roundedRect(
            matrix = matrix,
            x = thumbX,
            y = thumbY,
            width = thumbDiameter,
            height = thumbDiameter,
            color = thumbColor,
            radius = thumbDiameter * 0.5f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // In Retro New Year, add warm glowing jewel core when thumb is ON
        if (retroNewYear && toggleProgress > 0.35f) {
            val coreA = (235 * toggleProgress).toInt().coerceIn(0, 255)
            RenderUtils.roundedRect(
                matrix = matrix,
                x = thumbCenterX - 1.25f,
                y = thumbCenterY - 1.25f,
                width = 2.5f,
                height = 2.5f,
                color = Color4b(255, 250, 220, coreA),
                radius = 1.25f,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (isHovered(mouseX, mouseY, x, y, width, height)) {
            if (button == 1) {
                // Right-Click: reset to default
                boolSetting.reset()
                return true
            }
            if (button == 0) {
                boolSetting.toggle()
                if (ClickGuiModule.sounds) {
                    if (UIColors.isRetroNewYear && ClickGuiModule.holidaySounds) {
                        HolidayAmbientRenderer.playToggleSound(boolSetting.value)
                    } else {
                        ClientSounds.playToggle(boolSetting.value)
                    }
                }
                return true
            }
        }
        return false
    }
}
