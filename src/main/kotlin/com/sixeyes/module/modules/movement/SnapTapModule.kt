package com.sixeyes.module.modules.movement

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.KeyPressEvent
import com.sixeyes.module.Module
import net.minecraft.client.KeyMapping
import net.minecraft.client.player.ClientInput
import net.minecraft.world.entity.player.Input
import net.minecraft.world.phys.Vec2
import sweetie.evaware.flora.api.Commando

/**
 * SnapTapModule (SOCD Cleaner / Snappy Tappy):
 * Eliminates movement counter-strafing deadzones by giving priority to the key
 * pressed most recently on each axis (A/D and optional W/S).
 * Ported & adapted from Krypton (Radium) client.
 */
object SnapTapModule : Module(
    name = "SnapTap",
    category = MOVEMENT,
    description = "Hardware SOCD cleaner that prioritizes the most recently pressed movement key for instant strafing",
    subCategory = SubCategory.BASIC
) {
    val forwardBackward by boolean(
        name = "Forward / Back",
        value = true,
        description = "Apply SnapTap priority to W/S keys in addition to A/D"
    )

    var leftPressTime: Long = 0L
        private set
    var rightPressTime: Long = 0L
        private set
    var forwardPressTime: Long = 0L
        private set
    var backwardPressTime: Long = 0L
        private set

    override fun onEnable() {
        resetTimes()
    }

    override fun onDisable() {
        resetTimes()
    }

    override fun reset() {
        resetTimes()
    }

    private fun resetTimes() {
        leftPressTime = 0L
        rightPressTime = 0L
        forwardPressTime = 0L
        backwardPressTime = 0L
    }

    private fun matchesKey(mapping: KeyMapping, key: Int): Boolean {
        if (mapping.isUnbound) return false
        return mapping.key.value == key
    }

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (!isEnabled()) return
        val options = mc.options

        val now = System.currentTimeMillis()

        if (event.action == 1) { // GLFW_PRESS
            if (matchesKey(options.keyLeft, event.key)) {
                leftPressTime = now
            } else if (matchesKey(options.keyRight, event.key)) {
                rightPressTime = now
            } else if (matchesKey(options.keyUp, event.key)) {
                forwardPressTime = now
            } else if (matchesKey(options.keyDown, event.key)) {
                backwardPressTime = now
            }
        } else if (event.action == 0) { // GLFW_RELEASE
            if (matchesKey(options.keyLeft, event.key)) {
                leftPressTime = 0L
            } else if (matchesKey(options.keyRight, event.key)) {
                rightPressTime = 0L
            } else if (matchesKey(options.keyUp, event.key)) {
                forwardPressTime = 0L
            } else if (matchesKey(options.keyDown, event.key)) {
                backwardPressTime = 0L
            }
        }
    }

    private fun calculateImpulse(positive: Boolean, negative: Boolean): Float = when {
        positive == negative -> 0.0f
        positive -> 1.0f
        else -> -1.0f
    }

    fun onInputUpdate(input: ClientInput) {
        if (!isEnabled() || !inGame) return
        val options = mc.options

        // Fallback safety to keep key states synchronized even if release events are missed (e.g. GUI/Alt-Tab)
        val now = System.currentTimeMillis()
        if (MoveUtil.isKeyPressed(options.keyLeft)) {
            if (leftPressTime == 0L) leftPressTime = now
        } else {
            leftPressTime = 0L
        }

        if (MoveUtil.isKeyPressed(options.keyRight)) {
            if (rightPressTime == 0L) rightPressTime = now
        } else {
            rightPressTime = 0L
        }

        if (forwardBackward) {
            if (MoveUtil.isKeyPressed(options.keyUp)) {
                if (forwardPressTime == 0L) forwardPressTime = now
            } else {
                forwardPressTime = 0L
            }

            if (MoveUtil.isKeyPressed(options.keyDown)) {
                if (backwardPressTime == 0L) backwardPressTime = now
            } else {
                backwardPressTime = 0L
            }
        }

        val keys = input.keyPresses
        var left = keys.left()
        var right = keys.right()
        var forward = keys.forward()
        var backward = keys.backward()

        // Strafe resolution: A & D
        if (left && right) {
            if (leftPressTime > rightPressTime) {
                right = false
            } else if (rightPressTime > leftPressTime) {
                left = false
            }
        }

        // Forward / Backward resolution: W & S
        if (forwardBackward && forward && backward) {
            if (forwardPressTime > backwardPressTime) {
                backward = false
            } else if (backwardPressTime > forwardPressTime) {
                forward = false
            }
        }

        if (left != keys.left() || right != keys.right() || forward != keys.forward() || backward != keys.backward()) {
            input.keyPresses = Input(
                forward,
                backward,
                left,
                right,
                keys.jump(),
                keys.shift(),
                keys.sprint()
            )
            val f = calculateImpulse(forward, backward)
            val g = calculateImpulse(left, right)
            input.moveVector = if (f != 0f || g != 0f) Vec2(g, f).normalized() else Vec2.ZERO
        }
    }
}
