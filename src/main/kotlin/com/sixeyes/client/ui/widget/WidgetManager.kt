package com.sixeyes.client.ui.widget

import com.sixeyes.client.listener.listeners.RenderListener
import com.sixeyes.client.ui.widget.overlay.*
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.module.modules.render.InterfaceModule
import org.joml.Matrix4f

object WidgetManager {
    val widgets = ArrayList<Widget>()
    private var initialized = false

    fun load() {
        if (initialized) return
        register(
            WatermarkWidget(),
            KeybindsWidget(),
            PotionsWidget(),
            StaffsWidget(),
            CooldownsWidget(),
            ArmorWidget(),
            TargetInfoWidget(),
            StatusBarWidget(),
            IslandWidget(),
            FPSWidget(),
            BPSWidget(),
            XYZWidget(),
            SessionStatsWidget()
        )
        DraggableManager.load()
        initialized = true
    }

    fun register(vararg widgetArray: Widget) {
        widgets.addAll(widgetArray)
    }

    fun render(matrix: Matrix4f) {
        if (!initialized) load()

        DraggableManager.onDraw()

        GridRenderer.render(matrix)

        if (InterfaceModule.isEnabled()) {
            val skipArmorInOpenGL = RenderListener.isOpenGLActive() && RenderUtils.currentGraphics == null
            for (widget in widgets) {
                if (widget.isEnabled) {
                    if (widget is ArmorWidget && skipArmorInOpenGL) {
                        continue
                    }
                    widget.render(matrix)
                }
            }
        }
    }

    fun renderArmorWidget(matrix: Matrix4f) {
        renderEquipmentOverlays(matrix)
    }

    fun renderEquipmentOverlays(matrix: Matrix4f) {
        if (!initialized) load()
        if (!InterfaceModule.isEnabled()) return
        DraggableManager.onDraw()
        for (widget in widgets) {
            if (widget.isEnabled) {
                if (widget is ArmorWidget) {
                    widget.render(matrix)
                } else if (widget is TargetInfoWidget) {
                    widget.renderEquipment(matrix)
                }
            }
        }
    }
}
