package com.sixeyes.client.gui.material.components

import com.sixeyes.client.gui.material.HolidayAmbientRenderer
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.ClickGuiModule
import com.sixeyes.module.setting.EnumSetting
import com.sixeyes.module.setting.ModeSetting
import com.sixeyes.module.setting.MultiModeSetting
import com.sixeyes.module.setting.Setting
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f

class ModeComponent(
    setting: Setting<*>,
    private val modes: List<String>,
    private val isSelected: (String) -> Boolean,
    private val onSelect: (String) -> Unit
) : SettingComponent(setting) {

    constructor(modeSetting: ModeSetting) : this(
        setting = modeSetting,
        modes = modeSetting.modes,
        isSelected = modeSetting::isMode,
        onSelect = modeSetting::set
    )

    constructor(multiModeSetting: MultiModeSetting) : this(
        setting = multiModeSetting,
        modes = multiModeSetting.modes,
        isSelected = multiModeSetting::isSelected,
        onSelect = multiModeSetting::toggle
    )

    constructor(enumSetting: EnumSetting<*>) : this(
        setting = enumSetting,
        modes = enumSetting.modes,
        isSelected = { enumSetting.isMode(it) },
        onSelect = { enumSetting.selectByName(it) }
    )

    private data class ChipRect(
        val mode: String,
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float
    )

    private val chipRects = mutableListOf<ChipRect>()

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
        chipRects.clear()

        val palette = M3Theme.current

        Fonts.google_sans_medium.drawString(
            matrix = matrix,
            text = setting.name,
            x = x + 2f,
            y = y + 2f,
            size = 10.5f,
            color = palette.onSurface,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        val chipH = 14f
        val chipRadius = 4f
        val gapX = 3.5f
        val gapY = 3.5f
        val startX = x + 2f
        val maxRight = x + width - 2f

        var curX = startX
        var curY = y + 14f

        for (mode in modes) {
            val textW = Fonts.google_sans_medium.width(mode, 8.5f)
            val chipW = (textW + 8f).coerceAtLeast(24f)

            if (curX + chipW > maxRight && curX > startX) {
                curX = startX
                curY += chipH + gapY
            }

            chipRects.add(ChipRect(mode, curX, curY, chipW, chipH))

            val selected = isSelected(mode)
            val hovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), curX, curY, chipW, chipH)
            val activePrimary = UIColors.activeAccent()

            val chipBg = when {
                selected -> activePrimary
                hovered -> if (UIColors.isRetroNewYear) Color4b(75, 50, 42, 255) else Color4b(82, 74, 98, 255)
                else -> if (UIColors.isRetroNewYear) Color4b(46, 38, 38, 255) else Color4b(67, 60, 79, 255)
            }

            val textCol = if (selected) {
                if (UIColors.isRetroNewYear) Color4b.WHITE else Color4b(33, 0, 93, 255)
            } else {
                palette.onSurface
            }

            if (UIColors.isRetroNewYear && selected) {
                RenderUtils.roundedRectWithBorder(
                    matrix = matrix,
                    x = curX,
                    y = curY,
                    width = chipW,
                    height = chipH,
                    color = chipBg,
                    radius = chipRadius,
                    borderWidth = 0.85f,
                    borderColor = UIColors.festiveGold,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            } else {
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = curX,
                    y = curY,
                    width = chipW,
                    height = chipH,
                    color = chipBg,
                    radius = chipRadius,
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            }

            Fonts.google_sans_medium.drawCenteredString(
                matrix = matrix,
                text = mode,
                centerX = curX + chipW * 0.5f,
                y = curY + 2.8f,
                size = 8.5f,
                color = textCol,
                shadow = false,
                pipeline = ClientRenderPipeline.WINDOW_TEXT
            )

            curX += chipW + gapX
        }

        this.height = (curY + chipH) - y
        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 1 && isHovered(mouseX, mouseY, x, y, width, height)) {
            setting.reset()
            return true
        }
        if (button == 0) {
            for (rect in chipRects) {
                if (isHovered(mouseX, mouseY, rect.x, rect.y, rect.w, rect.h)) {
                    onSelect(rect.mode)
                    if (ClickGuiModule.sounds) {
                        if (UIColors.isRetroNewYear && ClickGuiModule.holidaySounds) {
                            HolidayAmbientRenderer.playTabSound()
                        } else {
                            try {
                                Minecraft.getInstance().soundManager.play(
                                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15f)
                                )
                            } catch (_: Exception) {}
                        }
                    }
                    return true
                }
            }
        }
        return false
    }
}
