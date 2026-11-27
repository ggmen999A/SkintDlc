package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.MoveFixMode
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.player.ScaffoldModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.ClientInput
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.BlockTags
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Input
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.FenceBlock
import net.minecraft.world.level.block.FenceGateBlock
import net.minecraft.world.level.block.LanternBlock
import net.minecraft.world.level.block.TrapDoorBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

object SpiderModule : Module(
    name = "Spider",
    category = MOVEMENT,
    description = "Climbs walls (Vanilla, Matrix, FunTime, Grim)",
    subCategory = SubCategory.RAGE
) {
    enum class SpiderMode(val displayName: String) {
        VANILLA("Vanilla"),
        MATRIX("Matrix"),
        FUNTIME("FunTime"),
        GRIM("Grim")
    }

    enum class MatrixMode(val displayName: String) {
        TICK("Tick"),
        BLOCKS("Blocks")
    }

    enum class FunTimeMode(val displayName: String) {
        FENCE("Fence"),
        BLOCKS("Blocks")
    }

    enum class GrimMode(val displayName: String) {
        AUTO("Auto"),
        BLOCKS("Blocks"),
        WATER("Water")
    }

    val mode by enum(
        name = "Mode",
        defaultValue = SpiderMode.VANILLA,
        nameMapper = { it.displayName },
        description = "Climb algorithm: Vanilla velocity, Matrix bypass, FunTime bypass, or alert-free Grim bypass"
    )

    val speed by number(
        name = "Climb Speed",
        value = 0.28,
        min = 0.1,
        max = 0.8,
        step = 0.02,
        precision = 2,
        description = "Climb speed for Vanilla mode",
        isVisible = { mode == SpiderMode.VANILLA }
    )

    val matrixMode by enum(
        name = "Matrix Mode",
        defaultValue = MatrixMode.TICK,
        nameMapper = { it.displayName },
        description = "Tick: ground-packet jump interval; Blocks: block-place climb for Matrix 7+",
        isVisible = { mode == SpiderMode.MATRIX }
    )

    val matrixDelay by number(
        name = "Matrix Delay",
        value = 3.0,
        min = 2.0,
        max = 8.0,
        step = 1.0,
        precision = 0,
        description = "Tick interval between Matrix climbs",
        isVisible = { mode == SpiderMode.MATRIX && matrixMode == MatrixMode.TICK }
    )

    val funTimeMode by enum(
        name = "FunTime Mode",
        defaultValue = FunTimeMode.FENCE,
        nameMapper = { it.displayName },
        description = "Fence: FunTime fence/wall/open-trapdoor climb; Blocks: Grim-safe block climb",
        isVisible = { mode == SpiderMode.FUNTIME }
    )

    val grimMode by enum(
        name = "Grim Mode",
        defaultValue = GrimMode.AUTO,
        nameMapper = { it.displayName },
        description = "Auto: blocks first then water bucket; Blocks: place blocks; Water: water bucket",
        isVisible = { mode == SpiderMode.GRIM }
    )

    val clientLook by boolean(
        name = "Client Look",
        value = false,
        description = "Visibly turns camera during block/water climb",
        isVisible = { usesBlockOrWaterMode() }
    )

    val placeDelay by number(
        name = "Place Delay",
        value = 50.0,
        min = 0.0,
        max = 200.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Base delay between block placements",
        isVisible = { usesBlocksMode() }
    )

    val randomize by boolean(
        name = "Randomize",
        value = true,
        description = "Adds GCD dot and timing variance to bypass Grim DuplicateRotPlace",
        isVisible = { usesBlockOrWaterMode() }
    )

    val swing by boolean(
        name = "Swing",
        value = true,
        description = "Swings hand when placing blocks or using water",
        isVisible = { usesBlockOrWaterMode() }
    )

    val swapBack by boolean(
        name = "Swap Back",
        value = false,
        description = "Restores previous hotbar slot after climbing ends",
        isVisible = { usesBlockOrWaterMode() }
    )

    private data class BlockPlacement(
        val targetPos: BlockPos,
        val supportPos: BlockPos,
        val face: Direction,
        val hitVec: Vec3
    )

    private const val GRIM_REACH = 4.2
    private const val FUNTIME_DELAY_MS = 240L
    private const val WATER_ACTION_DELAY_MS = 250L

    private val funTimeTimer = TimerUtil()
    private val placeTimer = TimerUtil()
    private val waterTimer = TimerUtil()

    private var matrixAirTicks = 0
    private var matrixShouldJump = false
    private var funTimeShouldJump = false
    private var groundSpoofed = false
    private var savedOnGround = false

    private var nextPlaceDelay = 50L
    private var originalSlot = -1
    private var placedThisTick = false
    private var activeRotation: Rotation? = null
    private var drivingRotation = false
    private var grimBlockClimbing = false
    private var grimWaterClimbing = false
    private var activeWaterPos: BlockPos? = null

    private fun usesBlocksMode(): Boolean = when (mode) {
        SpiderMode.GRIM -> grimMode != GrimMode.WATER
        SpiderMode.MATRIX -> matrixMode == MatrixMode.BLOCKS
        SpiderMode.FUNTIME -> funTimeMode == FunTimeMode.BLOCKS
        SpiderMode.VANILLA -> false
    }

    private fun usesBlockOrWaterMode(): Boolean = when (mode) {
        SpiderMode.GRIM -> true
        SpiderMode.MATRIX -> matrixMode == MatrixMode.BLOCKS
        SpiderMode.FUNTIME -> funTimeMode == FunTimeMode.BLOCKS
        SpiderMode.VANILLA -> false
    }

    override fun onEnable() {
        resetState()
    }

    override fun onDisable() {
        restoreSlotSafe()
        if (drivingRotation) {
            RotationManager.resetImmediate()
        }
        resetState()
    }

    override fun reset() {
        if (drivingRotation) {
            RotationManager.resetImmediate()
        }
        resetState()
    }

    private fun resetState() {
        funTimeTimer.reset()
        placeTimer.reset()
        waterTimer.reset()
        matrixAirTicks = 0
        matrixShouldJump = false
        funTimeShouldJump = false
        groundSpoofed = false
        savedOnGround = false
        nextPlaceDelay = placeDelay.toLong()
        originalSlot = -1
        placedThisTick = false
        activeRotation = null
        drivingRotation = false
        grimBlockClimbing = false
        grimWaterClimbing = false
        activeWaterPos = null
    }

    fun onInputUpdate(input: ClientInput) {
        if (!isEnabled()) return
        val player = mc.player ?: return
        if (ScaffoldModule.isEnabled()) return
        if (!grimBlockClimbing && !grimWaterClimbing) return

        val keys = input.keyPresses
        val desiredJump = when {
            grimWaterClimbing && player.isInWater -> true
            grimBlockClimbing && !player.isInWater && !player.isInLava && !player.onClimbable() -> {
                // Tap jump strictly on ground ticks so LivingEntity.aiStep resets noJumpDelay naturally
                player.onGround()
            }
            else -> return
        }

        if (desiredJump != keys.jump()) {
            input.keyPresses = Input(
                keys.forward(),
                keys.backward(),
                keys.left(),
                keys.right(),
                desiredJump,
                keys.shift(),
                keys.sprint()
            )
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return
        placedThisTick = false

        safeRun {
            if (currentScreen != null || player.isDeadOrDying || player.isSpectator || player.abilities.flying) {
                stopClimbingStates()
                return@safeRun
            }

            when (mode) {
                SpiderMode.VANILLA -> {
                    stopClimbingStates()
                    if (!player.horizontalCollision) return@safeRun
                    val vel = player.deltaMovement
                    player.deltaMovement = Vec3(vel.x, speed, vel.z)
                    player.fallDistance = 0.0
                }

                SpiderMode.MATRIX -> when (matrixMode) {
                    MatrixMode.TICK -> {
                        stopClimbingStates()
                        if (!player.horizontalCollision) {
                            matrixAirTicks = 0
                            matrixShouldJump = false
                        }
                    }
                    MatrixMode.BLOCKS -> {
                        if (!ScaffoldModule.isEnabled()) {
                            handleBlockClimb(player, level)
                        }
                    }
                }

                SpiderMode.FUNTIME -> when (funTimeMode) {
                    FunTimeMode.FENCE -> {
                        stopClimbingStates()
                    }
                    FunTimeMode.BLOCKS -> {
                        if (!ScaffoldModule.isEnabled()) {
                            handleBlockClimb(player, level)
                        }
                    }
                }

                SpiderMode.GRIM -> {
                    if (ScaffoldModule.isEnabled()) {
                        stopClimbingStates()
                        return@safeRun
                    }
                    handleGrimMode(player, level)
                }
            }
        }
    }

    /**
     * Runs right before LocalPlayer.sendChanges() serializes onGround into ServerboundMovePlayerPacket.
     * Setting onGround here guarantees the server sees ground=true at the pre-jump Y position,
     * rather than having Entity.move() overwrite it earlier in the tick.
     */
    fun onPreSendChanges(localPlayer: LocalPlayer) {
        if (!isEnabled()) return
        val level = mc.level ?: return

        if (localPlayer.isDeadOrDying || localPlayer.isSpectator || localPlayer.abilities.flying ||
            localPlayer.isPassenger || localPlayer.isInWater || localPlayer.isInLava || localPlayer.onClimbable()
        ) {
            matrixAirTicks = 0
            matrixShouldJump = false
            funTimeShouldJump = false
            return
        }

        when {
            mode == SpiderMode.MATRIX && matrixMode == MatrixMode.TICK -> {
                if (!localPlayer.horizontalCollision) {
                    matrixAirTicks = 0
                    matrixShouldJump = false
                    return
                }
                if (localPlayer.onGround()) {
                    matrixAirTicks = 0
                    matrixShouldJump = true
                } else {
                    matrixAirTicks++
                    val delayTicks = matrixDelay.toInt().coerceAtLeast(2)
                    if (matrixAirTicks >= delayTicks) {
                        matrixAirTicks = 0
                        matrixShouldJump = true
                        spoofPacketGround(localPlayer)
                    }
                }
            }

            mode == SpiderMode.FUNTIME && funTimeMode == FunTimeMode.FENCE -> {
                if (!localPlayer.horizontalCollision || !hasFunTimeObstacle(localPlayer, level)) {
                    funTimeShouldJump = false
                    return
                }
                if (localPlayer.onGround()) {
                    funTimeShouldJump = true
                } else if (funTimeTimer.hasElapsed(FUNTIME_DELAY_MS)) {
                    funTimeShouldJump = true
                    spoofPacketGround(localPlayer)
                }
            }
        }
    }

    fun onPostSendChanges(localPlayer: LocalPlayer) {
        if (groundSpoofed) {
            localPlayer.setOnGround(savedOnGround)
            groundSpoofed = false
        }

        if (!isEnabled()) {
            matrixShouldJump = false
            funTimeShouldJump = false
            return
        }

        if (matrixShouldJump) {
            matrixShouldJump = false
            applyCleanVerticalJump(localPlayer)
        }

        if (funTimeShouldJump) {
            funTimeShouldJump = false
            applyCleanVerticalJump(localPlayer)
            funTimeTimer.reset()
        }
    }

    private fun spoofPacketGround(localPlayer: LocalPlayer) {
        savedOnGround = localPlayer.onGround()
        groundSpoofed = true
        localPlayer.setOnGround(true)
    }

    private fun applyCleanVerticalJump(localPlayer: LocalPlayer) {
        val vel = localPlayer.deltaMovement
        val jumpPower = (localPlayer.getAttributeValue(Attributes.JUMP_STRENGTH).toFloat() +
            localPlayer.jumpBoostPower).toDouble()
        if (jumpPower <= 1.0e-5) return
        localPlayer.deltaMovement = Vec3(vel.x, maxOf(vel.y, jumpPower), vel.z)
        localPlayer.fallDistance = 0.0
    }

    private fun stopClimbingStates() {
        grimBlockClimbing = false
        grimWaterClimbing = false
        activeRotation = null
        drivingRotation = false
        activeWaterPos = null
    }

    // ------------------------------------------------------------------
    // Grim Mode (Auto / Blocks / Water)
    // ------------------------------------------------------------------

    private fun handleGrimMode(player: LocalPlayer, level: ClientLevel) {
        val hasBlocks = findClimbBlockSlot(player, level, allowInventorySwap = false) != null ||
            (!MoveUtil.isMoving() && player.onGround() && findClimbBlockSlot(player, level, allowInventorySwap = true) != null)
        val hasWater = findHotbarOrOffhandItem(player, Items.WATER_BUCKET) != null ||
            (activeWaterPos != null && findHotbarOrOffhandItem(player, Items.BUCKET) != null)

        when (grimMode) {
            GrimMode.BLOCKS -> {
                grimWaterClimbing = false
                handleBlockClimb(player, level)
            }
            GrimMode.WATER -> {
                grimBlockClimbing = false
                handleWaterClimb(player, level)
            }
            GrimMode.AUTO -> when {
                activeWaterPos != null -> {
                    grimBlockClimbing = false
                    handleWaterClimb(player, level)
                }
                hasBlocks -> {
                    grimWaterClimbing = false
                    handleBlockClimb(player, level)
                }
                hasWater -> {
                    grimBlockClimbing = false
                    handleWaterClimb(player, level)
                }
                else -> {
                    stopClimbingStates()
                    maybeRestoreSlot()
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Grim-compliant Block Climb
    // ------------------------------------------------------------------

    private fun handleBlockClimb(player: LocalPlayer, level: ClientLevel) {
        if (player.isPassenger || player.isInWater || player.isInLava || player.onClimbable() || player.isUsingItem) {
            grimBlockClimbing = false
            activeRotation = null
            drivingRotation = false
            maybeRestoreSlot()
            return
        }

        val movingInput = MoveUtil.isMoving() || isMovementKeyHeld()
        val nearWall = hasAdjacentSolidWall(player, level)
        val shouldStayActive = (player.horizontalCollision && (movingInput || mc.options.keyJump.isDown)) ||
            (grimBlockClimbing && nearWall && (movingInput || mc.options.keyJump.isDown))

        if (!shouldStayActive) {
            grimBlockClimbing = false
            activeRotation = null
            drivingRotation = false
            maybeRestoreSlot()
            return
        }

        val blockHand = ensureBlockSelected(player, level)
        if (blockHand == null) {
            grimBlockClimbing = false
            activeRotation = null
            drivingRotation = false
            return
        }

        grimBlockClimbing = true

        val placeNow = findPlaceNowTarget(player, level)
        val aimPlacement = placeNow ?: findPreAimTarget(player, level)

        if (aimPlacement == null) {
            // Keep downward-leaning rotation steady during brief intervals so server yaw never snaps away
            val fallbackRot = Rotation(player.yRot, 80.0f)
            val stepped = stepRotation(player, fallbackRot, isPlacing = false)
            applyRotation(stepped)
            return
        }

        val eyePos = player.eyePosition
        val rawRot = RotationUtil.getRotationToVec(aimPlacement.hitVec, eyePos)
        val targetRot = stepRotation(player, rawRot, isPlacing = placeNow != null)
        applyRotation(targetRot)

        if (placeNow != null && !placedThisTick && placeTimer.hasElapsed(nextPlaceDelay)) {
            val checkRot = if (clientLook) Rotation(player.yRot, player.xRot) else targetRot
            val hitResult = rayTraceToFace(player, level, checkRot, placeNow.supportPos, placeNow.face)
            if (hitResult != null &&
                isEyeOnCorrectSideOfFace(eyePos, placeNow.supportPos, placeNow.face) &&
                eyePos.distanceTo(hitResult.location) <= GRIM_REACH
            ) {
                if (placeBlock(player, blockHand, hitResult)) {
                    placedThisTick = true
                    rollNextDelay()
                    placeTimer.reset()
                }
            }
        }
    }

    private fun findPlaceNowTarget(player: LocalPlayer, level: ClientLevel): BlockPlacement? {
        val placeY = floor(player.y - 1.0).toInt()
        val candidates = collectFootColumns(player, placeY)
        for (targetPos in candidates) {
            if (!level.getBlockState(targetPos).canBeReplaced()) continue
            if (player.boundingBox.intersects(AABB(targetPos))) continue
            val placement = findSupportFor(player, level, targetPos)
            if (placement != null) return placement
        }
        return null
    }

    private fun findPreAimTarget(player: LocalPlayer, level: ClientLevel): BlockPlacement? {
        val upcomingY = floor(player.y).toInt()
        val candidates = collectFootColumns(player, upcomingY)
        for (targetPos in candidates) {
            if (!level.getBlockState(targetPos).canBeReplaced()) continue
            val placement = findSupportFor(player, level, targetPos)
            if (placement != null) return placement
        }
        return null
    }

    private fun collectFootColumns(player: LocalPlayer, y: Int): List<BlockPos> {
        val center = BlockPos(floor(player.x).toInt(), y, floor(player.z).toInt())
        val bb = player.boundingBox
        val minX = floor(bb.minX + 1.0e-4).toInt()
        val maxX = floor(bb.maxX - 1.0e-4).toInt()
        val minZ = floor(bb.minZ + 1.0e-4).toInt()
        val maxZ = floor(bb.maxZ - 1.0e-4).toInt()

        val result = ArrayList<BlockPos>(4)
        result.add(center)
        for (bx in minX..maxX) {
            for (bz in minZ..maxZ) {
                val pos = BlockPos(bx, y, bz)
                if (pos != center) {
                    result.add(pos)
                }
            }
        }
        return result
    }

    private fun findSupportFor(player: LocalPlayer, level: ClientLevel, targetPos: BlockPos): BlockPlacement? {
        val eyePos = player.eyePosition
        val rng = ThreadLocalRandom.current()
        val dirs = arrayOf(
            Direction.DOWN,
            Direction.NORTH,
            Direction.SOUTH,
            Direction.WEST,
            Direction.EAST
        )

        for (dir in dirs) {
            val sup = targetPos.relative(dir)
            val state = level.getBlockState(sup)
            if (state.isAir || state.canBeReplaced() || state.hasBlockEntity()) continue
            if (!state.fluidState.isEmpty) continue

            val face = dir.opposite
            if (!state.isFaceSturdy(level, sup, face)) continue
            if (!isEyeOnCorrectSideOfFace(eyePos, sup, face)) continue

            val hitVec = computeFaceAimPoint(player, sup, face, rng)
            if (eyePos.distanceTo(hitVec) > GRIM_REACH) continue

            return BlockPlacement(targetPos, sup, face, hitVec)
        }
        return null
    }

    private fun computeFaceAimPoint(
        player: LocalPlayer,
        sup: BlockPos,
        face: Direction,
        rng: ThreadLocalRandom
    ): Vec3 {
        val randU = if (randomize) rng.nextDouble(-0.04, 0.04) else 0.0
        val randV = if (randomize) rng.nextDouble(-0.04, 0.04) else 0.0

        if (face == Direction.UP) {
            return computeUpFaceAimPoint(
                playerX = player.x,
                playerZ = player.z,
                yawDegrees = player.yRot,
                supX = sup.x,
                supY = sup.y,
                supZ = sup.z,
                jitterX = randU,
                jitterZ = randV
            )
        }

        val u = (0.5 + randU * 2.0).coerceIn(0.20, 0.80)
        val yOffset = (0.45 + randV * 2.0).coerceIn(0.22, 0.72)
        return when (face) {
            Direction.DOWN -> Vec3(sup.x + u, sup.y.toDouble(), sup.z + (0.5 + randV * 2.0).coerceIn(0.20, 0.80))
            Direction.NORTH -> Vec3(sup.x + u, sup.y + yOffset, sup.z.toDouble())
            Direction.SOUTH -> Vec3(sup.x + u, sup.y + yOffset, sup.z + 1.0)
            Direction.WEST -> Vec3(sup.x.toDouble(), sup.y + yOffset, sup.z + u)
            Direction.EAST -> Vec3(sup.x + 1.0, sup.y + yOffset, sup.z + u)
            Direction.UP -> error("Handled above")
        }
    }

    // ------------------------------------------------------------------
    // Grim-compliant Water Bucket Climb
    // ------------------------------------------------------------------

    private fun handleWaterClimb(player: LocalPlayer, level: ClientLevel) {
        if (player.isPassenger || player.isInLava || player.onClimbable() || player.isUsingItem) {
            grimWaterClimbing = false
            activeRotation = null
            drivingRotation = false
            return
        }

        val currentWater = activeWaterPos
        if (currentWater != null) {
            val dist = player.eyePosition.distanceTo(Vec3.atCenterOf(currentWater))
            if (dist > 4.4 || !level.getFluidState(currentWater).isSource) {
                activeWaterPos = null
            }
        }

        if (activeWaterPos != null) {
            val waterPos = activeWaterPos!!
            grimWaterClimbing = true

            val shouldPickup = waterTimer.hasElapsed(WATER_ACTION_DELAY_MS) &&
                (player.y >= waterPos.y + 0.78 || !player.horizontalCollision)

            if (!shouldPickup) {
                val lookDown = RotationUtil.getRotationToVec(Vec3.atCenterOf(waterPos), player.eyePosition)
                applyRotation(stepRotation(player, lookDown, isPlacing = false))
                return
            }

            val bucketHand = ensureSpecificItemSelected(player, Items.BUCKET) ?: run {
                activeWaterPos = null
                return
            }

            val aimVec = Vec3(waterPos.x + 0.5, waterPos.y + 0.5, waterPos.z + 0.5)
            val rawRot = RotationUtil.getRotationToVec(aimVec, player.eyePosition)
            val targetRot = stepRotation(player, rawRot, isPlacing = true)
            applyRotation(targetRot)

            val checkRot = if (clientLook) Rotation(player.yRot, player.xRot) else targetRot
            val fluidHit = rayTraceToFluid(player, level, checkRot, waterPos)
            if (fluidHit != null) {
                if (useItemWithRotation(player, bucketHand, checkRot)) {
                    activeWaterPos = null
                    waterTimer.reset()
                }
            }
            return
        }

        val movingInput = MoveUtil.isMoving() || isMovementKeyHeld()
        if (!player.horizontalCollision || (!movingInput && !mc.options.keyJump.isDown)) {
            grimWaterClimbing = false
            activeRotation = null
            drivingRotation = false
            maybeRestoreSlot()
            return
        }

        val waterHand = ensureSpecificItemSelected(player, Items.WATER_BUCKET)
        if (waterHand == null) {
            grimWaterClimbing = false
            activeRotation = null
            drivingRotation = false
            return
        }

        grimWaterClimbing = true
        val waterPlacement = findWaterPlacement(player, level) ?: return

        val rawRot = RotationUtil.getRotationToVec(waterPlacement.hitVec, player.eyePosition)
        val targetRot = stepRotation(player, rawRot, isPlacing = true)
        applyRotation(targetRot)

        if (!waterTimer.hasElapsed(WATER_ACTION_DELAY_MS)) return

        val checkRot = if (clientLook) Rotation(player.yRot, player.xRot) else targetRot
        val hitResult = rayTraceToFace(
            player = player,
            level = level,
            rotation = checkRot,
            expectedPos = waterPlacement.supportPos,
            expectedFace = waterPlacement.face,
            blockMode = ClipContext.Block.OUTLINE
        )

        if (hitResult != null &&
            isEyeOnCorrectSideOfFace(player.eyePosition, waterPlacement.supportPos, waterPlacement.face) &&
            player.eyePosition.distanceTo(hitResult.location) <= GRIM_REACH
        ) {
            if (useItemWithRotation(player, waterHand, checkRot)) {
                activeWaterPos = waterPlacement.targetPos
                waterTimer.reset()
            }
        }
    }

    private fun findWaterPlacement(player: LocalPlayer, level: ClientLevel): BlockPlacement? {
        val eyePos = player.eyePosition
        val feetX = floor(player.x).toInt()
        val feetZ = floor(player.z).toInt()
        val targetY = floor(player.y + 0.5).toInt()
        val candidates = arrayOf(
            BlockPos(feetX, targetY, feetZ),
            BlockPos(feetX, floor(player.y).toInt(), feetZ)
        )
        val dirs = arrayOf(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST)
        val rng = ThreadLocalRandom.current()

        for (waterTarget in candidates) {
            val targetState = level.getBlockState(waterTarget)
            if (!targetState.canBeReplaced() || !level.getFluidState(waterTarget).isEmpty) continue

            for (dir in dirs) {
                val wallPos = waterTarget.relative(dir)
                val wallState = level.getBlockState(wallPos)
                if (wallState.isAir || wallState.canBeReplaced() || wallState.hasBlockEntity()) continue
                val face = dir.opposite
                if (!wallState.isFaceSturdy(level, wallPos, face)) continue
                if (!isEyeOnCorrectSideOfFace(eyePos, wallPos, face)) continue

                val hitVec = computeFaceAimPoint(player, wallPos, face, rng)
                if (eyePos.distanceTo(hitVec) <= GRIM_REACH) {
                    return BlockPlacement(waterTarget, wallPos, face, hitVec)
                }
            }
        }
        return null
    }

    // ------------------------------------------------------------------
    // Shared Rotation, Raytrace, Inventory & Interaction Helpers
    // ------------------------------------------------------------------

    private fun applyRotation(rotation: Rotation) {
        drivingRotation = true
        RotationManager.setRotation(
            rotation = rotation,
            moveFix = MoveFixMode.SILENT,
            gcd = true,
            keepTicks = 2,
            returnSpeed = 55.0f,
            clientLook = clientLook
        )
    }

    private fun stepRotation(player: LocalPlayer, target: Rotation, isPlacing: Boolean): Rotation {
        val gcd = GCDUtil.getGCD().coerceAtLeast(0.0086f)
        val current = activeRotation ?: Rotation(player.yRot, player.xRot)
        val rng = ThreadLocalRandom.current()

        val dotJitterYaw = if (randomize) {
            if (isPlacing) rng.nextInt(2, 5) * (if (rng.nextBoolean()) 1 else -1)
            else rng.nextInt(-1, 2)
        } else 0
        val dotJitterPitch = if (randomize) rng.nextInt(-1, 2) else 0

        val result = computeSteppedGcdRotation(
            current = current,
            target = target,
            gcd = gcd,
            maxStep = 38.0f,
            dotJitterYaw = dotJitterYaw,
            dotJitterPitch = dotJitterPitch
        )
        activeRotation = result
        return result
    }

    private fun rayTraceToFace(
        player: LocalPlayer,
        level: ClientLevel,
        rotation: Rotation,
        expectedPos: BlockPos,
        expectedFace: Direction,
        reach: Double = GRIM_REACH,
        blockMode: ClipContext.Block = ClipContext.Block.COLLIDER
    ): BlockHitResult? {
        val eyePos = player.eyePosition
        val lookVec = rotation.toDirectionVec()
        val endPos = eyePos.add(lookVec.scale(reach))

        val clip = level.clip(
            ClipContext(eyePos, endPos, blockMode, ClipContext.Fluid.NONE, player)
        )

        if (clip.type == HitResult.Type.BLOCK && clip.blockPos == expectedPos && clip.direction == expectedFace) {
            return clip
        }
        return null
    }

    private fun rayTraceToFluid(
        player: LocalPlayer,
        level: ClientLevel,
        rotation: Rotation,
        expectedWaterPos: BlockPos
    ): BlockHitResult? {
        val eyePos = player.eyePosition
        val reach = player.blockInteractionRange().coerceAtMost(4.5)
        val endPos = eyePos.add(rotation.toDirectionVec().scale(reach))
        val clip = level.clip(
            ClipContext(eyePos, endPos, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player)
        )
        if (clip.type == HitResult.Type.BLOCK && clip.blockPos == expectedWaterPos) {
            return clip
        }
        return null
    }

    private fun placeBlock(player: LocalPlayer, hand: InteractionHand, hitResult: BlockHitResult): Boolean {
        val gameMode = mc.gameMode ?: return false
        val result = gameMode.useItemOn(player, hand, hitResult)
        if (result.consumesAction()) {
            if (swing) {
                player.swing(hand, SwingAnimation.DEFAULT, false)
            }
            return true
        }
        return false
    }

    private fun useItemWithRotation(player: LocalPlayer, hand: InteractionHand, rotation: Rotation): Boolean {
        val gameMode = mc.gameMode ?: return false
        val savedYaw = player.yRot
        val savedPitch = player.xRot
        player.yRot = rotation.yaw
        player.xRot = rotation.pitch
        val result = try {
            gameMode.useItem(player, hand)
        } finally {
            player.yRot = savedYaw
            player.xRot = savedPitch
        }
        if (result.consumesAction()) {
            if (swing) {
                player.swing(hand, SwingAnimation.DEFAULT, false)
            }
            return true
        }
        return false
    }

    private fun rollNextDelay() {
        val rng = ThreadLocalRandom.current()
        val jitter = if (randomize) rng.nextLong(-5, 16) else 0L
        nextPlaceDelay = (placeDelay.toLong() + jitter).coerceAtLeast(0L)
    }

    private fun isValidClimbBlock(item: Item, level: ClientLevel, pos: BlockPos): Boolean {
        if (!ScaffoldModule.isValidBlock(item)) return false
        val block = (item as? BlockItem)?.block ?: return false
        return block.defaultBlockState().isCollisionShapeFullBlock(level, pos)
    }

    private fun findHotbarOrOffhandItem(player: LocalPlayer, target: Item): InteractionHand? {
        val items = player.inventory.nonEquipmentItems
        val selected = player.inventory.selectedSlot
        if (items[selected].`is`(target)) return InteractionHand.MAIN_HAND
        if (player.offhandItem.`is`(target)) return InteractionHand.OFF_HAND
        for (i in 0 until 9) {
            if (items[i].`is`(target)) return InteractionHand.MAIN_HAND
        }
        return null
    }

    private fun ensureSpecificItemSelected(player: LocalPlayer, target: Item): InteractionHand? {
        val items = player.inventory.nonEquipmentItems
        val selected = player.inventory.selectedSlot
        if (items[selected].`is`(target)) return InteractionHand.MAIN_HAND
        if (player.offhandItem.`is`(target)) return InteractionHand.OFF_HAND
        for (i in 0 until 9) {
            if (items[i].`is`(target)) {
                if (originalSlot == -1) originalSlot = selected
                player.inventory.selectedSlot = i
                return InteractionHand.MAIN_HAND
            }
        }
        return null
    }

    private fun findClimbBlockSlot(
        player: LocalPlayer,
        level: ClientLevel,
        allowInventorySwap: Boolean
    ): Int? {
        val items = player.inventory.nonEquipmentItems
        val selected = player.inventory.selectedSlot
        val checkPos = player.blockPosition()
        if (!items[selected].isEmpty && isValidClimbBlock(items[selected].item, level, checkPos)) return selected
        if (!player.offhandItem.isEmpty && isValidClimbBlock(player.offhandItem.item, level, checkPos)) return -2
        for (i in 0 until 9) {
            if (!items[i].isEmpty && isValidClimbBlock(items[i].item, level, checkPos)) return i
        }
        if (allowInventorySwap) {
            for (i in 9 until 36) {
                if (!items[i].isEmpty && isValidClimbBlock(items[i].item, level, checkPos)) return i
            }
        }
        return null
    }

    private fun ensureBlockSelected(player: LocalPlayer, level: ClientLevel): InteractionHand? {
        val canSwapInventory = !MoveUtil.isMoving() && player.onGround()
        val slot = findClimbBlockSlot(player, level, allowInventorySwap = canSwapInventory) ?: return null
        if (slot == -2) return InteractionHand.OFF_HAND
        val selected = player.inventory.selectedSlot
        if (slot == selected) return InteractionHand.MAIN_HAND

        if (originalSlot == -1) originalSlot = selected
        if (slot in 0 until 9) {
            player.inventory.selectedSlot = slot
        } else {
            InventoryUtil.swapSlots(slot, selected)
        }
        return InteractionHand.MAIN_HAND
    }

    private fun maybeRestoreSlot() {
        if (!placedThisTick && placeTimer.hasElapsed(100L)) {
            restoreSlotSafe()
        }
    }

    private fun restoreSlotSafe() {
        if (!swapBack || originalSlot !in 0..8) {
            originalSlot = -1
            return
        }
        safeRun {
            if (player.inventory.selectedSlot != originalSlot) {
                player.inventory.selectedSlot = originalSlot
            }
        }
        originalSlot = -1
    }

    // ------------------------------------------------------------------
    // Environment & Pure Geometry Helpers
    // ------------------------------------------------------------------

    private fun hasAdjacentSolidWall(player: LocalPlayer, level: ClientLevel): Boolean {
        val bb = player.boundingBox.inflate(0.12, 0.0, 0.12)
        val minX = floor(bb.minX).toInt()
        val maxX = floor(bb.maxX).toInt()
        val minY = floor(bb.minY + 0.15).toInt()
        val maxY = floor(bb.maxY - 0.10).toInt()
        val minZ = floor(bb.minZ).toInt()
        val maxZ = floor(bb.maxZ).toInt()
        val pos = BlockPos.MutableBlockPos()

        for (x in minX..maxX) {
            for (y in minY..maxY) {
                for (z in minZ..maxZ) {
                    pos.set(x, y, z)
                    val state = level.getBlockState(pos)
                    if (!state.isAir && !state.canBeReplaced() && !state.getCollisionShape(level, pos).isEmpty) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun hasFunTimeObstacle(player: LocalPlayer, level: ClientLevel): Boolean {
        val bb = player.boundingBox.inflate(0.08, 0.02, 0.08)
        val minX = floor(bb.minX).toInt()
        val maxX = floor(bb.maxX).toInt()
        val minY = floor(bb.minY).toInt()
        val maxY = floor(bb.maxY).toInt()
        val minZ = floor(bb.minZ).toInt()
        val maxZ = floor(bb.maxZ).toInt()
        val pos = BlockPos.MutableBlockPos()

        for (x in minX..maxX) {
            for (y in minY..maxY) {
                for (z in minZ..maxZ) {
                    pos.set(x, y, z)
                    if (isFunTimeClimbBlock(level.getBlockState(pos))) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun isMovementKeyHeld(): Boolean {
        return MoveUtil.isKeyPressed(mc.options.keyUp) ||
            MoveUtil.isKeyPressed(mc.options.keyDown) ||
            MoveUtil.isKeyPressed(mc.options.keyLeft) ||
            MoveUtil.isKeyPressed(mc.options.keyRight)
    }

    internal fun isFunTimeClimbBlock(state: BlockState): Boolean {
        val block = state.block
        if (block is FenceBlock || state.`is`(BlockTags.WALLS) || block is FenceGateBlock || block is LanternBlock) {
            return true
        }
        return block is TrapDoorBlock &&
            state.hasProperty(BlockStateProperties.OPEN) &&
            state.getValue(BlockStateProperties.OPEN)
    }

    /**
     * Grim PositionPlace check:
     * Eye position must lie on the visible half-space of the clicked face.
     */
    internal fun isEyeOnCorrectSideOfFace(eyePos: Vec3, sup: BlockPos, face: Direction): Boolean {
        return when (face) {
            Direction.EAST -> eyePos.x >= sup.x + 1.0
            Direction.WEST -> eyePos.x <= sup.x.toDouble()
            Direction.SOUTH -> eyePos.z >= sup.z + 1.0
            Direction.NORTH -> eyePos.z <= sup.z.toDouble()
            Direction.UP -> eyePos.y >= sup.y + 1.0
            Direction.DOWN -> eyePos.y <= sup.y.toDouble()
        }
    }

    internal fun computeUpFaceAimPoint(
        playerX: Double,
        playerZ: Double,
        yawDegrees: Float,
        supX: Int,
        supY: Int,
        supZ: Int,
        jitterX: Double = 0.0,
        jitterZ: Double = 0.0
    ): Vec3 {
        val yawRad = Math.toRadians(yawDegrees.toDouble())
        val lookX = -sin(yawRad) * 0.08
        val lookZ = cos(yawRad) * 0.08
        val hitX = (playerX + lookX + jitterX).coerceIn(supX + 0.16, supX + 0.84)
        val hitZ = (playerZ + lookZ + jitterZ).coerceIn(supZ + 0.16, supZ + 0.84)
        return Vec3(hitX, supY + 1.0, hitZ)
    }

    internal fun computeSteppedGcdRotation(
        current: Rotation,
        target: Rotation,
        gcd: Float,
        maxStep: Float = 38.0f,
        dotJitterYaw: Int = 0,
        dotJitterPitch: Int = 0
    ): Rotation {
        val normalizedTarget = target.normalizeTo(current)
        val dYaw = Mth.wrapDegrees(normalizedTarget.yaw - current.yaw)
        val dPitch = normalizedTarget.pitch - current.pitch
        val dist = hypot(dYaw, dPitch)
        val factor = if (dist > maxStep && dist > 1.0e-5f) maxStep / dist else 1.0f

        val rawStepYaw = current.yaw + dYaw * factor
        val rawStepPitch = (current.pitch + dPitch * factor).coerceIn(-90.0f, 90.0f)

        val safeGcd = gcd.coerceAtLeast(0.0086f)
        val deltaYaw = Mth.wrapDegrees(rawStepYaw - current.yaw)
        val deltaPitch = rawStepPitch - current.pitch

        var dotsYaw = (deltaYaw / safeGcd).roundToInt() + dotJitterYaw
        if (abs(dotsYaw) == 0 && abs(dYaw) > 0.05f) {
            dotsYaw = if (dYaw > 0f) 1 else -1
        }
        val dotsPitch = (deltaPitch / safeGcd).roundToInt() + dotJitterPitch

        val finalYaw = current.yaw + dotsYaw * safeGcd
        val finalPitch = (current.pitch + dotsPitch * safeGcd).coerceIn(-90.0f, 90.0f)
        return Rotation(finalYaw, finalPitch)
    }
}
