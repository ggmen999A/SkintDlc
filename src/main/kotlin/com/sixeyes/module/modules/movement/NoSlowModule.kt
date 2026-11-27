package com.sixeyes.module.modules.movement

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.MOVEMENT
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.Direction
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.BowItem
import net.minecraft.world.item.CrossbowItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.ItemUseAnimation
import net.minecraft.world.item.Items
import net.minecraft.world.item.TridentItem
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object NoSlowModule : Module(
    name = "NoSlow",
    category = MOVEMENT,
    description = "Removes item-use slowdown (Grim / SlotUpdate / Intave / Cancel)",
    subCategory = SubCategory.BASIC
) {
    enum class NoSlowMode(val displayName: String) {
        CANCEL("Cancel"),
        SLOT_UPDATE("SlotUpdate"),
        GRIM("Grim"),
        INTAVE("Intave")
    }

    enum class GrimSub(val displayName: String) {
        NEW("New (Food/Bow)"),
        TICK("Tick"),
        OLD("Old")
    }

    enum class IntaveSub(val displayName: String) {
        NEW("New"),
        RELEASE("Release")
    }

    val mode by enum(
        name = "Mode",
        defaultValue = NoSlowMode.GRIM,
        nameMapper = { it.displayName }
    )
    val grimSub by enum(
        name = "Grim Mode",
        defaultValue = GrimSub.NEW,
        nameMapper = { it.displayName },
        isVisible = { mode == NoSlowMode.GRIM }
    )
    val intaveSub by enum(
        name = "Intave Mode",
        defaultValue = IntaveSub.NEW,
        nameMapper = { it.displayName },
        isVisible = { mode == NoSlowMode.INTAVE }
    )
    val consumables by boolean(
        name = "Food & Potions",
        value = true,
        description = "Cancel slowdown while eating food or drinking potions"
    )
    val bows by boolean(
        name = "Bows & Trident",
        value = true,
        description = "Cancel slowdown while charging a bow, crossbow, or trident"
    )
    val shields by boolean(
        name = "Shield",
        value = false,
        description = "Cancel slowdown while blocking with a shield"
    )
    val stopSprint by boolean(
        name = "Stop Sprint",
        value = true,
        isVisible = { mode == NoSlowMode.GRIM || mode == NoSlowMode.INTAVE },
        description = "Disable sprint during item use to prevent Grim MultiActionsC flags"
    )

    private var grimTicks = 0
    private var grimTickCancel = false
    private var isSendingBlockHit = false

    override fun onEnable() {
        grimTicks = 0
        grimTickCancel = false
        isSendingBlockHit = false
    }

    override fun onDisable() {
        grimTicks = 0
        grimTickCancel = false
        isSendingBlockHit = false
    }

    fun shouldPreventSprint(): Boolean {
        if (!isEnabled() || !inGame || !stopSprint) return false
        if (mode != NoSlowMode.GRIM && mode != NoSlowMode.INTAVE) return false
        val p = mc.player ?: return false
        if (!p.isUsingItem || p.isPassenger) return false
        return matchesItemFilter(p.useItem)
    }

    private fun matchesItemFilter(stack: ItemStack): Boolean {
        return when (stack.useAnimation) {
            ItemUseAnimation.EAT, ItemUseAnimation.DRINK -> consumables
            ItemUseAnimation.BOW, ItemUseAnimation.CROSSBOW, ItemUseAnimation.SPEAR -> bows
            ItemUseAnimation.BLOCK -> shields
            else -> false
        }
    }

    private fun isSafeOffhandDummy(stack: ItemStack): Boolean {
        if (stack.isEmpty) return true
        val item = stack.item
        // Never send fake UseItem on offhand pearls/potions/snowballs/eggs/bows/shields/blocks
        return stack.useAnimation == ItemUseAnimation.NONE &&
            item != Items.ENDER_PEARL &&
            item != Items.SNOWBALL &&
            item != Items.EGG &&
            item != Items.EXPERIENCE_BOTTLE &&
            item != Items.FIREWORK_ROCKET &&
            item != Items.ENDER_EYE &&
            item !is BowItem &&
            item !is CrossbowItem &&
            item !is TridentItem
    }

    // Вызывается из MixinLocalPlayer: isSlowDueToUsingItem / itemUseSpeedMultiplier
    fun shouldCancelSlowdown(): Boolean {
        if (!isEnabled()) return false
        return safeRun {
            if (!player.isUsingItem || player.isPassenger) return@safeRun false
            if (!matchesItemFilter(player.useItem)) return@safeRun false
            when (mode) {
                NoSlowMode.CANCEL, NoSlowMode.SLOT_UPDATE, NoSlowMode.INTAVE -> true
                NoSlowMode.GRIM -> when (grimSub) {
                    GrimSub.NEW -> grimTickCancel
                    GrimSub.TICK -> grimTickCancel
                    GrimSub.OLD -> true
                }
            }
        } ?: false
    }

    // Вызывается из MixinLocalPlayer.sendChanges(HEAD) перед отправкой пакета движения
    fun onPreSendChanges() {
        if (!isEnabled()) return
        safeRun {
            if (!player.isUsingItem || player.isPassenger) return@safeRun
            if (!matchesItemFilter(player.useItem)) return@safeRun

            val anim = player.useItem.useAnimation
            val isConsumable = anim == ItemUseAnimation.EAT || anim == ItemUseAnimation.DRINK

            if (mode == NoSlowMode.INTAVE && isConsumable) {
                when (intaveSub) {
                    IntaveSub.NEW -> {
                        if (player.ticksUsingItem <= 2 || player.useItemRemainingTicks == 0) {
                            sendReleasePacket()
                        }
                    }
                    IntaveSub.RELEASE -> {
                        sendReleasePacket()
                        if (player.ticksUsingItem == 3) {
                            player.releaseUsingItem()
                            sendReleasePacket()
                        }
                    }
                }
            }
        }
    }

    private fun sendReleasePacket() {
        safeRun {
            player.connection.send(
                ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,
                    player.blockPosition(),
                    Direction.UP
                )
            )
        }
    }

    private fun sendOppositeUsePacket(activeHand: InteractionHand) {
        safeRun {
            val opposite = if (activeHand == InteractionHand.MAIN_HAND) {
                InteractionHand.OFF_HAND
            } else {
                InteractionHand.MAIN_HAND
            }
            if (!isSafeOffhandDummy(player.getItemInHand(opposite))) return@safeRun

            val yaw = player.yRot
            val pitch = player.xRot
            val level = mc.level
            val gm = mc.gameMode
            if (level != null && gm != null) {
                try {
                    gm.startPrediction(level) { seq ->
                        ServerboundUseItemPacket(opposite, seq, yaw, pitch)
                    }
                    return@safeRun
                } catch (_: Exception) {
                }
            }
            player.connection.send(ServerboundUseItemPacket(opposite, 0, yaw, pitch))
        }
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        safeRun {
            if (mode != NoSlowMode.INTAVE || !player.isUsingItem || !MoveUtil.isMoving()) return@safeRun
            if (!matchesItemFilter(player.useItem)) return@safeRun
            val packet = event.packet
            if (packet is ServerboundUseItemOnPacket && !isSendingBlockHit) {
                isSendingBlockHit = true
                try {
                    val hit = packet.hitResult
                    val centerHit = BlockHitResult(
                        Vec3.atCenterOf(hit.blockPos),
                        hit.direction,
                        hit.blockPos,
                        hit.isInside
                    )
                    player.connection.send(ServerboundUseItemOnPacket(packet.hand, centerHit, packet.sequence))
                } catch (_: Exception) {
                } finally {
                    isSendingBlockHit = false
                }
            }
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (!player.isUsingItem || player.isPassenger || !matchesItemFilter(player.useItem)) {
                grimTicks = 0
                grimTickCancel = false
                return@safeRun
            }

            if (stopSprint && (mode == NoSlowMode.GRIM || mode == NoSlowMode.INTAVE)) {
                player.isSprinting = false
                mc.options.keySprint.isDown = false
            }

            when (mode) {
                NoSlowMode.CANCEL, NoSlowMode.INTAVE -> Unit
                NoSlowMode.SLOT_UPDATE -> {
                    val slot = player.inventory.selectedSlot
                    if (slot in 0..8) {
                        val conn = player.connection
                        conn.send(ServerboundSetCarriedItemPacket(slot % 8 + 1))
                        conn.send(ServerboundSetCarriedItemPacket(slot % 7 + 2))
                        conn.send(ServerboundSetCarriedItemPacket(slot))
                    }
                }
                NoSlowMode.GRIM -> when (grimSub) {
                    GrimSub.NEW -> {
                        val anim = player.useItem.useAnimation
                        val usedTicks = player.ticksUsingItem
                        grimTicks++

                        if (anim == ItemUseAnimation.EAT || anim == ItemUseAnimation.DRINK) {
                            // Grim consumable exemption: first tick syncs slowdown, subsequent ticks
                            // alternate fast/slow or send safe opposite-hand prediction without BadPackets spam
                            if (usedTicks == 1 || (usedTicks >= 2 && usedTicks % 2 == 0)) {
                                sendOppositeUsePacket(player.usedItemHand)
                            }
                            grimTickCancel = usedTicks >= 2 && (usedTicks % 2 == 0 || !player.onGround())
                        } else if (anim == ItemUseAnimation.BOW || anim == ItemUseAnimation.CROSSBOW || anim == ItemUseAnimation.SPEAR) {
                            // Bow / Crossbow / Trident: start with vanilla tick 0..1, then cycle safely
                            if (usedTicks == 1) {
                                sendOppositeUsePacket(player.usedItemHand)
                            }
                            grimTickCancel = usedTicks >= 2 && (grimTicks % 2 == 0 || !player.onGround())
                        } else {
                            grimTickCancel = grimTicks % 2 == 0
                        }
                    }
                    GrimSub.TICK -> {
                        grimTicks++
                        if (grimTicks >= 2) {
                            grimTickCancel = true
                            grimTicks = 0
                        } else {
                            grimTickCancel = false
                        }
                    }
                    GrimSub.OLD -> {
                        grimTickCancel = true
                        sendOppositeUsePacket(player.usedItemHand)
                    }
                }
            }
        }
    }
}
