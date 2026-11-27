package com.sixeyes.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.sixeyes.client.listener.listeners.RenderListener;
import com.sixeyes.module.modules.other.OptimizerModule;
import com.sixeyes.module.modules.render.CrosshairModule;
import com.sixeyes.module.modules.render.GlassHotbarModule;
import com.sixeyes.module.modules.render.GlassScoreboardModule;
import com.sixeyes.module.modules.render.NoRenderModule;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class MixinHud {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void renderSixEyesHud(GuiGraphicsExtractor guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        RenderListener.INSTANCE.renderVulkanHud(guiGraphics, deltaTracker);
    }

    @Inject(
        method = "extractCrosshair(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onExtractCrosshair(GuiGraphicsExtractor guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (CrosshairModule.INSTANCE.isEnabled()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractPortalOverlay", at = @At("HEAD"), cancellable = true)
    private void onExtractPortalOverlay(GuiGraphicsExtractor guiGraphics, float f, CallbackInfo ci) {
        if (NoRenderModule.INSTANCE.shouldCancelPortal()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void onExtractConfusionOverlay(GuiGraphicsExtractor guiGraphics, float f, CallbackInfo ci) {
        if (NoRenderModule.INSTANCE.shouldCancelNausea()) {
            ci.cancel();
        }
    }

    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void onDisplayScoreboardSidebar(GuiGraphicsExtractor guiGraphics, Objective objective, CallbackInfo ci) {
        if (NoRenderModule.INSTANCE.shouldCancelScoreboard()) {
            ci.cancel();
            return;
        }
        if (GlassScoreboardModule.INSTANCE.isEnabled()) {
            GlassScoreboardModule.INSTANCE.render(guiGraphics, objective);
            ci.cancel();
        }
    }

    @Inject(
        method = "extractItemHotbar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
        at = @At("HEAD")
    )
    private void onExtractItemHotbar(GuiGraphicsExtractor guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (GlassHotbarModule.INSTANCE.isEnabled()) {
            GlassHotbarModule.INSTANCE.renderBackground(guiGraphics, deltaTracker);
        }
    }

    @Inject(
        method = "extractItemHotbar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
        at = @At("TAIL")
    )
    private void onExtractItemHotbarTail(GuiGraphicsExtractor guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (GlassHotbarModule.INSTANCE.isEnabled()) {
            GlassHotbarModule.INSTANCE.renderOverlays(guiGraphics, deltaTracker);
        }
    }

    @WrapWithCondition(
        method = "extractItemHotbar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
        )
    )
    private boolean onBlitHotbarSprite(GuiGraphicsExtractor guiGraphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height) {
        if (GlassHotbarModule.INSTANCE.isEnabled()) {
            String path = sprite.getPath();
            if (path.startsWith("hud/hotbar") && !path.startsWith("hud/hotbar_attack")) {
                return false;
            }
        }
        return true;
    }

    @Inject(
        method = "extractVignette(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/entity/Entity;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void onExtractVignette(GuiGraphicsExtractor guiGraphics, Entity cameraEntity, CallbackInfo ci) {
        if (OptimizerModule.INSTANCE.shouldSkipVignette()) {
            ci.cancel();
        }
    }
}

