package com.sixeyes.mixin;

import com.sixeyes.client.ui.widget.DraggableManager;
import com.sixeyes.event.EventManager;
import com.sixeyes.event.events.KeyPressEvent;
import com.sixeyes.event.events.MouseScrollEvent;
import com.sixeyes.module.setting.KeybindSetting;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MixinMouseHandler {
    @Inject(method = "onButton", at = @At("HEAD"))
    private void onButtonHook(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action == 0) {
            DraggableManager.INSTANCE.onRelease(info.button());
        } else if (action == 1) {
            DraggableManager.INSTANCE.onClick(info.button());
        }
        EventManager.INSTANCE.post(
            new KeyPressEvent(
                KeybindSetting.Companion.encodeMouseButton(info.button()),
                0,
                action,
                info.modifiers()
            )
        );
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void onScrollHook(long window, double horizontal, double vertical, CallbackInfo ci) {
        MouseScrollEvent event = new MouseScrollEvent(horizontal, vertical);
        EventManager.INSTANCE.post(event);
        if (event.getCancel()) {
            ci.cancel();
        }
    }
}
