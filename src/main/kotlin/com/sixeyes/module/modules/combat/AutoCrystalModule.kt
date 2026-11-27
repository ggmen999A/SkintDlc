package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.util.combat.ExplosionUtil
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.rotation.MoveFixMode
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.boss.enderdragon.EndCrystal
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

object AutoCrystalModule : Module(
    name = "AutoCrystal",
    category = COMBAT,
    description = "Automatically places and detonates End Crystals with Auto-Obsidian, Auto-Krot and realistic damage",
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

    val breakRange by number(
        name = "Break Range",
        value = 5.0,
        min = 1.0,
        max = 6.0,
        step = 0.1,
        precision = 1,
        unit = "blocks"
    )

    val minDamage by number(
        name = "Min Damage",
        value = 5.0,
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
        value = 40.0,
        min = 0.0,
        max = 500.0,
        step = 5.0,
        precision = 0,
        unit = "ms"
    )

    val breakDelay by number(
        name = "Break Delay",
        value = 40.0,
        min = 0.0,
        max = 500.0,
        step = 5.0,
        precision = 0,
        unit = "ms"
    )

    val packetBreak by boolean(
        name = "Packet Break",
        value = true,
        description = "Instantly attack crystal on spawn packet for maximum detonation speed"
    )

    val instantPacketBreak by boolean(
        name = "Instant 0-Tick",
        value = true,
        description = "BlackOut-style: detonate crystals instantly on spawn packet without recalculating damage",
        isVisible = { packetBreak }
    )

    val autoObsidian by boolean(
        name = "Auto Obsidian",
        value = true,
        description = "Automatically places obsidian if no valid crystal spot is found"
    )

    val autoKrot by boolean(
        name = "Auto Krot",
        value = false,
        description = "Automatically mines obstructing blocks around the target to allow crystal placement"
    )

    val wallCheck by boolean(
        name = "Wall Check",
        value = true,
        description = "Raycasts for block occlusion to bypass GrimAC and ReallyWorld checks"
    )

    val rotationMode by mode(
        name = "Rotation",
        value = "Silent",
        modes = listOf("Silent", "Smooth", "None"),
        description = "Rotation mode for crystal placement and detonation"
    )

    val silentSwitch by boolean(
        name = "Silent Switch",
        value = true,
        description = "Switch back to previous slot after placement"
    )

    val render by boolean(
        name = "Render",
        value = true,
        description = "Render 3D highlight boxes on placed and exploded positions"
    )

    val renderColor by color(
        name = "Render Color",
        value = Color4b(80, 160, 255, 180),
        description = "Color of the 3D visual boxes"
    )

    private val placedPositions = ConcurrentHashMap<BlockPos, Long>()
    private val attackedCrystals = ConcurrentHashMap<Int, Long>()
    private val visuals = ConcurrentLinkedQueue<VisualBox>()

    private val placeTimer = TimerUtil()
    private val breakTimer = TimerUtil()

    private var miningPos: BlockPos? = null
    private var miningFace: Direction? = null
    private var miningSlot: Int = -1

    data class VisualBox(
        val pos: BlockPos,
        val color: Color4b,
        val createdTime: Long = System.currentTimeMillis()
    )

    override fun onEnable() {
        placeTimer.reset()
        breakTimer.reset()
        placedPositions.clear()
        attackedCrystals.clear()
        visuals.clear()
        miningPos = null
        miningSlot = -1
    }

    override fun reset() {
        placeTimer.reset()
        breakTimer.reset()
        placedPositions.clear()
        attackedCrystals.clear()
        visuals.clear()
        miningPos = null
        miningSlot = -1
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (!packetBreak) return
        safeRun {
            val packet = event.packet
            if (packet is ClientboundAddEntityPacket) {
                val entityKey = BuiltInRegistries.ENTITY_TYPE.getKey(packet.type)?.path ?: ""
                if (entityKey != "end_crystal") return@safeRun

                val crystalPos = Vec3(packet.x, packet.y, packet.z)
                if (player.position().distanceTo(crystalPos) > breakRange) return@safeRun

                val now = System.currentTimeMillis()
                placedPositions.entries.removeIf { now - it.value > 1500L }

                val crystalBlockPos = BlockPos.containing(packet.x, packet.y, packet.z)

                // 0-Tick Instant Packet Break
                if (instantPacketBreak && (placedPositions.remove(crystalBlockPos) != null || placedPositions.remove(crystalBlockPos.below()) != null)) {
                    applyRotationTo(crystalPos.add(0.0, 1.0, 0.0))
                    player.connection.send(ServerboundAttackPacket(packet.id))
                    player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                    breakTimer.reset()
                    addVisual(crystalBlockPos, Color4b(255, 60, 60, 200))
                    return@safeRun
                }

                val target = findTarget() ?: return@safeRun
                val selfDmg = ExplosionUtil.calculateDamage(crystalPos, player, 6.0, level)
                if (selfDmg > maxSelfDamage) return@safeRun

                val targetDmg = ExplosionUtil.calculateDamage(crystalPos, target, 6.0, level)
                if (targetDmg < minDamage) return@safeRun

                applyRotationTo(crystalPos.add(0.0, 1.0, 0.0))
                player.connection.send(ServerboundAttackPacket(packet.id))
                player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                breakTimer.reset()
                addVisual(crystalBlockPos, Color4b(255, 60, 60, 200))
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (currentScreen != null) return@safeRun
            if (!player.isAlive) return@safeRun

            val now = System.currentTimeMillis()
            attackedCrystals.entries.removeIf { now - it.value > 1000L }
            placedPositions.entries.removeIf { now - it.value > 500L }
            visuals.removeIf { now - it.createdTime > 400L }

            val target = findTarget() ?: run {
                stopMining()
                return@safeRun
            }

            // 1. Break existing crystals in range
            if (breakTimer.hasElapsed(breakDelay.toLong())) {
                val crystal = findBestCrystal(target)
                if (crystal != null) {
                    stopMining()
                    applyRotationTo(crystal.position().add(0.0, 1.0, 0.0))
                    attackedCrystals[crystal.id] = now
                    gameMode?.attack(player, crystal)
                    player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                    breakTimer.reset()
                    addVisual(crystal.blockPosition(), Color4b(255, 60, 60, 200))
                    return@safeRun
                }
            }

            // 2. Place new crystal on existing obsidian/bedrock
            if (placeTimer.hasElapsed(placeDelay.toLong())) {
                val bestPlacement = findBestPlacement(target)
                if (bestPlacement != null) {
                    stopMining()
                    placeCrystal(bestPlacement)
                    placeTimer.reset()
                    return@safeRun
                }

                // 3. Auto-Obsidian: Place obsidian if no direct spot exists
                if (autoObsidian) {
                    val obsidianPlacement = findBestObsidianPlacement(target)
                    if (obsidianPlacement != null) {
                        stopMining()
                        placeObsidian(obsidianPlacement.first, obsidianPlacement.second)
                        placeTimer.reset()
                        return@safeRun
                    }
                }

                // 4. Auto-Krot: Mine obstructing block
                if (autoKrot) {
                    val breakPlacement = findBestBreakPlacement(target)
                    if (breakPlacement != null) {
                        mineBlock(breakPlacement.first, breakPlacement.second)
                        return@safeRun
                    }
                }
            }

            stopMining()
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

    private fun findBestCrystal(target: Player): EndCrystal? {
        return safeRun {
            val rangeSqr = breakRange * breakRange
            var bestCrystal: EndCrystal? = null
            var bestDamage = 0.0

            for (entity in level.entitiesForRendering()) {
                if (entity is EndCrystal && entity.isAlive && !entity.isRemoved && !attackedCrystals.containsKey(entity.id)) {
                    if (player.distanceToSqr(entity) > rangeSqr) continue

                    if (wallCheck) {
                        val eye = player.eyePosition
                        val hit = level.clip(
                            ClipContext(
                                eye,
                                entity.position().add(0.0, 1.0, 0.0),
                                ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE,
                                player
                            )
                        )
                        if (hit.type == HitResult.Type.BLOCK) continue
                    }

                    val crystalPos = entity.position()
                    val selfDmg = ExplosionUtil.calculateDamage(crystalPos, player, 6.0, level)
                    if (selfDmg > maxSelfDamage) continue

                    val targetDmg = ExplosionUtil.calculateDamage(crystalPos, target, 6.0, level)
                    if (targetDmg >= minDamage && targetDmg > bestDamage) {
                        bestDamage = targetDmg
                        bestCrystal = entity
                    }
                }
            }
            bestCrystal
        }
    }

    private fun findBestPlacement(target: Player): BlockPos? {
        return safeRun {
            val center = target.blockPosition()
            val r = placeRange.toInt().coerceIn(1, 5)
            var bestPos: BlockPos? = null
            var bestDamage = 0.0

            for (x in -r..r) {
                for (y in -2..2) {
                    for (z in -r..r) {
                        val pos = center.offset(x, y, z)
                        val block = level.getBlockState(pos).block
                        if (block !== Blocks.OBSIDIAN && block !== Blocks.BEDROCK) continue

                        val above = pos.above()
                        if (!level.getBlockState(above).isAir) continue

                        // Check entity collisions at crystal box
                        val crystalBox = AABB(above.x.toDouble(), above.y.toDouble(), above.z.toDouble(), above.x + 1.0, above.y + 2.0, above.z + 1.0)
                        if (level.getEntities(null, crystalBox) { it !is ItemEntity }.isNotEmpty()) continue

                        if (pos.distToCenterSqr(player.x, player.y, player.z) > placeRange * placeRange) continue

                        if (wallCheck) {
                            val eye = player.eyePosition
                            val facePoint = Vec3(pos.x + 0.5, pos.y + 1.0, pos.z + 0.5)
                            val hit = level.clip(ClipContext(eye, facePoint, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                            if (hit.type == HitResult.Type.BLOCK && hit.blockPos != pos) continue
                        }

                        val crystalExplodePos = Vec3(above.x + 0.5, above.y.toDouble(), above.z + 0.5)
                        val selfDmg = ExplosionUtil.calculateDamage(crystalExplodePos, player, 6.0, level)
                        if (selfDmg > maxSelfDamage) continue

                        val targetDmg = ExplosionUtil.calculateDamage(crystalExplodePos, target, 6.0, level)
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

    private fun findBestObsidianPlacement(target: Player): Pair<BlockPos, Direction>? {
        return safeRun {
            val obsidianSlot = findObsidianHotbarSlot()
            if (obsidianSlot == -1 && !player.offhandItem.`is`(Items.OBSIDIAN)) return@safeRun null

            val center = target.blockPosition()
            var bestPair: Pair<BlockPos, Direction>? = null
            var bestDamage = 0.0

            for (x in -3..3) {
                for (y in -2..2) {
                    for (z in -3..3) {
                        val check = center.offset(x, y, z)
                        val state = level.getBlockState(check)
                        if (!state.isSolid) continue

                        for (dir in Direction.entries) {
                            val placePos = check.relative(dir)
                            if (!level.getBlockState(placePos).isAir) continue

                            val crystalPos = placePos.above()
                            if (!level.getBlockState(crystalPos).isAir) continue

                            val crystalBox = AABB(crystalPos.x.toDouble(), crystalPos.y.toDouble(), crystalPos.z.toDouble(), crystalPos.x + 1.0, crystalPos.y + 2.0, crystalPos.z + 1.0)
                            if (level.getEntities(null, crystalBox) { it !is ItemEntity }.isNotEmpty()) continue

                            if (placePos.distToCenterSqr(player.x, player.y, player.z) > placeRange * placeRange) continue

                            val crystalExplodePos = Vec3(crystalPos.x + 0.5, crystalPos.y.toDouble(), crystalPos.z + 0.5)
                            val selfDmg = ExplosionUtil.calculateDamage(crystalExplodePos, player, 6.0, level, ghostBlock = placePos)
                            if (selfDmg > maxSelfDamage) continue

                            val targetDmg = ExplosionUtil.calculateDamage(crystalExplodePos, target, 6.0, level, ghostBlock = placePos)
                            if (targetDmg >= minDamage && targetDmg > bestDamage) {
                                bestDamage = targetDmg
                                bestPair = check to dir
                            }
                        }
                    }
                }
            }
            bestPair
        }
    }

    private fun findBestBreakPlacement(target: Player): Pair<BlockPos, Direction>? {
        return safeRun {
            val center = target.blockPosition()
            var bestPair: Pair<BlockPos, Direction>? = null
            var bestDamage = 0.0

            for (x in -2..2) {
                for (y in -1..2) {
                    for (z in -2..2) {
                        val check = center.offset(x, y, z)
                        val state = level.getBlockState(check)
                        if (state.isAir || state.`is`(Blocks.BEDROCK)) continue

                        if (findBestTool(state) == -1) continue

                        val crystalPos = check.above()
                        val crystalExplodePos = Vec3(crystalPos.x + 0.5, crystalPos.y.toDouble(), crystalPos.z + 0.5)

                        val selfDmg = ExplosionUtil.calculateDamage(crystalExplodePos, player, 6.0, level, ignoredBlock = check)
                        if (selfDmg > maxSelfDamage) continue

                        val targetDmg = ExplosionUtil.calculateDamage(crystalExplodePos, target, 6.0, level, ignoredBlock = check)
                        if (targetDmg >= minDamage && targetDmg > bestDamage) {
                            bestDamage = targetDmg
                            bestPair = check to Direction.UP
                        }
                    }
                }
            }
            bestPair
        }
    }

    private fun placeCrystal(pos: BlockPos) {
        safeRun {
            val offhand = player.offhandItem.`is`(Items.END_CRYSTAL)
            val crystalSlot = if (offhand) -1 else InventoryUtil.findItem(Items.END_CRYSTAL, inHotbar = true)
            if (!offhand && crystalSlot == -1) return@safeRun

            val hand = if (offhand) InteractionHand.OFF_HAND else InteractionHand.MAIN_HAND
            val oldSlot = player.inventory.selectedSlot

            if (!offhand && crystalSlot != oldSlot) {
                InventoryUtil.swapToSlot(crystalSlot)
            }

            val hitVec = Vec3(pos.x + 0.5, pos.y + 1.0, pos.z + 0.5)
            applyRotationTo(hitVec)

            val hitResult = BlockHitResult(hitVec, Direction.UP, pos, false)
            gameMode?.useItemOn(player, hand, hitResult)
            player.swing(hand, SwingAnimation.DEFAULT, false)

            placedPositions[pos.above()] = System.currentTimeMillis()
            addVisual(pos.above(), renderColor)

            if (!offhand && silentSwitch && crystalSlot != oldSlot) {
                InventoryUtil.swapToSlot(oldSlot)
            }
        }
    }

    private fun placeObsidian(pos: BlockPos, face: Direction) {
        safeRun {
            val offhand = player.offhandItem.`is`(Items.OBSIDIAN)
            val obsidianSlot = if (offhand) -1 else findObsidianHotbarSlot()
            if (!offhand && obsidianSlot == -1) return@safeRun

            val hand = if (offhand) InteractionHand.OFF_HAND else InteractionHand.MAIN_HAND
            val oldSlot = player.inventory.selectedSlot

            if (!offhand && obsidianSlot != oldSlot) {
                InventoryUtil.swapToSlot(obsidianSlot)
            }

            val hitVec = Vec3(
                pos.x + 0.5 + face.stepX * 0.5,
                pos.y + 0.5 + face.stepY * 0.5,
                pos.z + 0.5 + face.stepZ * 0.5
            )
            applyRotationTo(hitVec)

            val hitResult = BlockHitResult(hitVec, face, pos, false)
            gameMode?.useItemOn(player, hand, hitResult)
            player.swing(hand, SwingAnimation.DEFAULT, false)

            addVisual(pos.relative(face), Color4b(180, 80, 255, 200))

            if (!offhand && silentSwitch && obsidianSlot != oldSlot) {
                InventoryUtil.swapToSlot(oldSlot)
            }
        }
    }

    private fun mineBlock(pos: BlockPos, face: Direction) {
        safeRun {
            val state = level.getBlockState(pos)
            if (state.isAir) {
                stopMining()
                return@safeRun
            }

            val toolSlot = findBestTool(state)
            if (toolSlot == -1) {
                stopMining()
                return@safeRun
            }

            if (miningSlot == -1) {
                miningSlot = player.inventory.selectedSlot
            }

            if (player.inventory.selectedSlot != toolSlot) {
                InventoryUtil.swapToSlot(toolSlot)
            }

            val hitVec = Vec3(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5)
            applyRotationTo(hitVec)

            if (miningPos != pos) {
                gameMode?.startDestroyBlock(pos, face)
                miningPos = pos
                miningFace = face
            } else {
                gameMode?.continueDestroyBlock(pos, face)
            }

            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
            addVisual(pos, Color4b(255, 120, 40, 200))
        }
    }

    private fun stopMining() {
        safeRun {
            if (miningPos != null) {
                gameMode?.stopDestroyBlock()
                miningPos = null
                miningFace = null
            }
            if (miningSlot != -1) {
                InventoryUtil.swapToSlot(miningSlot)
                miningSlot = -1
            }
        }
    }

    private fun applyRotationTo(vec: Vec3) {
        if (rotationMode == "None") return
        val rot = RotationUtil.getRotationToVec(vec)
        if (rotationMode == "Smooth") {
            RotationManager.submitPath(rot, MoveFixMode.SILENT, gcd = true)
        } else {
            RotationManager.setRotation(rot, MoveFixMode.SILENT)
        }
    }

    private fun findObsidianHotbarSlot(): Int {
        val p = mc.player ?: return -1
        for (i in 0 until 9) {
            val stack = p.inventory.getItem(i)
            if (stack.`is`(Items.OBSIDIAN) || stack.`is`(Items.CRYING_OBSIDIAN)) {
                return i
            }
        }
        return -1
    }

    private fun findBestTool(state: BlockState): Int {
        val p = mc.player ?: return -1
        var bestSlot = -1
        var bestSpeed = 1.0f
        for (i in 0 until 9) {
            val stack = p.inventory.getItem(i)
            val speed = stack.getDestroySpeed(state)
            if (speed > bestSpeed) {
                bestSpeed = speed
                bestSlot = i
            }
        }
        return bestSlot
    }

    private fun addVisual(pos: BlockPos, color: Color4b) {
        if (!render) return
        for (v in visuals) {
            if (v.pos == pos) return
        }
        visuals.add(VisualBox(pos.immutable(), color))
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!render || visuals.isEmpty()) return
        safeRun {
            val now = System.currentTimeMillis()
            val matrix = MatrixControl.matrix4fStack
            val cam = mc.gameRenderer.mainCamera()
            val camPos = cam.position()
            val projBox = ProjectedBox()

            for (v in visuals) {
                val remaining = 1.0f - (now - v.createdTime).toFloat() / 400.0f
                val fade = (remaining * remaining).coerceIn(0.0f, 1.0f)
                if (fade <= 0.02f) continue

                val box = AABB(v.pos)
                if (Box3DUtil.project(projBox, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)) {
                    val alpha = (v.color.a * fade).toInt().coerceIn(0, 255)
                    val fadedColor = v.color.alpha(alpha)
                    Box3DUtil.drawBox(
                        matrix = matrix,
                        box = projBox,
                        minX = box.minX,
                        minY = box.minY,
                        minZ = box.minZ,
                        maxX = box.maxX,
                        maxY = box.maxY,
                        maxZ = box.maxZ,
                        camX = camPos.x,
                        camY = camPos.y,
                        camZ = camPos.z,
                        color = fadedColor,
                        fill = true,
                        fillAlpha = (alpha * 0.4f).toInt(),
                        shading = true,
                        outline = true,
                        glow = true,
                        thickness = 1.5f
                    )
                }
            }
        }
    }
}
