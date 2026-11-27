package com.sixeyes.mixin;

import com.sixeyes.module.modules.combat.NoFriendDamageModule;
import com.sixeyes.module.modules.render.HitParticlesModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public class MixinMultiPlayerGameMode {
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void onAttack(Player player, Entity target, CallbackInfo ci) {
        if (player == Minecraft.getInstance().player) {
            if (NoFriendDamageModule.INSTANCE.shouldCancelAttack(target)) {
                ci.cancel();
                return;
            }
            if (target instanceof LivingEntity living) {
                HitParticlesModule.INSTANCE.onHit(living);
            }
        }
    }
}
