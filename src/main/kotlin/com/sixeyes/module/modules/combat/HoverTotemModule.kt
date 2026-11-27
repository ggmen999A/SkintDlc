package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.mixin.AbstractContainerScreenAccessor
import com.sixeyes.module.Module
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

object HoverTotemModule : Module(
    name = "HoverTotem",
    category = COMBAT,
    description = "Automatically equips totem to offhand when hovered in containers, with auto inventory replenish on pop",
    subCategory = SubCategory.PROTECT
) {
    val hotbarTotem by boolean(
        name = "Hotbar Totem",
        value = true,
        description = "Also replenish totem into the designated hotbar slot"
    )

    val hotbarSlot by number(
        name = "Hotbar Slot",
        value = 1.0,
        min = 1.0,
        max = 9.0,
        step = 1.0,
        precision = 0,
        unit = "",
        description = "Target hotbar slot (1-9) for totem replenishment"
    )

    val autoSwitchToTotem by boolean(
        name = "Auto Switch Slot",
        value = false,
        description = "Automatically switch selected slot to the hotbar totem slot"
    )

    val autoInvOpen by boolean(
        name = "Auto Inv Open",
        value = false,
        description = "Quickly micro-open inventory to equip totem on pop if offhand is empty"
    )

    val delay by number(
        name = "Delay",
        value = 80.0,
        min = 0.0,
        max = 500.0,
        step = 10.0,
        precision = 0,
        unit = "ms",
        description = "Cooldown between slot swaps to prevent packet spam"
    )

    private val swapTimer = TimerUtil()
    private var wasAutoOpened = false
    private var autoOpenTicks = 0
    private var pendingTotemPop = false

    override fun onEnable() {
        super.onEnable()
        wasAutoOpened = false
        autoOpenTicks = 0
        pendingTotemPop = false
        swapTimer.reset()
    }

    override fun onDisable() {
        super.onDisable()
        wasAutoOpened = false
        autoOpenTicks = 0
        pendingTotemPop = false
    }

    override fun reset() {
        wasAutoOpened = false
        autoOpenTicks = 0
        pendingTotemPop = false
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        val packet = event.packet
        if (packet is ClientboundEntityEventPacket) {
            // Event 35 = Totem of Undying pop animation
            if (packet.eventId.toInt() == 35) {
                val level = mc.level ?: return
                if (packet.getEntity(level) == mc.player) {
                    if (autoInvOpen && isEnabled()) {
                        pendingTotemPop = true
                    }
                }
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            val screen = currentScreen

            // 1. If inventory was auto-opened, immediately equip totem into offhand and close
            if (wasAutoOpened) {
                autoOpenTicks++
                if (screen is InventoryScreen) {
                    val offhandEmpty = !player.offhandItem.`is`(Items.TOTEM_OF_UNDYING)
                    if (offhandEmpty) {
                        val totemSlot = findTotemSlot(screen)
                        if (totemSlot != null) {
                            mc.gameMode?.handleContainerInput(
                                screen.menu.containerId,
                                totemSlot,
                                40,
                                ContainerInput.SWAP,
                                player
                            )
                            swapTimer.reset()
                        }
                    }
                    if (hotbarTotem) {
                        val targetIdx = (hotbarSlot.toInt() - 1).coerceIn(0, 8)
                        val targetStack = player.inventory.getItem(targetIdx)
                        if (!targetStack.`is`(Items.TOTEM_OF_UNDYING)) {
                            val totemSlot = findTotemSlot(screen)
                            if (totemSlot != null) {
                                mc.gameMode?.handleContainerInput(
                                    screen.menu.containerId,
                                    totemSlot,
                                    targetIdx,
                                    ContainerInput.SWAP,
                                    player
                                )
                                if (autoSwitchToTotem) {
                                    player.inventory.selectedSlot = targetIdx
                                }
                                swapTimer.reset()
                            }
                        }
                    }
                    player.closeContainer()
                    mc.gui.setScreen(null)
                    wasAutoOpened = false
                    autoOpenTicks = 0
                    pendingTotemPop = false
                    return@safeRun
                } else if (autoOpenTicks > 6) {
                    // Timeout safety
                    wasAutoOpened = false
                    autoOpenTicks = 0
                    pendingTotemPop = false
                }
            }

            // 2. Trigger autoInvOpen if needed
            if (autoInvOpen && screen == null && !player.isDeadOrDying) {
                val offhandEmpty = !player.offhandItem.`is`(Items.TOTEM_OF_UNDYING)
                if ((pendingTotemPop || offhandEmpty) && hasTotemInInventory()) {
                    pendingTotemPop = false
                    wasAutoOpened = true
                    autoOpenTicks = 0
                    mc.gui.setScreen(InventoryScreen(player))
                    return@safeRun
                }
            }

            // 3. Hover swap logic inside any AbstractContainerScreen
            if (screen is AbstractContainerScreen<*>) {
                val accessor = screen as? AbstractContainerScreenAccessor ?: return@safeRun
                val hoveredSlot = accessor.hoveredSlot ?: return@safeRun
                if (!hoveredSlot.hasItem() || !hoveredSlot.item.`is`(Items.TOTEM_OF_UNDYING)) return@safeRun

                if (!swapTimer.hasElapsed(delay.toLong())) return@safeRun

                val offhandHasTotem = player.offhandItem.`is`(Items.TOTEM_OF_UNDYING)
                if (!offhandHasTotem) {
                    mc.gameMode?.handleContainerInput(
                        screen.menu.containerId,
                        hoveredSlot.index,
                        40,
                        ContainerInput.SWAP,
                        player
                    )
                    swapTimer.reset()
                    return@safeRun
                }

                if (hotbarTotem) {
                    val targetIdx = (hotbarSlot.toInt() - 1).coerceIn(0, 8)
                    val targetStack = player.inventory.getItem(targetIdx)
                    if (!targetStack.`is`(Items.TOTEM_OF_UNDYING)) {
                        mc.gameMode?.handleContainerInput(
                            screen.menu.containerId,
                            hoveredSlot.index,
                            targetIdx,
                            ContainerInput.SWAP,
                            player
                        )
                        if (autoSwitchToTotem) {
                            player.inventory.selectedSlot = targetIdx
                        }
                        swapTimer.reset()
                    }
                }
            }
        }
    }

    private fun hasTotemInInventory(): Boolean {
        val player = mc.player ?: return false
        for (i in 0 until 36) {
            if (player.inventory.getItem(i).`is`(Items.TOTEM_OF_UNDYING)) {
                return true
            }
        }
        return false
    }

    private fun findTotemSlot(screen: InventoryScreen): Int? {
        for (slot in screen.menu.slots) {
            if (slot.index in 9..44 && slot.hasItem() && slot.item.`is`(Items.TOTEM_OF_UNDYING)) {
                return slot.index
            }
        }
        return null
    }
}
