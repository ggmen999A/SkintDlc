package com.sixeyes.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.sixeyes.client.ui.screens.GlassWidgets;
import com.sixeyes.client.ui.screens.StatusDesign;
import com.sixeyes.client.ui.title.LucideIcons;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(ConnectScreen.class)
public abstract class MixinConnectScreen extends Screen {

    @Shadow
    private Component status;

    protected MixinConnectScreen(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sixeyes$onInit(CallbackInfo ci) {
        StatusDesign.INSTANCE.resetConnectSession();
        GlassWidgets.INSTANCE.registerScreenButtons(
            (Screen) (Object) this,
            Map.of("connect.aborted", LucideIcons.X),
            java.util.Set.of(),
            java.util.Set.of(),
            LucideIcons.X,
            true
        );
    }

    @WrapWithCondition(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"
        )
    )
    private boolean sixeyes$hideVanillaStatus(GuiGraphicsExtractor guiGraphics, Font font, Component text, int x, int y, int color) {
        return !StatusDesign.INSTANCE.isActive();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void sixeyes$renderConnectCard(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (StatusDesign.INSTANCE.isActive()) {
            StatusDesign.INSTANCE.renderConnectCard(guiGraphics, this.width, this.height, this.status);
        }
    }
}
