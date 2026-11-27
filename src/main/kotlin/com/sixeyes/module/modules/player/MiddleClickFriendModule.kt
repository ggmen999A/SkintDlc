package com.sixeyes.module.modules.player

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.notification.NotificationType
import com.sixeyes.client.util.rotation.RayTraceUtil
import com.sixeyes.event.events.KeyPressEvent
import com.sixeyes.module.Module
import com.sixeyes.module.setting.KeybindSetting
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.EntityHitResult
import sweetie.evaware.flora.api.Commando

/**
 * MiddleClickFriend module: Quick middle-click (or custom button) to add or remove
 * target crosshair player from the client's friend list.
 */
object MiddleClickFriendModule : Module(
    name = "MiddleClickFriend",
    category = PLAYER,
    description = "Quick middle-click to add or remove players from your friend list",
    subCategory = SubCategory.PLAYER_ACTION
) {
    val button by keybind(
        name = "Button",
        value = KeybindSetting.encodeMouseButton(2), // MMB
        description = "Mouse button or key to toggle friend status"
    )

    val cancelEvent by boolean(
        name = "Cancel Action",
        value = true,
        description = "Cancel vanilla pick-block action when targeting an entity"
    )

    val raytraceReach by number(
        name = "Raytrace Reach",
        value = 5.0,
        min = 3.0,
        max = 7.0,
        step = 0.5,
        precision = 1,
        unit = "blocks",
        description = "Maximum distance to detect players under crosshair"
    )

    val sound by boolean(
        name = "Play Sound",
        value = true,
        description = "Play feedback sound on add/remove"
    )

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (!inGame || currentScreen != null) return
        if (event.action != InputConstants.PRESS) return
        if (event.key != button) return

        safeRun {
            val target = findTargetPlayer() ?: return@safeRun

            val name = target.gameProfile.name?.takeIf { it.isNotBlank() } ?: target.name.string
            if (name.isBlank()) return@safeRun

            if (FriendManager.isFriend(name)) {
                FriendManager.removeFriend(name)
                NotificationManager.show(
                    title = "Friend Removed",
                    message = "Removed $name from friend list",
                    type = NotificationType.WARNING
                )
                playFeedbackSound(pitch = 0.85f)
            } else {
                FriendManager.addFriend(name)
                NotificationManager.show(
                    title = "Friend Added",
                    message = "Added $name to friend list",
                    type = NotificationType.SUCCESS
                )
                playFeedbackSound(pitch = 1.15f)
            }

            if (cancelEvent) {
                event.cancel = true
            }
        }
    }

    private fun findTargetPlayer(): Player? {
        val localPlayer = mc.player ?: return null

        // 1. Direct crosshair pick entity
        val crosshairEntity = mc.crosshairPickEntity
        if (crosshairEntity is Player && crosshairEntity != localPlayer) {
            return crosshairEntity
        }

        // 2. Crosshair raytrace result
        val hit = mc.hitResult
        if (hit is EntityHitResult && hit.entity is Player && hit.entity != localPlayer) {
            return hit.entity as Player
        }

        // 3. Fallback raytrace through level players
        val level = mc.level ?: return null
        for (otherPlayer in level.players()) {
            if (otherPlayer == localPlayer) continue
            if (localPlayer.distanceTo(otherPlayer) > raytraceReach) continue
            if (RayTraceUtil.isLookingAtEntity(otherPlayer, range = raytraceReach, throughWalls = false)) {
                return otherPlayer
            }
        }

        return null
    }

    private fun playFeedbackSound(pitch: Float) {
        if (!sound) return
        runCatching {
            Minecraft.getInstance().soundManager.play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch)
            )
        }
    }
}
