package com.sixeyes.module.modules.combat

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import sweetie.evaware.flora.api.Commando
import java.util.function.Predicate

object NoFriendDamageModule : Module(
    name = "NoFriendDamage",
    category = COMBAT,
    description = "Prevents attacking and damaging players in your friends list",
    subCategory = SubCategory.LEGIT
) {
    val cancelSwing by boolean(
        name = "Cancel Swing",
        value = false,
        description = "Prevents arm swing animation when clicking on a friend"
    )

    val hitThrough by boolean(
        name = "Hit Through",
        value = false,
        description = "Ignore friend hitboxes so attacks and mining pass through them"
    )

    fun isProtectedFriend(target: Entity?): Boolean {
        if (target == null || target !is Player) return false
        val localPlayer = mc.player
        if (localPlayer != null && target === localPlayer) return false
        return FriendManager.isFriend(target)
    }

    fun shouldCancelAttack(target: Entity?): Boolean {
        return shouldProtect(isEnabled(), isProtectedFriend(target))
    }

    fun shouldCancelSwing(): Boolean = isEnabled() && cancelSwing

    fun shouldHitThrough(): Boolean = isEnabled() && hitThrough

    fun filterPickPredicate(original: Predicate<Entity>): Predicate<Entity> {
        if (!shouldHitThrough()) return original
        return Predicate { entity -> original.test(entity) && !isProtectedFriend(entity) }
    }

    internal fun shouldProtect(moduleEnabled: Boolean, isFriendTarget: Boolean): Boolean {
        return moduleEnabled && isFriendTarget
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (!isEnabled()) return
        val packet = event.packet
        if (packet is ServerboundAttackPacket) {
            safeRun {
                val target = level.getEntity(packet.entityId())
                if (shouldCancelAttack(target)) {
                    event.cancel = true
                }
            }
        }
    }
}
