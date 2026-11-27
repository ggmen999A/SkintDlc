package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.util.combat.ExplosionUtil
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.client.util.rotation.MoveFixMode
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.RespawnAnchorBlock
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object AutoAnchorModule : Module(
    name = "AutoAnchor",
    category = COMBAT,
    description = "Automatically places, charges and detonates Respawn Anchors with realistic explosion damage",
    subCategory = SubCategory.ATTACK
) {
    val targetRange by number(
        name = "Target Range",
        value = 10.0,
        min = 1.0,
        max = 16.0,
        step = 0.5,
        precision = 1,
        unit = "blocks"
    )

    val placeRange by number(
        name = "Place Range",
        value = 5.0,
        min = 1.0,
        max = 6.0,
        step = 0.1,
        precision = 1,
        unit = "blocks"
    )

    val minDamage by number(
        name = "Min Damage",
        value = 6.0,
        min = 1.0,
        max = 36.0,
        step = 0.5,
        precision = 1,
        unit = "hp"
    )

    val maxSelfDamage by number(
        name = "Max Self Damage",
        value = 10.0,
        min = 1.0,
        max = 36.0,
        step = 0.5,
        precision = 1,
        unit = "hp"
    )

    val placeDelay by number(
        name = "Place Delay",
        value = 50.0,
        min = 0.0,
        max = 500.0,
        step = 10.0,
        precision = 0,
        unit = "ms"
    )

    val explodeDelay by number(
        name = "Explode Delay",
        value = 50.0,
        min = 0.0,
        max = 500.0,
        step = 10.0,
        precision = 0,
        unit = "ms"
    )

    val silentRotations by boolean(
        name = "Silent Rotations",
        value = true,
        description = "Rotate silently to bypass GrimAC and Matrix placement checks"
    )

    val silentSwitch by boolean(
        name = "Silent Switch",
        value = true,
        description = "Switch back to previous slot after placement/charge"
    )

    private val placeTimer = TimerUtil()
    private val explodeTimer = TimerUtil()

    override fun onEnable() {
        placeTimer.reset()
        explodeTimer.reset()
    }

    override fun reset() {
        placeTimer.reset()
        explodeTimer.reset()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (currentScreen != null) return@safeRun
            if (!player.isAlive) return@safeRun
            // Anchors only explode outside the Nether (in Overworld & End)
            if (level.dimension() == Level.NETHER) return@safeRun

            val target = findTarget() ?: return@safeRun

            // 1. Charge / explode existing anchor
            val anchorPos = findExistingAnchor(target)
            if (anchorPos != null) {
                if (explodeTimer.hasElapsed(explodeDelay.toLong())) {
                    interactWithAnchor(anchorPos)
                    explodeTimer.reset()
                    return@safeRun
                }
            }

            // 2. Place new anchor
            if (placeTimer.hasElapsed(placeDelay.toLong())) {
                val bestPlacement = findBestPlacement(target)
                if (bestPlacement != null) {
                    placeAnchor(bestPlacement)
                    placeTimer.reset()
                }
            }
        }
    }

    private fun findTarget(): Player? {
        return safeRun {
            level.players()
                .filter { it !== player && it.isAlive && !it.isSpectator && !FriendManager.isFriend(it) }
                .filter { player.distanceTo(it) <= targetRange }
                .minByOrNull { player.distanceTo(it) }
        }
    }

    private fun findExistingAnchor(target: Player): BlockPos? {
        return safeRun {
            val center = player.blockPosition()
            val r = placeRange.toInt()
            var bestPos: BlockPos? = null
            var bestDamage = 0.0

            for (x in -r..r) {
                for (y in -r..r) {
                    for (z in -r..r) {
                        val pos = center.offset(x, y, z)
                        val state = level.getBlockState(pos)
                        if (state.`is`(Blocks.RESPAWN_ANCHOR)) {
                            val centerVec = Vec3.atCenterOf(pos)
                            val selfDmg = ExplosionUtil.calculateDamage(centerVec, player, 5.0, level)
                            if (selfDmg > maxSelfDamage) continue

                            val targetDmg = ExplosionUtil.calculateDamage(centerVec, target, 5.0, level)
                            if (targetDmg >= minDamage && targetDmg > bestDamage) {
                                bestDamage = targetDmg
                                bestPos = pos
                            }
                        }
                    }
                }
            }
            bestPos
        }
    }

    private fun interactWithAnchor(pos: BlockPos) {
        safeRun {
            val state = level.getBlockState(pos)
            if (!state.`is`(Blocks.RESPAWN_ANCHOR)) return@safeRun
            val charges = state.getValue(RespawnAnchorBlock.CHARGE)

            val hitVec = Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0)

            if (silentRotations) {
                val rot = RotationUtil.getRotationToVec(hitVec)
                RotationManager.setRotation(rot, MoveFixMode.SILENT)
            }

            val hitResult = BlockHitResult(
                hitVec,
                Direction.UP,
                pos,
                false
            )

            if (charges == 0) {
                // Charge anchor with glowstone
                val offhand = player.offhandItem.`is`(Items.GLOWSTONE)
                val glowSlot = if (offhand) -1 else InventoryUtil.findItem(Items.GLOWSTONE, inHotbar = true)
                if (!offhand && glowSlot == -1) return@safeRun

                val hand = if (offhand) InteractionHand.OFF_HAND else InteractionHand.MAIN_HAND
                val oldSlot = player.inventory.selectedSlot

                if (!offhand && glowSlot != oldSlot) {
                    InventoryUtil.swapToSlot(glowSlot)
                }

                gameMode?.useItemOn(player, hand, hitResult)
                player.swing(hand, SwingAnimation.DEFAULT, false)

                if (!offhand && silentSwitch && glowSlot != oldSlot) {
                    InventoryUtil.swapToSlot(oldSlot)
                }
            } else {
                // Detonate anchor with non-glowstone item or hand
                val oldSlot = player.inventory.selectedSlot
                val safeSlot = findNonGlowstoneSlot()
                val needSwap = safeSlot != -1 && safeSlot != oldSlot

                if (needSwap) {
                    InventoryUtil.swapToSlot(safeSlot)
                }

                gameMode?.useItemOn(player, InteractionHand.MAIN_HAND, hitResult)
                player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)

                if (needSwap && silentSwitch) {
                    InventoryUtil.swapToSlot(oldSlot)
                }
            }
        }
    }

    private fun findNonGlowstoneSlot(): Int {
        val p = safeRun { player } ?: return -1
        for (i in 0..8) {
            val item = p.inventory.getItem(i).item
            if (item !== Items.GLOWSTONE && item !== Items.RESPAWN_ANCHOR) {
                return i
            }
        }
        return -1
    }

    private fun findBestPlacement(target: Player): BlockPos? {
        return safeRun {
            val center = player.blockPosition()
            val r = placeRange.toInt()
            var bestPos: BlockPos? = null
            var bestDamage = 0.0

            for (x in -r..r) {
                for (y in -r..r) {
                    for (z in -r..r) {
                        val pos = center.offset(x, y, z)
                        if (!level.getBlockState(pos).isAir) continue

                        val below = pos.below()
                        val belowState = level.getBlockState(below)
                        if (belowState.isAir || !belowState.isSolid) continue
                        if (pos.distToCenterSqr(player.x, player.y, player.z) > placeRange * placeRange) continue

                        val centerVec = Vec3.atCenterOf(pos)
                        val selfDmg = ExplosionUtil.calculateDamage(centerVec, player, 5.0, level)
                        if (selfDmg > maxSelfDamage) continue

                        val targetDmg = ExplosionUtil.calculateDamage(centerVec, target, 5.0, level)
                        if (targetDmg >= minDamage && targetDmg > bestDamage) {
                            bestDamage = targetDmg
                            bestPos = pos
                        }
                    }
                }
            }
            bestPos
        }
    }

    private fun placeAnchor(pos: BlockPos) {
        safeRun {
            val offhand = player.offhandItem.`is`(Items.RESPAWN_ANCHOR)
            val anchorSlot = if (offhand) -1 else InventoryUtil.findItem(Items.RESPAWN_ANCHOR, inHotbar = true)
            if (!offhand && anchorSlot == -1) return@safeRun

            val hand = if (offhand) InteractionHand.OFF_HAND else InteractionHand.MAIN_HAND
            val oldSlot = player.inventory.selectedSlot

            if (!offhand && anchorSlot != oldSlot) {
                InventoryUtil.swapToSlot(anchorSlot)
            }

            val below = pos.below()
            val hitVec = Vec3.atCenterOf(below).add(0.0, 0.5, 0.0)

            if (silentRotations) {
                val rot = RotationUtil.getRotationToVec(hitVec)
                RotationManager.setRotation(rot, MoveFixMode.SILENT)
            }

            val hitResult = BlockHitResult(
                hitVec,
                Direction.UP,
                below,
                false
            )

            gameMode?.useItemOn(player, hand, hitResult)
            player.swing(hand, SwingAnimation.DEFAULT, false)

            if (!offhand && silentSwitch && anchorSlot != oldSlot) {
                InventoryUtil.swapToSlot(oldSlot)
            }
        }
    }
}
