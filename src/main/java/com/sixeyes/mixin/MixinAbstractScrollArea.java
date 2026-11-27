package com.sixeyes.mixin;

import com.sixeyes.client.ui.screens.GlassWidgets;
import com.sixeyes.client.ui.screens.ScreenRouter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractScrollArea.class)
public abstract class MixinAbstractScrollArea extends AbstractWidget {

    @Shadow private boolean scrolling;

    protected MixinAbstractScrollArea(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Shadow protected abstract boolean scrollable();
    @Shadow protected abstract int scrollerHeight();
    @Shadow protected abstract int scrollBarX();
    @Shadow public abstract int scrollBarY();
    @Shadow protected abstract boolean isOverScrollbar(double mouseX, double mouseY);

    @Inject(method = "extractScrollbar", at = @At("HEAD"), cancellable = true)
    private void sixeyes$renderGlassScrollbar(
        GuiGraphicsExtractor guiGraphics,
        int mouseX,
        int mouseY,
        CallbackInfo ci
    ) {
        AbstractScrollArea self = (AbstractScrollArea) (Object) this;
        if (!ScreenRouter.INSTANCE.shouldStyleScrollArea(self)) {
            return;
        }
        if (this.scrollable()) {
            boolean hovered = this.isOverScrollbar(mouseX, mouseY);
            GlassWidgets.INSTANCE.drawScrollbar(
                guiGraphics,
                self,
                (float) this.scrollBarX(),
                (float) this.getY() + 2f,
                (float) (this.getHeight() - 4),
                (float) this.scrollBarY(),
                (float) this.scrollerHeight(),
                hovered,
                this.scrolling
            );
        }
        ci.cancel();
    }
}
