package com.sixeyes.mixin;

import com.sixeyes.module.modules.other.OptimizerModule;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Queue;

@Mixin(ParticleEngine.class)
public class MixinParticleEngine {
    @Shadow
    @Final
    private Map<ParticleRenderType, ParticleGroup<?>> particles;

    @Shadow
    @Final
    private Queue<Particle> particlesToAdd;

    @Unique
    private int sixeyes$cachedTotalParticles = 0;

    @Unique
    private int sixeyes$addedSinceTick = 0;

    @Inject(method = "tick()V", at = @At("TAIL"), require = 0)
    private void sixeyes$refreshParticleCountOnTick(CallbackInfo ci) {
        if (!OptimizerModule.INSTANCE.isEnabled() || !OptimizerModule.INSTANCE.getOptimizeParticles()) {
            this.sixeyes$cachedTotalParticles = 0;
            this.sixeyes$addedSinceTick = 0;
            return;
        }

        int total = this.particlesToAdd.size();
        for (ParticleGroup<?> group : this.particles.values()) {
            total += group.size();
        }
        this.sixeyes$cachedTotalParticles = total;
        this.sixeyes$addedSinceTick = 0;
    }

    @Inject(method = "clearParticles()V", at = @At("TAIL"), require = 0)
    private void sixeyes$resetParticleCountOnClear(CallbackInfo ci) {
        this.sixeyes$cachedTotalParticles = 0;
        this.sixeyes$addedSinceTick = 0;
    }

    @Inject(
        method = "createParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void optimizeCreateParticle(
        ParticleOptions options,
        double x,
        double y,
        double z,
        double xd,
        double yd,
        double zd,
        CallbackInfoReturnable<Particle> cir
    ) {
        if (OptimizerModule.INSTANCE.shouldSkipParticleSpawn(
            x, y, z, this.sixeyes$cachedTotalParticles + this.sixeyes$addedSinceTick
        )) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
        method = "add(Lnet/minecraft/client/particle/Particle;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void optimizeAddParticle(Particle particle, CallbackInfo ci) {
        if (OptimizerModule.INSTANCE.shouldSkipParticleAdd(
            this.sixeyes$cachedTotalParticles + this.sixeyes$addedSinceTick
        )) {
            ci.cancel();
            return;
        }
        if (OptimizerModule.INSTANCE.isEnabled() && OptimizerModule.INSTANCE.getOptimizeParticles()) {
            this.sixeyes$addedSinceTick++;
        }
    }
}
