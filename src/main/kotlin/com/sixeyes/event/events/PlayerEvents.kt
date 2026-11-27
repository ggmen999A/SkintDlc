package com.sixeyes.event.events

import com.sixeyes.event.types.Event
import com.sixeyes.event.types.EventCancellable
import net.minecraft.world.entity.MoverType
import net.minecraft.world.phys.Vec3

class PlayerUpdateEvent : Event() {
    companion object {
        @JvmField
        val INSTANCE = PlayerUpdateEvent()
    }
}

class PlayerJumpEvent : Event() {
    companion object {
        @JvmField
        val INSTANCE = PlayerJumpEvent()
    }
}

class PlayerMoveEvent(
    val moverType: MoverType,
    var movement: Vec3
) : EventCancellable()
