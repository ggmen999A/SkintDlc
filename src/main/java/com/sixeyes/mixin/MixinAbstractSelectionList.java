package com.sixeyes.mixin;

import com.sixeyes.client.ui.screens.GlassWidgets;
import com.sixeyes.client.ui.screens.ScreenRouter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSelectionList.class)
public abstract class MixinAbstractSelectionList<E extends AbstractSelectionList.Entry<E>> extends AbstractContainerWidget {

    protected MixinAbstractSelectionList(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Shadow public abstract E getSelected();
    @Shadow protected abstract E getHovered();
    @Shadow public abstract boolean entriesCanBeSelected();
    @Shadow public abstract int getRowLeft();
    @Shadow public abstract int getRowWidth();
    @Shadow protected abstract int contentHeight();

    @Inject(method = "extractListBackground", at = @At("HEAD"), cancellable = true)
    private void sixeyes$renderListPanel(GuiGraphicsExtractor guiGraphics, CallbackInfo ci) {
        if (!ScreenRouter.INSTANCE.shouldStyleList()) {
            return;
        }
        ScreenRouter.INSTANCE.renderListPanel(
            guiGraphics,
            this.getX(),
            this.getY(),
            this.getWidth(),
            this.getHeight(),
            this.getRowLeft(),
            this.getRowWidth(),
            this.contentHeight()
        );
        ci.cancel();
    }

    @Inject(method = "extractListSeparators", at = @At("HEAD"), cancellable = true)
    private void sixeyes$hideListSeparators(GuiGraphicsExtractor guiGraphics, CallbackInfo ci) {
        if (ScreenRouter.INSTANCE.shouldStyleList()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractSelection", at = @At("HEAD"), cancellable = true)
    private void sixeyes$hideVanillaSelection(
        GuiGraphicsExtractor guiGraphics,
        E entry,
        int outlineColor,
        CallbackInfo ci
    ) {
        if (ScreenRouter.INSTANCE.shouldStyleList()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractItem", at = @At("HEAD"))
    private void sixeyes$renderListRowCard(
        GuiGraphicsExtractor guiGraphics,
        int mouseX,
        int mouseY,
        float partialTick,
        E entry,
        CallbackInfo ci
    ) {
        if (!ScreenRouter.INSTANCE.shouldStyleList()) {
            return;
        }
        AbstractSelectionList<?> self = (AbstractSelectionList<?>) (Object) this;
        if ((Object) self instanceof OptionsList ||
            (Object) entry instanceof ServerSelectionList.LANHeader ||
            (Object) entry instanceof KeyBindsList.CategoryEntry ||
            (Object) entry instanceof TransferableSelectionList.HeaderEntry) {
            return;
        }
        boolean hovered = this.getHovered() == entry;
        boolean selected = this.entriesCanBeSelected() && this.getSelected() == entry;
        ScreenRouter.INSTANCE.renderListRow(
            this.getWidth(),
            this.getRowWidth(),
            guiGraphics,
            entry,
            (float) entry.getX(),
            (float) entry.getY(),
            (float) entry.getWidth(),
            (float) entry.getHeight(),
            hovered,
            selected
        );
    }
}
