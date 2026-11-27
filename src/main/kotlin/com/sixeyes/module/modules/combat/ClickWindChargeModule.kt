package com.sixeyes.module.modules.combat

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.util.inventory.QuickItemUseExecutor
import com.sixeyes.event.events.KeyPressEvent
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

object ClickWindChargeModule : Module(
    name = "ClickWindCharge",
    category = COMBAT,
    description = "Quickly throws a Wind Charge with slot swap & restore",
    subCategory = SubCategory.ATTACK
) {
    val throwKey by keybind(
        name = "Throw Key",
        value = InputConstants.UNKNOWN.value,
        description = "Key or mouse button to throw wind charge (leave NONE to throw on module toggle)"
    )

    val mode by enum(
        name = "Mode",
        defaultValue = QuickItemUseExecutor.UseMode.SILENT,
        description = "Silent restores hotbar slot immediately; Legit holds 1 tick per step"
    )

    val fromInventory by boolean(
        name = "From Inventory",
        value = true,
        description = "Pull a wind charge from main inventory with brief movement pause for Grim"
    )

    val checkCooldown by boolean(
        name = "Cooldown Check",
        value = true,
        description = "Do not swap slots while Wind Charge is on cooldown"
    )

    val swingHand by boolean(
        name = "Swing",
        value = true,
        description = "Play hand swing animation when throwing"
    )

    val throwAtFeet by boolean(
        name = "Throw At Feet",
        value = true,
        description = "Aim the wind charge straight down so it detonates under you"
    )

    val feetPitch by number(
        name = "Feet Pitch",
        value = 90.0,
        min = 70.0,
        max = 90.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = "Downward pitch used when throwing at feet (90 = straight down)",
        isVisible = { throwAtFeet }
    )

    private val executor = QuickItemUseExecutor()

    fun isBusy(): Boolean = executor.isBusy()

    override fun onEnable() {
        executor.reset(restoreSlot = false, restoreKeys = false)
        if (throwKey == InputConstants.UNKNOWN.value && inGame && currentScreen == null) {
            executor.trigger(Items.WIND_CHARGE) {
                if (isEnabled()) setEnabled(false)
            }
        }
    }

    override fun onDisable() {
        executor.reset(restoreSlot = true, restoreKeys = true)
    }

    override fun reset() {
        executor.reset(restoreSlot = false, restoreKeys = true)
    }

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (throwKey == InputConstants.UNKNOWN.value) return
        if (currentScreen != null) return
        if (event.action != InputConstants.PRESS) return
        if (event.key != throwKey) return

        if (executor.trigger(Items.WIND_CHARGE)) {
            event.cancel = true
        }
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (event.packet is ClientboundLoginPacket || event.packet is ClientboundRespawnPacket) {
            executor.reset(restoreSlot = false, restoreKeys = true)
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        executor.tick(
            mode = mode,
            fromInventory = fromInventory,
            checkCooldown = checkCooldown,
            swingHand = swingHand,
            pitch = if (throwAtFeet) feetPitch.toFloat() else null
        )
    }
}
