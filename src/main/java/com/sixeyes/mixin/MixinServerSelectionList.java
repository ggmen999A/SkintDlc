package com.sixeyes.mixin;

import com.sixeyes.client.ui.screens.ServerListDesign;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerSelectionList.class)
public abstract class MixinServerSelectionList {

    @Inject(method = "getRowWidth", at = @At("HEAD"), cancellable = true)
    private void sixeyes$widenServerList(CallbackInfoReturnable<Integer> cir) {
        if (ServerListDesign.INSTANCE.isActive()) {
            ServerSelectionList self = (ServerSelectionList) (Object) this;
            int targetWidth = Math.min(Math.max(self.getWidth() - 90, 320), 450);
            cir.setReturnValue(targetWidth);
        }
    }
}
