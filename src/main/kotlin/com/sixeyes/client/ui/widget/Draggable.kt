package com.sixeyes.client.ui.widget

import com.google.gson.annotations.Expose
import com.google.gson.annotations.SerializedName
import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.mc
import com.sixeyes.module.modules.render.InterfaceModule
import kotlin.math.abs

class Draggable(
    @Expose @SerializedName("name") val name: String,
    initialX: Float,
    initialY: Float
) {
    @Expose @SerializedName("x") var x: Float = initialX
    @Expose @SerializedName("y") var y: Float = initialY
    @Expose @SerializedName("anchor") var anchorName: String = Anchor.TOP_LEFT.id
    @Expose @SerializedName("offsetX") var offsetX: Float = initialX
    @Expose @SerializedName("offsetY") var offsetY: Float = initialY

    var width: Float = 0f
    var height: Float = 0f

    var dragging: Boolean = false
    private var startX: Float = 0f
    private var startY: Float = 0f

    private var lastScreenW: Float = 0f
    private var lastScreenH: Float = 0f

    val anchor: Anchor
        get() = Anchor.fromId(anchorName)

    fun normaliseX(): Float =
        mc.mouseHandler.getScaledXPos(mc.window).toFloat()

    fun normaliseY(): Float =
        mc.mouseHandler.getScaledYPos(mc.window).toFloat()

    fun isHovering(): Boolean {
        if (width <= 0f || height <= 0f) return false
        val mx = normaliseX()
        val my = normaliseY()
        val pad = 3f
        val x1 = minOf(x, x + width) - pad
        val x2 = maxOf(x, x + width) + pad
        val y1 = minOf(y, y + height) - pad
        val y2 = maxOf(y, y + height) + pad
        return mx in x1..x2 && my in y1..y2
    }

    fun startDrag() {
        if (dragging) return
        dragging = true
        startX = normaliseX() - x
        startY = normaliseY() - y
    }

    fun stopDrag() {
        if (dragging) {
            dragging = false
            updateAnchorAndOffset()
            clampToScreen()
            DraggableManager.save()
        }
    }

    fun updateAnchorAndOffset(explicitAnchor: Anchor? = null) {
        val window = runCatching { mc.window }.getOrNull() ?: return
        val screenW = window.guiScaledWidth.toFloat()
        val screenH = window.guiScaledHeight.toFloat()
        if (screenW <= 0f || screenH <= 0f) return

        val targetAnchor = explicitAnchor ?: Anchor.findClosest(screenW, screenH, x, y, width, height)
        anchorName = targetAnchor.id
        offsetX = targetAnchor.computeOffsetX(screenW, width, x)
        offsetY = targetAnchor.computeOffsetY(screenH, height, y)
        lastScreenW = screenW
        lastScreenH = screenH
    }

    fun setAnchor(newAnchor: Anchor) {
        updateAnchorAndOffset(newAnchor)
        DraggableManager.save()
    }

    fun applyPosition(targetX: Float, targetY: Float, explicitAnchor: Anchor? = null) {
        x = targetX
        y = targetY
        updateAnchorAndOffset(explicitAnchor)
        clampToScreen()
    }

    fun recomputeFromAnchor(screenW: Float, screenH: Float) {
        if (screenW <= 0f || screenH <= 0f) return
        x = anchor.computeAbsoluteX(screenW, width, offsetX)
        y = anchor.computeAbsoluteY(screenH, height, offsetY)
        clampToScreen()
        lastScreenW = screenW
        lastScreenH = screenH
    }

    fun onDraw() {
        val window = runCatching { mc.window }.getOrNull()
        if (window != null && !dragging) {
            val screenW = window.guiScaledWidth.toFloat()
            val screenH = window.guiScaledHeight.toFloat()
            if (screenW > 0f && screenH > 0f) {
                if (lastScreenW != screenW || lastScreenH != screenH) {
                    if (lastScreenW > 0f && lastScreenH > 0f) {
                        recomputeFromAnchor(screenW, screenH)
                    } else {
                        lastScreenW = screenW
                        lastScreenH = screenH
                    }
                }
            }
        }

        if (!DraggableManager.isDragAllowed()) {
            if (dragging) {
                stopDrag()
            }
            return
        }

        if (dragging) {
            var targetX = normaliseX() - startX
            var targetY = normaliseY() - startY

            if (InterfaceModule.gridSnap) {
                val win = mc.window
                val screenW = win.guiScaledWidth.toFloat()
                val screenH = win.guiScaledHeight.toFloat()
                val snapDist = 4.5f
                val gridSize = InterfaceModule.gridSize.coerceAtLeast(6f)

                var snappedX = false
                var snappedY = false

                // 1. Center of screen snap
                val centerX = screenW / 2f
                val centerY = screenH / 2f

                if (abs((targetX + width / 2f) - centerX) <= snapDist) {
                    targetX = centerX - width / 2f
                    GridRenderer.activeSnapX = centerX
                    snappedX = true
                } else if (abs(targetX - centerX) <= snapDist) {
                    targetX = centerX
                    GridRenderer.activeSnapX = centerX
                    snappedX = true
                } else if (abs((targetX + width) - centerX) <= snapDist) {
                    targetX = centerX - width
                    GridRenderer.activeSnapX = centerX
                    snappedX = true
                }

                if (abs((targetY + height / 2f) - centerY) <= snapDist) {
                    targetY = centerY - height / 2f
                    GridRenderer.activeSnapY = centerY
                    snappedY = true
                } else if (abs(targetY - centerY) <= snapDist) {
                    targetY = centerY
                    GridRenderer.activeSnapY = centerY
                    snappedY = true
                } else if (abs((targetY + height) - centerY) <= snapDist) {
                    targetY = centerY - height
                    GridRenderer.activeSnapY = centerY
                    snappedY = true
                }

                // 2. Safe margin snap (3px)
                val margin = 3f
                if (!snappedX) {
                    if (abs(targetX - margin) <= snapDist) {
                        targetX = margin
                        GridRenderer.activeSnapX = margin
                        snappedX = true
                    } else if (abs((targetX + width) - (screenW - margin)) <= snapDist) {
                        targetX = screenW - width - margin
                        GridRenderer.activeSnapX = screenW - margin
                        snappedX = true
                    }
                }

                if (!snappedY) {
                    if (abs(targetY - margin) <= snapDist) {
                        targetY = margin
                        GridRenderer.activeSnapY = margin
                        snappedY = true
                    } else if (abs((targetY + height) - (screenH - margin)) <= snapDist) {
                        targetY = screenH - height - margin
                        GridRenderer.activeSnapY = screenH - margin
                        snappedY = true
                    }
                }

                // 3. Widget-to-widget alignment snap
                if (!snappedX || !snappedY) {
                    for (other in DraggableManager.draggables.values) {
                        if (other === this || other.width <= 0f || other.height <= 0f) continue

                        if (!snappedX) {
                            if (abs(targetX - other.x) <= snapDist) {
                                targetX = other.x
                                GridRenderer.activeSnapX = other.x
                                snappedX = true
                            } else if (abs((targetX + width) - (other.x + other.width)) <= snapDist) {
                                targetX = other.x + other.width - width
                                GridRenderer.activeSnapX = other.x + other.width
                                snappedX = true
                            } else if (abs(targetX - (other.x + other.width + margin)) <= snapDist) {
                                targetX = other.x + other.width + margin
                                GridRenderer.activeSnapX = targetX
                                snappedX = true
                            } else if (abs((targetX + width) - (other.x - margin)) <= snapDist) {
                                targetX = other.x - margin - width
                                GridRenderer.activeSnapX = other.x - margin
                                snappedX = true
                            }
                        }

                        if (!snappedY) {
                            if (abs(targetY - other.y) <= snapDist) {
                                targetY = other.y
                                GridRenderer.activeSnapY = other.y
                                snappedY = true
                            } else if (abs((targetY + height) - (other.y + other.height)) <= snapDist) {
                                targetY = other.y + other.height - height
                                GridRenderer.activeSnapY = other.y + other.height
                                snappedY = true
                            } else if (abs(targetY - (other.y + other.height + margin)) <= snapDist) {
                                targetY = other.y + other.height + margin
                                GridRenderer.activeSnapY = targetY
                                snappedY = true
                            } else if (abs((targetY + height) - (other.y - margin)) <= snapDist) {
                                targetY = other.y - margin - height
                                GridRenderer.activeSnapY = other.y - margin
                                snappedY = true
                            }
                        }
                    }
                }

                // 4. Grid division snap
                if (!snappedX) {
                    val nearestGridX = kotlin.math.round(targetX / gridSize) * gridSize
                    if (abs(targetX - nearestGridX) <= snapDist * 0.75f) {
                        targetX = nearestGridX
                    }
                }

                if (!snappedY) {
                    val nearestGridY = kotlin.math.round(targetY / gridSize) * gridSize
                    if (abs(targetY - nearestGridY) <= snapDist * 0.75f) {
                        targetY = nearestGridY
                    }
                }
            }

            x = targetX
            y = targetY
            clampToScreen()
        }
    }

    fun onClick(button: Int) {
        if (isLeftClick(button) && DraggableManager.isDragAllowed() && isHovering()) {
            startDrag()
        }
    }

    fun onRelease(button: Int) {
        if (isLeftClick(button) && dragging) {
            stopDrag()
        }
    }

    fun clampToScreen() {
        val margin = 2f
        val window = runCatching { mc.window }.getOrNull() ?: return
        val screenW = window.guiScaledWidth.toFloat()
        val screenH = window.guiScaledHeight.toFloat()

        if (width > 0f && height > 0f && screenW > 0f && screenH > 0f) {
            val maxX = maxOf(margin, screenW - width - margin)
            val maxY = maxOf(margin, screenH - height - margin)
            x = x.coerceIn(margin, maxX)
            y = y.coerceIn(margin, maxY)
        }
    }

    companion object {
        fun isLeftClick(button: Int): Boolean =
            button == 0 || button == 1 || button == InputConstants.MOUSE_BUTTON_LEFT
    }
}
