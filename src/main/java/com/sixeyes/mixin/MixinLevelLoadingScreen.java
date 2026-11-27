package com.sixeyes.mixin;

import com.sixeyes.client.ui.screens.StatusDesign;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelLoadingScreen.class)
public abstract class MixinLevelLoadingScreen extends Screen {

    protected MixinLevelLoadingScreen(Component title) {
        super(title);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void sixeyes$renderLoadingScreen(
        GuiGraphicsExtractor guiGraphics,
        int mouseX,
        int mouseY,
        float partialTick,
        CallbackInfo ci
    ) {
        if (StatusDesign.INSTANCE.isActive()) {
            super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
            StatusDesign.INSTANCE.renderLevelLoadingScreen(
                guiGraphics,
                this.width,
                this.height,
                (LevelLoadingScreen) (Object) this
            );
            ci.cancel();
        }
    }
}
