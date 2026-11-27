package com.sixeyes.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.sixeyes.client.listener.listeners.RenderListener;
import com.sixeyes.client.util.render.HandShaderRenderer;
import com.sixeyes.client.util.render.post.PostEffectsRenderer;
import com.sixeyes.module.modules.render.NoRenderModule;
import com.sixeyes.module.modules.render.ViewModelModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class MixinGameRenderer {
    @Shadow
    @Final
    private RenderTarget mainRenderTarget;

    @Inject(method = "render", at = @At("TAIL"))
    private void renderGuiPipelines(CallbackInfo ci) {
        RenderListener.INSTANCE.hookRenderArray(
            Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false),
            RenderListener.ALL_GUI_PIPELINES
        );
    }

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void onBobHurt(CameraRenderState cameraRenderState, PoseStack poseStack, CallbackInfo ci) {
        if (NoRenderModule.INSTANCE.shouldCancelHurtCam()) {
            ci.cancel();
            return;
        }
        if (ViewModelModule.INSTANCE.handleHurtCam(cameraRenderState, poseStack)) {
            ci.cancel();
        }
    }

    @Inject(
        method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
        at = @At("HEAD"),
        require = 0
    )
    private void sixeyes$beginHandShaderFrame(
        CameraRenderState cameraState,
        PlayerRenderState playerState,
        GpuTextureView depthView,
        CallbackInfo ci
    ) {
        HandShaderRenderer.INSTANCE.beginFrame(this.mainRenderTarget);
    }

    @Inject(
        method = "render()V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V",
            shift = At.Shift.AFTER
        ),
        require = 0
    )
    private void sixeyes$onAfterRenderLevel(CallbackInfo ci) {
        HandShaderRenderer.INSTANCE.flushPendingComposite(this.mainRenderTarget);
        PostEffectsRenderer.INSTANCE.applyPostProcessing();
    }

    @Redirect(
        method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;getColorTextureView()Lcom/mojang/renderpearl/api/textures/GpuTextureView;",
            ordinal = 0
        ),
        require = 0
    )
    private GpuTextureView sixeyes$redirectHandColorTarget(RenderTarget instance) {
        return HandShaderRenderer.INSTANCE.acquireHandColorView(instance);
    }

    @Inject(
        method = "renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V",
        at = @At("RETURN"),
        require = 0
    )
    private void sixeyes$compositeHandShader(
        CameraRenderState cameraState,
        PlayerRenderState playerState,
        GpuTextureView depthView,
        CallbackInfo ci
    ) {
        HandShaderRenderer.INSTANCE.compositeOntoMainTarget(this.mainRenderTarget);
    }
}
