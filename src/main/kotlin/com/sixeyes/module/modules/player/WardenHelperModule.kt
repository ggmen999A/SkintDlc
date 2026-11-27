package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.notification.NotificationManager
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.event.events.ScreenCloseEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.player.WardenTimerParser.ParsedTimer
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.util.Mth
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.level.block.BarrelBlock
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.entity.BarrelBlockEntity
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.block.state.properties.ChestType
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.shapes.CollisionContext
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object WardenHelperModule : Module(
    name = "WardenHelper",
    category = PLAYER,
    description = "Auto-marks & alerts about soon-opening chests and barrels on /warp warden, and removes marks once looted",
    subCategory = SubCategory.WORLD
) {
    private enum class ContainerKind(val ruName: String) {
        CHEST("Сундук"),
        BARREL("Бочка")
    }

    private data class CachedContainer(
        val pos: BlockPos,
        val kind: ContainerKind,
        val aabb: AABB
    )

    private class WardenMark(
        val pos: BlockPos,
        val kind: ContainerKind,
        var aabb: AABB,
        var isOpenReady: Boolean,
        var expireAtMs: Long,
        var lastSecondsSeen: Int,
        var lastSeenHoloMs: Long,
        val createdAtMs: Long,
        var notifiedForCycle: Boolean = false,
        var observedOpenedByOther: Boolean = false,
        var closedAfterObservedAtMs: Long = 0L
    )

    val containers by multiMode(
        name = "Containers",
        value = setOf("Chests", "Barrels"),
        modes = listOf("Chests", "Barrels"),
        description = "Which containers to track on /warp warden"
    )

    val alertTime by number(
        name = "Alert Time",
        value = 15.0,
        min = 3.0,
        max = 60.0,
        step = 1.0,
        precision = 0,
        description = "Remaining seconds threshold to auto-mark and alert"
    )

    val markOpen by boolean(
        name = "Mark Open",
        value = true,
        description = "Also mark containers that already show as open/ready"
    )

    val autoRemove by boolean(
        name = "Auto Remove",
        value = true,
        description = "Automatically remove container marks after they are looted or reset"
    )

    val notifyPopup by boolean(
        name = "Popup Alert",
        value = true,
        description = "Show a toast notification when a chest or barrel is about to open"
    )

    val notifyChat by boolean(
        name = "Chat Alert",
        value = false,
        description = "Print coordinates & timer to chat"
    )

    val notifySound by boolean(
        name = "Sound Alert",
        value = true,
        description = "Play a sound cue on alert"
    )

    val showBoxes by boolean(
        name = "3D Box",
        value = true,
        description = "Highlight marked chests and barrels in 3D"
    )

    val showLabels by boolean(
        name = "Labels",
        value = true,
        description = "Render countdown badge above marked containers"
    )

    val offscreenArrows by boolean(
        name = "Offscreen Pointers",
        value = true,
        description = "Show compact edge pointers toward offscreen marked loot"
    )

    val maxRange by number(
        name = "Range",
        value = 80.0,
        min = 24.0,
        max = 160.0,
        step = 4.0,
        precision = 0,
        description = "Maximum scan radius in blocks"
    )

    val closingColor by color(
        name = "Closing Color",
        value = Color4b(255, 196, 68, 240),
        description = "Highlight color for containers about to open"
    )

    val openColor by color(
        name = "Open Color",
        value = Color4b(84, 240, 148, 245),
        description = "Highlight color when container is open or <= 3s left"
    )

    private val marks = ConcurrentHashMap<BlockPos, WardenMark>()
    private val lootCooldowns = ConcurrentHashMap<BlockPos, Long>()

    @Volatile
    private var cachedContainers: List<CachedContainer> = emptyList()
    private var lastContainerScanMs = 0L

    private var pendingInteractPos: BlockPos? = null
    private var pendingInteractMs = 0L
    private var activeOpenPos: BlockPos? = null
    private var activeOpenContainerId = -1
    private var sawItemsInActiveOpen = false

    private val projectedBox = ProjectedBox()

    override fun onDisable() {
        resetAll()
    }

    override fun onWorldChange() {
        resetAll()
    }

    private fun resetAll() {
        marks.clear()
        lootCooldowns.clear()
        cachedContainers = emptyList()
        lastContainerScanMs = 0L
        pendingInteractPos = null
        pendingInteractMs = 0L
        activeOpenPos = null
        activeOpenContainerId = -1
        sawItemsInActiveOpen = false
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        val level = mc.level ?: return
        when (val packet = event.packet) {
            is ServerboundUseItemOnPacket -> {
                val rawPos = packet.hitResult.blockPos
                val canonical = canonicalContainerPos(level, rawPos)
                val be = level.getBlockEntity(canonical)
                if (be is ChestBlockEntity || be is BarrelBlockEntity) {
                    pendingInteractPos = canonical
                    pendingInteractMs = System.currentTimeMillis()
                }
            }

            is ServerboundContainerClosePacket -> {
                if (autoRemove && activeOpenPos != null) {
                    handleOpenContainerClosed(level)
                }
            }
        }
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        val now = System.currentTimeMillis()
        when (val packet = event.packet) {
            is ClientboundLoginPacket, is ClientboundRespawnPacket -> {
                resetAll()
            }

            is ClientboundOpenScreenPacket -> {
                val interacted = pendingInteractPos
                if (interacted != null && now - pendingInteractMs <= 2500L) {
                    activeOpenPos = interacted
                    activeOpenContainerId = packet.containerId
                    sawItemsInActiveOpen = false
                }
            }

            is ClientboundBlockEventPacket -> {
                if (!autoRemove || packet.b0 != 1) return
                val level = mc.level ?: return
                val pos = canonicalContainerPos(level, packet.pos)
                val mark = marks[pos] ?: return
                if (packet.b1 > 0) {
                    mark.observedOpenedByOther = true
                    mark.closedAfterObservedAtMs = 0L
                } else if (mark.observedOpenedByOther && mark.closedAfterObservedAtMs == 0L) {
                    mark.closedAfterObservedAtMs = now
                }
            }
        }
    }

    @Commando
    fun onScreenClose(event: ScreenCloseEvent) {
        if (!autoRemove) return
        if (event.screen is AbstractContainerScreen<*> && activeOpenPos != null) {
            val level = mc.level ?: return
            handleOpenContainerClosed(level)
        }
    }

    @Commando
    fun onUpdate(@Suppress("UNUSED_PARAMETER") event: PlayerUpdateEvent) = safeRun {
        val level = mc.level ?: return@safeRun
        val player = mc.player ?: return@safeRun
        if (!inGame) return@safeRun

        val now = System.currentTimeMillis()

        // Track looted state while player has a marked container open.
        trackLocalOpenContainer(level, player)

        // Refresh container block list periodically (~150 ms) to avoid per-tick chunk scanning overhead.
        if (now - lastContainerScanMs >= CONTAINER_SCAN_INTERVAL_MS) {
            cachedContainers = scanContainers(level, player)
            lastContainerScanMs = now
        }

        val containerMap = HashMap<BlockPos, CachedContainer>(cachedContainers.size)
        for (c in cachedContainers) {
            containerMap[c.pos] = c
        }

        // Prune expired loot cooldowns.
        lootCooldowns.entries.removeIf { it.value <= now }

        // Check barrel OPEN state transitions for auto-removal.
        if (autoRemove) {
            for (mark in marks.values) {
                if (mark.kind == ContainerKind.BARREL) {
                    val state = level.getBlockState(mark.pos)
                    if (state.hasProperty(BarrelBlock.OPEN)) {
                        val isOpen = state.getValue(BarrelBlock.OPEN)
                        if (isOpen) {
                            mark.observedOpenedByOther = true
                            mark.closedAfterObservedAtMs = 0L
                        } else if (mark.observedOpenedByOther && mark.closedAfterObservedAtMs == 0L) {
                            mark.closedAfterObservedAtMs = now
                        }
                    }
                }
            }
        }

        // Scan holograms above chests & barrels.
        if (cachedContainers.isNotEmpty()) {
            scanHolograms(level, player, cachedContainers, containerMap, now)
        }

        // Process expirations, cooldown resets, and post-loot removals.
        val rangeLimit = maxRange - 6.0
        val iter = marks.entries.iterator()
        while (iter.hasNext()) {
            val (pos, mark) = iter.next()
            val container = containerMap[pos]

            if (container != null) {
                mark.aabb = container.aabb
            }

            if (autoRemove) {
                val blockEntity = level.getBlockEntity(pos)
                if (blockEntity !is ChestBlockEntity && blockEntity !is BarrelBlockEntity) {
                    iter.remove()
                    continue
                }
                if (mark.closedAfterObservedAtMs > 0L && now - mark.closedAfterObservedAtMs >= OTHER_LOOT_REMOVE_DELAY_MS) {
                    lootCooldowns[pos] = now + LOOT_COOLDOWN_MS
                    iter.remove()
                    continue
                }
            }

            // Advance countdown to open if local timer reached 0.
            if (!mark.isOpenReady && now >= mark.expireAtMs) {
                mark.isOpenReady = true
            }

            val cx = mark.pos.x + 0.5
            val cy = mark.pos.y + 0.5
            val cz = mark.pos.z + 0.5
            val distSq = player.distanceToSqr(cx, cy, cz)
            if (distSq > maxRange * maxRange + 64.0) {
                iter.remove()
                continue
            }

            val holoSilentMs = now - mark.lastSeenHoloMs
            val stillInHoloRenderRange = distSq <= rangeLimit * rangeLimit
            if (autoRemove && stillInHoloRenderRange && holoSilentMs > HOLOGRAM_LOST_TIMEOUT_MS) {
                iter.remove()
                continue
            }

            if (now - mark.createdAtMs > MAX_MARK_LIFETIME_MS && holoSilentMs > 3000L) {
                iter.remove()
            }
        }
    }

    @Commando
    fun onOverlayRender(@Suppress("UNUSED_PARAMETER") event: OverlayRenderEvent) = safeRun {
        val player = mc.player ?: return@safeRun
        if (!inGame || marks.isEmpty()) return@safeRun

        val now = System.currentTimeMillis()
        val camPos = mc.gameRenderer.mainCamera().position()
        val camYaw = mc.gameRenderer.mainCamera().yRot()
        val matrix = MatrixControl.matrix4fStack

        val guiW = mc.window.guiScaledWidth.toFloat()
        val guiH = mc.window.guiScaledHeight.toFloat()
        val pulseWave = (sin((now % 100_000L) * 0.006) * 0.5 + 0.5).toFloat()

        for (mark in marks.values) {
            val remainingMs = (mark.expireAtMs - now).coerceAtLeast(0L)
            val remainingSec = ceil(remainingMs / 1000.0).toInt().coerceAtLeast(0)
            val isReadyOrCritical = mark.isOpenReady || remainingSec <= 3
            val baseColor = if (isReadyOrCritical) openColor else closingColor

            val aabb = mark.aabb
            val centerX = (aabb.minX + aabb.maxX) * 0.5
            val centerY = (aabb.minY + aabb.maxY) * 0.5
            val centerZ = (aabb.minZ + aabb.maxZ) * 0.5
            val dist = sqrt(
                (centerX - camPos.x) * (centerX - camPos.x) +
                    (centerY - camPos.y) * (centerY - camPos.y) +
                    (centerZ - camPos.z) * (centerZ - camPos.z)
            ).toFloat()

            var anyProjected = false

            if (showBoxes) {
                if (Box3DUtil.project(projectedBox, aabb.minX, aabb.minY, aabb.minZ, aabb.maxX, aabb.maxY, aabb.maxZ)) {
                    anyProjected = true
                    val fillAlpha = (52 + (if (isReadyOrCritical) 34f else 18f) * pulseWave).roundToInt().coerceIn(24, 130)
                    Box3DUtil.drawBox(
                        matrix = matrix,
                        box = projectedBox,
                        minX = aabb.minX, minY = aabb.minY, minZ = aabb.minZ,
                        maxX = aabb.maxX, maxY = aabb.maxY, maxZ = aabb.maxZ,
                        camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                        color = baseColor,
                        fill = true,
                        fillAlpha = fillAlpha,
                        shading = true,
                        outline = true,
                        glow = true,
                        thickness = if (isReadyOrCritical) 2.0f else 1.6f,
                        pipeline = ClientRenderPipeline.HUD_RECT
                    )
                }
            }

            val labelScreen = ProjectionUtil.worldToScreen(centerX, aabb.maxY + 0.45, centerZ)
            val onScreen = labelScreen != null &&
                labelScreen.z in 0f..1f &&
                labelScreen.x in 0f..guiW &&
                labelScreen.y in 0f..guiH

            if (onScreen) {
                anyProjected = true
            }

            if (showLabels && labelScreen != null && labelScreen.z in 0f..1f) {
                val timePart = if (mark.isOpenReady || remainingMs <= 0L) {
                    "ОТКРЫТ"
                } else {
                    WardenTimerParser.formatDuration(remainingSec)
                }
                val text = "${mark.kind.ruName} • $timePart • ${dist.roundToInt()}m"
                drawLabelBadge(matrix, labelScreen.x, labelScreen.y, text, baseColor, guiW, guiH)
            }

            if (offscreenArrows && !onScreen && !anyProjected) {
                drawOffscreenIndicator(
                    matrix = matrix,
                    camX = camPos.x,
                    camZ = camPos.z,
                    camYaw = camYaw,
                    targetX = centerX,
                    targetZ = centerZ,
                    guiW = guiW,
                    guiH = guiH,
                    color = baseColor,
                    remainingSec = if (mark.isOpenReady) 0 else remainingSec
                )
            }
        }
    }

    private fun trackLocalOpenContainer(level: ClientLevel, player: LocalPlayer) {
        val openPos = activeOpenPos ?: return
        val screen = currentScreen
        if (screen !is AbstractContainerScreen<*>) {
            if (autoRemove) {
                handleOpenContainerClosed(level)
            } else {
                activeOpenPos = null
                activeOpenContainerId = -1
            }
            return
        }

        val menu = screen.menu
        if (activeOpenContainerId != -1 && menu.containerId != activeOpenContainerId) return

        var hasAnyContainerSlot = false
        var allContainerSlotsEmpty = true
        for (slot in menu.slots) {
            if (slot.container !== player.inventory) {
                hasAnyContainerSlot = true
                if (!slot.item.isEmpty) {
                    allContainerSlotsEmpty = false
                    break
                }
            }
        }

        if (hasAnyContainerSlot && !allContainerSlotsEmpty) {
            sawItemsInActiveOpen = true
        } else if (hasAnyContainerSlot && sawItemsInActiveOpen && allContainerSlotsEmpty && autoRemove) {
            markAsLooted(openPos)
            activeOpenPos = null
            activeOpenContainerId = -1
            sawItemsInActiveOpen = false
        }
    }

    private fun handleOpenContainerClosed(level: ClientLevel) {
        val openPos = activeOpenPos ?: return
        val canonical = canonicalContainerPos(level, openPos)
        if (marks.containsKey(canonical)) {
            markAsLooted(canonical)
        }
        activeOpenPos = null
        activeOpenContainerId = -1
        sawItemsInActiveOpen = false
    }

    private fun markAsLooted(pos: BlockPos) {
        marks.remove(pos)
        lootCooldowns[pos] = System.currentTimeMillis() + LOOT_COOLDOWN_MS
    }

    private fun scanContainers(level: ClientLevel, player: LocalPlayer): List<CachedContainer> {
        val trackChests = containers.contains("Chests")
        val trackBarrels = containers.contains("Barrels")
        if (!trackChests && !trackBarrels) return emptyList()

        val range = maxRange
        val rangeSq = range * range
        val playerPos = player.blockPosition()
        val chunkRange = ceil(range / 16.0).toInt()
        val centerChunkX = playerPos.x shr 4
        val centerChunkZ = playerPos.z shr 4
        val context = CollisionContext.empty()
        val result = ArrayList<CachedContainer>(32)

        for (cx in centerChunkX - chunkRange..centerChunkX + chunkRange) {
            for (cz in centerChunkZ - chunkRange..centerChunkZ + chunkRange) {
                if (!level.hasChunk(cx, cz)) continue
                val chunk = level.getChunk(cx, cz)

                for ((pos, blockEntity) in chunk.blockEntities) {
                    val kind = when (blockEntity) {
                        is ChestBlockEntity -> if (trackChests) ContainerKind.CHEST else null
                        is BarrelBlockEntity -> if (trackBarrels) ContainerKind.BARREL else null
                        else -> null
                    } ?: continue

                    val dx = pos.x + 0.5 - player.x
                    val dy = pos.y + 0.5 - player.y
                    val dz = pos.z + 0.5 - player.z
                    if (dx * dx + dy * dy + dz * dz > rangeSq) continue

                    val state = blockEntity.blockState
                    var aabb = state.getShape(level, pos, context).bounds()
                        .move(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble())
                        .inflate(0.025)

                    if (kind == ContainerKind.CHEST && state.hasProperty(ChestBlock.TYPE)) {
                        when (state.getValue(ChestBlock.TYPE)) {
                            ChestType.LEFT -> {
                                val dir = ChestBlock.getConnectedDirection(state)
                                val neighbor = pos.relative(dir)
                                val neighborState = level.getBlockState(neighbor)
                                if (neighborState.hasProperty(ChestBlock.TYPE)) {
                                    aabb = aabb.minmax(
                                        neighborState.getShape(level, neighbor, context).bounds()
                                            .move(neighbor.x.toDouble(), neighbor.y.toDouble(), neighbor.z.toDouble())
                                            .inflate(0.025)
                                    )
                                }
                            }
                            ChestType.RIGHT -> continue
                            else -> {}
                        }
                    }

                    result.add(CachedContainer(pos.immutable(), kind, aabb))
                }
            }
        }
        return result
    }

    private fun scanHolograms(
        level: ClientLevel,
        player: LocalPlayer,
        containerList: List<CachedContainer>,
        containerMap: Map<BlockPos, CachedContainer>,
        now: Long
    ) {
        val thresholdSec = alertTime.toInt().coerceAtLeast(1)

        // Track best parsed hologram state per container on this tick.
        val observedStates = HashMap<BlockPos, ParsedTimer>(16)

        for (entity in level.entitiesForRendering()) {
            val rawText = when (entity) {
                is ArmorStand -> {
                    val custom = entity.customName?.string
                    if (!custom.isNullOrBlank()) custom
                    else if (entity.hasCustomName()) entity.displayName.string
                    else null
                }
                is Display.TextDisplay -> entity.text.string
                else -> null
            } ?: continue

            val parsed = WardenTimerParser.parse(rawText) ?: continue
            val matched = findNearestContainer(entity.x, entity.y, entity.z, containerList) ?: continue

            // If multiple holograms sit above the same chest (e.g. a Countdown + another line), keep Countdown.
            val prev = observedStates[matched.pos]
            if (prev == null || (prev !is ParsedTimer.Countdown && parsed is ParsedTimer.Countdown)) {
                observedStates[matched.pos] = parsed
            }
        }

        for ((pos, parsed) in observedStates) {
            val container = containerMap[pos] ?: continue
            val cooldownUntil = lootCooldowns[pos]
            if (cooldownUntil != null && now < cooldownUntil) {
                continue
            }

            val existing = marks[pos]
            when (parsed) {
                is ParsedTimer.Countdown -> {
                    val secs = parsed.seconds
                    if (existing != null) {
                        // Server reset chest cooldown back to a high timer -> container was looted/restarted.
                        val wasAlmostOrReady = existing.isOpenReady || existing.lastSecondsSeen <= 3
                        if (autoRemove && secs > thresholdSec + 4 && (wasAlmostOrReady || secs - existing.lastSecondsSeen >= 10)) {
                            marks.remove(pos)
                            continue
                        }

                        existing.lastSeenHoloMs = now
                        existing.lastSecondsSeen = secs
                        existing.isOpenReady = secs <= 0
                        val targetExpire = now + secs * 1000L
                        // Smooth correction so visual countdown doesn't jitter by +/- 1s around second boundaries.
                        if (kotlin.math.abs(targetExpire - existing.expireAtMs) > 900L) {
                            existing.expireAtMs = targetExpire
                        }
                    } else if (secs <= thresholdSec) {
                        val newMark = WardenMark(
                            pos = pos,
                            kind = container.kind,
                            aabb = container.aabb,
                            isOpenReady = secs <= 0,
                            expireAtMs = now + secs * 1000L,
                            lastSecondsSeen = secs,
                            lastSeenHoloMs = now,
                            createdAtMs = now
                        )
                        marks[pos] = newMark
                        triggerAlert(newMark, player, secs)
                    }
                }

                ParsedTimer.OpenReady -> {
                    if (existing != null) {
                        existing.isOpenReady = true
                        existing.expireAtMs = now
                        existing.lastSecondsSeen = 0
                        existing.lastSeenHoloMs = now
                    } else if (markOpen) {
                        val newMark = WardenMark(
                            pos = pos,
                            kind = container.kind,
                            aabb = container.aabb,
                            isOpenReady = true,
                            expireAtMs = now,
                            lastSecondsSeen = 0,
                            lastSeenHoloMs = now,
                            createdAtMs = now
                        )
                        marks[pos] = newMark
                        triggerAlert(newMark, player, 0)
                    }
                }
            }
        }
    }

    private fun findNearestContainer(
        hx: Double,
        hy: Double,
        hz: Double,
        containers: List<CachedContainer>
    ): CachedContainer? {
        var best: CachedContainer? = null
        var bestDistSq = Double.MAX_VALUE

        for (c in containers) {
            val aabb = c.aabb
            val cx = (aabb.minX + aabb.maxX) * 0.5
            val cy = (aabb.minY + aabb.maxY) * 0.5
            val cz = (aabb.minZ + aabb.maxZ) * 0.5

            val dy = hy - cy
            if (dy < -0.5 || dy > 4.2) continue

            val dx = hx - cx
            val dz = hz - cz
            val horizDistSq = dx * dx + dz * dz
            val maxHoriz = if (aabb.maxX - aabb.minX > 1.3 || aabb.maxZ - aabb.minZ > 1.3) 2.25 else 1.85
            if (horizDistSq > maxHoriz * maxHoriz) continue

            val score = horizDistSq + dy * dy * 0.25
            if (score < bestDistSq) {
                bestDistSq = score
                best = c
            }
        }
        return best
    }

    private fun triggerAlert(mark: WardenMark, player: LocalPlayer, secondsLeft: Int) {
        if (mark.notifiedForCycle) return
        mark.notifiedForCycle = true

        val cx = (mark.aabb.minX + mark.aabb.maxX) * 0.5
        val cy = (mark.aabb.minY + mark.aabb.maxY) * 0.5
        val cz = (mark.aabb.minZ + mark.aabb.maxZ) * 0.5
        val dist = sqrt(player.distanceToSqr(cx, cy, cz)).roundToInt()

        val statusText = if (secondsLeft <= 0) {
            "${mark.kind.ruName} открыт! (${dist}m)"
        } else {
            "${mark.kind.ruName} откроется через ${secondsLeft}с (${dist}m)"
        }

        if (notifyPopup) {
            if (secondsLeft <= 0) {
                NotificationManager.success("WardenHelper", statusText)
            } else {
                NotificationManager.warn("WardenHelper", statusText)
            }
        }

        if (notifyChat) {
            val coords = "[${mark.pos.x}, ${mark.pos.y}, ${mark.pos.z}]"
            if (secondsLeft <= 0) {
                ChatUtil.success("§a$statusText §7$coords")
            } else {
                ChatUtil.info("§e$statusText §7$coords")
            }
        }

        if (notifySound) {
            val pitch = if (secondsLeft <= 0) 1.45f else 1.15f
            runCatching { player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, pitch) }
        }
    }

    private fun drawLabelBadge(
        matrix: org.joml.Matrix4f,
        screenX: Float,
        screenY: Float,
        text: String,
        accent: Color4b,
        guiW: Float,
        guiH: Float
    ) {
        val font = Fonts.google_sans_medium
        val fontSize = 8.0f
        val padX = 4.5f
        val padY = 2.5f
        val textW = font.getWidth(text, fontSize)
        val badgeW = textW + padX * 2f
        val badgeH = fontSize + padY * 2f

        val bx = (screenX - badgeW * 0.5f).coerceIn(4f, max(4f, guiW - badgeW - 4f))
        val by = (screenY - badgeH).coerceIn(4f, max(4f, guiH - badgeH - 4f))

        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = bx,
            y = by,
            width = badgeW,
            height = badgeH,
            radius = 3.5f,
            color = Color4b(10, 12, 18, 190),
            borderWidth = 0.85f,
            borderColor = accent.with(a = 175),
            pipeline = ClientRenderPipeline.HUD_RECT
        )

        font.drawString(
            matrix = matrix,
            text = text,
            x = bx + padX,
            y = by + padY,
            size = fontSize,
            color = Color4b(245, 248, 255, 245),
            shadow = true,
            pipeline = ClientRenderPipeline.HUD_TEXT
        )
    }

    private fun drawOffscreenIndicator(
        matrix: org.joml.Matrix4f,
        camX: Double,
        camZ: Double,
        camYaw: Float,
        targetX: Double,
        targetZ: Double,
        guiW: Float,
        guiH: Float,
        color: Color4b,
        remainingSec: Int
    ) {
        val dx = (targetX - camX).toFloat()
        val dz = (targetZ - camZ).toFloat()
        val targetYaw = Math.toDegrees(atan2(-dx.toDouble(), dz.toDouble())).toFloat()
        val relYaw = Mth.wrapDegrees(targetYaw - camYaw)

        val rad = relYaw * (PI.toFloat() / 180f)
        val dirX = sin(rad)
        val dirY = -cos(rad)

        val cx = guiW * 0.5f
        val cy = guiH * 0.5f
        val r = min(84f, min(cx, cy) - 24f).coerceAtLeast(28f)
        val px = cx + dirX * r
        val py = cy + dirY * r

        val label = if (remainingSec <= 0) "OPEN" else "${remainingSec}s"
        val font = Fonts.google_sans_medium
        val fontSize = 7.5f
        val textW = font.getWidth(label, fontSize)
        val badgeW = max(16f, textW + 7f)
        val badgeH = fontSize + 4.5f

        val bx = (px - badgeW * 0.5f).coerceIn(4f, max(4f, guiW - badgeW - 4f))
        val by = (py - badgeH * 0.5f).coerceIn(4f, max(4f, guiH - badgeH - 4f))

        RenderUtils.roundedRectWithBorder(
            matrix = matrix,
            x = bx,
            y = by,
            width = badgeW,
            height = badgeH,
            radius = 3.5f,
            color = Color4b(12, 15, 22, 185),
            borderWidth = 1.0f,
            borderColor = color,
            pipeline = ClientRenderPipeline.HUD_RECT
        )
        font.drawString(
            matrix = matrix,
            text = label,
            x = bx + (badgeW - textW) * 0.5f,
            y = by + 2.25f,
            size = fontSize,
            color = color.with(a = 245),
            shadow = true,
            pipeline = ClientRenderPipeline.HUD_TEXT
        )
    }

    private fun canonicalContainerPos(level: ClientLevel, pos: BlockPos): BlockPos {
        val state = level.getBlockState(pos)
        if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT) {
            val dir = ChestBlock.getConnectedDirection(state)
            return pos.relative(dir).immutable()
        }
        return pos.immutable()
    }

    private const val CONTAINER_SCAN_INTERVAL_MS = 150L
    private const val OTHER_LOOT_REMOVE_DELAY_MS = 600L
    private const val LOOT_COOLDOWN_MS = 10_000L
    private const val HOLOGRAM_LOST_TIMEOUT_MS = 4_500L
    private const val MAX_MARK_LIFETIME_MS = 90_000L
}
