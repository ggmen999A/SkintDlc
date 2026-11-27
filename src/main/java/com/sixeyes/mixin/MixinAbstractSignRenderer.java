package com.sixeyes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sixeyes.module.modules.other.OptimizerModule;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSignRenderer.class)
public class MixinAbstractSignRenderer {
    @Inject(
        method = "submitSignText(Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/world/level/block/entity/SignText;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void optimizeSubmitSignText(
        SignRenderState state,
        PoseStack poseStack,
        SubmitNodeCollector collector,
        SignText signText,
        CallbackInfo ci
    ) {
        if (OptimizerModule.INSTANCE.shouldSkipSignText(state)) {
            ci.cancel();
        }
    }
}
