package com.sixeyes.client.util.render.entity

import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import net.minecraft.world.entity.LivingEntity

object EntityColorResolver {

    enum class ColorMode(val displayName: String) {
        CUSTOM("Custom"),
        DISTANCE("Distance"),
        HEALTH("Health"),
        THEME("Theme"),
        RAINBOW("Rainbow"),
        TEAM("Team")
    }

    private val DIST_CLOSE = Color4b(255, 75, 75, 230)
    private val DIST_MID = Color4b(255, 185, 50, 230)
    private val DIST_FAR = Color4b(100, 230, 100, 230)

    private val HP_LOW = Color4b(255, 75, 75, 235)
    private val HP_MID = Color4b(255, 185, 50, 235)
    private val HP_HIGH = Color4b(75, 230, 100, 235)

    fun resolve(
        entity: LivingEntity,
        dist: Float,
        mode: ColorMode,
        customColor: Color4b,
        friendColor: Color4b
    ): Color4b {
        if (FriendManager.isFriend(entity)) return friendColor

        return when (mode) {
            ColorMode.CUSTOM -> customColor
            ColorMode.DISTANCE -> getDistanceColor(dist)
            ColorMode.HEALTH -> {
                val maxHp = entity.maxHealth.coerceAtLeast(1f)
                val pct = (entity.health.coerceAtLeast(0f) / maxHp).coerceIn(0f, 1f)
                getHealthColor(pct)
            }
            ColorMode.THEME -> M3Theme.current.primary
            ColorMode.RAINBOW -> {
                val hue = ((System.currentTimeMillis() % 4000L) / 4000f + dist * 0.02f) % 1f
                Color4b.ofHSB(hue, 0.75f, 1.0f)
            }
            ColorMode.TEAM -> {
                val teamColor = entity.team?.color?.orElse(null)
                if (teamColor != null) {
                    Color4b.fullAlpha(teamColor.rgb())
                } else {
                    customColor
                }
            }
        }
    }

    fun getDistanceColor(distance: Float): Color4b = when {
        distance <= 8f -> DIST_CLOSE
        distance <= 20f -> DIST_CLOSE.interpolateTo(DIST_MID, ((distance - 8f) / 12f).toDouble())
        distance <= 45f -> DIST_MID.interpolateTo(DIST_FAR, ((distance - 20f) / 25f).toDouble())
        else -> DIST_FAR
    }

    fun getHealthColor(pct: Float): Color4b = when {
        pct >= 0.99f -> HP_HIGH
        pct >= 0.5f -> HP_MID.interpolateTo(HP_HIGH, ((pct - 0.5f) * 2f).toDouble())
        else -> HP_LOW.interpolateTo(HP_MID, (pct * 2f).toDouble())
    }
}
