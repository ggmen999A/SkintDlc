package com.sixeyes.client.ui.widget

import com.sixeyes.client.extensions.mc
import java.util.ArrayDeque
import java.util.Deque

/**
 * Manages Undo / Redo history for HUD widget layout edits.
 */
class HudHistory {
    data class DragSnapshot(
        val x: Float,
        val y: Float,
        val anchor: String,
        val offsetX: Float,
        val offsetY: Float
    )

    data class StateSnapshot(
        val positions: Map<String, DragSnapshot>,
        val enabledWidgets: Set<String>
    )

    private val undoStack: Deque<StateSnapshot> = ArrayDeque()
    private val redoStack: Deque<StateSnapshot> = ArrayDeque()
    private var pending: StateSnapshot? = null

    companion object {
        fun capture(): StateSnapshot {
            val positions = DraggableManager.draggables.mapValues { (_, d) ->
                DragSnapshot(d.x, d.y, d.anchorName, d.offsetX, d.offsetY)
            }
            val enabled = WidgetManager.widgets.filter { it.isEnabled }.map { it.name }.toSet()
            return StateSnapshot(positions, enabled)
        }

        fun restore(snapshot: StateSnapshot) {
            val window = runCatching { mc.window }.getOrNull()
            val screenW = window?.guiScaledWidth?.toFloat() ?: 0f
            val screenH = window?.guiScaledHeight?.toFloat() ?: 0f

            for ((name, data) in snapshot.positions) {
                val drag = DraggableManager.draggables[name] ?: continue
                drag.anchorName = data.anchor
                drag.offsetX = data.offsetX
                drag.offsetY = data.offsetY
                if (screenW > 0f && screenH > 0f) {
                    drag.recomputeFromAnchor(screenW, screenH)
                } else {
                    drag.x = data.x
                    drag.y = data.y
                }
            }
            DraggableManager.save()
        }
    }

    fun begin() {
        if (pending == null) {
            pending = capture()
        }
    }

    fun end() {
        val before = pending ?: return
        pending = null
        val after = capture()
        if (before != after) {
            redoStack.clear()
            undoStack.push(before)
            while (undoStack.size > 50) {
                undoStack.removeLast()
            }
        }
    }

    fun record(before: StateSnapshot) {
        val after = capture()
        if (before != after) {
            redoStack.clear()
            undoStack.push(before)
            while (undoStack.size > 50) {
                undoStack.removeLast()
            }
        }
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        val current = capture()
        val previous = undoStack.pop()
        redoStack.push(current)
        restore(previous)
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        val current = capture()
        val next = redoStack.pop()
        undoStack.push(current)
        restore(next)
        return true
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        pending = null
    }
}
