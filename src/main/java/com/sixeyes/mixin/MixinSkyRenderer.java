package com.sixeyes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.sixeyes.module.modules.other.OptimizerModule;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
public class MixinSkyRenderer {
    @Inject(
        method = "renderStars(Lcom/mojang/renderpearl/api/commands/RenderPass;FLcom/mojang/blaze3d/vertex/PoseStack;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void sixeyes$skipStars(RenderPass renderPass, float brightness, PoseStack poseStack, CallbackInfo ci) {
        if (OptimizerModule.INSTANCE.shouldSkipStars()) {
            ci.cancel();
        }
    }
}
