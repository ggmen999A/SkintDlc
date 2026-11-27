package com.sixeyes.event.events

import com.sixeyes.event.types.EventCancellable

class MouseScrollEvent(
    val horizontal: Double,
    val vertical: Double
) : EventCancellable()
