package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.ClientInput
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Input
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.AnvilBlock
import net.minecraft.world.level.block.BushBlock
import net.minecraft.world.level.block.ButtonBlock
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.DiodeBlock
import net.minecraft.world.level.block.DoorBlock
import net.minecraft.world.level.block.DragonEggBlock
import net.minecraft.world.level.block.EnderChestBlock
import net.minecraft.world.level.block.FallingBlock
import net.minecraft.world.level.block.FenceGateBlock
import net.minecraft.world.level.block.HoneyBlock
import net.minecraft.world.level.block.LadderBlock
import net.minecraft.world.level.block.LeverBlock
import net.minecraft.world.level.block.PressurePlateBlock
import net.minecraft.world.level.block.RedstoneWireBlock
import net.minecraft.world.level.block.ScaffoldingBlock
import net.minecraft.world.level.block.ShulkerBoxBlock
import net.minecraft.world.level.block.SlimeBlock
import net.minecraft.world.level.block.TntBlock
import net.minecraft.world.level.block.TorchBlock
import net.minecraft.world.level.block.TrapDoorBlock
import net.minecraft.world.level.block.VineBlock
import net.minecraft.world.level.block.WebBlock
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.floor

object ScaffoldModule : Module(
    name = "Scaffold",
    category = PLAYER,
    description = "Places blocks under you automatically with Grim Anti-Cheat bypass",
    subCategory = SubCategory.WORLD
) {
    private const val SCAFFOLD_RETARGET_DEG = 4.0f

    enum class Mode(val displayName: String) {
        FAST("Fast"),
        LEGIT("Legit"),
        EAGLE("Eagle")
    }

    val mode by enum(
        name = "Mode",
        defaultValue = Mode.FAST,
        nameMapper = { it.displayName },
        description = "Fast - rapid silent placement; Legit - SafeWalk sneak; Eagle - FastBridge edge tap"
    )

    val eagleSneakTicks by number(
        name = "Eagle Ticks",
        value = 2.0,
        min = 1.0,
        max = 5.0,
        step = 1.0,
        precision = 0,
        unit = "ticks",
        description = "Maximum ticks to hold sneak at edge before releasing in Eagle mode",
        isVisible = { mode == Mode.EAGLE }
    )

    val safeWalk by boolean(
        name = "SafeWalk",
        value = true,
        description = "Sneaks at block edges to prevent falling into the void"
    )

    val clientLook by boolean(
        name = "Client Look",
        value = false,
        description = "Visibly turns camera down towards the bridge (disabled by default for free camera)"
    )

    val randomize by boolean(
        name = "Randomize",
        value = true,
        description = "Adds mouse dot jitter and click variance to bypass DuplicateRotPlace"
    )

    val tower by boolean(
        name = "Tower",
        value = true,
        description = "Hold Space while stationary to build a pillar straight up"
    )

    val sameY by boolean(
        name = "Same Y",
        value = true,
        description = "Locks placement height to your starting Y level"
    )

    val sprint by boolean(
        name = "Sprint",
        value = false,
        description = "Allows sprinting while bridging"
    )

    val swing by boolean(
        name = "Swing",
        value = true,
        description = "Swings hand when placing blocks"
    )

    val swapBack by boolean(
        name = "Swap Back",
        value = false,
        description = "Switches back to previous item when scaffold is disabled (off by default to prevent BadPackets/Post flags)"
    )

    val placeDelay by number(
        name = "Delay",
        value = 50.0,
        min = 0.0,
        max = 300.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Base delay between block placements"
    )

    data class Placement(
        val targetPos: BlockPos,
        val supportPos: BlockPos,
        val face: Direction,
        val hitVec: Vec3
    )

    private val placeTimer = TimerUtil()
    private var nextDelay = 50L
    private var originalSlot = -1
    private var lockY = Int.MIN_VALUE
    private var lastPlacement: Placement? = null
    private var placedThisTick = false
    private var activeRotation: Rotation? = null
    private var sneakTicks = 0

    override fun onEnable() {
        placeTimer.reset()
        nextDelay = placeDelay.toLong()
        originalSlot = -1
        lastPlacement = null
        placedThisTick = false
        activeRotation = null
        sneakTicks = 0
        val player = mc.player
        lockY = if (player != null) floor(player.y - 0.5).toInt() else Int.MIN_VALUE
    }

    override fun onDisable() {
        restoreSlot()
        RotationManager.resetImmediate()
        lockY = Int.MIN_VALUE
        lastPlacement = null
        placedThisTick = false
        activeRotation = null
        sneakTicks = 0
    }

    fun shouldPreventSprint(): Boolean {
        return isEnabled() && !sprint && mode != Mode.EAGLE
    }

    /**
     * SafeWalk / Eagle mechanics:
     * When near an edge, forces sneak so Minecraft's collision engine clamps movement.
     * In Eagle mode, holds sneak for 1-2 ticks at the edge until placed, then releases.
     */
    fun onInputUpdate(input: ClientInput) {
        if (!isEnabled()) return
        val player = mc.player ?: return
        val level = mc.level ?: return

        // In Tower mode while jumping, do not sneak
        val isTowering = tower && mc.options.keyJump.isDown && !MoveUtil.isMoving()
        if (isTowering) return

        val atEdge = shouldSafeWalk(player, level)
        val shouldSneak = when (mode) {
            Mode.EAGLE -> {
                if (atEdge) {
                    if (sneakTicks < eagleSneakTicks.toInt()) {
                        sneakTicks++
                        true
                    } else {
                        false
                    }
                } else {
                    sneakTicks = 0
                    false
                }
            }
            Mode.LEGIT -> atEdge
            Mode.FAST -> safeWalk && atEdge
        }

        if (shouldSneak) {
            val keys = input.keyPresses
            input.keyPresses = Input(
                keys.forward(),
                keys.backward(),
                keys.left(),
                keys.right(),
                keys.jump(),
                true, // Force sneak at edge!
                if (mode == Mode.EAGLE) sprint else false
            )
        }
    }

    private fun shouldSafeWalk(player: LocalPlayer, level: ClientLevel): Boolean {
        if (!player.onGround()) return false
        if (!MoveUtil.isMoving()) return false

        // Predict 0.18 blocks ahead in current movement direction
        val motion = MoveUtil.forward(0.18)
        val predictedX = player.x + motion[0]
        val predictedZ = player.z + motion[1]
        val checkY = if (sameY && lockY != Int.MIN_VALUE) lockY else floor(player.y - 0.5).toInt()

        val checkPos = BlockPos(floor(predictedX).toInt(), checkY, floor(predictedZ).toInt())
        val state = level.getBlockState(checkPos)
        return state.canBeReplaced() || state.isAir
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        placedThisTick = false

        safeRun {
            if (currentScreen != null) return@safeRun
            if (player.isDeadOrDying) return@safeRun
            if (player.isUsingItem()) return@safeRun

            // Vertical pillar tower
            handleTower(player)

            // Select block (swaps only if current slot is not a valid block)
            if (!ensureBlockSelected()) {
                return@safeRun
            }

            val placement = findPlacement(player, level)
            lastPlacement = placement

            // Continuous rotation steering through the legit path planner: the
            // aim is kept on the bridge with human-like micro-movements so the
            // server yaw never snaps back to the camera between blocks.
            val targetRot = if (placement != null) {
                RotationUtil.getRotationToVec(placement.hitVec, player.eyePosition)
            } else if (activeRotation != null) {
                activeRotation!!
            } else {
                Rotation(player.yRot, 80.0f)
            }
            val fixedRot = GCDUtil.applyGCD(targetRot, RotationManager.getServerRotation())
            activeRotation = fixedRot

            if (!RotationManager.retargetPath(fixedRot, SCAFFOLD_RETARGET_DEG)) {
                RotationManager.submitPath(
                    target = fixedRot,
                    gcd = true,
                    postPathHoldTicks = 1,
                    clientLook = clientLook
                )
            }

            if (placement != null) {
                // Raytrace verification along the rotation the server will see
                val checkRot = if (clientLook) Rotation(player.yRot, player.xRot) else RotationManager.getServerRotation()
                val hitResult = rayTraceToFace(player, level, checkRot, placement.supportPos, placement.face)

                // Strict Grim bypass checks:
                // 1. Valid raytrace hit onto the exact clicked face (RotationPlace)
                // 2. Eyes in correct half-space for both current and predicted eye positions (PositionPlace)
                // 3. Max 1 placement per tick (MultiPlace)
                val predEye = player.eyePosition.add(player.deltaMovement.x * 1.2, player.deltaMovement.y * 1.2, player.deltaMovement.z * 1.2)
                val eyeSideValid = isEyeOnCorrectSideOfFace(player.eyePosition, placement.supportPos, placement.face) &&
                        isEyeOnCorrectSideOfFace(predEye, placement.supportPos, placement.face)

                if (hitResult != null && eyeSideValid) {
                    if (placeTimer.hasElapsed(nextDelay) && !placedThisTick) {
                        if (placeBlock(player, hitResult)) {
                            placedThisTick = true
                            rollNextDelay()
                            placeTimer.reset()
                        }
                    }
                }
            }
        }
    }

    /**
     * Grim PositionPlace check:
     * Player eyes must be strictly in the positive half-space of the clicked face normal.
     * Incorporates safety margin to prevent false flags due to bounding box penetration or movement threshold.
     */
    private fun isEyeOnCorrectSideOfFace(eyePos: Vec3, sup: BlockPos, face: Direction, margin: Double = 0.04): Boolean {
        return when (face) {
            Direction.EAST -> eyePos.x > sup.x + 1.0 + margin
            Direction.WEST -> eyePos.x < sup.x - margin
            Direction.SOUTH -> eyePos.z > sup.z + 1.0 + margin
            Direction.NORTH -> eyePos.z < sup.z - margin
            Direction.UP -> eyePos.y > sup.y + 1.0 + margin
            Direction.DOWN -> eyePos.y < sup.y - margin
        }
    }

    private fun rollNextDelay() {
        val rng = ThreadLocalRandom.current()
        val jitter = if (randomize) rng.nextLong(-10, 15) else 0L
        nextDelay = (placeDelay.toLong() + jitter).coerceAtLeast(0L)
    }

    @Commando
    fun onRender(event: OverlayRenderEvent) {
        if (!isEnabled()) return
        val count = getBlockCount()
        val text = "Blocks: $count"
        val screenW = mc.window.guiScaledWidth.toFloat()
        val screenH = mc.window.guiScaledHeight.toFloat()
        val matrix = MatrixControl.matrix4fStack
        val color = if (count > 16) {
            Color4b(240, 240, 245, 240)
        } else if (count > 0) {
            Color4b(255, 185, 30, 240)
        } else {
            Color4b(255, 60, 60, 240)
        }

        Fonts.google_sans_medium.drawCenteredString(
            matrix = matrix,
            text = text,
            centerX = screenW * 0.5f,
            y = screenH * 0.5f + 16f,
            size = 9.5f,
            color = color,
            shadow = true,
            pipeline = ClientRenderPipeline.HUD_TEXT
        )
    }

    // ------------------------------------------------------------------
    // Tower Handling
    // ------------------------------------------------------------------

    private fun handleTower(player: LocalPlayer) {
        if (!tower || !mc.options.keyJump.isDown) return
        if (MoveUtil.isMoving()) return // Only pure vertical tower when stationary

        if (player.onGround()) {
            player.deltaMovement = Vec3(player.deltaMovement.x, 0.42, player.deltaMovement.z)
            lockY = floor(player.y + 0.5).toInt()
        }
    }

    // ------------------------------------------------------------------
    // Placement Search
    // ------------------------------------------------------------------

    private fun predictTargetPos(player: LocalPlayer, targetY: Int, level: ClientLevel): BlockPos? {
        val feetX = floor(player.x).toInt()
        val feetZ = floor(player.z).toInt()
        val underFeet = BlockPos(feetX, targetY, feetZ)

        // If player is standing directly over air, place right under feet
        if (level.getBlockState(underFeet).canBeReplaced()) {
            return underFeet
        }

        if (MoveUtil.isMoving()) {
            val velX = player.deltaMovement.x
            val velZ = player.deltaMovement.z
            val speedSq = velX * velX + velZ * velZ

            // 1. Kinetic vector prediction using current physics deltaMovement
            if (speedSq > 0.0005) {
                val factor = if (sprint) 1.75 else 1.25
                val predX = player.x + velX * factor
                val predZ = player.z + velZ * factor
                val predPos = BlockPos(floor(predX).toInt(), targetY, floor(predZ).toInt())
                if (level.getBlockState(predPos).canBeReplaced()) {
                    return predPos
                }
            }

            // 2. Directional forward fallback
            val forwardDistance = if (sprint) 0.50 else 0.35
            val motion = MoveUtil.forward(forwardDistance)
            val aheadPos = BlockPos(
                floor(player.x + motion[0]).toInt(),
                targetY,
                floor(player.z + motion[1]).toInt()
            )
            if (level.getBlockState(aheadPos).canBeReplaced()) {
                return aheadPos
            }
        }
        return null
    }

    private fun findPlacement(player: LocalPlayer, level: ClientLevel): Placement? {
        val isTowering = tower && mc.options.keyJump.isDown && !MoveUtil.isMoving()

        if (sameY && !isTowering && lockY != Int.MIN_VALUE) {
            if (player.y < lockY - 1.5) {
                lockY = floor(player.y - 0.5).toInt()
            }
        } else {
            lockY = floor(player.y - 0.5).toInt()
        }

        val targetY = lockY
        val targetPos = predictTargetPos(player, targetY, level) ?: return null

        val neighbours = arrayOf(
            Direction.DOWN,
            Direction.NORTH,
            Direction.SOUTH,
            Direction.WEST,
            Direction.EAST,
            Direction.UP
        )

        val eyePos = player.eyePosition
        val predEye = eyePos.add(player.deltaMovement.x * 1.2, player.deltaMovement.y * 1.2, player.deltaMovement.z * 1.2)

        for (dir in neighbours) {
            val sup = targetPos.relative(dir)
            val state = level.getBlockState(sup)
            // Grim AirLiquidPlace check: support block must be sturdy solid, not air/fluid
            if (state.isAir || state.canBeReplaced() || state.hasBlockEntity()) continue
            if (!state.fluidState.isEmpty) continue

            val face = dir.opposite
            if (!state.isFaceSturdy(level, sup, face)) continue

            // Grim PositionPlace pre-check: eye must be on the correct side of the face for both current & next tick
            if (!isEyeOnCorrectSideOfFace(eyePos, sup, face, 0.04)) continue
            if (!isEyeOnCorrectSideOfFace(predEye, sup, face, 0.02)) continue

            val rng = ThreadLocalRandom.current()
            // Grim FabricatedPlace check: cursor offsets must stay safely inside [0.18, 0.82]
            val randU = if (randomize) rng.nextDouble(-0.12, 0.12) else 0.0
            val randV = if (randomize) rng.nextDouble(-0.12, 0.12) else 0.0

            val cursorU = (0.5 + randU).coerceIn(0.18, 0.82)
            val cursorV = (0.5 + randV).coerceIn(0.18, 0.82)
            val topEdgeY = (0.84 + randV * 0.2).coerceIn(0.72, 0.92)

            // Calculate exact facePoint on the outer face surface
            val facePoint = when (face) {
                Direction.UP -> Vec3(sup.x + cursorU, sup.y + 1.0, sup.z + cursorV)
                Direction.DOWN -> Vec3(sup.x + cursorU, sup.y + 0.0, sup.z + cursorV)
                Direction.NORTH -> Vec3(sup.x + cursorU, sup.y + topEdgeY, sup.z + 0.0)
                Direction.SOUTH -> Vec3(sup.x + cursorU, sup.y + topEdgeY, sup.z + 1.0)
                Direction.WEST -> Vec3(sup.x + 0.0, sup.y + topEdgeY, sup.z + cursorU)
                Direction.EAST -> Vec3(sup.x + 1.0, sup.y + topEdgeY, sup.z + cursorU)
            }

            // Grim FarPlace check: distance must be strictly within safe block reach (<= 3.95)
            if (eyePos.distanceTo(facePoint) > 3.95 || predEye.distanceTo(facePoint) > 4.05) continue

            return Placement(targetPos, sup, face, facePoint)
        }

        return null
    }

    private fun sanitizeHitResult(hit: BlockHitResult, expectedPos: BlockPos, face: Direction): BlockHitResult {
        val loc = hit.location
        val cx = (loc.x - expectedPos.x).coerceIn(0.08, 0.92)
        val cy = (loc.y - expectedPos.y).coerceIn(0.08, 0.92)
        val cz = (loc.z - expectedPos.z).coerceIn(0.08, 0.92)

        val fixedLoc = when (face) {
            Direction.UP -> Vec3(expectedPos.x + cx, expectedPos.y + 1.0, expectedPos.z + cz)
            Direction.DOWN -> Vec3(expectedPos.x + cx, expectedPos.y + 0.0, expectedPos.z + cz)
            Direction.NORTH -> Vec3(expectedPos.x + cx, expectedPos.y + cy, expectedPos.z + 0.0)
            Direction.SOUTH -> Vec3(expectedPos.x + cx, expectedPos.y + cy, expectedPos.z + 1.0)
            Direction.WEST -> Vec3(expectedPos.x + 0.0, expectedPos.y + cy, expectedPos.z + cz)
            Direction.EAST -> Vec3(expectedPos.x + 1.0, expectedPos.y + cy, expectedPos.z + cz)
        }

        return BlockHitResult(fixedLoc, face, expectedPos, false)
    }

    private fun rayTraceToFace(
        player: LocalPlayer,
        level: ClientLevel,
        rotation: Rotation,
        expectedPos: BlockPos,
        expectedFace: Direction,
        reach: Double = 3.95
    ): BlockHitResult? {
        val eyePos = player.eyePosition
        val lookVec = rotation.toDirectionVec()
        val endPos = eyePos.add(lookVec.scale(reach))

        val clip = level.clip(
            ClipContext(eyePos, endPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)
        )

        if (clip.type == HitResult.Type.BLOCK && clip.blockPos == expectedPos && clip.direction == expectedFace) {
            return sanitizeHitResult(clip, expectedPos, expectedFace)
        }
        return null
    }

    /**
     * Vanilla-compliant block placement:
     * Does NOT send manual ServerboundMovePlayerPacket to prevent TickTimer, Timer, PacketOrder, Post flags.
     * Rotation is sent through vanilla's regular sendChanges() pipeline via RotationManager.
     */
    private fun placeBlock(player: LocalPlayer, hitResult: BlockHitResult): Boolean {
        val gameMode = mc.gameMode ?: return false

        val held = player.inventory.nonEquipmentItems[player.inventory.selectedSlot]
        val hand = if (isValidBlock(held.item) && !held.isEmpty) {
            InteractionHand.MAIN_HAND
        } else if (isValidBlock(player.offhandItem.item) && !player.offhandItem.isEmpty) {
            InteractionHand.OFF_HAND
        } else {
            return false
        }

        val result = gameMode.useItemOn(player, hand, hitResult)
        if (result.consumesAction()) {
            if (mode == Mode.EAGLE) {
                sneakTicks = eagleSneakTicks.toInt()
            }
            if (swing) {
                player.swing(hand, SwingAnimation.DEFAULT, false)
            }
            return true
        }
        return false
    }

    // ------------------------------------------------------------------
    // Inventory & Block Selection
    // ------------------------------------------------------------------

    fun isValidBlock(item: Item): Boolean {
        if (item !is BlockItem) return false
        val block = item.block
        if (block is FallingBlock) return false // sand, gravel
        if (block is BushBlock) return false // grass, flowers, saplings
        if (block is TorchBlock) return false
        if (block is RedstoneWireBlock || block is DiodeBlock) return false
        if (block is ButtonBlock || block is LeverBlock || block is PressurePlateBlock) return false
        if (block is DoorBlock || block is TrapDoorBlock || block is FenceGateBlock) return false
        if (block is ChestBlock || block is EnderChestBlock || block is ShulkerBoxBlock) return false
        if (block is AnvilBlock || block is DragonEggBlock) return false
        if (block is WebBlock || block is TntBlock) return false
        if (block is SlimeBlock || block is HoneyBlock) return false
        if (block is LadderBlock || block is VineBlock || block is ScaffoldingBlock) return false
        return true
    }

    fun getBlockCount(): Int {
        val player = mc.player ?: return 0
        var total = 0
        val items = player.inventory.nonEquipmentItems
        for (i in 0 until 36) {
            val stack = items[i]
            if (isValidBlock(stack.item)) {
                total += stack.count
            }
        }
        return total
    }

    /**
     * Selects a block from hotbar or inventory.
     * Only changes slot if the currently held item is NOT already a valid block.
     * Never rapid-swaps back and forth to prevent BadPacketsA and Post (held item change).
     */
    private fun ensureBlockSelected(): Boolean {
        val player = mc.player ?: return false
        val items = player.inventory.nonEquipmentItems
        val selected = player.inventory.selectedSlot

        // Already holding a block: do nothing!
        if (isValidBlock(items[selected].item) && !items[selected].isEmpty) return true
        if (isValidBlock(player.offhandItem.item) && !player.offhandItem.isEmpty) return true

        // Find in hotbar (0..8)
        for (i in 0 until 9) {
            if (isValidBlock(items[i].item) && !items[i].isEmpty) {
                if (originalSlot == -1) {
                    originalSlot = selected
                }
                // Silent: vanilla syncs via ensureHasSentCarriedItem() on place/use.
                player.inventory.selectedSlot = i
                return true
            }
        }

        // Search main inventory (9..35) and swap to selected hotbar slot
        for (i in 9 until 36) {
            if (isValidBlock(items[i].item) && !items[i].isEmpty) {
                if (originalSlot == -1) {
                    originalSlot = selected
                }
                InventoryUtil.swapSlots(i, selected)
                return true
            }
        }

        return false
    }

    /**
     * Only called when Scaffold is explicitly disabled.
     * Restores original slot once without triggering BadPacketsA or Post.
     */
    private fun restoreSlot() {
        if (!swapBack || originalSlot == -1) {
            originalSlot = -1
            return
        }
        safeRun {
            if (originalSlot in 0..8 && player.inventory.selectedSlot != originalSlot) {
                // Silent: next place/use will sync via vanilla ensure.
                player.inventory.selectedSlot = originalSlot
            }
        }
        originalSlot = -1
    }
}
