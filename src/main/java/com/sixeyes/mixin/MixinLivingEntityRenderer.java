package com.sixeyes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sixeyes.client.interfaces.ILivingEntityRenderStateAccess;
import com.sixeyes.client.util.rotation.Rotation;
import com.sixeyes.client.util.rotation.RotationManager;
import com.sixeyes.module.modules.other.OptimizerModule;
import com.sixeyes.module.modules.render.SeeInvisiblesModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRenderer<T extends LivingEntity, S extends LivingEntityRenderState> {
    @Unique
    private LivingEntityRenderState sixeyes$currentSubmitState = null;

    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL")
    )
    private void onExtractRenderState(T entity, S state, float partialTick, CallbackInfo ci) {
        if (entity == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive()) {
            Rotation prev = RotationManager.INSTANCE.getPreviousServerRotation();
            Rotation curr = RotationManager.INSTANCE.getServerRotation();
            float pitch = Mth.lerp(partialTick, prev.getPitch(), curr.getPitch());
            state.xRot = state.isUpsideDown ? -pitch : pitch;
        }

        if (state instanceof ILivingEntityRenderStateAccess access) {
            if (state.isInvisible && SeeInvisiblesModule.INSTANCE.shouldShow(entity)) {
                state.isInvisibleToPlayer = false;
                access.sixeyes$setSeeInvisible(true);
            } else {
                access.sixeyes$setSeeInvisible(false);
            }
        }
    }

    @Inject(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At("HEAD")
    )
    private void onSubmitHead(S state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState, CallbackInfo ci) {
        this.sixeyes$currentSubmitState = state;
    }

    @Inject(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At("RETURN")
    )
    private void onSubmitReturn(S state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState, CallbackInfo ci) {
        this.sixeyes$currentSubmitState = null;
    }

    @ModifyArg(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/util/ARGB;multiply(II)I"
        ),
        index = 0
    )
    private int modifyInvisibleModelColor(int originalColor) {
        if (this.sixeyes$currentSubmitState instanceof ILivingEntityRenderStateAccess access
            && access.sixeyes$isSeeInvisible()
            && SeeInvisiblesModule.INSTANCE.isEnabled()) {
            int alpha = Math.max(10, Math.min(255, Math.round((float) SeeInvisiblesModule.INSTANCE.getAlpha() * 255.0f)));
            return (alpha << 24) | 0x00FFFFFF;
        }
        return originalColor;
    }

    @Inject(
        method = "shouldRenderLayers(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void optimizeShouldRenderLayers(S state, CallbackInfoReturnable<Boolean> cir) {
        if (OptimizerModule.INSTANCE.shouldSkipLivingLayers(state)) {
            cir.setReturnValue(false);
        }
    }
}
