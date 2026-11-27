package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.util.movement.MoveUtil
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.tags.ItemTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.phys.EntityHitResult
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.roundToLong
import kotlin.random.Random

object TriggerBotModule : Module(
    name = "TriggerBot",
    category = COMBAT,
    description = "Automatically attacks target under crosshair with 1.9+ cooldown or 1.8 CPS modes",
    subCategory = SubCategory.LEGIT
) {
    enum class Mode(val displayName: String) {
        MODE_1_9("1.9+"),
        MODE_1_8("1.8");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): Mode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: MODE_1_9
        }
    }

    val mode by enum(
        name = "Mode",
        defaultValue = Mode.MODE_1_9,
        nameMapper = { it.displayName },
        description = "Combat mode: 1.9+ weapon cooldown timing or 1.8 fast CPS clicking"
    )

    // --- 1.9+ Settings ---
    val cooldownThreshold by number(
        name = "Cooldown",
        value = 0.95,
        min = 0.85,
        max = 1.0,
        step = 0.01,
        precision = 2,
        description = "Attack charge scale required before clicking in 1.9+ mode",
        isVisible = { mode == Mode.MODE_1_9 }
    )

    val randomDelay by number(
        name = "Delay Jitter",
        value = 25.0,
        min = 0.0,
        max = 100.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Random reaction delay after weapon cooldown is ready",
        isVisible = { mode == Mode.MODE_1_9 }
    )

    val checkShield by boolean(
        name = "Check Shield",
        value = true,
        description = "Do not attack if target is actively blocking with a shield",
        isVisible = { mode == Mode.MODE_1_9 }
    )

    // --- 1.8 Settings ---
    val minCps by number(
        name = "Min CPS",
        value = 11.0,
        min = 1.0,
        max = 25.0,
        step = 1.0,
        precision = 0,
        unit = "cps",
        description = "Minimum clicks per second in 1.8 mode",
        isVisible = { mode == Mode.MODE_1_8 }
    )

    val maxCps by number(
        name = "Max CPS",
        value = 15.0,
        min = 1.0,
        max = 25.0,
        step = 1.0,
        precision = 0,
        unit = "cps",
        description = "Maximum clicks per second in 1.8 mode",
        isVisible = { mode == Mode.MODE_1_8 }
    )

    val randomizeCps by boolean(
        name = "Randomize CPS",
        value = true,
        description = "Adds humanized Gaussian jitter to click intervals in 1.8 mode",
        isVisible = { mode == Mode.MODE_1_8 }
    )

    val reactionDelay by number(
        name = "Reaction Delay",
        value = 35.0,
        min = 0.0,
        max = 150.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Delay before first click when target enters crosshair",
        isVisible = { mode == Mode.MODE_1_8 }
    )

    // --- Common Settings ---
    val onlyCrits by boolean(
        name = "Only Crits",
        value = true,
        description = "Only trigger attack while falling for guaranteed critical strike"
    )

    val smartCrits by boolean(
        name = "Smart Crits",
        value = true,
        description = "Allow grounded hits if not attempting to jump",
        isVisible = { onlyCrits }
    )

    val weaponOnly by boolean(
        name = "Weapon Only",
        value = true,
        description = "Only trigger when holding a Sword, Axe, or Mace"
    )

    val playersOnly by boolean(
        name = "Players Only",
        value = true,
        description = "Only attack other players"
    )

    private val delayTimer = TimerUtil()
    private var scheduledDelayMs: Long = 0L
    private var lastTargetId: Int = -1

    override fun onEnable() {
        super.onEnable()
        delayTimer.reset()
        scheduledDelayMs = 0L
        lastTargetId = -1
    }

    override fun onDisable() {
        super.onDisable()
        lastTargetId = -1
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (currentScreen != null) return@safeRun
            if (player.isDeadOrDying) return@safeRun

            // 1. Weapon check
            if (weaponOnly) {
                val held = player.mainHandItem
                val isWeapon = held.`is`(ItemTags.SWORDS) || held.`is`(ItemTags.AXES) || held.`is`(Items.MACE)
                if (!isWeapon) {
                    lastTargetId = -1
                    return@safeRun
                }
            }

            // 2. Entity under crosshair raytrace
            val hit = mc.hitResult
            if (hit !is EntityHitResult) {
                lastTargetId = -1
                return@safeRun
            }
            val target = hit.entity as? LivingEntity ?: run {
                lastTargetId = -1
                return@safeRun
            }
            if (target.isDeadOrDying) {
                lastTargetId = -1
                return@safeRun
            }

            // 3. Target filter & friend check
            if (playersOnly && target !is Player) {
                lastTargetId = -1
                return@safeRun
            }
            if (target is Player && FriendManager.isFriend(target)) {
                lastTargetId = -1
                return@safeRun
            }

            // Target newly acquired reaction delay in 1.8 mode
            if (mode == Mode.MODE_1_8 && lastTargetId != target.id) {
                lastTargetId = target.id
                scheduledDelayMs = (reactionDelay + Random.nextLong(0, 15)).toLong()
                delayTimer.reset()
                return@safeRun
            }
            lastTargetId = target.id

            // 4. Mode-specific attack gate
            if (mode == Mode.MODE_1_9) {
                // Shield check
                if (checkShield && target.isBlocking) return@safeRun

                // Cooldown check
                val charge = player.getAttackStrengthScale(0.5f)
                if (charge < cooldownThreshold.toFloat()) return@safeRun
            }

            // 5. Criticals check
            if (onlyCrits && !isReadyForCrit()) {
                return@safeRun
            }

            // 6. Cadence timer check
            if (!delayTimer.hasElapsed(scheduledDelayMs)) return@safeRun

            // 7. Execute attack
            val gameMode = mc.gameMode ?: return@safeRun
            gameMode.attack(player, target)
            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
            player.resetAttackStrengthTicker()

            // 8. Schedule next click delay
            scheduledDelayMs = if (mode == Mode.MODE_1_9) {
                (randomDelay + Random.nextLong(-8, 12)).toLong().coerceAtLeast(0L)
            } else {
                computeNext18Delay()
            }
            delayTimer.reset()
        }
    }

    private fun computeNext18Delay(): Long {
        val low = minCps.coerceAtMost(maxCps)
        val high = maxCps.coerceAtLeast(minCps)
        val targetCps = ThreadLocalRandom.current().nextDouble(low, high).coerceIn(1.0, 25.0)
        val baseDelay = 1000.0 / targetCps

        if (!randomizeCps) {
            return baseDelay.roundToLong().coerceIn(30L, 1000L)
        }

        val rng = ThreadLocalRandom.current()
        val jitter = rng.nextGaussian() * 6.5
        val spike = when {
            rng.nextDouble() < 0.08 -> -10.0
            rng.nextDouble() < 0.08 -> 15.0
            else -> 0.0
        }
        return (baseDelay + jitter + spike).roundToLong().coerceIn(35L, 1000L)
    }

    private fun isReadyForCrit(): Boolean {
        val p = mc.player ?: return false
        if (p.isInWater || p.isInLava || p.onClimbable() || p.isPassenger) return false
        if (p.abilities.flying || p.isFallFlying) return false
        if (MoveUtil.isInWeb() || MoveUtil.isAboveWater()) return false
        if (p.hasEffect(MobEffects.BLINDNESS) || p.hasEffect(MobEffects.LEVITATION) || p.hasEffect(MobEffects.SLOW_FALLING)) {
            return false
        }

        if (smartCrits) {
            val isAirborne = !p.onGround() || mc.options.keyJump.isDown || MoveUtil.isKeyPressed(mc.options.keyJump)
            if (!isAirborne) return true
        }

        return !p.onGround() && p.fallDistance > 0.0 && p.deltaMovement.y < 0.0
    }
}

