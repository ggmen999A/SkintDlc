package com.sixeyes.client.ui.widget

/**
 * Anchor point for responsive HUD widget positioning across different
 * screen resolutions and GUI scales (e.g. 1080p, 1440p, 4K, GUI Scale 1-4).
 */
enum class Anchor(
    val id: String,
    val displayName: String,
    val pivotX: Float,
    val pivotY: Float
) {
    TOP_LEFT("top_left", "Top Left", 0f, 0f),
    TOP_CENTER("top_center", "Top Center", 0.5f, 0f),
    TOP_RIGHT("top_right", "Top Right", 1f, 0f),
    CENTER_LEFT("center_left", "Center Left", 0f, 0.5f),
    CENTER("center", "Center", 0.5f, 0.5f),
    CENTER_RIGHT("center_right", "Center Right", 1f, 0.5f),
    BOTTOM_LEFT("bottom_left", "Bottom Left", 0f, 1f),
    BOTTOM_CENTER("bottom_center", "Bottom Center", 0.5f, 1f),
    BOTTOM_RIGHT("bottom_right", "Bottom Right", 1f, 1f);

    /**
     * Computes the absolute X position on screen given current screen width,
     * widget width, and relative offset from anchor point.
     */
    fun computeAbsoluteX(screenW: Float, width: Float, offsetX: Float): Float {
        val anchorOriginX = screenW * pivotX
        return anchorOriginX - width * pivotX + offsetX
    }

    /**
     * Computes the absolute Y position on screen given current screen height,
     * widget height, and relative offset from anchor point.
     */
    fun computeAbsoluteY(screenH: Float, height: Float, offsetY: Float): Float {
        val anchorOriginY = screenH * pivotY
        return anchorOriginY - height * pivotY + offsetY
    }

    /**
     * Calculates the offset X from the anchor given the absolute X position.
     */
    fun computeOffsetX(screenW: Float, width: Float, absoluteX: Float): Float {
        val anchorOriginX = screenW * pivotX
        return absoluteX - (anchorOriginX - width * pivotX)
    }

    /**
     * Calculates the offset Y from the anchor given the absolute Y position.
     */
    fun computeOffsetY(screenH: Float, height: Float, absoluteY: Float): Float {
        val anchorOriginY = screenH * pivotY
        return absoluteY - (anchorOriginY - height * pivotY)
    }

    companion object {
        fun fromId(id: String?): Anchor {
            if (id == null) return TOP_LEFT
            return values().firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) } ?: TOP_LEFT
        }

        /**
         * Finds the closest anchor point based on widget center position on screen.
         */
        fun findClosest(screenW: Float, screenH: Float, x: Float, y: Float, width: Float, height: Float): Anchor {
            val safeW = screenW.coerceAtLeast(1f)
            val safeH = screenH.coerceAtLeast(1f)
            val cx = x + width * 0.5f
            val cy = y + height * 0.5f

            val normX = (cx / safeW).coerceIn(0f, 1f)
            val normY = (cy / safeH).coerceIn(0f, 1f)

            val px = when {
                normX < 0.33f -> 0
                normX > 0.67f -> 2
                else -> 1
            }
            val py = when {
                normY < 0.33f -> 0
                normY > 0.67f -> 2
                else -> 1
            }

            return when (py * 3 + px) {
                0 -> TOP_LEFT
                1 -> TOP_CENTER
                2 -> TOP_RIGHT
                3 -> CENTER_LEFT
                4 -> CENTER
                5 -> CENTER_RIGHT
                6 -> BOTTOM_LEFT
                7 -> BOTTOM_CENTER
                else -> BOTTOM_RIGHT
            }
        }
    }
}
