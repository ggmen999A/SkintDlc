package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.util.inventory.InventoryUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.client.util.rotation.MoveFixMode
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.Holder
import net.minecraft.core.component.DataComponents
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import sweetie.evaware.flora.api.Commando

object AutoPotModule : Module(
    name = "AutoPot",
    category = COMBAT,
    description = "Automatically throws splash potions (heal & buffs) at yourself",
    subCategory = SubCategory.PROTECT
) {
    enum class ThrowMode(val displayName: String) {
        GROUND("Ground"),
        JUMP("Jump"),
        BEHIND("Behind");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): ThrowMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: GROUND
        }
    }

    private const val HEAL = "Heal"
    private val BUFFS = linkedMapOf(
        "Strength" to MobEffects.STRENGTH,
        "Speed" to MobEffects.SPEED,
        "Regen" to MobEffects.REGENERATION,
        "Fire Resistance" to MobEffects.FIRE_RESISTANCE
    )

    private const val DOWN_PITCH = 90.0f
    private const val BEHIND_PITCH = 55.0f
    private const val JUMP_TIMEOUT = 400L
    private const val THROW_COOLDOWN = 500L

    val health by number(
        name = "Health",
        value = 10.0,
        min = 1.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "hp",
        description = "Throws a healing potion when your health drops below this"
    )
    val effects by multiMode(
        name = "Effects",
        value = setOf(HEAL, "Speed", "Strength"),
        modes = listOf(HEAL) + BUFFS.keys.toList(),
        description = "Potions to use automatically"
    )
    val refresh by number(
        name = "Refresh",
        value = 5.0,
        min = 1.0,
        max = 30.0,
        step = 1.0,
        precision = 0,
        unit = "s",
        description = "Re-throw a buff when less than this is left of it"
    )
    val throwMode by enum(
        name = "Throw Mode",
        defaultValue = ThrowMode.GROUND,
        nameMapper = { it.displayName },
        description = "Ground - straight down, Jump - mid-air, Behind - over the shoulder while running"
    )
    val silentRotation by boolean(
        name = "Silent Rotation",
        value = true,
        description = "Server-side rotation only, keeps the camera untouched"
    )
    val delay by number(
        name = "Delay",
        value = 150.0,
        min = 0.0,
        max = 1000.0,
        step = 25.0,
        precision = 0,
        unit = "ms",
        description = "Delay between swapping and throwing"
    )
    val swapBack by boolean(
        name = "Swap Back",
        value = true,
        description = "Return to the previously held item after throwing"
    )
    val hotbarOnly by boolean(
        name = "Hotbar Only",
        value = false,
        description = "Only use potions that are already in the hotbar"
    )

    private enum class Stage { IDLE, SWAPPED, JUMPING, THROWN }

    private var stage = Stage.IDLE
    private val stageTimer = TimerUtil()
    private val throwTimer = TimerUtil()
    private var originalSlot = -1
    private var potionSlot = -1
    private var pendingEffect: Holder<MobEffect>? = null

    override fun onDisable() = resetStage()

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (player.isDeadOrDying) return@safeRun

            when (stage) {
                Stage.IDLE -> handleIdle()
                Stage.SWAPPED -> handleSwapped()
                Stage.JUMPING -> handleJumping()
                Stage.THROWN -> handleThrown()
            }
        }
    }

    private fun handleIdle() {
        safeRun {
            if (currentScreen != null) return@safeRun
            if (player.isUsingItem()) return@safeRun
            if (!throwTimer.hasElapsed(THROW_COOLDOWN)) return@safeRun

            val effect = resolveNeed() ?: return@safeRun

            var slot = findSplashSlot(effect, searchInventory = !hotbarOnly)
            if (slot == -1) return@safeRun

            if (slot > 8) {
                val emptySlot = findEmptyHotbarSlot()
                if (emptySlot == -1) return@safeRun
                InventoryUtil.swapSlots(slot, emptySlot)
                slot = emptySlot
            }

            originalSlot = player.inventory.selectedSlot
            potionSlot = slot
            pendingEffect = effect
            InventoryUtil.swapToSlot(slot)

            stage = Stage.SWAPPED
            stageTimer.reset()
        }
    }

    private fun handleSwapped() {
        safeRun {
            if (!stageTimer.hasElapsed(delay.toLong())) return@safeRun
            if (!heldPotionIsValid()) {
                abort()
                return@safeRun
            }

            when (throwMode) {
                ThrowMode.GROUND, ThrowMode.BEHIND -> throwPotion()
                ThrowMode.JUMP -> {
                    if (player.onGround()) {
                        player.input.makeJump()
                        stage = Stage.JUMPING
                        stageTimer.reset()
                    } else {
                        throwPotion()
                    }
                }
            }
        }
    }

    private fun handleJumping() {
        safeRun {
            if (!player.onGround()) {
                throwPotion()
            } else if (stageTimer.hasElapsed(JUMP_TIMEOUT)) {
                throwPotion()
            }
        }
    }

    private fun handleThrown() {
        safeRun {
            if (!stageTimer.hasElapsed(delay.toLong())) return@safeRun
            if (swapBack && originalSlot in 0..8) {
                InventoryUtil.swapToSlot(originalSlot)
            }
            resetStage()
        }
    }

    private fun throwPotion() {
        safeRun {
            if (!heldPotionIsValid()) {
                abort()
                return@safeRun
            }

            val behind = throwMode == ThrowMode.BEHIND
            val yaw = player.yRot + if (behind) 180.0f else 0.0f
            val pitch = if (behind) BEHIND_PITCH else DOWN_PITCH

            val rot = if (silentRotation) {
                RotationManager.setRotation(
                    rotation = Rotation(yaw, pitch),
                    moveFix = MoveFixMode.OFF,
                    gcd = true,
                    keepTicks = 1
                )
                RotationManager.getServerRotation()
            } else {
                Rotation(yaw, pitch).clamped()
            }

            sendPacket(ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0, rot.yaw, rot.pitch))
            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)

            stage = Stage.THROWN
            stageTimer.reset()
            throwTimer.reset()
        }
    }

    private fun abort() {
        safeRun {
            if (swapBack && originalSlot in 0..8 && stage != Stage.IDLE) {
                InventoryUtil.swapToSlot(originalSlot)
            }
        }
        resetStage()
    }

    private fun resetStage() {
        stage = Stage.IDLE
        originalSlot = -1
        potionSlot = -1
        pendingEffect = null
    }

    private fun resolveNeed(): Holder<MobEffect>? {
        return safeRun {
            val candidates = ArrayList<Holder<MobEffect>>()

            if (effects.contains(HEAL) && player.health + player.absorptionAmount <= health) {
                candidates.add(MobEffects.INSTANT_HEALTH)
            }

            for ((label, effect) in BUFFS) {
                if (effects.contains(label) && needsRefresh(effect)) {
                    candidates.add(effect)
                }
            }

            for (effect in candidates) {
                if (findSplashSlot(effect, searchInventory = !hotbarOnly) != -1) {
                    return@safeRun effect
                }
            }
            null
        } ?: null
    }

    private fun needsRefresh(effect: Holder<MobEffect>): Boolean {
        return safeRun {
            val current = player.getEffect(effect) ?: return@safeRun true
            if (current.isInfiniteDuration) return@safeRun false
            current.duration <= refresh * 20
        } ?: false
    }

    private fun heldPotionIsValid(): Boolean {
        return safeRun {
            val effect = pendingEffect ?: return@safeRun false
            val selected = player.inventory.selectedSlot
            if (selected != potionSlot) return@safeRun false
            hasEffect(player.inventory.nonEquipmentItems[selected], effect)
        } ?: false
    }

    private fun findSplashSlot(effect: Holder<MobEffect>, searchInventory: Boolean): Int {
        return safeRun {
            val items = player.inventory.nonEquipmentItems
            val last = if (searchInventory) 36 else 9
            for (i in 0 until last) {
                if (hasEffect(items[i], effect)) return@safeRun i
            }
            -1
        } ?: -1
    }

    private fun findEmptyHotbarSlot(): Int {
        return safeRun {
            val items = player.inventory.nonEquipmentItems
            for (i in 0 until 9) {
                if (items[i].isEmpty) return@safeRun i
            }
            -1
        } ?: -1
    }

    private fun hasEffect(stack: ItemStack, effect: Holder<MobEffect>): Boolean {
        if (stack.item != Items.SPLASH_POTION) return false
        val contents = stack.get(DataComponents.POTION_CONTENTS) ?: return false
        return contents.allEffects.any { it.effect.`is`(effect) }
    }
}
