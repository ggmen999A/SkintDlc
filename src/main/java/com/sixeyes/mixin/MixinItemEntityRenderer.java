package com.sixeyes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sixeyes.module.modules.other.OptimizerModule;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemClusterRenderState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntityRenderer.class)
public class MixinItemEntityRenderer {
    @Inject(
        method = "submitMultipleFromCount(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ItemClusterRenderState;Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/phys/AABB;)V",
        at = @At("HEAD"),
        require = 0
    )
    private static void simplifyItemCluster(
        PoseStack poseStack,
        SubmitNodeCollector collector,
        int lightCoords,
        ItemClusterRenderState state,
        RandomSource random,
        AABB boundingBox,
        CallbackInfo ci
    ) {
        if (OptimizerModule.INSTANCE.shouldSimplifyItemClusters() && state.count > 1) {
            state.count = 1;
        }
    }
}
