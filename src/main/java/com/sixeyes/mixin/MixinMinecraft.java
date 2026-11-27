package com.sixeyes.mixin;

import com.sixeyes.module.modules.combat.NoFriendDamageModule;
import com.sixeyes.module.modules.combat.PlacementOptimizerModule;
import com.sixeyes.module.modules.combat.ShieldBreakerModule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MixinMinecraft {
    @Shadow
    public HitResult hitResult;

    @Inject(method = "tick", at = @At("HEAD"))
    private void onTick(CallbackInfo ci) {
        PlacementOptimizerModule.INSTANCE.onClientTick();
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void onStartAttack(CallbackInfoReturnable<Boolean> cir) {
        if (this.hitResult instanceof EntityHitResult entityHit) {
            Entity target = entityHit.getEntity();
            if (NoFriendDamageModule.INSTANCE.shouldCancelAttack(target)) {
                if (NoFriendDamageModule.INSTANCE.shouldCancelSwing()) {
                    cir.setReturnValue(false);
                }
                return;
            }
            if (target instanceof LivingEntity living) {
                ShieldBreakerModule.INSTANCE.onPreAttack(living);
            }
        }
    }
}
