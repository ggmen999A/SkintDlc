package com.sixeyes.mixin;

import com.sixeyes.client.gui.material.ClickGuiScreen;
import com.sixeyes.client.ui.pause.PauseDesign;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public abstract class MixinPauseScreen extends Screen {

    protected MixinPauseScreen(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sixeyes$onInit(CallbackInfo ci) {
        PauseScreen self = (PauseScreen) (Object) this;
        if (!PauseDesign.INSTANCE.isActive() || !self.showsPauseMenu()) {
            return;
        }

        Button guiButton = Button.builder(
            Component.literal("Skint GUI"),
            button -> {
                Minecraft mc = Minecraft.getInstance();
                ClickGuiScreen.INSTANCE.setParentScreen(self);
                mc.gui.setScreen(ClickGuiScreen.INSTANCE);
            }
        ).build();

        this.addRenderableWidget(guiButton);
        PauseDesign.INSTANCE.layout(self, guiButton, this.width, this.height);
    }

    @Inject(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
            shift = At.Shift.AFTER
        )
    )
    private void sixeyes$renderBackdrop(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (PauseDesign.INSTANCE.isActive()) {
            PauseDesign.INSTANCE.renderBackdrop(guiGraphics, this.width, this.height);
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void sixeyes$renderForeground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (PauseDesign.INSTANCE.isActive()) {
            PauseDesign.INSTANCE.renderForeground(guiGraphics, this.width);
        }
    }
}
