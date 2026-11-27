package com.sixeyes.mixin;

import com.sixeyes.module.modules.other.OptimizerModule;
import com.sixeyes.module.modules.render.FullbrightModule;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
public class MixinLightmapRenderStateExtractor {

    @Shadow
    private boolean needsUpdate;

    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void onTickTail(CallbackInfo ci) {
        if (OptimizerModule.INSTANCE.shouldThrottleLightmapTick()) {
            this.needsUpdate = false;
        }
    }

    @Inject(method = "extract", at = @At("HEAD"))
    private void onExtractHead(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        if (FullbrightModule.INSTANCE.consumeLightmapDirty()) {
            this.needsUpdate = true;
        }
    }

    @Inject(method = "extract", at = @At("TAIL"))
    private void onExtractTail(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        if (state.needsUpdate && FullbrightModule.INSTANCE.isGammaActive()) {
            FullbrightModule.INSTANCE.modifyLightmapState(state);
        }
    }
}
