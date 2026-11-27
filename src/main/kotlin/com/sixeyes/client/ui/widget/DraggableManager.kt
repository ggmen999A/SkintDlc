package com.sixeyes.client.ui.widget

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import com.sixeyes.client.extensions.isHudEditing
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.ClickGuiScreen
import com.sixeyes.module.modules.render.ClickGuiModule
import com.sixeyes.module.modules.render.InterfaceModule
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object DraggableManager {
    val draggables = LinkedHashMap<String, Draggable>()
    private val loadedPositions = HashMap<String, LoadedPosition>()
    private val configFile = File(mc.gameDirectory, "config/sixeyes/drags.json")
    private val gson = GsonBuilder().setPrettyPrinting().excludeFieldsWithoutExposeAnnotation().create()

    private data class LoadedPosition(
        val x: Float,
        val y: Float,
        val anchor: String?,
        val offsetX: Float?,
        val offsetY: Float?
    )

    fun create(name: String, x: Float, y: Float): Draggable {
        val loaded = loadedPositions[name]
        val initialX = loaded?.x ?: x
        val initialY = loaded?.y ?: y
        val drag = draggables.computeIfAbsent(name) { Draggable(name, initialX, initialY) }
        if (loaded != null) {
            if (loaded.anchor != null) {
                drag.anchorName = loaded.anchor
                drag.offsetX = loaded.offsetX ?: initialX
                drag.offsetY = loaded.offsetY ?: initialY
            } else {
                drag.updateAnchorAndOffset()
            }
        }
        return drag
    }

    fun isDragAllowed(): Boolean {
        if (InterfaceModule.locked) return false
        return isHudEditing
    }

    fun resetDragging() {
        var any = false
        for (drag in draggables.values) {
            if (drag.dragging) {
                drag.dragging = false
                drag.updateAnchorAndOffset()
                drag.clampToScreen()
                any = true
            }
        }
        if (any) {
            save()
        }
    }

    fun onDraw() {
        if (isDragAllowed()) {
            draggables.values.forEach { it.onDraw() }
        } else {
            resetDragging()
        }
    }

    fun onClick(button: Int) {
        if (!isDragAllowed()) return
        if (!Draggable.isLeftClick(button)) return
        if (draggables.values.any { it.dragging }) return

        // In ClickGUI, prioritize clicking on panels
        val screen = mc.gui.screen()
        if (screen is ClickGuiScreen) {
            val window = mc.window
            val mx = mc.mouseHandler.getScaledXPos(window).toFloat()
            val my = mc.mouseHandler.getScaledYPos(window).toFloat()
            val onPanel = screen.panels.any { panel ->
                mx >= panel.x && mx <= panel.x + panel.width && my >= panel.y && my <= panel.y + panel.height
            }
            if (onPanel) return
        }

        // Iterate in reverse to pick topmost hovered draggable
        val list = draggables.values.toList()
        for (i in list.indices.reversed()) {
            val drag = list[i]
            if (drag.isHovering()) {
                drag.startDrag()
                break
            }
        }
    }

    fun onRelease(button: Int) {
        if (!Draggable.isLeftClick(button)) return
        for (drag in draggables.values) {
            if (drag.dragging) {
                drag.stopDrag()
            }
        }
    }

    fun save() {
        try {
            for (drag in draggables.values) {
                drag.clampToScreen()
            }
            configFile.parentFile?.mkdirs()
            val tempFile = File(configFile.parentFile, "drags.json.tmp")
            Files.writeString(tempFile.toPath(), gson.toJson(draggables))
            try {
                Files.move(tempFile.toPath(), configFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tempFile.toPath(), configFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            try {
                Files.writeString(configFile.toPath(), gson.toJson(draggables))
            } catch (_: Exception) {}
        }
    }

    fun load() {
        if (!configFile.exists()) return
        try {
            val json = Files.readString(configFile.toPath())
            val loaded: Map<String, Draggable>? = gson.fromJson(json, object : TypeToken<Map<String, Draggable>>() {}.type)
            if (loaded != null) {
                val window = runCatching { mc.window }.getOrNull()
                val screenW = window?.guiScaledWidth?.toFloat() ?: 0f
                val screenH = window?.guiScaledHeight?.toFloat() ?: 0f

                for ((key, loadedDrag) in loaded) {
                    loadedPositions[key] = LoadedPosition(
                        x = loadedDrag.x,
                        y = loadedDrag.y,
                        anchor = loadedDrag.anchorName,
                        offsetX = loadedDrag.offsetX,
                        offsetY = loadedDrag.offsetY
                    )
                    val current = draggables[key]
                    if (current != null) {
                        current.anchorName = loadedDrag.anchorName
                        current.offsetX = loadedDrag.offsetX
                        current.offsetY = loadedDrag.offsetY
                        if (screenW > 0f && screenH > 0f) {
                            current.recomputeFromAnchor(screenW, screenH)
                        } else {
                            current.x = loadedDrag.x
                            current.y = loadedDrag.y
                        }
                    }
                }
            }
        } catch (_: Exception) {}
    }

    fun applyPreset(preset: String) {
        val window = mc.window
        val screenW = window.guiScaledWidth.toFloat()
        val screenH = window.guiScaledHeight.toFloat()

        when (preset.lowercase()) {
            "competitive pvp", "pvp" -> {
                draggables["Watermark"]?.applyPosition(4f, 4f, Anchor.TOP_LEFT)
                draggables["Dynamic Island"]?.applyPosition((screenW - 140f) / 2f, 4f, Anchor.TOP_CENTER)
                draggables["Potions"]?.applyPosition(4f, 36f, Anchor.TOP_LEFT)
                draggables["Staffs"]?.applyPosition(screenW - 120f, 4f, Anchor.TOP_RIGHT)
                draggables["Cooldowns"]?.applyPosition(screenW - 120f, 65f, Anchor.TOP_RIGHT)
                draggables["Keybinds"]?.applyPosition(screenW - 120f, 135f, Anchor.TOP_RIGHT)
                draggables["Target info"]?.applyPosition((screenW - 158f) / 2f, screenH - 110f, Anchor.BOTTOM_CENTER)
                draggables["Armor"]?.applyPosition(screenW / 2f + 105f, screenH - 24f, Anchor.BOTTOM_CENTER)
                draggables["XYZ"]?.applyPosition(4f, screenH - 52f, Anchor.BOTTOM_LEFT)
                draggables["BPS"]?.applyPosition(4f, screenH - 36f, Anchor.BOTTOM_LEFT)
                draggables["FPS"]?.applyPosition(4f, screenH - 20f, Anchor.BOTTOM_LEFT)
                draggables["Status bar"]?.applyPosition(4f, screenH - 68f, Anchor.BOTTOM_LEFT)
                save()
            }
            "clean minimal", "clean", "minimalist" -> {
                draggables["Watermark"]?.applyPosition(4f, 4f, Anchor.TOP_LEFT)
                draggables["Dynamic Island"]?.applyPosition((screenW - 120f) / 2f, 4f, Anchor.TOP_CENTER)
                draggables["Potions"]?.applyPosition(4f, 36f, Anchor.TOP_LEFT)
                draggables["Target info"]?.applyPosition((screenW - 158f) / 2f, screenH - 100f, Anchor.BOTTOM_CENTER)
                draggables["Status bar"]?.applyPosition(4f, screenH - 20f, Anchor.BOTTOM_LEFT)
                draggables["Keybinds"]?.applyPosition(screenW - 120f, 4f, Anchor.TOP_RIGHT)
                save()
            }
            "default", "reset" -> {
                draggables["Watermark"]?.applyPosition(4f, 4f, Anchor.TOP_LEFT)
                draggables["Dynamic Island"]?.applyPosition((screenW - 130f) / 2f, 6f, Anchor.TOP_CENTER)
                draggables["Potions"]?.applyPosition(4f, 40f, Anchor.TOP_LEFT)
                draggables["Staffs"]?.applyPosition(screenW - 120f, 4f, Anchor.TOP_RIGHT)
                draggables["Cooldowns"]?.applyPosition(screenW - 120f, 70f, Anchor.TOP_RIGHT)
                draggables["Keybinds"]?.applyPosition(screenW - 120f, 140f, Anchor.TOP_RIGHT)
                draggables["Target info"]?.applyPosition(250f, 220f, Anchor.CENTER)
                draggables["Armor"]?.applyPosition(screenW / 2f + 100f, screenH - 30f, Anchor.BOTTOM_CENTER)
                draggables["Status bar"]?.applyPosition(4f, screenH - 20f, Anchor.BOTTOM_LEFT)
                draggables["XYZ"]?.applyPosition(4f, screenH - 56f, Anchor.BOTTOM_LEFT)
                draggables["BPS"]?.applyPosition(4f, screenH - 40f, Anchor.BOTTOM_LEFT)
                draggables["FPS"]?.applyPosition(4f, screenH - 24f, Anchor.BOTTOM_LEFT)
                save()
            }
        }
    }
}
