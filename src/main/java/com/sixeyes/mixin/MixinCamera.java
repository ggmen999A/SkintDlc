package com.sixeyes.mixin;

import com.sixeyes.module.modules.render.CameraClipModule;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class MixinCamera {
    @ModifyArg(
        method = "alignWithEntity(F)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"
        ),
        index = 0
    )
    private float modifyCameraDistance(float maxZoom) {
        if (CameraClipModule.INSTANCE.isEnabled()) {
            return (float) CameraClipModule.INSTANCE.getDistance();
        }
        return maxZoom;
    }

    @Inject(method = "getMaxZoom(F)F", at = @At("HEAD"), cancellable = true)
    private void onGetMaxZoom(float maxZoom, CallbackInfoReturnable<Float> cir) {
        if (CameraClipModule.INSTANCE.isEnabled() && CameraClipModule.INSTANCE.getNoClip()) {
            cir.setReturnValue(maxZoom);
        }
    }
}
