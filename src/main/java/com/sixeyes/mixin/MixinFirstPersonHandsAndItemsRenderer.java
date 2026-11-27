package com.sixeyes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sixeyes.client.util.render.HandRenderContext;
import com.sixeyes.module.modules.render.ViewModelModule;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public class MixinFirstPersonHandsAndItemsRenderer {

    @Inject(
        method = "submitArmWithItem",
        at = @At("HEAD")
    )
    private void onBeforeSubmitArmWithItem(
        PlayerRenderState playerRenderState,
        FirstPersonHandsAndItemsRenderState firstPersonHandsAndItemsRenderState,
        float f,
        float f2,
        InteractionHand interactionHand,
        float f3,
        ItemStack itemStack,
        float f4,
        PoseStack poseStack,
        SubmitNodeCollector submitNodeCollector,
        int i,
        CallbackInfo ci
    ) {
        HandRenderContext.INSTANCE.setCurrentHand(interactionHand);
        HandRenderContext.INSTANCE.setCurrentItem(itemStack);
    }

    @Inject(
        method = "submitArmWithItem",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",
            shift = At.Shift.AFTER
        )
    )
    private void onSubmitArmWithItemPushPose(
        PlayerRenderState playerRenderState,
        FirstPersonHandsAndItemsRenderState firstPersonHandsAndItemsRenderState,
        float f,
        float f2,
        InteractionHand interactionHand,
        float f3,
        ItemStack itemStack,
        float f4,
        PoseStack poseStack,
        SubmitNodeCollector submitNodeCollector,
        int i,
        CallbackInfo ci
    ) {
        if (ViewModelModule.INSTANCE.isEnabled()) {
            ViewModelModule.INSTANCE.applyPosition(poseStack, interactionHand);
        }
    }

    @Inject(
        method = "submitArmWithItem",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"
        )
    )
    private void onSubmitArmWithItemSubmitItem(
        PlayerRenderState playerRenderState,
        FirstPersonHandsAndItemsRenderState firstPersonHandsAndItemsRenderState,
        float f,
        float f2,
        InteractionHand interactionHand,
        float f3,
        ItemStack itemStack,
        float f4,
        PoseStack poseStack,
        SubmitNodeCollector submitNodeCollector,
        int i,
        CallbackInfo ci
    ) {
        HandRenderContext.INSTANCE.setItem(true);
        HandRenderContext.INSTANCE.setArm(false);
        if (ViewModelModule.INSTANCE.isEnabled()) {
            ViewModelModule.INSTANCE.applyScale(poseStack, interactionHand);
        }
    }

    @Inject(
        method = "submitArmWithItem",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;renderPlayerArm(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IFFLnet/minecraft/world/entity/HumanoidArm;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;)V"
        )
    )
    private void onSubmitArmWithItemRenderPlayerArm(
        PlayerRenderState playerRenderState,
        FirstPersonHandsAndItemsRenderState firstPersonHandsAndItemsRenderState,
        float f,
        float f2,
        InteractionHand interactionHand,
        float f3,
        ItemStack itemStack,
        float f4,
        PoseStack poseStack,
        SubmitNodeCollector submitNodeCollector,
        int i,
        CallbackInfo ci
    ) {
        HandRenderContext.INSTANCE.setItem(false);
        HandRenderContext.INSTANCE.setArm(true);
        if (ViewModelModule.INSTANCE.isEnabled()) {
            ViewModelModule.INSTANCE.applyScale(poseStack, interactionHand);
        }
    }

    @Inject(
        method = "submitArmWithItem",
        at = @At("RETURN")
    )
    private void onAfterSubmitArmWithItem(
        PlayerRenderState playerRenderState,
        FirstPersonHandsAndItemsRenderState firstPersonHandsAndItemsRenderState,
        float f,
        float f2,
        InteractionHand interactionHand,
        float f3,
        ItemStack itemStack,
        float f4,
        PoseStack poseStack,
        SubmitNodeCollector submitNodeCollector,
        int i,
        CallbackInfo ci
    ) {
        HandRenderContext.INSTANCE.reset();
    }

    @Inject(
        method = "swingArm",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onSwingArm(
        float swingProgress,
        PoseStack poseStack,
        int sideSign,
        HumanoidArm humanoidArm,
        CallbackInfo ci
    ) {
        if (ViewModelModule.INSTANCE.applyCustomSwing(poseStack, humanoidArm, swingProgress)) {
            ci.cancel();
        }
    }
}
