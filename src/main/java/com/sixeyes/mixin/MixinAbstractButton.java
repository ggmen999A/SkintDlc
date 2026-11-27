package com.sixeyes.mixin;

import com.sixeyes.client.ui.pause.PauseDesign;
import com.sixeyes.client.ui.screens.GlassWidgets;
import com.sixeyes.client.ui.title.TitleDesign;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractButton.class)
public abstract class MixinAbstractButton extends AbstractWidget {

    protected MixinAbstractButton(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void sixeyes$onExtractWidgetRenderState(
        GuiGraphicsExtractor guiGraphics,
        int mouseX,
        int mouseY,
        float partialTick,
        CallbackInfo ci
    ) {
        if (TitleDesign.INSTANCE.isActive() && TitleDesign.INSTANCE.isTitleWidget(this)) {
            TitleDesign.INSTANCE.renderButton((AbstractButton) (Object) this, guiGraphics, mouseX, mouseY);
            this.handleCursor(guiGraphics);
            ci.cancel();
        } else if (PauseDesign.INSTANCE.isActive() && PauseDesign.INSTANCE.isPauseWidget(this)) {
            PauseDesign.INSTANCE.renderButton((AbstractButton) (Object) this, guiGraphics, mouseX, mouseY);
            this.handleCursor(guiGraphics);
            ci.cancel();
        } else if (GlassWidgets.INSTANCE.isStyled(this)) {
            GlassWidgets.INSTANCE.renderButton((AbstractButton) (Object) this, guiGraphics, mouseX, mouseY);
            this.handleCursor(guiGraphics);
            ci.cancel();
        }
    }
}
