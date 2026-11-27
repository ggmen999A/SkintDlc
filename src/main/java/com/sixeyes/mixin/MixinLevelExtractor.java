package com.sixeyes.mixin;

import com.sixeyes.module.modules.other.OptimizerModule;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public class MixinLevelExtractor {
    @Inject(
        method = "extract(Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/Camera;F)V",
        at = @At("HEAD"),
        require = 0
    )
    private void sixeyes$onExtractHead(DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo ci) {
        OptimizerModule.INSTANCE.updateFrame(camera);
    }
}
