package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.SubCategory
import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.PLAYER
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

object ClickPearlModule : Module(
    name = "ClickPearl",
    category = PLAYER,
    description = "Quickly throws an Ender Pearl with slot swap & restore",
    subCategory = SubCategory.PLAYER_ACTION
) {
    val throwKey by keybind(
        name = "Throw Key",
        value = InputConstants.UNKNOWN.value,
        description = "Key or mouse button to throw pearl (leave NONE to throw on module toggle)"
    )

    val mode by enum(
        name = "Mode",
        defaultValue = QuickItemUseExecutor.UseMode.SILENT,
        description = "Silent restores hotbar slot immediately; Legit holds 1 tick per step"
    )

    val fromInventory by boolean(
        name = "From Inventory",
        value = true,
        description = "Pull a pearl from main inventory with brief movement pause for Grim"
    )

    val checkCooldown by boolean(
        name = "Cooldown Check",
        value = true,
        description = "Do not swap slots while Ender Pearl is on cooldown"
    )

    val swingHand by boolean(
        name = "Swing",
        value = true,
        description = "Play hand swing animation when throwing"
    )

    private val executor = QuickItemUseExecutor()

    fun isBusy(): Boolean = executor.isBusy()

    override fun onEnable() {
        executor.reset(restoreSlot = false, restoreKeys = false)
        if (throwKey == InputConstants.UNKNOWN.value && inGame && currentScreen == null) {
            executor.trigger(Items.ENDER_PEARL) {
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

        if (executor.trigger(Items.ENDER_PEARL)) {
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
            swingHand = swingHand
        )
    }
}
