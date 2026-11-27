package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.ChatUtil
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.Relative
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

/**
 * Server-side sparring opponent used by [PvpTraiinerBot].
 *
 * The opponent is a persistent named zombified piglin that follows the local player, keeps them as
 * its attack target, and can be teleported in either direction.
 */
class PvpTrainerOpponent {
    @Volatile
    private var botId: UUID? = null

    private var tickCounter = 0

    val bot: Mob?
        get() = botId?.let { id -> mc.level?.getEntity(id) as? Mob }

    fun spawn(
        health: Float,
        attackDamage: Float,
        speed: Double,
        spawnDistance: Double,
        gear: Boolean
    ): Boolean {
        val server = mc.singleplayerServer ?: return false
        val playerId = mc.player?.uuid ?: return false

        server.execute {
            val player = server.playerList.getPlayer(playerId) ?: return@execute
            val level = player.level()

            removeServerBot(server)

            val bot = EntityTypes.ZOMBIFIED_PIGLIN.create(level, EntitySpawnReason.COMMAND)
                ?: return@execute
            val yaw = Math.toRadians(player.yRot.toDouble())
            val spawnPosition = player.position()
                .add(Vec3(-sin(yaw), 0.0, cos(yaw)).scale(spawnDistance))
                .add(0.0, 0.5, 0.0)

            bot.setPos(spawnPosition)
            bot.setDeltaMovement(Vec3.ZERO)
            bot.setCustomName(Component.literal("PvpTraiinerBot"))
            bot.setCustomNameVisible(true)
            bot.setPersistenceRequired()
            bot.setAggressive(true)

            bot.getAttribute(Attributes.MAX_HEALTH)?.setBaseValue(health.toDouble())
            bot.setHealth(health)
            bot.getAttribute(Attributes.ATTACK_DAMAGE)?.setBaseValue(attackDamage.toDouble())
            bot.getAttribute(Attributes.MOVEMENT_SPEED)?.setBaseValue(speed)
            bot.getAttribute(Attributes.FOLLOW_RANGE)?.setBaseValue(64.0)
            bot.getAttribute(Attributes.KNOCKBACK_RESISTANCE)?.setBaseValue(0.6)

            if (gear) {
                bot.setItemSlot(EquipmentSlot.MAINHAND, ItemStack(Items.NETHERITE_SWORD))
                bot.setItemSlot(EquipmentSlot.HEAD, ItemStack(Items.NETHERITE_HELMET))
                bot.setItemSlot(EquipmentSlot.CHEST, ItemStack(Items.NETHERITE_CHESTPLATE))
                bot.setItemSlot(EquipmentSlot.LEGS, ItemStack(Items.NETHERITE_LEGGINGS))
                bot.setItemSlot(EquipmentSlot.FEET, ItemStack(Items.NETHERITE_BOOTS))
            }
            EquipmentSlot.values().forEach { slot ->
                bot.setDropChance(slot, 0.0f)
            }

            bot.setTarget(player)
            bot.lookAt(player, 30.0f, 30.0f)

            if (!level.addFreshEntity(bot)) {
                report("не удалось заспавнить бота")
                return@execute
            }

            botId = bot.uuid
            bot.getNavigation().moveTo(player, speed)
            report("бот заспавнен")
        }
        return true
    }

    fun teleportBotToPlayer(): Boolean {
        val server = mc.singleplayerServer ?: return false
        val playerId = mc.player?.uuid ?: return false

        server.execute {
            val player = server.playerList.getPlayer(playerId) ?: return@execute
            val bot = botId?.let { findServerBot(server, it) } ?: return@execute

            bot.teleportTo(
                player.level(),
                player.x,
                player.y,
                player.z,
                emptySet<Relative>(),
                player.yRot,
                player.xRot,
                false
            )
            bot.setTarget(player)
            bot.lookAt(player, 30.0f, 30.0f)
            report("бот телепортирован к тебе")
        }
        return true
    }

    fun teleportPlayerToBot(): Boolean {
        val server = mc.singleplayerServer ?: return false
        val playerId = mc.player?.uuid ?: return false

        server.execute {
            val player = server.playerList.getPlayer(playerId) ?: return@execute
            val bot = botId?.let { findServerBot(server, it) } ?: return@execute

            player.teleportTo(
                bot.level() as ServerLevel,
                bot.x,
                bot.y,
                bot.z,
                emptySet<Relative>(),
                bot.yRot,
                bot.xRot,
                false
            )
            report("ты телепортирован к боту")
        }
        return true
    }

    fun remove(): Boolean {
        val server = mc.singleplayerServer ?: return false

        server.execute {
            val removed = removeServerBot(server)
            botId = null
            report(if (removed) "бот удалён" else "бот не найден")
        }
        return true
    }

    fun tick() {
        if (tickCounter++ % 5 != 0) return
        val server = mc.singleplayerServer ?: return
        val playerId = mc.player?.uuid ?: return

        server.execute {
            val id = botId ?: return@execute
            val player = server.playerList.getPlayer(playerId) ?: return@execute
            val bot = findServerBot(server, id)

            if (bot == null || bot.isRemoved || !bot.isAlive) {
                botId = null
                return@execute
            }

            if (bot.target != player) {
                bot.setTarget(player)
            }

            val distance = bot.distanceTo(player)
            if (distance > 3.0) {
                bot.getNavigation().moveTo(player, bot.getAttributeValue(Attributes.MOVEMENT_SPEED))
            } else {
                bot.getNavigation().stop()
            }
            bot.lookAt(player, 30.0f, 30.0f)
        }
    }

    private fun removeServerBot(server: MinecraftServer): Boolean {
        val id = botId ?: return false
        val bot = findServerBot(server, id) ?: return false
        bot.discard()
        return true
    }

    private fun findServerBot(server: MinecraftServer, id: UUID): Mob? {
        for (level in server.allLevels) {
            val entity = level.getEntity(id)
            if (entity is Mob) {
                return entity
            }
        }
        return null
    }

    private fun report(message: String) {
        mc.execute {
            ChatUtil.info("PvpTrainer: $message")
        }
    }
}
