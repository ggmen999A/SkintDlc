package com.sixeyes.mixin;

import com.sixeyes.event.EventManager;
import com.sixeyes.event.events.ScreenCloseEvent;
import com.sixeyes.module.modules.other.AuctionHelperModule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public abstract class MixinAbstractContainerScreen extends Screen {

    protected MixinAbstractContainerScreen(Component title) {
        super(title);
    }

    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void onCloseHook(CallbackInfo ci) {
        ScreenCloseEvent event = new ScreenCloseEvent((Screen) (Object) this);
        EventManager.INSTANCE.post(event);
        if (event.getCancel()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractContents", at = @At("TAIL"))
    private void onExtractContentsTail(
        GuiGraphicsExtractor guiGraphics,
        int mouseX,
        int mouseY,
        float partialTick,
        CallbackInfo ci
    ) {
        AuctionHelperModule.INSTANCE.onVulkanContainerRender((AbstractContainerScreen<?>) (Object) this, guiGraphics);
    }
}

