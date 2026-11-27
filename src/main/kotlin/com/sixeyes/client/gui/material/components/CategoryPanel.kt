package com.sixeyes.client.gui.material.components

import com.sixeyes.client.extensions.Category
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.AnimFloat
import com.sixeyes.client.gui.material.CategoryIcons
import com.sixeyes.client.gui.material.ClickGuiScreen
import com.sixeyes.client.gui.material.HolidayAmbientRenderer
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.ScissorUtil
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.ModuleManager
import com.sixeyes.module.modules.render.ClickGuiModule
import org.joml.Matrix4f
import kotlin.math.hypot

class CategoryPanel(
    val category: Category,
    override var x: Float,
    override var y: Float,
    override var width: Float = 136f
) : GuiComponent {
    override var height: Float = 20f
    var isExpanded = true
    var activeSubCategory: SubCategory = category.defaultSubCategory
    private val expandAnim = AnimFloat(if (isExpanded) 1f else 0f, if (isExpanded) 1f else 0f, 16f)
    private val scrollYAnim = AnimFloat(y, y, 18f)
    private val tabIndicatorXAnim = AnimFloat(0f, 0f, 20f)
    private val tabIndicatorWAnim = AnimFloat(0f, 0f, 20f)
    private var tabAnimInitialized = false

    var isDragging = false
    private var hasMovedWhileDragging = false
    private var dragStartMouseX = 0.0
    private var dragStartMouseY = 0.0
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f

    val moduleComponents: MutableList<ModuleComponent> = ArrayList()

    private data class TabBounds(
        val subCategory: SubCategory,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float
    )

    private fun hasSubTabs(): Boolean = category.subCategories.size > 1

    private fun computeTabBounds(headerH: Float = 20f): List<TabBounds> {
        val subs = category.subCategories
        if (subs.size <= 1) return emptyList()

        val barPadX = 4f
        val barWidth = (width - barPadX * 2f).coerceAtLeast(20f)
        val tabY = y + headerH + 1.5f
        val tabH = 13.5f
        val font = Fonts.google_sans_medium
        val fontSize = 7.5f

        val textWidths = subs.map { font.width(it.displayName, fontSize) + SUBCATEGORY_ICON_SLOT }
        val totalTextW = textWidths.sum()
        val extraPerTab = ((barWidth - totalTextW) / subs.size).coerceAtLeast(2f)

        val result = ArrayList<TabBounds>(subs.size)
        var curX = x + barPadX
        val scale = if (totalTextW + extraPerTab * subs.size > barWidth) {
            barWidth / (totalTextW + extraPerTab * subs.size)
        } else {
            1f
        }
        for (i in subs.indices) {
            val w = (textWidths[i] + extraPerTab) * scale
            result.add(TabBounds(subs[i], curX, tabY, w, tabH))
            curX += w
        }
        return result
    }

    fun selectSubCategory(subCategory: SubCategory) {
        if (subCategory.parent != category || activeSubCategory == subCategory) return
        activeSubCategory = subCategory
        if (ClickGuiModule.sounds && UIColors.isRetroNewYear && ClickGuiModule.holidaySounds) {
            HolidayAmbientRenderer.playTabSound()
        }
        ClickGuiScreen.clearAllListening()
        ClickGuiScreen.saveState()
    }

    fun getFilteredModules(): List<ModuleComponent> {
        val query = ClickGuiScreen.searchQuery.trim()
        if (query.isEmpty()) {
            return moduleComponents.filter { it.module.subCategory == activeSubCategory }
        }
        return moduleComponents.filter {
            it.module.name.contains(query, ignoreCase = true) ||
            it.module.description.contains(query, ignoreCase = true)
        }
    }

    init {
        for (mod in ModuleManager.getByCategory(category)) {
            moduleComponents.add(ModuleComponent(mod))
        }
    }

    fun render(
        matrix: Matrix4f,
        mouseX: Int,
        mouseY: Int,
        dt: Float
    ): Float {
        val palette = M3Theme.current
        val retroNewYear = UIColors.isRetroNewYear
        val headerH = 20f
        val tabBarH = if (hasSubTabs()) 17.5f else 0f
        val outerRadius = 7.5f
        var totalBodyContentH = tabBarH


        val activeModules = getFilteredModules()

        if (activeModules.isNotEmpty()) {
            for (modComp in activeModules) {
                totalBodyContentH += modComp.height
            }
            totalBodyContentH += 2f
        } else if (tabBarH > 0f) {
            totalBodyContentH += 2f
        }

        val shouldExpand = isExpanded || (ClickGuiScreen.searchQuery.isNotBlank() && activeModules.isNotEmpty())
        val expandProgress = expandAnim.update(if (shouldExpand) 1f else 0f, dt)
        val currentBodyH = totalBodyContentH * expandProgress
        val totalPanelH = headerH + currentBodyH
        this.height = totalPanelH

        if (!isDragging) {
            y = scrollYAnim.update(clampY(scrollYAnim.target), dt)
        }

        val pAlpha = ClickGuiModule.panelAlpha.toInt().coerceIn(40, 255)
        val pAlphaNorm = pAlpha / 255f

        // 1. Double soft ambient drop shadow behind panel
        RenderUtils.roundedRect(
            matrix = matrix,
            x = x - 4f,
            y = y - 1f,
            width = width + 8f,
            height = totalPanelH + 6f,
            color = Color4b(0, 0, 0, (26 * pAlphaNorm).toInt()),
            radius = outerRadius + 4f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
        RenderUtils.roundedRect(
            matrix = matrix,
            x = x - 1.5f,
            y = y,
            width = width + 3f,
            height = totalPanelH + 3f,
            color = Color4b(0, 0, 0, (48 * pAlphaNorm).toInt()),
            radius = outerRadius + 1.5f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 2. 1px Top-lit Gradient Border (Frosted glass rim: top 15% -> bottom 3%)
        val borderTop = Color4b(255, 255, 255, (38 * pAlphaNorm).toInt().coerceIn(12, 50))
        val borderBottom = Color4b(255, 255, 255, (8 * pAlphaNorm).toInt().coerceIn(3, 16))
        RenderUtils.roundedGradientRect(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = totalPanelH,
            radius = outerRadius,
            topLeft = borderTop,
            topRight = borderTop,
            bottomRight = borderBottom,
            bottomLeft = borderBottom,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 3. Inner Frosted Dark Glass Body (1px inset, subtle vertical depth gradient)
        val bodyTop = Color4b(22, 24, 32, (pAlpha * 0.94f).toInt())
        val bodyBottom = Color4b(13, 14, 19, (pAlpha * 0.88f).toInt())
        RenderUtils.roundedGradientRect(
            matrix = matrix,
            x = x + 1f,
            y = y + 1f,
            width = width - 2f,
            height = totalPanelH - 2f,
            radius = (outerRadius - 1f).coerceAtLeast(1f),
            topLeft = bodyTop,
            topRight = bodyTop,
            bottomRight = bodyBottom,
            bottomLeft = bodyBottom,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 4. Subtle top reflection specular sheen on header
        RenderUtils.roundedRect(
            matrix = matrix,
            x = x + outerRadius,
            y = y + 1f,
            width = width - outerRadius * 2f,
            height = 1f,
            color = Color4b(255, 255, 255, (22 * pAlphaNorm).toInt()),
            radius = 0.5f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 4b. Frosted Fluffy Snowdrifts & Icicles on Panel Top (Retro New Year)
        if (retroNewYear && ClickGuiModule.snowCaps) {
            HolidayAmbientRenderer.renderPanelSnowCap(matrix, x, y, width, outerRadius, pAlphaNorm)
        }

        // 5. Category Header (Crisp vector icon + Centered Title)
        val iconSize = 13.5f
        val iconGap = 5f
        val titleFont = Fonts.google_sans_medium
        val titleW = titleFont.width(category.displayName, 9.5f)
        val totalHeaderW = iconSize + iconGap + titleW
        val headerStartX = x + (width - totalHeaderW) * 0.5f
        val iconY = y + (headerH - iconSize) * 0.5f
        val textY = y + (headerH - 9.5f) * 0.5f

        CategoryIcons.draw(
            matrix = matrix,
            category = category,
            x = headerStartX,
            y = iconY,
            size = iconSize,
            color = if (retroNewYear) UIColors.festiveGold else palette.primary,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        titleFont.drawString(
            matrix = matrix,
            text = category.displayName,
            x = headerStartX + iconSize + iconGap,
            y = textY,
            size = 9.5f,
            color = Color4b.WHITE,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // 6. Subtle gradient divider under header (fades out at edges)
        RenderUtils.gradientRect(
            matrix = matrix,
            x = x + 6f,
            y = y + headerH - 1f,
            width = width - 12f,
            height = 1f,
            topLeft = Color4b(255, 255, 255, 5),
            topRight = Color4b(255, 255, 255, 22),
            bottomRight = Color4b(255, 255, 255, 22),
            bottomLeft = Color4b(255, 255, 255, 5),
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 7. Body Content
        if (currentBodyH > 1f) {
            ScissorUtil.withScissor(x + 1f, y + headerH, width - 2f, (currentBodyH - 1f).coerceAtLeast(0f)) {
                if (tabBarH > 0f) {
                    renderSubCategoryTabs(
                        matrix = matrix,
                        headerH = headerH,
                        tabBarH = tabBarH,
                        mouseX = mouseX,
                        mouseY = mouseY,
                        dt = dt,
                        pAlphaNorm = pAlphaNorm
                    )
                }

                if (activeModules.isNotEmpty()) {
                    var curModY = y + headerH + tabBarH
                    for (i in activeModules.indices) {
                        val modComp = activeModules[i]
                        modComp.isLast = (i == activeModules.size - 1)
                        val modH = modComp.render(
                            matrix = matrix,
                            x = x,
                            y = curModY,
                            width = width,
                            mouseX = mouseX,
                            mouseY = mouseY,
                            dt = dt
                        )
                        modComp.checkTooltip(mouseX, mouseY)
                        curModY += modH
                    }
                }
            }
        }

        return height
    }

    private fun renderSubCategoryTabs(
        matrix: Matrix4f,
        headerH: Float,
        tabBarH: Float,
        mouseX: Int,
        mouseY: Int,
        dt: Float,
        pAlphaNorm: Float
    ) {
        val palette = M3Theme.current
        val retroNewYear = UIColors.isRetroNewYear
        val festiveGold = UIColors.festiveGold
        val festiveEmerald = UIColors.festiveEmerald
        val tabs = computeTabBounds(headerH)
        if (tabs.isEmpty()) return

        val barX = x + 3.5f
        val barY = y + headerH + 1.5f
        val barW = width - 7f
        val barH = 13.5f
        val isSearching = ClickGuiScreen.searchQuery.isNotBlank()

        // Track pill behind all tabs
        RenderUtils.roundedRect(
            matrix = matrix,
            x = barX,
            y = barY,
            width = barW,
            height = barH,
            color = Color4b(0, 0, 0, (56 * pAlphaNorm).toInt().coerceIn(10, 90)),
            radius = 4f,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val activeTab = tabs.firstOrNull { it.subCategory == activeSubCategory } ?: tabs.first()
        val relTargetX = activeTab.x - x
        if (!tabAnimInitialized) {
            tabIndicatorXAnim.setImmediate(relTargetX)
            tabIndicatorWAnim.setImmediate(activeTab.width)
            tabAnimInitialized = true
        }
        val animX = x + tabIndicatorXAnim.update(relTargetX, dt)
        val animW = tabIndicatorWAnim.update(activeTab.width, dt)

        // Sliding active tab pill (dimmed while search shows all tabs)
        if (!isSearching) {
            RenderUtils.roundedRectWithBorder(
                matrix = matrix,
                x = animX,
                y = activeTab.y,
                width = animW,
                height = activeTab.height,
                color = (if (retroNewYear) festiveEmerald else palette.primary).with(a = (if (retroNewYear) 225 * pAlphaNorm else 52 * pAlphaNorm).toInt().coerceIn(18, 245)),
                radius = 3.5f,
                borderWidth = 0.8f,
                borderColor = (if (retroNewYear) festiveGold else palette.primary).with(a = (165 * pAlphaNorm).toInt().coerceIn(35, 220)),
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )
        }

        val font = Fonts.google_sans_medium
        val fontSize = 7.5f
        val searchQuery = ClickGuiScreen.searchQuery.trim()

        for (tab in tabs) {
            val isActive = !isSearching && tab.subCategory == activeSubCategory
            val isTabHovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), tab.x, tab.y, tab.width, tab.height)
            val hasSearchMatch = isSearching && moduleComponents.any {
                it.module.subCategory == tab.subCategory &&
                    (it.module.name.contains(searchQuery, ignoreCase = true) ||
                        it.module.description.contains(searchQuery, ignoreCase = true))
            }

            val textColor = when {
                isActive -> Color4b.WHITE
                hasSearchMatch -> if (retroNewYear) festiveGold else palette.primary
                isTabHovered -> if (retroNewYear) festiveGold else palette.onSurface
                retroNewYear -> Color4b(245, 235, 218, 225)
                else -> palette.onSurfaceVariant.with(a = 170)
            }

            val label = tab.subCategory.displayName
            val labelW = font.width(label, fontSize)
            val groupW = SUBCATEGORY_ICON_SLOT + labelW
            val groupX = tab.x + (tab.width - groupW) * 0.5f
            val textY = tab.y + (tab.height - fontSize) * 0.5f

            LucideIcons.draw(
                matrix = matrix,
                codepoint = getSubCategoryIcon(tab.subCategory),
                x = groupX,
                y = tab.y + (tab.height - SUBCATEGORY_ICON_SIZE) * 0.5f,
                size = SUBCATEGORY_ICON_SIZE,
                color = if (retroNewYear) festiveGold.with(a = if (isActive) 255 else 205) else textColor,
                pipeline = ClientRenderPipeline.WINDOW_RECT
            )

            font.drawString(
                matrix = matrix,
                text = label,
                x = groupX + SUBCATEGORY_ICON_SLOT,
                y = textY,
                size = fontSize,
                color = textColor,
                shadow = false,
                pipeline = ClientRenderPipeline.WINDOW_TEXT
            )
        }

        // Subtle divider under tab bar
        RenderUtils.gradientRect(
            matrix = matrix,
            x = x + 6f,
            y = y + headerH + tabBarH - 1f,
            width = width - 12f,
            height = 0.8f,
            topLeft = if (retroNewYear) festiveGold.with(a = 10) else Color4b(255, 255, 255, 4),
            topRight = if (retroNewYear) festiveGold.with(a = 24) else Color4b(255, 255, 255, 16),
            bottomRight = if (retroNewYear) festiveGold.with(a = 24) else Color4b(255, 255, 255, 16),
            bottomLeft = if (retroNewYear) festiveGold.with(a = 10) else Color4b(255, 255, 255, 4),
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )
    }

    private fun getSubCategoryIcon(subCategory: SubCategory): Int = when (subCategory) {
        SubCategory.ATTACK -> LucideIcons.SWORDS
        SubCategory.LEGIT -> LucideIcons.CROSSHAIR
        SubCategory.PROTECT -> LucideIcons.SHIELD
        SubCategory.BASIC -> LucideIcons.SETTINGS
        SubCategory.RAGE -> LucideIcons.ZAP
        SubCategory.COSMETIC -> LucideIcons.SPARKLES
        SubCategory.ESP -> LucideIcons.EYE
        SubCategory.CLIENT -> LucideIcons.SLIDERS
        SubCategory.WORLD -> LucideIcons.GLOBE
        SubCategory.PLAYER_ACTION -> LucideIcons.USER
        SubCategory.MISC -> LucideIcons.PUZZLE
        SubCategory.DEBUG -> LucideIcons.GAMEPAD
    }

    private companion object {
        const val SUBCATEGORY_ICON_SIZE = 7f
        const val SUBCATEGORY_ICON_SLOT = 9f
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val headerH = 20f

        if (isHovered(mouseX, mouseY, x, y, width, headerH)) {
            if (button == 0) {
                ClickGuiScreen.clearAllListening()
                isDragging = true
                hasMovedWhileDragging = false
                dragStartMouseX = mouseX
                dragStartMouseY = mouseY
                dragOffsetX = (mouseX - x).toFloat()
                dragOffsetY = (mouseY - y).toFloat()
                return true
            } else if (button == 1) {
                ClickGuiScreen.clearAllListening()
                isExpanded = !isExpanded
                return true
            }
        }

        val expandedForBody = isExpanded || (ClickGuiScreen.searchQuery.isNotBlank() && getFilteredModules().isNotEmpty())
        if (expandedForBody) {
            if (hasSubTabs() && isHovered(mouseX, mouseY, x, y + headerH, width, 17.5f)) {
                if (button == 0) {
                    val clickedTab = computeTabBounds(headerH).firstOrNull {
                        isHovered(mouseX, mouseY, it.x, it.y, it.width, it.height)
                    }
                    if (clickedTab != null) {
                        if (ClickGuiScreen.searchQuery.isNotBlank()) {
                            ClickGuiScreen.searchQuery = ""
                        }
                        selectSubCategory(clickedTab.subCategory)
                        return true
                    }
                }
                return true
            }

            for (modComp in getFilteredModules()) {
                if (modComp.mouseClicked(mouseX, mouseY, button)) {
                    return true
                }
            }
        }

        return false
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) {
        if (isDragging && button == 0) {
            isDragging = false
            hasMovedWhileDragging = false
            ClickGuiScreen.saveState()
        }
        if (isExpanded || (ClickGuiScreen.searchQuery.isNotBlank() && getFilteredModules().isNotEmpty())) {
            for (modComp in getFilteredModules()) {
                modComp.mouseReleased(mouseX, mouseY, button)
            }
        }
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double) {
        if (isDragging) {
            if (!hasMovedWhileDragging && hypot(mouseX - dragStartMouseX, mouseY - dragStartMouseY) > 2.5) {
                hasMovedWhileDragging = true
            }
            val maxX = (mc.window.guiScaledWidth - width - 4f).coerceAtLeast(4f)
            x = (mouseX - dragOffsetX).toFloat().coerceIn(4f, maxX)
            y = clampY((mouseY - dragOffsetY).toFloat())
            scrollYAnim.setImmediate(y)
        } else if (isExpanded || (ClickGuiScreen.searchQuery.isNotBlank() && getFilteredModules().isNotEmpty())) {
            for (modComp in getFilteredModules()) {
                modComp.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)
            }
        }
    }

    fun mouseScrolled(scrollY: Double) {
        val step = 24f
        scrollYAnim.target = clampY(scrollYAnim.target + scrollY.toFloat() * step)
    }

    fun isMouseOver(mouseX: Double, mouseY: Double): Boolean {
        return isHovered(mouseX, mouseY, x, y, width, height)
    }

    private fun clampY(candidateY: Float): Float {
        val screenH = mc.window.guiScaledHeight.toFloat()
        val minY = 4f.coerceAtMost(screenH - height - 8f)
        val maxY = (screenH - 40f).coerceAtLeast(minY)
        return candidateY.coerceIn(minY, maxY)
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (isExpanded || (ClickGuiScreen.searchQuery.isNotBlank() && getFilteredModules().isNotEmpty())) {
            for (modComp in getFilteredModules()) {
                if (modComp.keyPressed(keyCode, scanCode, modifiers)) {
                    return true
                }
            }
        }
        return false
    }

    fun charTyped(ch: Char, modifiers: Int): Boolean {
        if (isExpanded || (ClickGuiScreen.searchQuery.isNotBlank() && getFilteredModules().isNotEmpty())) {
            for (modComp in getFilteredModules()) {
                if (modComp.charTyped(ch, modifiers)) {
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
