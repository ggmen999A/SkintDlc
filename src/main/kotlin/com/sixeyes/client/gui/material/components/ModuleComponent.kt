package com.sixeyes.client.gui.material.components

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.gui.material.AnimFloat
import com.sixeyes.client.gui.material.ClickGuiScreen
import com.sixeyes.client.gui.material.HolidayAmbientRenderer
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.ui.widget.RetroNewYearAssets
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.ScissorUtil
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.Module
import com.sixeyes.module.modules.render.ClickGuiModule
import com.sixeyes.module.setting.KeybindSetting
import net.minecraft.client.Minecraft
import com.sixeyes.client.util.sound.ClientSounds
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix4f

class ModuleComponent(val module: Module) : GuiComponent {
    override var x: Float = 0f
    override var y: Float = 0f
    override var width: Float = 0f
    override var height: Float = 0f
    var isLast: Boolean = false
    var isBinding: Boolean = false
    var isExpanded: Boolean
        get() = module.isExpanded
        set(value) {
            module.isExpanded = value
        }

    private val toggleAnim = AnimFloat(if (module.isEnabled()) 1f else 0f, if (module.isEnabled()) 1f else 0f, 16f)
    private val expandSettingsAnim = AnimFloat(if (isExpanded) 1f else 0f, if (isExpanded) 1f else 0f, 16f)
    private val hoverAnim = AnimFloat(0f, 0f, 14f)

    val settingComponents: MutableList<SettingComponent> = ArrayList()

    init {
        for (setting in module.settings) {
            settingComponents.add(SettingComponentFactory.create(setting))
        }
    }

    fun hasSettings(): Boolean = settingComponents.isNotEmpty()

    fun checkTooltip(mouseX: Int, mouseY: Int) {
        val mX = mouseX.toDouble()
        val mY = mouseY.toDouble()
        if (mX >= x && mX <= x + width && mY >= y && mY <= y + 17f) {
            if (module.description.isNotBlank()) {
                ClickGuiScreen.hoveredTooltip = module.description
            }
            return
        }
        if (isExpanded) {
            for (settingComp in settingComponents) {
                if (settingComp.setting.isVisible() && settingComp.isHovered(mX, mY)) {
                    if (settingComp.setting.description.isNotBlank()) {
                        ClickGuiScreen.hoveredTooltip = settingComp.setting.description
                    }
                    return
                }
            }
        }
    }

    fun render(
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

        val palette = M3Theme.current
        val pillH = 17f
        var curY = y

        val isEnabled = module.isEnabled()
        val tProg = toggleAnim.update(if (isEnabled) 1f else 0f, dt)
        val expProg = expandSettingsAnim.update(if (isExpanded) 1f else 0f, dt)

        val hovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), x, curY, width, pillH)
        val hProg = hoverAnim.update(if (hovered) 1f else 0f, dt)

        val pAlpha = ClickGuiModule.panelAlpha.toInt().coerceIn(40, 255)
        val pAlphaNorm = pAlpha / 255f

        val pillX = x + 2.5f
        val pillY = curY + 1f
        val pillW = width - 5f
        val pillHActual = pillH - 2f
        val pillRadius = if (isLast && expProg < 0.05f) 6f else 4f

        // 1. Hover highlight when inactive
        if (hProg > 0.05f && tProg < 0.95f) {
            val hAlpha = (18 * hProg * (1f - tProg)).toInt()
            RenderUtils.roundedRect(
                matrix = matrix,
                x = pillX,
                y = pillY,
                width = pillW,
                height = pillHActual,
                color = Color4b(255, 255, 255, hAlpha),
                radius = pillRadius,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        // 2. Active Module Pill & Soft Holiday Glow
        if (tProg > 0.05f) {
            val primCol = UIColors.primary()
            val secCol = UIColors.secondary()
            val glowCol1 = primCol
            val glowCol2 = secCol
            val basePillAlpha = pAlphaNorm * tProg

            // Restrained two-pass holiday halo — the gold rim stays the accent
            val maxGlowAlpha = (64 * basePillAlpha).toInt()
            if (maxGlowAlpha > 0) {
                val glowPasses = arrayOf(
                    6.0f to 0.22f, // soft outer halo
                    2.5f to 0.55f  // close halo
                )
                for ((spread, factor) in glowPasses) {
                    val gAlpha1 = (maxGlowAlpha * factor).toInt().coerceIn(0, 255)
                    val gAlpha2 = (maxGlowAlpha * factor * 0.85f).toInt().coerceIn(0, 255)
                    if (gAlpha1 > 0) {
                        RenderUtils.roundedGradientRect(
                            matrix = matrix,
                            x = pillX - spread,
                            y = pillY - spread,
                            width = pillW + spread * 2f,
                            height = pillHActual + spread * 2f,
                            radius = pillRadius + spread * 0.75f,
                            topLeft = glowCol1.with(a = gAlpha1),
                            topRight = glowCol2.with(a = gAlpha2),
                            bottomRight = glowCol2.with(a = gAlpha2),
                            bottomLeft = glowCol1.with(a = gAlpha1),
                            pipeline = ClientRenderPipeline.WINDOW_RECT
                        )
                    }
                }
            }

            // Vibrant horizontal gradient for the pill itself
            val col1 = primCol.with(a = (235 * basePillAlpha).toInt())
            val col2 = secCol.with(a = (215 * basePillAlpha).toInt())
            RenderUtils.roundedGradientRect(
                matrix = matrix,
                x = pillX,
                y = pillY,
                width = pillW,
                height = pillHActual,
                radius = pillRadius,
                topLeft = col1,
                topRight = col2,
                bottomRight = col2,
                bottomLeft = col1,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )

            // In Retro New Year, add an elegant warm golden rim border
            if (UIColors.isRetroNewYear) {
                RenderUtils.roundedRectWithBorder(
                    matrix = matrix,
                    x = pillX,
                    y = pillY,
                    width = pillW,
                    height = pillHActual,
                    color = Color4b.TRANSPARENT,
                    radius = pillRadius,
                    borderWidth = 0.75f,
                    borderColor = UIColors.festiveGold.with(a = (145 * basePillAlpha).toInt()),
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            }

            // Ultra-subtle specular glass highlight on the top edge (gives sleek depth)
            val glassAlpha = (38 * basePillAlpha).toInt()
            if (glassAlpha > 0) {
                RenderUtils.roundedGradientRect(
                    matrix = matrix,
                    x = pillX + 1f,
                    y = pillY + 0.5f,
                    width = pillW - 2f,
                    height = (pillHActual * 0.45f),
                    radius = (pillRadius - 1f).coerceAtLeast(1f),
                    topLeft = Color4b(255, 255, 255, glassAlpha),
                    topRight = Color4b(255, 255, 255, (glassAlpha * 0.6f).toInt()),
                    bottomRight = Color4b(255, 255, 255, 0),
                    bottomLeft = Color4b(255, 255, 255, 0),
                    pipeline = ClientRenderPipeline.WINDOW_RECT
                )
            }
        }

        // 3. Module Name Text (CENTERED)
        val textToDraw = if (isBinding) "Binding..." else module.name
        val textColor = if (isBinding) {
            palette.primary
        } else if (tProg > 0.1f) {
            Color4b.WHITE
        } else {
            Color4b(210, 215, 222, (185 + 70 * hProg).toInt())
        }

        Fonts.google_sans_medium.drawCenteredString(
            matrix = matrix,
            text = textToDraw,
            centerX = x + width * 0.5f,
            y = curY + 4f,
            size = 8.5f,
            color = textColor,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // Subtle indicator chevron for modules with settings
        if (hasSettings()) {
            val chevIcon = if (isExpanded) LucideIcons.CHEVRON_DOWN else LucideIcons.CHEVRON_RIGHT
            val chevSize = 9.5f
            val chevAlpha = if (tProg > 0.1f) {
                (140 + 80 * hProg).toInt()
            } else {
                (90 + 80 * hProg).toInt()
            }
            val chevCol = if (tProg > 0.1f) Color4b.WHITE.with(a = chevAlpha) else palette.onSurfaceVariant.with(a = chevAlpha)
            LucideIcons.draw(
                matrix = matrix,
                codepoint = chevIcon,
                x = pillX + pillW - 12f,
                y = curY + (pillH - chevSize) * 0.5f,
                size = chevSize,
                color = chevCol,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        curY += pillH

        // 4. Settings List with smooth scissor expand inside column
        if (hasSettings() && expProg > 0.01f) {
            var totalSettingsH = 0f
            for (comp in settingComponents) {
                if (comp.setting.isVisible()) {
                    totalSettingsH += comp.height + 3f
                }
            }

            val curExpH = totalSettingsH * expProg
            if (curExpH > 1f) {
                val settingsY = curY
                if (UIColors.isRetroNewYear) {
                    RenderUtils.roundedRectWithBorder(
                        matrix = matrix,
                        x = x + 3f,
                        y = settingsY,
                        width = width - 6f,
                        height = curExpH,
                        color = Color4b(18, 20, 22, (150 * (pAlpha / 255f)).toInt()),
                        radius = 4f,
                        borderWidth = 0.75f,
                        borderColor = UIColors.festiveGold.with(a = (65 * (pAlpha / 255f)).toInt()),
                        pipeline = ClientRenderPipeline.WINDOW_RECT
                    )
                } else {
                    RenderUtils.roundedRect(
                        matrix = matrix,
                        x = x + 3f,
                        y = settingsY,
                        width = width - 6f,
                        height = curExpH,
                        color = Color4b(12, 13, 17, (130 * (pAlpha / 255f)).toInt()),
                        radius = 4f,
                        pipeline = ClientRenderPipeline.WINDOW_RECT
                    )
                }

                ScissorUtil.withScissor(x + 3f, settingsY, width - 6f, curExpH) {
                    var sY = settingsY + 2f
                    for (comp in settingComponents) {
                        if (comp.setting.isVisible()) {
                            val compH = comp.render(
                                matrix = matrix,
                                x = x + 5f,
                                y = sY,
                                width = width - 10f,
                                mouseX = mouseX,
                                mouseY = mouseY,
                                dt = dt
                            )
                            sY += compH + 3f
                        }
                    }
                }
                curY += curExpH
            }
        }

        this.height = curY - y
        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val pillH = 17f

        if (isHovered(mouseX, mouseY, x, y, width, pillH)) {
            when (button) {
                0 -> {
                    ClickGuiScreen.clearAllListening()
                    module.toggle()
                    if (ClickGuiModule.sounds) {
                        if (UIColors.isRetroNewYear && ClickGuiModule.holidaySounds) {
                            HolidayAmbientRenderer.playToggleSound(module.isEnabled())
                        } else {
                            ClientSounds.playToggle(module.isEnabled())
                        }
                    }
                    return true
                }
                1 -> {
                    ClickGuiScreen.clearAllListening()
                    if (hasSettings()) {
                        isExpanded = !isExpanded
                        if (ClickGuiModule.sounds) {
                            if (UIColors.isRetroNewYear && ClickGuiModule.holidaySounds) {
                                HolidayAmbientRenderer.playExpandSound()
                            } else {
                                ClientSounds.playClick(0.4f)
                            }
                        }
                    }
                    return true
                }
                2 -> {
                    val nextBinding = !isBinding
                    ClickGuiScreen.clearAllListening()
                    isBinding = nextBinding
                    return true
                }
            }
        }

        if (isExpanded && hasSettings()) {
            for (comp in settingComponents) {
                if (comp.setting.isVisible() && comp.mouseClicked(mouseX, mouseY, button)) {
                    return true
                }
            }
        }

        return false
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) {
        if (isExpanded) {
            for (comp in settingComponents) {
                if (comp.setting.isVisible()) {
                    comp.mouseReleased(mouseX, mouseY, button)
                }
            }
        }
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double) {
        if (isExpanded) {
            for (comp in settingComponents) {
                if (comp.setting.isVisible()) {
                    comp.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)
                }
            }
        }
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (isBinding) {
            if (keyCode == InputConstants.KEY_ESCAPE || keyCode == InputConstants.KEY_DELETE || keyCode == InputConstants.KEY_BACKSPACE) {
                module.key = InputConstants.UNKNOWN.value
            } else {
                module.key = keyCode
            }
            isBinding = false
            return true
        }

        if (isExpanded) {
            for (comp in settingComponents) {
                if (comp.setting.isVisible() && comp.keyPressed(keyCode, scanCode, modifiers)) {
                    return true
                }
            }
        }
        return false
    }

    fun charTyped(ch: Char, modifiers: Int): Boolean {
        if (isExpanded) {
            for (comp in settingComponents) {
                if (comp.setting.isVisible() && comp.charTyped(ch, modifiers)) {
                    return true
                }
            }
        }
        return false
    }

    private fun isHovered(mouseX: Double, mouseY: Double, x: Float, y: Float, w: Float, h: Float): Boolean {
        return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h
    }
}
