package com.sixeyes.module.modules.render.targetesp

import com.sixeyes.client.util.other.color.Color4b
import net.minecraft.world.entity.LivingEntity
import org.joml.Matrix4f

data class TargetRenderContext(
    val matrix: Matrix4f,
    val target: LivingEntity,
    val centerX: Double,
    val centerY: Double,
    val centerZ: Double,
    val width: Float,
    val height: Float,
    val animAlpha: Float,
    val primaryColor: Color4b,
    val secondaryColor: Color4b,
    val dt: Float,
    val time: Float,
    val size: Float,
    val speed: Float,
    val radius: Float,
    val trails: Boolean,
    val particleCount: Int
)
