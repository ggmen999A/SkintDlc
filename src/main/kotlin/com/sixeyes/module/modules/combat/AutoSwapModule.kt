package com.sixeyes.module.modules.combat

import com.mojang.blaze3d.platform.InputConstants
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.notification.NotificationType
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.KeyPressEvent
import com.sixeyes.event.events.MouseScrollEvent
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.mixin.MultiPlayerGameModeAccessor
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.autoswap.AutoSwapOverlayRenderer
import com.sixeyes.module.modules.combat.autoswap.SwapItemResolver
import com.sixeyes.module.modules.combat.autoswap.SwapItemType
import com.sixeyes.module.setting.KeybindSetting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.boss.enderdragon.EndCrystal
import net.minecraft.world.inventory.ContainerInput
import sweetie.evaware.flora.api.Commando
import java.util.Locale
import java.util.concurrent.ThreadLocalRandom

object AutoSwapModule : Module(
    name = "AutoSwap",
    category = COMBAT,
    description = "Ultra-fast offhand swap with Double, Triple, and Mouse Wheel modes",
    subCategory = SubCategory.PROTECT
) {
    // === General Settings ===
    val activeMode by mode(
        name = "Mode",
        value = "Double",
        modes = listOf("Double", "Triple", "Wheel"),
        description = "Active swap mode"
    )

    val swapMethod by mode(
        name = "Swap Method",
        value = "Legit",
        modes = listOf("Legit", "Silent"),
        description = "Legit bypasses GrimAC/Polar/NCP via tick-based slot handling; Silent uses instant packet burst"
    )

    val swapBack by boolean(
        name = "Swap Back",
        value = false,
        description = "Return to previous hotbar slot after offhand swap (Off = pure 1-packet bypass; On = delays return until move packet)",
        isVisible = { swapMethod == "Legit" }
    )

    val swapBackDelay by number(
        name = "Swap Back Delay",
        value = 2.0,
        min = 1.0,
        max = 6.0,
        step = 1.0,
        precision = 0,
        unit = "ticks",
        description = "Delay in ticks before returning to original slot (1 tick = 50ms)",
        isVisible = { swapMethod == "Legit" && swapBack }
    )

    val allowInvSwap by boolean(
        name = "Allow Inv Swap",
        value = false,
        description = "Allow swapping items located in main inventory (slots 9-35). Note: Grim may flag closed inventory clicks",
        isVisible = { swapMethod == "Legit" }
    )

    val swapDelay by number(
        name = "Delay",
        value = 50.0,
        min = 0.0,
        max = 500.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Cooldown between swaps"
    )

    val humanize by boolean(
        name = "Humanize",
        value = true,
        description = "Add random variation to delay for bypass"
    )

    // === Double Mode Settings ===
    val doubleTrigger by mode(
        name = "Double Type",
        value = "Toggle",
        modes = listOf("Toggle", "Hold"),
        description = "Toggle on press or hold while key is pressed",
        isVisible = { activeMode == "Double" }
    )

    val doubleBind by keybind(
        name = "Double Key",
        value = InputConstants.UNKNOWN.value,
        description = "Key to swap between Item A and B",
        isVisible = { activeMode == "Double" }
    )

    val doubleItemA by mode(
        name = "Item A",
        value = "Totem",
        modes = SwapItemType.ALL_NAMES,
        description = "Primary offhand item",
        isVisible = { activeMode == "Double" }
    )

    val doubleItemB by mode(
        name = "Item B",
        value = "Sphere",
        modes = SwapItemType.ALL_NAMES,
        description = "Secondary offhand item",
        isVisible = { activeMode == "Double" }
    )

    // === Triple Mode Settings ===
    val tripleBind by keybind(
        name = "Triple Key",
        value = InputConstants.UNKNOWN.value,
        description = "Key to cycle Slot 1 -> 2 -> 3",
        isVisible = { activeMode == "Triple" && !independentBinds }
    )

    val tripleSlot1 by mode(
        name = "Slot 1",
        value = "Totem",
        modes = SwapItemType.ALL_NAMES,
        description = "First item in triple cycle",
        isVisible = { activeMode == "Triple" }
    )

    val tripleSlot2 by mode(
        name = "Slot 2",
        value = "Sphere",
        modes = SwapItemType.ALL_NAMES,
        description = "Second item in triple cycle",
        isVisible = { activeMode == "Triple" }
    )

    val tripleSlot3 by mode(
        name = "Slot 3",
        value = "Shield",
        modes = SwapItemType.ALL_NAMES,
        description = "Third item in triple cycle",
        isVisible = { activeMode == "Triple" }
    )

    val shiftReverse by boolean(
        name = "Shift Reverse",
        value = true,
        description = "Cycle backwards when Shift is held",
        isVisible = { activeMode == "Triple" && !independentBinds }
    )

    val independentBinds by boolean(
        name = "Independent Binds",
        value = false,
        description = "Use separate binds for each of the 3 slots",
        isVisible = { activeMode == "Triple" }
    )

    val bindSlot1 by keybind(
        name = "Bind Slot 1",
        value = InputConstants.UNKNOWN.value,
        description = "Direct key for Slot 1",
        isVisible = { activeMode == "Triple" && independentBinds }
    )

    val bindSlot2 by keybind(
        name = "Bind Slot 2",
        value = InputConstants.UNKNOWN.value,
        description = "Direct key for Slot 2",
        isVisible = { activeMode == "Triple" && independentBinds }
    )

    val bindSlot3 by keybind(
        name = "Bind Slot 3",
        value = InputConstants.UNKNOWN.value,
        description = "Direct key for Slot 3",
        isVisible = { activeMode == "Triple" && independentBinds }
    )

    // === Wheel Mode Settings ===
    val wheelStyle by mode(
        name = "Wheel Style",
        value = "Radial",
        modes = listOf("Radial", "Carousel"),
        description = "Wheel layout format: circular radial or 3D carousel",
        isVisible = { activeMode == "Wheel" }
    )

    val wheelRadius by number(
        name = "Wheel Radius",
        value = 68.0,
        min = 45.0,
        max = 110.0,
        step = 2.0,
        precision = 0,
        unit = "px",
        description = "Radius of circular radial wheel",
        isVisible = { activeMode == "Wheel" && wheelStyle == "Radial" }
    )

    val wheelModifier by keybind(
        name = "Modifier Key",
        value = InputConstants.KEY_LALT,
        description = "Hold this key while scrolling mouse wheel to swap",
        isVisible = { activeMode == "Wheel" }
    )

    val cancelHotbar by boolean(
        name = "Cancel Hotbar Scroll",
        value = true,
        description = "Prevent changing hotbar items while scrolling offhand",
        isVisible = { activeMode == "Wheel" }
    )

    val wheelItems by multiMode(
        name = "Wheel Items",
        value = setOf("Totem", "Sphere", "Shield", "GApple"),
        modes = SwapItemType.ALL_NAMES,
        description = "Items participating in the mouse wheel cycle",
        isVisible = { activeMode == "Wheel" }
    )

    val wheelInvert by boolean(
        name = "Invert Scroll",
        value = false,
        description = "Invert mouse wheel scroll direction",
        isVisible = { activeMode == "Wheel" }
    )

    // === Safety & Synergy Settings ===
    val totemSafety by boolean(
        name = "Totem Safety",
        value = true,
        description = "Block swapping away from totem when health is critically low"
    )

    val safetyHealth by number(
        name = "Safety HP",
        value = 8.0,
        min = 1.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "hp",
        description = "Health threshold for totem safety lock",
        isVisible = { totemSafety }
    )

    val checkCrystals by boolean(
        name = "Check Crystals",
        value = true,
        description = "Block swapping away from totem if an end crystal is near",
        isVisible = { totemSafety }
    )

    val saveEnchanted by boolean(
        name = "Save Enchanted",
        value = true,
        description = "Use regular non-enchanted totems first"
    )

    // === Visual & Audio Settings ===
    val hudDisplay by mode(
        name = "HUD Style",
        value = "Compact",
        modes = listOf("None", "Compact", "Crosshair", "Radial Wheel"),
        description = "Overlay HUD style"
    )

    val showItemCounts by boolean(
        name = "Show Counts",
        value = true,
        description = "Display item quantity badges in wheel and HUD"
    )

    val safetyPulse by boolean(
        name = "Safety Pulse",
        value = true,
        description = "Pulse red warning border when health is near safety threshold"
    )

    val soundFeedback by boolean(
        name = "Sound",
        value = true,
        description = "Play click sound on swap"
    )

    val soundType by mode(
        name = "Sound Type",
        value = "Click",
        modes = listOf("Click", "Bell", "Pop", "Armor"),
        description = "Audio feedback effect",
        isVisible = { soundFeedback }
    )

    val soundVolume by number(
        name = "Volume",
        value = 75.0,
        min = 10.0,
        max = 100.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Sound effect volume",
        isVisible = { soundFeedback }
    )

    val notifications by boolean(
        name = "Notifications",
        value = false,
        description = "Show toast notifications on swap"
    )

    // === Runtime State ===
    private val swapTimer = TimerUtil()
    private var lastTargetType: SwapItemType? = null
    private var wheelSelectedIndex = 0
    private var isModifierHeld = false
    private var lastSentSlot = -1

    private enum class LegitStage {
        IDLE,
        WAITING_RESTORE
    }

    private var legitStage = LegitStage.IDLE
    private var originalHotbarSlot = -1
    private var targetHotbarSlot = -1
    private var ticksSinceSwap = 0
    private var movePacketsSeen = 0
    private var rotNudged = false

    override fun onEnable() {
        super.onEnable()
        swapTimer.reset()
        lastTargetType = null
        isModifierHeld = false
        lastSentSlot = safeRun { player.inventory.selectedSlot } ?: -1
        resetLegitState()
    }

    override fun onDisable() {
        super.onDisable()
        safeRun {
            if (legitStage == LegitStage.WAITING_RESTORE && originalHotbarSlot in 0..8) {
                if (player.inventory.selectedSlot == targetHotbarSlot) {
                    player.inventory.selectedSlot = originalHotbarSlot
                    val gm = mc.gameMode as? MultiPlayerGameModeAccessor
                    if (gm != null) {
                        gm.invokeEnsureHasSentCarriedItem()
                    } else if (lastSentSlot != originalHotbarSlot) {
                        player.connection.send(ServerboundSetCarriedItemPacket(originalHotbarSlot))
                    }
                }
            }
        }
        resetLegitState()
    }

    override fun reset() {
        swapTimer.reset()
        lastTargetType = null
        isModifierHeld = false
        lastSentSlot = -1
        resetLegitState()
    }

    private fun resetLegitState() {
        if (rotNudged) {
            safeRun { player.yRot -= 0.0001f }
            rotNudged = false
        }
        legitStage = LegitStage.IDLE
        originalHotbarSlot = -1
        targetHotbarSlot = -1
        ticksSinceSwap = 0
        movePacketsSeen = 0
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        val packet = event.packet
        if (packet is ServerboundSetCarriedItemPacket) {
            if (packet.slot == lastSentSlot) {
                // Cancel redundant duplicate packet!
                // Grim BadPacketsA explicitly flags if packet.slot == lastHeldSlot!
                event.cancel()
                return
            }
            lastSentSlot = packet.slot
        } else if (packet is ServerboundMovePlayerPacket) {
            if (legitStage == LegitStage.WAITING_RESTORE) {
                movePacketsSeen++
            }
        }
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        when (val packet = event.packet) {
            is ClientboundSetHeldSlotPacket -> {
                lastSentSlot = packet.slot()
                resetLegitState()
            }
            is ClientboundRespawnPacket, is ClientboundLoginPacket -> {
                lastSentSlot = -1
                resetLegitState()
            }
        }
    }

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (!isEnabled()) return
        if (currentScreen != null) return

        val key = event.key
        val action = event.action

        // Track modifier state for Wheel Mode
        if (activeMode == "Wheel" && wheelModifier != InputConstants.UNKNOWN.value && key == wheelModifier) {
            isModifierHeld = (action != InputConstants.RELEASE)
        }

        // 1. Double Mode
        if (activeMode == "Double" && doubleBind != InputConstants.UNKNOWN.value && key == doubleBind) {
            val itemA = SwapItemType.fromString(doubleItemA)
            val itemB = SwapItemType.fromString(doubleItemB)

            if (doubleTrigger == "Toggle") {
                if (action == InputConstants.PRESS) {
                    val current = safeRun { SwapItemResolver.getOffhandType(player.offhandItem) }
                    val target = if (current == itemA) itemB else itemA
                    if (performSwap(target)) {
                        event.cancel = true
                    }
                }
            } else { // "Hold"
                if (action == InputConstants.PRESS) {
                    if (performSwap(itemB)) {
                        event.cancel = true
                    }
                } else if (action == InputConstants.RELEASE) {
                    if (performSwap(itemA)) {
                        event.cancel = true
                    }
                }
            }
            return
        }

        // 2. Triple Mode
        if (activeMode == "Triple") {
            val s1 = SwapItemType.fromString(tripleSlot1)
            val s2 = SwapItemType.fromString(tripleSlot2)
            val s3 = SwapItemType.fromString(tripleSlot3)

            if (independentBinds) {
                if (action == InputConstants.PRESS) {
                    val target = when (key) {
                        bindSlot1 -> s1
                        bindSlot2 -> s2
                        bindSlot3 -> s3
                        else -> null
                    }
                    if (target != null && performSwap(target)) {
                        event.cancel = true
                    }
                }
            } else {
                if (tripleBind != InputConstants.UNKNOWN.value && key == tripleBind && action == InputConstants.PRESS) {
                    val current = safeRun { SwapItemResolver.getOffhandType(player.offhandItem) }
                    val isShift = (event.modifiers and 1) != 0 || isShiftKeyDown()

                    val target = if (shiftReverse && isShift) {
                        when (current) {
                            s1 -> s3
                            s3 -> s2
                            s2 -> s1
                            else -> s1
                        }
                    } else {
                        when (current) {
                            s1 -> s2
                            s2 -> s3
                            s3 -> s1
                            else -> s1
                        }
                    }

                    if (performSwap(target)) {
                        event.cancel = true
                    }
                }
            }
        }
    }

    @Commando
    fun onMouseScroll(event: MouseScrollEvent) {
        if (!isEnabled()) return
        if (currentScreen != null) return
        if (activeMode != "Wheel") return

        val modifierActive = isModifierKeyDown()
        if (modifierActive) {
            if (cancelHotbar) {
                event.cancel()
            }
            if (event.vertical == 0.0) return

            val pool = getActiveWheelPool()
            if (pool.isEmpty()) return

            val effectiveDir = if (wheelInvert) -event.vertical else event.vertical
            val current = safeRun { SwapItemResolver.getOffhandType(player.offhandItem) }

            val curIdx = pool.indexOf(current).let { if (it == -1) wheelSelectedIndex.coerceIn(0, pool.lastIndex) else it }
            val nextIdx = if (effectiveDir > 0) {
                (curIdx + 1) % pool.size
            } else {
                (curIdx - 1 + pool.size) % pool.size
            }

            wheelSelectedIndex = nextIdx
            val target = pool[nextIdx]
            performSwap(target)
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled()) return
        val current = safeRun { SwapItemResolver.getOffhandType(player.offhandItem) }
        val pool = getActiveWheelPool()
        val modHeld = isModifierKeyDown()

        val isHealthCritical = safeRun {
            val totalHp = player.health + player.absorptionAmount
            totalHp <= (safetyHealth + 2.5)
        } ?: false

        AutoSwapOverlayRenderer.render(
            hudStyle = hudDisplay,
            activeMode = activeMode,
            wheelStyle = wheelStyle,
            wheelRadius = wheelRadius.toFloat(),
            showCounts = showItemCounts,
            safetyPulse = safetyPulse,
            isHealthCritical = isHealthCritical,
            currentType = current,
            targetType = lastTargetType ?: getPredictedNextTarget(current),
            isModifierHeld = modHeld,
            wheelItems = pool,
            wheelSelectedIndex = wheelSelectedIndex
        )
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying) {
                resetLegitState()
                return@safeRun
            }

            val current = SwapItemResolver.getOffhandType(player.offhandItem)
            val pool = getActiveWheelPool()
            val idx = pool.indexOf(current)
            if (idx != -1 && !isModifierKeyDown()) {
                wheelSelectedIndex = idx
            }

            // Legit Swap State Machine: Handle returning to original slot across ticks
            if (legitStage == LegitStage.WAITING_RESTORE) {
                ticksSinceSwap++
                if (rotNudged) {
                    player.yRot -= 0.0001f
                    rotNudged = false
                }
                // Wait until at least 1 move packet was processed by the server AND tick delay has passed
                if (movePacketsSeen >= 1 && ticksSinceSwap >= swapBackDelay.toInt()) {
                    // Check if user manually changed slots; if so, respect their selection
                    if (player.inventory.selectedSlot == targetHotbarSlot && originalHotbarSlot in 0..8) {
                        player.inventory.selectedSlot = originalHotbarSlot
                        val gm = mc.gameMode as? MultiPlayerGameModeAccessor
                        if (gm != null) {
                            gm.invokeEnsureHasSentCarriedItem()
                        } else if (lastSentSlot != originalHotbarSlot) {
                            player.connection.send(ServerboundSetCarriedItemPacket(originalHotbarSlot))
                        }
                    }
                    resetLegitState()
                }
            }
        }
    }

    private fun performSwap(target: SwapItemType): Boolean {
        return safeRun {
            if (player.isDeadOrDying) return@safeRun false

            val current = SwapItemResolver.getOffhandType(player.offhandItem)
            if (current == target) return@safeRun true

            // Cooldown check
            val baseDelay = swapDelay.toLong()
            val finalDelay = if (humanize && baseDelay > 0) {
                baseDelay + ThreadLocalRandom.current().nextLong(-12, 16).coerceAtLeast(-baseDelay)
            } else baseDelay

            if (!swapTimer.hasElapsed(finalDelay)) return@safeRun false

            // Safety check: protect from dying without Totem
            if (totemSafety && target != SwapItemType.TOTEM) {
                val totalHp = player.health + player.absorptionAmount
                if (totalHp <= safetyHealth) {
                    NotificationManager.warn("AutoSwap", "Блокировка свапа: мало HP (${String.format(Locale.ROOT, "%.1f", totalHp)})")
                    return@safeRun false
                }

                if (checkCrystals) {
                    val box = player.boundingBox.inflate(5.5)
                    val crystals = level.getEntitiesOfClass(EndCrystal::class.java, box)
                    if (crystals.isNotEmpty()) {
                        NotificationManager.warn("AutoSwap", "Блокировка свапа: опасный кристалл рядом!")
                        return@safeRun false
                    }
                }
            }

            // Find slot
            val slot = SwapItemResolver.findSlot(
                target = target,
                saveEnchantedTotem = saveEnchanted,
                preferEnchantedGApple = true
            )

            if (slot == -1) {
                if (notifications) {
                    NotificationManager.warn("AutoSwap", "Предмет ${target.displayName} не найден в инвентаре")
                }
                return@safeRun false
            }

            val isHotbar = slot in 36..44
            val hotbarIdx = if (isHotbar) slot - 36 else -1

            if (swapMethod == "Legit") {
                if (isHotbar) {
                    val currentSelected = player.inventory.selectedSlot
                    if (currentSelected == hotbarIdx) {
                        // 100% legit pure 'F' press: Already holding item in hand!
                        // Zero slot change packets sent! Instant Grim bypass (0 flags)
                        player.connection.send(
                            ServerboundPlayerActionPacket(
                                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                                BlockPos.ZERO,
                                Direction.DOWN
                            )
                        )
                        resetLegitState()
                    } else {
                        // Item in different hotbar slot:
                        // Reset any pending restore from previous swap
                        resetLegitState()

                        // Step 1: Select slot legitimately & sync carriedIndex
                        originalHotbarSlot = currentSelected
                        targetHotbarSlot = hotbarIdx
                        player.inventory.selectedSlot = hotbarIdx
                        val gm = mc.gameMode as? MultiPlayerGameModeAccessor
                        if (gm != null) {
                            gm.invokeEnsureHasSentCarriedItem()
                        } else if (lastSentSlot != hotbarIdx) {
                            player.connection.send(ServerboundSetCarriedItemPacket(hotbarIdx))
                        }

                        // Step 2: Swap offhand on this tick (only 1 SetCarriedItemPacket sent this tick!)
                        player.connection.send(
                            ServerboundPlayerActionPacket(
                                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                                BlockPos.ZERO,
                                Direction.DOWN
                            )
                        )

                        // Step 3: Schedule slot restore on subsequent tick(s) if enabled
                        if (swapBack) {
                            legitStage = LegitStage.WAITING_RESTORE
                            ticksSinceSwap = 0
                            movePacketsSeen = 0
                            player.yRot += 0.0001f
                            rotNudged = true
                        } else {
                            resetLegitState()
                        }
                    }
                } else {
                    // Item in main inventory (slots 9..35)
                    if (!allowInvSwap) {
                        if (notifications) {
                            NotificationManager.warn("AutoSwap", "Предмет ${target.displayName} не в хотбаре! Поместите в хотбар для Legit режима")
                        }
                        return@safeRun false
                    }
                    val syncId = player.containerMenu.containerId
                    mc.gameMode?.handleContainerInput(
                        syncId,
                        slot,
                        40,
                        ContainerInput.SWAP,
                        player
                    )
                }
            } else {
                // Silent / Packet Mode (for servers without strict Grim checks)
                if (isHotbar) {
                    val oldSlot = player.inventory.selectedSlot
                    if (hotbarIdx != oldSlot) {
                        player.connection.send(ServerboundSetCarriedItemPacket(hotbarIdx))
                    }
                    player.connection.send(
                        ServerboundPlayerActionPacket(
                            ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                            BlockPos.ZERO,
                            Direction.DOWN
                        )
                    )
                    if (hotbarIdx != oldSlot) {
                        player.connection.send(ServerboundSetCarriedItemPacket(oldSlot))
                    }
                } else {
                    val syncId = player.containerMenu.containerId
                    mc.gameMode?.handleContainerInput(
                        syncId,
                        slot,
                        40,
                        ContainerInput.SWAP,
                        player
                    )
                }
            }

            lastTargetType = target
            swapTimer.reset()

            // Feedback
            playFeedbackSound()
            if (notifications) {
                NotificationManager.show("AutoSwap", "Свап на: ${target.displayName}", NotificationType.INFO, 1200L)
            }
            true
        } ?: false
    }

    private fun playFeedbackSound() {
        if (!soundFeedback) return
        safeRun {
            val volume = (soundVolume / 100.0).toFloat()
            val sound = when (soundType) {
                "Bell" -> SoundEvents.NOTE_BLOCK_BELL.value()
                "Pop" -> SoundEvents.ITEM_PICKUP
                "Armor" -> SoundEvents.ARMOR_EQUIP_GENERIC.value()
                else -> SoundEvents.UI_BUTTON_CLICK.value()
            }
            player.playSound(sound, volume, 1.15f)
        }
    }

    private fun isModifierKeyDown(): Boolean {
        if (wheelModifier == InputConstants.UNKNOWN.value) return true
        return if (KeybindSetting.isMouseButton(wheelModifier)) {
            when (KeybindSetting.decodeMouseButton(wheelModifier)) {
                0 -> mc.mouseHandler.isLeftPressed
                1 -> mc.mouseHandler.isRightPressed
                2 -> mc.mouseHandler.isMiddlePressed
                else -> isModifierHeld
            }
        } else {
            InputConstants.isKeyDown(wheelModifier)
        }
    }

    private fun isShiftKeyDown(): Boolean {
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) ||
               InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)
    }

    private fun getActiveWheelPool(): List<SwapItemType> {
        val selected = wheelItems
        return SwapItemType.entries.filter { selected.contains(it.displayName) }
    }

    private fun getPredictedNextTarget(current: SwapItemType?): SwapItemType {
        return when (activeMode) {
            "Double" -> {
                val a = SwapItemType.fromString(doubleItemA)
                val b = SwapItemType.fromString(doubleItemB)
                if (current == a) b else a
            }
            "Triple" -> {
                val s1 = SwapItemType.fromString(tripleSlot1)
                val s2 = SwapItemType.fromString(tripleSlot2)
                val s3 = SwapItemType.fromString(tripleSlot3)
                when (current) {
                    s1 -> s2
                    s2 -> s3
                    s3 -> s1
                    else -> s1
                }
            }
            "Wheel" -> {
                val pool = getActiveWheelPool()
                if (pool.isEmpty()) SwapItemType.TOTEM else {
                    val next = (wheelSelectedIndex + 1) % pool.size
                    pool[next]
                }
            }
            else -> SwapItemType.TOTEM
        }
    }
}
