package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Autonomous clutch and void rescue module for SkyWars and Bedwars.
 * Automatically saves the player from falling into the void via Ender Pearls,
 * block clutching against island cliffs, and Water/Cobweb MLG bucket saves.
 */
object VoidRescueModule : Module(
    name = "VoidRescue",
    category = PLAYER,
    description = "Autonomous clutch & void recovery via pearls, block placement, and MLG saves",
    subCategory = SubCategory.PLAYER_ACTION
) {
    val pearlSave by boolean(
        name = "Pearl Save",
        value = true,
        description = "Throws Ender Pearl to the nearest island when falling into void"
    )

    val blockClutch by boolean(
        name = "Block Clutch",
        value = true,
        description = "Places blocks against island walls to catch falls"
    )

    val waterMlg by boolean(
        name = "Water / MLG",
        value = true,
        description = "Places water bucket or cobweb before landing to prevent lethal fall damage"
    )

    val minFallDistance by number(
        name = "Min Fall",
        value = 2.5,
        min = 1.0,
        max = 6.0,
        step = 0.5,
        precision = 1,
        unit = "blocks",
        description = "Minimum fall distance before activating rescue"
    )

    val maxPearlDistance by number(
        name = "Pearl Scan Radius",
        value = 28.0,
        min = 10.0,
        max = 45.0,
        step = 2.0,
        precision = 0,
        unit = "blocks",
        description = "Horizontal radius to scan for safe island platforms",
        isVisible = { pearlSave }
    )

    val silentRotation by boolean(
        name = "Silent Look",
        value = true,
        description = "Use silent rotations without jittering first-person camera"
    )

    private val actionTimer = TimerUtil()
    private val mlgPickupTimer = TimerUtil()
    private var pendingWaterPickup = false
    private var originalSlot = -1

    override fun onEnable() {
        super.onEnable()
        actionTimer.reset()
        mlgPickupTimer.reset()
        pendingWaterPickup = false
        originalSlot = -1
    }

    override fun onDisable() {
        super.onDisable()
        restoreSlot()
        pendingWaterPickup = false
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying || currentScreen != null) return@safeRun

            // Handle pending water bucket pickup after successful MLG
            if (pendingWaterPickup && mlgPickupTimer.hasElapsed(150L)) {
                pickupWater(player)
                pendingWaterPickup = false
                restoreSlot()
                return@safeRun
            }

            // Only trigger if falling downwards with notable speed
            if (player.deltaMovement.y >= -0.25 || player.fallDistance < minFallDistance) {
                return@safeRun
            }

            if (!actionTimer.hasElapsed(200L)) return@safeRun

            val isOverVoid = checkOverVoid(player, level)

            if (isOverVoid) {
                // 1. Try Pearl Save first if enabled
                if (pearlSave && tryPearlSave(player, level)) {
                    actionTimer.reset()
                    return@safeRun
                }

                // 2. Try Block Clutch against nearby island cliff
                if (blockClutch && tryBlockClutch(player, level)) {
                    actionTimer.reset()
                    return@safeRun
                }
            } else {
                // Not over void, but falling toward ground: check if MLG save is required
                if (waterMlg && tryWaterMlg(player, level)) {
                    actionTimer.reset()
                    return@safeRun
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Strategy 1: Ender Pearl Void Save
    // -------------------------------------------------------------------------

    private fun tryPearlSave(
        player: net.minecraft.client.player.LocalPlayer,
        level: net.minecraft.client.multiplayer.ClientLevel
    ): Boolean {
        val pearlSlot = findItemInHotbar(Items.ENDER_PEARL)
        if (pearlSlot == -1) return false

        // Search for nearest safe solid landing surface
        val safeTarget = findSafeLandingBlock(player, level, maxPearlDistance.toInt()) ?: return false

        // Compute aim rotation with ballistic compensation
        val rot = calculatePearlTrajectory(player.eyePosition, safeTarget) ?: return false
        val fixedRot = GCDUtil.applyGCD(rot, RotationManager.getServerRotation())

        // Aim and throw
        originalSlot = player.inventory.selectedSlot
        player.inventory.selectedSlot = pearlSlot

        if (silentRotation) {
            RotationManager.submitPath(fixedRot, gcd = true, postPathHoldTicks = 1, clientLook = false)
        } else {
            player.yRot = fixedRot.yaw
            player.xRot = fixedRot.pitch
        }

        val gameMode = mc.gameMode ?: return false
        gameMode.useItem(player, InteractionHand.MAIN_HAND)
        player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)

        restoreSlot()
        return true
    }

    private fun findSafeLandingBlock(
        player: net.minecraft.client.player.LocalPlayer,
        level: net.minecraft.client.multiplayer.ClientLevel,
        radius: Int
    ): Vec3? {
        val px = player.x
        val py = player.y
        val pz = player.z
        val pPos = player.blockPosition()

        var bestTarget: Vec3? = null
        var bestDistSq = Double.MAX_VALUE

        val mutable = BlockPos.MutableBlockPos()

        for (x in -radius..radius step 2) {
            for (z in -radius..radius step 2) {
                val horizontalDistSq = (x * x + z * z).toDouble()
                if (horizontalDistSq > radius * radius || horizontalDistSq < 16.0) continue

                // Check vertical slice from player level up to +16
                for (y in -2..18) {
                    mutable.set(pPos.x + x, pPos.y + y, pPos.z + z)
                    val state = level.getBlockState(mutable)

                    if (state.isSolidRender && !state.canBeReplaced()) {
                        // Check that above block is air (safe landing spot)
                        val above1 = mutable.above()
                        val above2 = above1.above()
                        if (level.getBlockState(above1).isAir && level.getBlockState(above2).isAir) {
                            val targetVec = Vec3(mutable.x + 0.5, mutable.y + 1.05, mutable.z + 0.5)
                            val distSq = (targetVec.x - px) * (targetVec.x - px) + (targetVec.z - pz) * (targetVec.z - pz)
                            if (distSq < bestDistSq) {
                                bestDistSq = distSq
                                bestTarget = targetVec
                            }
                        }
                    }
                }
            }
        }

        return bestTarget
    }

    private fun calculatePearlTrajectory(eyePos: Vec3, target: Vec3): Rotation? {
        val dx = target.x - eyePos.x
        val dy = target.y - eyePos.y
        val dz = target.z - eyePos.z
        val distXZ = sqrt(dx * dx + dz * dz)
        if (distXZ < 0.1) return null

        val yaw = Mth.wrapDegrees((Math.toDegrees(atan2(dz, dx)) - 90.0).toFloat())

        // Ballistic angle approximation for Minecraft Ender Pearl
        // Pearl speed ~ 1.5, gravity ~ 0.03
        val velocity = 1.5
        val gravity = 0.03
        val v2 = velocity * velocity
        val v4 = v2 * v2
        val term = v4 - gravity * (gravity * distXZ * distXZ + 2.0 * dy * v2)

        val pitch = if (term >= 0.0) {
            val angleRad = atan2(v2 - sqrt(term), gravity * distXZ)
            -Math.toDegrees(angleRad).toFloat()
        } else {
            // Target is far: throw at high angle ~ -42°
            -42.0f
        }

        return Rotation(yaw, pitch.coerceIn(-89.0f, 89.0f))
    }

    // -------------------------------------------------------------------------
    // Strategy 2: Block Clutch (Wall Placement)
    // -------------------------------------------------------------------------

    private fun tryBlockClutch(
        player: net.minecraft.client.player.LocalPlayer,
        level: net.minecraft.client.multiplayer.ClientLevel
    ): Boolean {
        val blockSlot = findBlockInHotbar(player)
        if (blockSlot == -1) return false

        val eyePos = player.eyePosition
        val pPos = player.blockPosition()
        val mutable = BlockPos.MutableBlockPos()

        // Scan nearby block faces within 3.5 reach
        val searchDirs = arrayOf(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN)

        for (dx in -2..2) {
            for (dz in -2..2) {
                for (dy in -2..0) {
                    mutable.set(pPos.x + dx, pPos.y + dy, pPos.z + dz)
                    val state = level.getBlockState(mutable)
                    if (state.isAir || state.canBeReplaced()) continue

                    for (face in searchDirs) {
                        val placePos = mutable.relative(face)
                        if (!level.getBlockState(placePos).canBeReplaced()) continue

                        val hitVec = Vec3(
                            mutable.x + 0.5 + face.stepX * 0.5,
                            mutable.y + 0.5 + face.stepY * 0.5,
                            mutable.z + 0.5 + face.stepZ * 0.5
                        )

                        if (eyePos.distanceTo(hitVec) > 3.8) continue

                        val rot = RotationUtil.getRotationToVec(hitVec, eyePos)
                        val fixedRot = GCDUtil.applyGCD(rot, RotationManager.getServerRotation())

                        originalSlot = player.inventory.selectedSlot
                        player.inventory.selectedSlot = blockSlot

                        if (silentRotation) {
                            RotationManager.submitPath(fixedRot, gcd = true, postPathHoldTicks = 1, clientLook = false)
                        } else {
                            player.yRot = fixedRot.yaw
                            player.xRot = fixedRot.pitch
                        }

                        val gameMode = mc.gameMode ?: return false
                        val hitResult = BlockHitResult(hitVec, face, mutable.immutable(), false)
                        gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hitResult)
                        player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)

                        restoreSlot()
                        return true
                    }
                }
            }
        }

        return false
    }

    // -------------------------------------------------------------------------
    // Strategy 3: Water / MLG Save
    // -------------------------------------------------------------------------

    private fun tryWaterMlg(
        player: net.minecraft.client.player.LocalPlayer,
        level: net.minecraft.client.multiplayer.ClientLevel
    ): Boolean {
        val waterSlot = findItemInHotbar(Items.WATER_BUCKET)
        val cobwebSlot = if (waterSlot == -1) findItemInHotbar(Items.COBWEB) else -1
        val useSlot = if (waterSlot != -1) waterSlot else cobwebSlot
        if (useSlot == -1) return false

        val distToGround = MoveUtil.getDistanceToGround()
        val expectedFallNextTick = (-player.deltaMovement.y) * 2.2

        // Activate when 1.0 to 2.5 blocks away from ground impact
        if (distToGround in 0.5f..expectedFallNextTick.toFloat().coerceAtLeast(2.5f)) {
            val feetPos = player.blockPosition()
            val groundPos = feetPos.below()

            val hitVec = Vec3(player.x, groundPos.y + 1.0, player.z)
            val rot = Rotation(player.yRot, 90.0f)

            originalSlot = player.inventory.selectedSlot
            player.inventory.selectedSlot = useSlot

            if (silentRotation) {
                RotationManager.submitPath(rot, gcd = true, postPathHoldTicks = 1, clientLook = false)
            } else {
                player.xRot = 90.0f
            }

            val gameMode = mc.gameMode ?: return false
            val hitResult = BlockHitResult(hitVec, Direction.UP, groundPos, false)
            val result = gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hitResult)

            if (result.consumesAction()) {
                player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                if (useSlot == waterSlot) {
                    pendingWaterPickup = true
                    mlgPickupTimer.reset()
                } else {
                    restoreSlot()
                }
                return true
            }
        }

        return false
    }

    private fun pickupWater(player: net.minecraft.client.player.LocalPlayer) {
        val bucketSlot = findItemInHotbar(Items.BUCKET)
        if (bucketSlot == -1) return

        player.inventory.selectedSlot = bucketSlot
        val gameMode = mc.gameMode ?: return
        val feetPos = player.blockPosition()
        val hitVec = Vec3(player.x, feetPos.y.toDouble(), player.z)
        val hitResult = BlockHitResult(hitVec, Direction.UP, feetPos, false)
        gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hitResult)
        player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
    }

    // -------------------------------------------------------------------------
    // Utility Methods
    // -------------------------------------------------------------------------

    private fun checkOverVoid(
        player: net.minecraft.client.player.LocalPlayer,
        level: net.minecraft.client.multiplayer.ClientLevel
    ): Boolean {
        val px = player.x
        val pz = player.z
        val startY = player.y.toInt()
        val bottomY = level.minY
        val mutable = BlockPos.MutableBlockPos()

        for (y in startY downTo bottomY) {
            mutable.set(px, y.toDouble(), pz)
            val state = level.getBlockState(mutable)
            if (!state.isAir && state.isSolidRender) {
                return false
            }
        }
        return true
    }

    private fun findItemInHotbar(item: net.minecraft.world.item.Item): Int {
        val player = mc.player ?: return -1
        for (i in 0 until 9) {
            val stack = player.inventory.nonEquipmentItems[i]
            if (stack.item == item && !stack.isEmpty) return i
        }
        return -1
    }

    private fun findBlockInHotbar(player: net.minecraft.client.player.LocalPlayer): Int {
        for (i in 0 until 9) {
            val stack = player.inventory.nonEquipmentItems[i]
            if (stack.item is BlockItem && !stack.isEmpty) {
                val block = (stack.item as BlockItem).block
                if (block != Blocks.SAND && block != Blocks.GRAVEL && block != Blocks.ANVIL) {
                    return i
                }
            }
        }
        return -1
    }

    private fun restoreSlot() {
        if (originalSlot in 0..8) {
            mc.player?.let { it.inventory.selectedSlot = originalSlot }
        }
        originalSlot = -1
    }
}
