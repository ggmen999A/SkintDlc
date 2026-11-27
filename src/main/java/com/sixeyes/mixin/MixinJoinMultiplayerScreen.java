package com.sixeyes.mixin;

import com.sixeyes.client.ui.screens.ServerListDesign;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(JoinMultiplayerScreen.class)
public abstract class MixinJoinMultiplayerScreen extends Screen {

    protected MixinJoinMultiplayerScreen(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sixeyes$onInit(CallbackInfo ci) {
        ServerListDesign.INSTANCE.layout((JoinMultiplayerScreen) (Object) this);
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void sixeyes$onRepositionElements(CallbackInfo ci) {
        ServerListDesign.INSTANCE.layout((JoinMultiplayerScreen) (Object) this);
    }
}
