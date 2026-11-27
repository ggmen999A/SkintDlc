package com.sixeyes.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.sixeyes.module.modules.other.OptimizerModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public class MixinFramerateLimitTracker {
    @Inject(method = "getFramerateLimit()I", at = @At("RETURN"), cancellable = true, require = 0)
    private void onGetFramerateLimit(CallbackInfoReturnable<Integer> cir) {
        if (OptimizerModule.INSTANCE.shouldThrottleUnfocused()) {
            int current = cir.getReturnValue();
            int cap = OptimizerModule.INSTANCE.getUnfocusedFpsLimit();
            if (current <= 0 || current > cap) {
                cir.setReturnValue(cap);
            }
        }
    }
}
