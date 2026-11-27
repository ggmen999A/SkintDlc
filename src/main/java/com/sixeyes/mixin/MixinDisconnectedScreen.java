package com.sixeyes.mixin;

import com.sixeyes.client.ui.screens.StatusDesign;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisconnectedScreen.class)
public abstract class MixinDisconnectedScreen extends Screen {

    protected MixinDisconnectedScreen(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sixeyes$onInit(CallbackInfo ci) {
        StatusDesign.INSTANCE.layoutDisconnect((DisconnectedScreen) (Object) this);
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void sixeyes$onRepositionElements(CallbackInfo ci) {
        StatusDesign.INSTANCE.layoutDisconnect((DisconnectedScreen) (Object) this);
    }
}
