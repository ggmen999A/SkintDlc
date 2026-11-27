package com.sixeyes.mixin;

import com.sixeyes.module.modules.other.OptimizerModule;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
public class MixinWeatherEffectRenderer {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/client/multiplayer/ClientLevel;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void onExtractWeatherHead(
        ClientLevel level,
        float partialTick,
        Vec3 camPos,
        WeatherRenderState state,
        CallbackInfo ci
    ) {
        if (OptimizerModule.INSTANCE.shouldCancelWeatherExtract()) {
            state.reset();
            ci.cancel();
        }
    }

    @Inject(
        method = "extractRenderState(Lnet/minecraft/client/multiplayer/ClientLevel;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V",
        at = @At("TAIL"),
        require = 0
    )
    private void onExtractWeatherTail(
        ClientLevel level,
        float partialTick,
        Vec3 camPos,
        WeatherRenderState state,
        CallbackInfo ci
    ) {
        OptimizerModule.INSTANCE.thinWeatherState(state);
    }
}
