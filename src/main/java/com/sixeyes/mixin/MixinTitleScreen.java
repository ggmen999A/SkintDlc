package com.sixeyes.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.sixeyes.client.ui.title.SixEyesTitleButton;
import com.sixeyes.client.ui.title.TitleDesign;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TitleScreen.class)
public abstract class MixinTitleScreen extends Screen {

    @Shadow
    @Nullable
    private SplashRenderer splash;

    protected MixinTitleScreen(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sixeyes$onInit(CallbackInfo ci) {
        for (var child : new java.util.ArrayList<>(this.children())) {
            String name = child.getClass().getSimpleName().toLowerCase();
            if (name.contains("friend")) {
                this.removeWidget(child);
            }
        }
        this.addRenderableWidget(new SixEyesTitleButton(this.width - 114, 8, 106, 20));
        TitleDesign.INSTANCE.layout((TitleScreen) (Object) this, this.width, this.height);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void sixeyes$resetFade(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        TitleDesign.INSTANCE.setFade(1.0F);
    }

    @Inject(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
            shift = At.Shift.BEFORE
        )
    )
    private void sixeyes$renderBackdrop(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        TitleDesign.INSTANCE.renderBackdrop(guiGraphics, this.width, this.height);
    }

    @WrapWithCondition(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/LogoRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IF)V"
        )
    )
    private boolean sixeyes$suppressLogo(LogoRenderer logoRenderer, GuiGraphicsExtractor guiGraphics, int screenWidth, float alpha) {
        return !TitleDesign.INSTANCE.getLaidOut();
    }

    @WrapWithCondition(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/SplashRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V"
        )
    )
    private boolean sixeyes$suppressSplash(SplashRenderer splashRenderer, GuiGraphicsExtractor guiGraphics, int screenWidth, Font font, float alpha) {
        return !TitleDesign.INSTANCE.getLaidOut();
    }

    @WrapWithCondition(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"
        )
    )
    private boolean sixeyes$suppressVersion(GuiGraphicsExtractor guiGraphics, Font font, String text, int x, int y, int color) {
        return !TitleDesign.INSTANCE.getLaidOut();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void sixeyes$renderForeground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        String splashText = null;
        if (this.splash != null) {
            try {
                splashText = ((SplashRendererAccessor) this.splash).sixeyes$getSplash().getString();
            } catch (Exception ignored) {
            }
        }
        TitleDesign.INSTANCE.renderForeground(guiGraphics, this.width, this.height, mouseX, mouseY, splashText);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void sixeyes$onMouseClicked(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (event.button() == 0 && TitleDesign.INSTANCE.mouseClicked(event.x(), event.y())) {
            cir.setReturnValue(true);
        }
    }
}
