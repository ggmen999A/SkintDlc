package com.sixeyes.client.util.sound

import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvent
import java.util.concurrent.ThreadLocalRandom

/**
 * Client-side sound manager for UI feedback and action audio.
 * Sourced & adapted from Rush Client.
 */
object ClientSounds {
    private fun sound(name: String): SoundEvent {
        val id = Identifier.fromNamespaceAndPath("sixeyes", name)
        return SoundEvent.createVariableRangeEvent(id)
    }

    val UI_PRESS: SoundEvent = sound("ui.press")
    val UI_TOGGLE_ON: SoundEvent = sound("ui.toggle_on")
    val UI_TOGGLE_OFF: SoundEvent = sound("ui.toggle_off")
    val UI_OPEN: SoundEvent = sound("ui.open")
    val UI_CLOSE: SoundEvent = sound("ui.close")
    val UI_DRAG_START: SoundEvent = sound("ui.drag_start")
    val UI_DRAG_TICK: SoundEvent = sound("ui.drag_tick")
    val UI_DRAG_END: SoundEvent = sound("ui.drag_end")
    val UI_SLIDER: SoundEvent = sound("ui.slider")
    val UI_COLOR: SoundEvent = sound("ui.color")
    val UI_SCROLL: SoundEvent = sound("ui.scroll")
    val UI_KEYBIND: SoundEvent = sound("ui.keybind")
    val UI_GUI_OPEN: SoundEvent = sound("ui.gui_open")
    val UI_GUI_CLOSE: SoundEvent = sound("ui.gui_close")
    val UI_MODULE_ON: SoundEvent = sound("ui.module_on")

    val ACTION_HIT: SoundEvent = sound("action.hit")
    val ACTION_MINE: SoundEvent = sound("action.mine")
    val ACTION_BREAK: SoundEvent = sound("action.break")
    val ACTION_PLACE: SoundEvent = sound("action.place")
    val ACTION_EAT: SoundEvent = sound("action.eat")

    fun play(event: SoundEvent, pitch: Float = 1.0f, volume: Float = 0.5f) {
        val client = Minecraft.getInstance()
        client.soundManager.play(SimpleSoundInstance.forUI(event, pitch, volume))
    }

    fun playToggle(enabled: Boolean, volume: Float = 0.5f) {
        val pitch = 0.95f + ThreadLocalRandom.current().nextFloat() * 0.1f
        play(if (enabled) UI_TOGGLE_ON else UI_TOGGLE_OFF, pitch, volume)
    }

    fun playClick(volume: Float = 0.45f) {
        val pitch = 0.98f + ThreadLocalRandom.current().nextFloat() * 0.05f
        play(UI_PRESS, pitch, volume)
    }

    fun playSlider(volume: Float = 0.35f) {
        val pitch = 0.95f + ThreadLocalRandom.current().nextFloat() * 0.1f
        play(UI_SLIDER, pitch, volume)
    }

    fun playGuiOpen(volume: Float = 0.55f) {
        play(UI_GUI_OPEN, 1.0f, volume)
    }

    fun playGuiClose(volume: Float = 0.55f) {
        play(UI_GUI_CLOSE, 1.0f, volume)
    }
}
