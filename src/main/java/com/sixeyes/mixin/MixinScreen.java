package com.sixeyes.mixin;

import com.sixeyes.event.EventManager;
import com.sixeyes.event.events.ScreenCloseEvent;
import com.sixeyes.client.listener.listeners.RenderListener;
import com.sixeyes.client.ui.screens.ScreenRouter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public class MixinScreen {

    @Shadow public int width;
    @Shadow public int height;

    @Inject(method = "init(II)V", at = @At("TAIL"))
    private void onInitTail(int width, int height, CallbackInfo ci) {
        ScreenRouter.INSTANCE.onScreenInit((Screen) (Object) this);
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void onRepositionElementsTail(CallbackInfo ci) {
        ScreenRouter.INSTANCE.onScreenInit((Screen) (Object) this);
    }

    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void onCloseHook(CallbackInfo ci) {
        if (!((Object) this instanceof AbstractContainerScreen<?>)) {
            ScreenCloseEvent event = new ScreenCloseEvent((Screen) (Object) this);
            EventManager.INSTANCE.post(event);
            if (event.getCancel()) {
                ci.cancel();
            }
        }
    }

    @Inject(
        method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onExtractMenuBackground(GuiGraphicsExtractor guiGraphics, CallbackInfo ci) {
        Screen self = (Screen) (Object) this;
        if (ScreenRouter.INSTANCE.shouldUseGlassMenuBackground(self)) {
            ScreenRouter.INSTANCE.renderMenuBackdrop(self, guiGraphics, this.width, this.height);
            ci.cancel();
        }
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void onExtractBackgroundTail(
        GuiGraphicsExtractor guiGraphics,
        int mouseX,
        int mouseY,
        float partialTick,
        CallbackInfo ci
    ) {
        Screen self = (Screen) (Object) this;
        ScreenRouter.INSTANCE.onBackgroundTail(self, guiGraphics, this.width, this.height);
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
    private void onRenderStateStart(
        GuiGraphicsExtractor guiGraphics,
        int mouseX,
        int mouseY,
        float partialTick,
        CallbackInfo ci
    ) {
        ScreenRouter.INSTANCE.beginRender((Screen) (Object) this);
    }

    @Inject(
        method = "extractRenderStateWithTooltipAndSubtitles",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements(IIF)V"
        )
    )
    private void onBeforeDeferredElements(
        GuiGraphicsExtractor guiGraphics,
        int mouseX,
        int mouseY,
        float partialTick,
        CallbackInfo ci
    ) {
        Screen self = (Screen) (Object) this;
        ScreenRouter.INSTANCE.onRenderBeforeTooltips(self, guiGraphics, this.width, this.height);
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("TAIL"))
    private void onExtractRenderStateTail(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        ScreenRouter.INSTANCE.endRender();
        RenderListener.INSTANCE.renderVulkanScreenOverlay(guiGraphics);
    }
}
