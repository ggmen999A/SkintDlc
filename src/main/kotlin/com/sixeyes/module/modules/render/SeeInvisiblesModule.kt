package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.module.Module
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player

object SeeInvisiblesModule : Module(
    name = "SeeInvisibles",
    category = RENDER,
    description = "Renders invisible players and entities semi-transparently",
    subCategory = SubCategory.ESP
) {
    val alpha by number(
        name = "Alpha",
        value = 0.45,
        min = 0.05,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "Opacity of invisible entities"
    )

    val playersOnly by boolean(
        name = "Players Only",
        value = true,
        description = "Show only invisible players (disable to show all invisible living entities)"
    )

    fun shouldShow(entity: LivingEntity?): Boolean {
        if (!isEnabled() || entity == null) return false
        if (entity.isSpectator) return false
        if (playersOnly && entity !is Player) return false
        return entity.isInvisible
    }
}
