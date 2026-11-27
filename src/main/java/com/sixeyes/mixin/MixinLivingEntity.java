package com.sixeyes.mixin;

import com.sixeyes.client.util.rotation.MoveFixMode;
import com.sixeyes.client.util.rotation.Rotation;
import com.sixeyes.client.util.rotation.RotationManager;
import com.sixeyes.event.EventManager;
import com.sixeyes.event.events.PlayerJumpEvent;
import com.sixeyes.module.modules.render.NoRenderModule;
import com.sixeyes.module.modules.render.ViewModelModule;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class MixinLivingEntity {
    @Shadow
    public float yHeadRot;

    @Redirect(
        method = "jumpFromGround()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F")
    )
    private float redirectJumpYaw(LivingEntity instance) {
        if (instance == Minecraft.getInstance().player) {
            if (RotationManager.INSTANCE.isActive() &&
                (RotationManager.INSTANCE.getActiveMoveFix() == MoveFixMode.SILENT ||
                 RotationManager.INSTANCE.getActiveMoveFix() == MoveFixMode.FREE)) {
                return instance.getYRot();
            }
            return RotationManager.INSTANCE.getMovementYaw(instance.getYRot());
        }
        return instance.getYRot();
    }

    @Inject(method = "jumpFromGround()V", at = @At("TAIL"))
    private void onJumpFromGround(CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player) {
            EventManager.INSTANCE.post(PlayerJumpEvent.INSTANCE);
        }
    }

    @Redirect(
        method = "tickHeadTurn(F)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F")
    )
    private float redirectHeadTurnYaw(LivingEntity instance) {
        if (instance == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive()) {
            return RotationManager.INSTANCE.getServerRotation().getYaw();
        }
        return instance.getYRot();
    }

    @Inject(
        method = "tick()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;tickHeadTurn(F)V", shift = At.Shift.AFTER)
    )
    private void onAfterTickHeadTurn(CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive()) {
            Rotation rot = RotationManager.INSTANCE.getServerRotation();
            this.yHeadRot = rot.getYaw();
        }
    }

    @Inject(method = "getModifiedSwingDuration", at = @At("RETURN"), cancellable = true)
    private void onGetModifiedSwingDuration(SwingAnimation swingAnimation, CallbackInfoReturnable<Integer> cir) {
        if ((Object) this == Minecraft.getInstance().player && ViewModelModule.INSTANCE.isEnabled()) {
            int baseDuration = cir.getReturnValueI();
            int modified = ViewModelModule.INSTANCE.modifySwingDuration(baseDuration);
            if (modified != baseDuration) {
                cir.setReturnValue(modified);
            }
        }
    }

    @Inject(method = "hasEffect", at = @At("HEAD"), cancellable = true)
    private void onHasEffect(Holder<MobEffect> holder, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this == Minecraft.getInstance().player && NoRenderModule.INSTANCE.shouldCancelEffect(holder)) {
            cir.setReturnValue(false);
        }
    }
}

