package com.sixeyes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sixeyes.event.EventManager;
import com.sixeyes.event.events.RenderWorldEvent;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class MixinLevelRenderer {
    @Unique
    private final PoseStack sixeyes$eventPoseStack = new PoseStack();

    @Inject(method = "submitFeatures", at = @At("RETURN"))
    private void onSubmitFeatures(
        LevelRenderState renderState,
        SubmitNodeCollector collector,
        boolean renderOutline,
        CallbackInfo ci
    ) {
        if (renderState != null && renderState.cameraRenderState.initialized && renderState.cameraRenderState.pos != null) {
            while (!this.sixeyes$eventPoseStack.isEmpty()) {
                this.sixeyes$eventPoseStack.popPose();
            }
            this.sixeyes$eventPoseStack.setIdentity();
            EventManager.INSTANCE.post(new RenderWorldEvent(renderState, collector, this.sixeyes$eventPoseStack));
        }
    }
}
