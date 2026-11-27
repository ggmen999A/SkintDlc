package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.module.Module
import net.minecraft.core.Holder
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.effect.MobEffects

object NoRenderModule : Module(
    name = "NoRender",
    category = RENDER,
    description = "Hides fire overlay, blindness, nausea, portal overlay, totem pop, or hurtcam",
    subCategory = SubCategory.COSMETIC
) {
    val fire by boolean(
        name = "Fire Overlay",
        value = true,
        description = "Hides on-screen fire overlay when burning"
    )

    val hurtCam by boolean(
        name = "Hurt Camera",
        value = true,
        description = "Removes camera wobble / shake when taking damage"
    )

    val blindness by boolean(
        name = "Blindness / Darkness",
        value = true,
        description = "Removes blindness and darkness visual fog"
    )

    val nausea by boolean(
        name = "Nausea / Wobble",
        value = true,
        description = "Removes screen distortion and nausea wobble"
    )

    val portal by boolean(
        name = "Portal Overlay",
        value = true,
        description = "Hides nether portal screen overlay"
    )

    val totem by boolean(
        name = "Totem Animation",
        value = true,
        description = "Hides totem of undying activation animation"
    )

    val scoreboard by boolean(
        name = "Scoreboard",
        value = false,
        description = "Hides sidebar scoreboard"
    )

    val bossBar by boolean(
        name = "Boss Bar",
        value = false,
        description = "Hides boss health bars"
    )

    fun shouldCancelFire(): Boolean = isEnabled() && fire
    fun shouldCancelHurtCam(): Boolean = isEnabled() && hurtCam
    fun shouldCancelNausea(): Boolean = isEnabled() && nausea
    fun shouldCancelPortal(): Boolean = isEnabled() && portal
    fun shouldCancelTotem(): Boolean = isEnabled() && totem
    fun shouldCancelScoreboard(): Boolean = isEnabled() && scoreboard
    fun shouldCancelBossBar(): Boolean = isEnabled() && bossBar

    fun shouldCancelEffect(effect: Holder<MobEffect>): Boolean {
        if (!isEnabled()) return false
        if (blindness && (effect.`is`(MobEffects.BLINDNESS) || effect.`is`(MobEffects.DARKNESS))) {
            return true
        }
        if (nausea && effect.`is`(MobEffects.NAUSEA)) {
            return true
        }
        return false
    }
}
