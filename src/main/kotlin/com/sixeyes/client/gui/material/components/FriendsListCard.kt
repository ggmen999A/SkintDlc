package com.sixeyes.client.gui.material.components

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.ui.title.LucideIcons
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.ScissorUtil
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.module.modules.render.ClickGuiModule
import org.joml.Matrix4f
import kotlin.math.max

object FriendsListCard {

    var x: Float = 14f
    var y: Float = 196f
    val width: Float = 116f
    val height: Float = 152f

    private var isDragging = false
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f

    var isHovered = false
        private set
    private var isCloseHovered = false

    var inputText: String = ""
    var isInputFocused: Boolean = false
    private var scrollOffset: Float = 0f

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (!ClickGuiModule.showFriendsList) return false
        if (button != 0) return false

        val closeW = 14f
        val closeH = 14f
        val closeX = x + width - closeW - 6f
        val closeY = y + 5f

        // 1. Close button click
        if (mouseX >= closeX && mouseX <= closeX + closeW && mouseY >= closeY && mouseY <= closeY + closeH) {
            ClickGuiModule.showFriendsList = false
            return true
        }

        // 2. Input box click
        val inputH = 18f
        val inputY = y + height - inputH - 6f
        val inputX = x + 6f
        val inputW = width - 12f
        if (mouseX >= inputX && mouseX <= inputX + inputW && mouseY >= inputY && mouseY <= inputY + inputH) {
            isInputFocused = true
            // If user clicked the [+] button on the right side of the input field
            val plusBtnW = 16f
            val plusBtnX = inputX + inputW - plusBtnW
            if (mouseX >= plusBtnX) {
                commitAddFriend()
            }
            return true
        } else {
            isInputFocused = false
        }

        // 3. Check delete button on friend list items
        val friends = FriendManager.getFriends().toList()
        val itemH = 16f
        val listY = y + 28f
        val listH = height - 28f - inputH - 10f

        if (mouseX >= x && mouseX <= x + width && mouseY >= listY && mouseY <= listY + listH) {
            var curY = listY - scrollOffset
            for (friend in friends) {
                val delBtnW = 14f
                val delBtnX = x + width - delBtnW - 8f
                if (mouseY >= curY && mouseY <= curY + itemH) {
                    if (mouseX >= delBtnX && mouseX <= delBtnX + delBtnW) {
                        FriendManager.removeFriend(friend)
                        NotificationManager.show("Friends", "Removed '$friend'")
                        return true
                    }
                }
                curY += itemH
            }
            return true
        }

        // 4. Header drag start
        if (mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + 26f) {
            isDragging = true
            dragOffsetX = (mouseX - x).toFloat()
            dragOffsetY = (mouseY - y).toFloat()
            return true
        }

        return false
    }

    fun mouseReleased(button: Int): Boolean {
        if (button == 0 && isDragging) {
            isDragging = false
            return true
        }
        return false
    }

    fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, screenW: Float, screenH: Float): Boolean {
        if (isDragging) {
            x = (mouseX.toFloat() - dragOffsetX).coerceIn(4f, max(4f, screenW - width - 4f))
            y = (mouseY.toFloat() - dragOffsetY).coerceIn(4f, max(4f, screenH - height - 4f))
            return true
        }
        return false
    }

    fun mouseScrolled(mouseX: Double, mouseY: Double, scrollY: Double): Boolean {
        if (!ClickGuiModule.showFriendsList) return false
        if (mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height) {
            val friends = FriendManager.getFriends()
            val totalH = friends.size * 16f
            val visibleH = height - 28f - 26f
            val maxScroll = max(0f, totalH - visibleH)
            scrollOffset = (scrollOffset - scrollY.toFloat() * 12f).coerceIn(0f, maxScroll)
            return true
        }
        return false
    }

    fun keyPressed(keyCode: Int): Boolean {
        if (!isInputFocused) return false

        when (keyCode) {
            InputConstants.KEY_ESCAPE -> {
                isInputFocused = false
                return true
            }
            InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                commitAddFriend()
                return true
            }
            InputConstants.KEY_BACKSPACE -> {
                if (inputText.isNotEmpty()) {
                    inputText = inputText.dropLast(1)
                }
                return true
            }
        }
        return false
    }

    fun charTyped(ch: Char): Boolean {
        if (!isInputFocused) return false
        if (ch.isLetterOrDigit() || ch == '_' || ch == '-') {
            if (inputText.length < 16) {
                inputText += ch
                return true
            }
        }
        return false
    }

    private fun commitAddFriend() {
        val name = inputText.trim()
        if (name.isNotEmpty()) {
            if (FriendManager.isFriend(name)) {
                NotificationManager.show("Friends", "'$name' is already a friend!")
            } else {
                if (FriendManager.addFriend(name)) {
                    NotificationManager.show("Friends", "Added '$name' to friends!")
                    inputText = ""
                }
            }
        }
        isInputFocused = false
    }

    fun render(matrix: Matrix4f, mouseX: Int, mouseY: Int, dt: Float) {
        if (!ClickGuiModule.showFriendsList) return

        isHovered = mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height
        val closeW = 14f
        val closeH = 14f
        val closeX = x + width - closeW - 6f
        val closeY = y + 5f
        isCloseHovered = mouseX >= closeX && mouseX <= closeX + closeW && mouseY >= closeY && mouseY <= closeY + closeH

        val palette = M3Theme.current
        val pAlpha = ClickGuiModule.panelAlpha.toInt().coerceIn(40, 255)
        val retroNewYear = UIColors.isRetroNewYear
        val cardBg = palette.surfaceContainer.alpha((pAlpha * 0.95f).toInt())
        val borderCol = if (isHovered) {
            if (retroNewYear) UIColors.festiveGold.with(a = 180) else palette.primary.with(a = 160)
        } else {
            if (retroNewYear) UIColors.festiveGold.with(a = 60) else palette.outlineVariant.with(a = 60)
        }

        // 1. Frosted Container Card
        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = x,
            y = y,
            width = width,
            height = height,
            color = cardBg,
            radius = 7f,
            borderWidth = 1f,
            borderColor = borderCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 2. Header Strip
        val headerH = 24f
        RenderUtils.roundedRect(
            matrix = matrix,
            x = x + 1f,
            y = y + 1f,
            width = width - 2f,
            height = headerH,
            radius = 6f,
            color = palette.surfaceContainerHighest.alpha((pAlpha * 0.6f).toInt()),
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        val friends = FriendManager.getFriends().toList()

        // Users Icon
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.USERS,
            x = x + 8f,
            y = y + 6f,
            size = 12f,
            color = if (retroNewYear) UIColors.festiveGold else palette.primary,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // Title
        Fonts.google_sans_medium.drawString(
            matrix = matrix,
            text = "Friend List: ${friends.size}",
            x = x + 24f,
            y = y + 7f,
            size = 8f,
            color = palette.onSurface,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )

        // Close button [x]
        val closeIconCol = if (isCloseHovered) Color4b(255, 90, 90, 255) else palette.onSurfaceVariant.with(a = 140)
        LucideIcons.draw(
            matrix = matrix,
            codepoint = LucideIcons.X,
            x = closeX + 2f,
            y = closeY + 2f,
            size = 10f,
            color = closeIconCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // 3. Friends List / Empty State
        val inputH = 18f
        val listY = y + headerH + 4f
        val listH = height - headerH - inputH - 12f

        if (friends.isEmpty()) {
            val emptyCol = palette.onSurfaceVariant.with(a = 150)
            Fonts.google_sans_medium.drawCenteredString(
                matrix = matrix,
                text = "You DeadInside(",
                centerX = x + width * 0.5f,
                y = listY + listH * 0.35f,
                size = 8.5f,
                color = if (retroNewYear) UIColors.festiveGold.with(a = 180) else palette.primary.with(a = 200),
                shadow = false,
                pipeline = ClientRenderPipeline.WINDOW_TEXT
            )
            Fonts.google_sans_regular.drawCenteredString(
                matrix = matrix,
                text = "No friends added",
                centerX = x + width * 0.5f,
                y = listY + listH * 0.35f + 11f,
                size = 7f,
                color = emptyCol,
                shadow = false,
                pipeline = ClientRenderPipeline.WINDOW_TEXT
            )
        } else {
            // Scissor clipped list
            ScissorUtil.start(x + 4f, listY, width - 8f, listH)
            try {
                var itemY = listY - scrollOffset
                for (friend in friends) {
                    if (itemY + 16f >= listY && itemY <= listY + listH) {
                        val isItemHovered = mouseX >= x + 4f && mouseX <= x + width - 4f &&
                                mouseY >= itemY && mouseY <= itemY + 15f

                        if (isItemHovered) {
                            RenderUtils.roundedRect(
                                matrix = matrix,
                                x = x + 5f,
                                y = itemY,
                                width = width - 10f,
                                height = 15f,
                                radius = 3f,
                                color = palette.surfaceContainerHighest.alpha(90),
                                pipeline = ClientRenderPipeline.WINDOW_RECT
                            )
                        }

                        // Friend icon
                        LucideIcons.draw(
                            matrix = matrix,
                            codepoint = LucideIcons.USER,
                            x = x + 8f,
                            y = itemY + 3f,
                            size = 9f,
                            color = palette.onSurfaceVariant.with(a = 160),
                            pipeline = ClientRenderPipeline.WINDOW_RECT
                        )

                        // Friend name
                        val font = Fonts.google_sans_regular
                        val maxNameW = width - 38f
                        val display = if (font.width(friend, 7.5f) > maxNameW) friend.take(9) + ".." else friend
                        font.drawString(
                            matrix = matrix,
                            text = display,
                            x = x + 20f,
                            y = itemY + 3.5f,
                            size = 7.5f,
                            color = palette.onSurface,
                            shadow = false,
                            pipeline = ClientRenderPipeline.WINDOW_TEXT
                        )

                        // Delete button [x]
                        val delBtnW = 12f
                        val delBtnX = x + width - delBtnW - 8f
                        val isDelHovered = mouseX >= delBtnX && mouseX <= delBtnX + delBtnW &&
                                mouseY >= itemY && mouseY <= itemY + 15f
                        val delCol = if (isDelHovered) Color4b(255, 75, 75, 255) else palette.onSurfaceVariant.with(a = 100)

                        LucideIcons.draw(
                            matrix = matrix,
                            codepoint = LucideIcons.X,
                            x = delBtnX,
                            y = itemY + 3.5f,
                            size = 8f,
                            color = delCol,
                            pipeline = ClientRenderPipeline.WINDOW_RECT
                        )
                    }
                    itemY += 16f
                }
            } finally {
                ScissorUtil.end()
            }
        }

        // 4. Input Box at Bottom
        val inputY = y + height - inputH - 6f
        val inputX = x + 6f
        val inputW = width - 12f

        val inputBorderCol = if (isInputFocused) {
            if (retroNewYear) UIColors.festiveGold.with(a = 210) else palette.primary
        } else palette.outlineVariant.with(a = 80)

        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = inputX,
            y = inputY,
            width = inputW,
            height = inputH,
            color = palette.surfaceContainerLowest.alpha(180),
            radius = 4f,
            borderWidth = 1f,
            borderColor = inputBorderCol,
            pipeline = ClientRenderPipeline.WINDOW_RECT
        )

        // Input text / placeholder
        val textX = inputX + 6f
        val textY = inputY + 4.5f
        if (inputText.isEmpty() && !isInputFocused) {
            Fonts.google_sans_regular.drawString(
                matrix = matrix,
                text = "+ Add friend...",
                x = textX,
                y = textY,
                size = 7f,
                color = palette.onSurfaceVariant.with(a = 110),
                shadow = false,
                pipeline = ClientRenderPipeline.WINDOW_TEXT
            )
        } else {
            val cursor = if (isInputFocused && (System.currentTimeMillis() / 450) % 2 == 0L) "_" else ""
            Fonts.google_sans_medium.drawString(
                matrix = matrix,
                text = inputText + cursor,
                x = textX,
                y = textY,
                size = 7.5f,
                color = palette.onSurface,
                shadow = false,
                pipeline = ClientRenderPipeline.WINDOW_TEXT
            )
        }

        // Plus icon button
        val plusX = inputX + inputW - 14f
        val isPlusHovered = mouseX >= plusX && mouseX <= inputX + inputW && mouseY >= inputY && mouseY <= inputY + inputH
        val plusCol = if (isPlusHovered) {
            if (retroNewYear) UIColors.festiveGold else palette.primary
        } else palette.onSurfaceVariant.with(a = 140)

        Fonts.google_sans_bold.drawString(
            matrix = matrix,
            text = "+",
            x = plusX + 2f,
            y = inputY + 3.5f,
            size = 9.5f,
            color = plusCol,
            shadow = false,
            pipeline = ClientRenderPipeline.WINDOW_TEXT
        )
    }
}
