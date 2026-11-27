package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.SubCategory
import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.inventory.QuickItemUseExecutor
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.KeyPressEvent
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

object ServerHelperModule : Module(
    name = "ServerHelper",
    category = PLAYER,
    description = "Quick item hotkeys and trap timers for FunTime & HolyWorld",
    subCategory = SubCategory.PLAYER_ACTION
) {
    enum class ServerMode(val displayName: String) {
        FUNTIME("FunTime"),
        HOLYWORLD("HolyWorld");

        override fun toString(): String = displayName
    }

    val mode by enum(
        name = "Mode",
        defaultValue = ServerMode.FUNTIME,
        description = "Target server profile"
    )

    val hotkeys by boolean(
        name = "Hotkeys",
        value = true,
        description = "Enable hotkeys for server custom items"
    )

    val useMode by enum(
        name = "Use Mode",
        defaultValue = QuickItemUseExecutor.UseMode.LEGIT,
        description = "Legit holds slot 1 tick per step for Grim/Polar; Silent swaps hotbar slot immediately",
        isVisible = { hotkeys }
    )

    val fromInventory by boolean(
        name = "From Inventory",
        value = true,
        description = "Pull items from main inventory with brief movement pause",
        isVisible = { hotkeys }
    )

    val checkCooldown by boolean(
        name = "Cooldown Check",
        value = true,
        description = "Do not swap slots while the server item is on cooldown",
        isVisible = { hotkeys }
    )

    val swingHand by boolean(
        name = "Swing",
        value = true,
        description = "Play hand swing animation on use",
        isVisible = { hotkeys }
    )

    val timers by boolean(
        name = "Timers",
        value = true,
        description = "Show 3D/2D countdown timers over traps and spheres"
    )

    // FunTime hotkeys
    val disorientationKey by keybind(
        name = "Disorientation (Eye)",
        value = InputConstants.UNKNOWN.value,
        description = "FunTime Disorientation (Ender Eye)",
        isVisible = { mode == ServerMode.FUNTIME && hotkeys }
    )

    val trapKey by keybind(
        name = "Trap (Netherite Scrap)",
        value = InputConstants.UNKNOWN.value,
        description = "FunTime Trap (Netherite Scrap)",
        isVisible = { mode == ServerMode.FUNTIME && hotkeys }
    )

    val clearDustKey by keybind(
        name = "Clear Dust (Sugar)",
        value = InputConstants.UNKNOWN.value,
        description = "FunTime Clear Dust (Sugar)",
        isVisible = { mode == ServerMode.FUNTIME && hotkeys }
    )

    val fireWhirlKey by keybind(
        name = "Fire Whirl (Fire Charge)",
        value = InputConstants.UNKNOWN.value,
        description = "FunTime Fire Whirl (Fire Charge)",
        isVisible = { mode == ServerMode.FUNTIME && hotkeys }
    )

    val plastKey by keybind(
        name = "Plast (Dried Kelp)",
        value = InputConstants.UNKNOWN.value,
        description = "FunTime Plast (Dried Kelp)",
        isVisible = { mode == ServerMode.FUNTIME && hotkeys }
    )

    val divineAuraKey by keybind(
        name = "Divine Aura (Membrane)",
        value = InputConstants.UNKNOWN.value,
        description = "FunTime Divine Aura (Phantom Membrane)",
        isVisible = { mode == ServerMode.FUNTIME && hotkeys }
    )

    // HolyWorld hotkeys
    val hwExplosiveTrapKey by keybind(
        name = "Explosive Trap (Shard)",
        value = InputConstants.UNKNOWN.value,
        description = "HolyWorld Explosive Trap (Prismarine Shard)",
        isVisible = { mode == ServerMode.HOLYWORLD && hotkeys }
    )

    val hwDefaultTrapKey by keybind(
        name = "Default Trap (Chorus)",
        value = InputConstants.UNKNOWN.value,
        description = "HolyWorld Default Trap (Popped Chorus Fruit)",
        isVisible = { mode == ServerMode.HOLYWORLD && hotkeys }
    )

    val hwStunKey by keybind(
        name = "Stun (Nether Star)",
        value = InputConstants.UNKNOWN.value,
        description = "HolyWorld Stun (Nether Star)",
        isVisible = { mode == ServerMode.HOLYWORLD && hotkeys }
    )

    val hwExplosiveThingKey by keybind(
        name = "Explosive Thing (Fire Charge)",
        value = InputConstants.UNKNOWN.value,
        description = "HolyWorld Explosive Thing (Fire Charge)",
        isVisible = { mode == ServerMode.HOLYWORLD && hotkeys }
    )

    private data class ActiveTimer(val name: String, val position: Vec3, val expireTime: Long)
    private data class PendingScan(val center: BlockPos, val scheduledTime: Long)

    private val activeTimers = CopyOnWriteArrayList<ActiveTimer>()
    private val pendingScans = CopyOnWriteArrayList<PendingScan>()
    private val itemExecutor = QuickItemUseExecutor()

    fun isBusy(): Boolean = itemExecutor.isBusy()

    override fun onEnable() {
        activeTimers.clear()
        pendingScans.clear()
        itemExecutor.reset(restoreSlot = false, restoreKeys = false)
    }

    override fun onDisable() {
        activeTimers.clear()
        pendingScans.clear()
        itemExecutor.reset(restoreSlot = true, restoreKeys = true)
    }

    override fun reset() {
        activeTimers.clear()
        pendingScans.clear()
        itemExecutor.reset(restoreSlot = false, restoreKeys = true)
    }

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (!hotkeys || currentScreen != null) return
        if (event.action != InputConstants.PRESS) return

        val key = event.key
        if (key == InputConstants.UNKNOWN.value) return

        val targetItem: Item? = when (mode) {
            ServerMode.FUNTIME -> when (key) {
                disorientationKey -> Items.ENDER_EYE
                trapKey -> Items.NETHERITE_SCRAP
                clearDustKey -> Items.SUGAR
                fireWhirlKey -> Items.FIRE_CHARGE
                plastKey -> Items.DRIED_KELP
                divineAuraKey -> Items.PHANTOM_MEMBRANE
                else -> null
            }
            ServerMode.HOLYWORLD -> when (key) {
                hwExplosiveTrapKey -> Items.PRISMARINE_SHARD
                hwDefaultTrapKey -> Items.POPPED_CHORUS_FRUIT
                hwStunKey -> Items.NETHER_STAR
                hwExplosiveThingKey -> Items.FIRE_CHARGE
                else -> null
            }
        }

        if (targetItem != null && itemExecutor.trigger(targetItem)) {
            event.cancel = true
        }
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        val packet = event.packet
        if (packet is ClientboundLoginPacket || packet is ClientboundRespawnPacket) {
            itemExecutor.reset(restoreSlot = false, restoreKeys = true)
            activeTimers.clear()
            pendingScans.clear()
            return
        }

        if (!timers) return
        if (packet is ClientboundSoundPacket) {
            val soundLocation = packet.sound.value().location().toString()
            val pos = Vec3(packet.x, packet.y, packet.z)

            if (soundLocation.contains("block.piston.contract")) {
                activeTimers.add(ActiveTimer("Trap", pos, System.currentTimeMillis() + 15000L))
            } else if (soundLocation.contains("block.anvil.place")) {
                val soundBlockPos = BlockPos(packet.x.toInt(), packet.y.toInt(), packet.z.toInt())
                pendingScans.add(PendingScan(soundBlockPos, System.currentTimeMillis() + 250L))
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (hotkeys || itemExecutor.isBusy()) {
            itemExecutor.tick(
                mode = useMode,
                fromInventory = fromInventory,
                checkCooldown = checkCooldown,
                swingHand = swingHand
            )
        }

        if (!timers) return
        val now = System.currentTimeMillis()

        activeTimers.removeIf { it.expireTime <= now }

        if (pendingScans.isEmpty()) return
        safeRun {
            val iterator = pendingScans.iterator()
            while (iterator.hasNext()) {
                val scan = iterator.next()
                if (now >= scan.scheduledTime) {
                    processAnvilScan(scan.center)
                    pendingScans.remove(scan)
                }
            }
        }
    }

    private fun processAnvilScan(soundPos: BlockPos) {
        safeRun {
            var closestCobble: BlockPos? = null
            var closestDist = Double.MAX_VALUE

            for (x in -4..4) {
                for (y in -4..4) {
                    for (z in -4..4) {
                        val pos = soundPos.offset(x, y, z)
                        val dist = soundPos.distSqr(pos)
                        if (dist > 4.0 && level.getBlockState(pos).`is`(Blocks.COBBLESTONE)) {
                            if (dist < closestDist) {
                                closestDist = dist
                                closestCobble = pos
                            }
                        }
                    }
                }
            }

            val targetPos = closestCobble ?: return@safeRun

            // Check if anvil is inside 1-block radius
            var hasAnvil = false
            var solidCount = 0

            for (x in -1..1) {
                for (y in -1..1) {
                    for (z in -1..1) {
                        val p = targetPos.offset(x, y, z)
                        val state = level.getBlockState(p)
                        if (state.`is`(Blocks.ANVIL)) hasAnvil = true
                        if (!state.isAir && state.isSolid) solidCount++
                    }
                }
            }

            if (!hasAnvil) {
                if (solidCount == 18 || solidCount == 15) {
                    val addPos = Vec3.atCenterOf(targetPos)
                    activeTimers.add(ActiveTimer("Plast", addPos, System.currentTimeMillis() + 19750L))
                } else if (solidCount == 5) {
                    val addPos = Vec3.atCenterOf(targetPos).add(0.0, -1.5, 0.0)
                    activeTimers.add(ActiveTimer("Trap", addPos, System.currentTimeMillis() + 14750L))
                }
            }
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!timers || activeTimers.isEmpty()) return

        val now = System.currentTimeMillis()
        val matrix = MatrixControl.matrix4fStack
        val font = Fonts.google_sans_medium
        val palette = M3Theme.current

        val fontSize = 9.0f
        val padX = 6.0f
        val padY = 3.0f

        for (timer in activeTimers) {
            val remainingMs = timer.expireTime - now
            if (remainingMs <= 0) continue

            val projected = ProjectionUtil.worldToScreen(timer.position) ?: continue
            val remainingSec = remainingMs / 1000.0
            val text = "${timer.name}: ${String.format(Locale.US, "%.1f", remainingSec)}s"

            val textWidth = font.width(text, fontSize)
            val rectWidth = textWidth + padX * 2.0f
            val rectHeight = fontSize + padY * 2.0f

            val rectX = projected.x - rectWidth * 0.5f
            val rectY = projected.y - rectHeight * 0.5f

            val bgColor = palette.surface.with(a = 215)
            val textColor = palette.primary

            RenderUtils.roundedRect(
                matrix = matrix,
                x = rectX,
                y = rectY,
                width = rectWidth,
                height = rectHeight,
                color = bgColor,
                radius = 3.5f,
                pipeline = ClientRenderPipeline.HUD_RECT
            )

            font.drawString(
                matrix = matrix,
                text = text,
                x = rectX + padX,
                y = rectY + padY,
                size = fontSize,
                color = textColor,
                shadow = false,
                pipeline = ClientRenderPipeline.HUD_TEXT
            )
        }
    }
}
