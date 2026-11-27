package com.sixeyes.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.sixeyes.module.modules.other.OptimizerModule;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.oit.OitRenderPassProvider;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CloudRenderer.class)
public class MixinCloudRenderer {
    @Inject(
        method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void sixeyes$cancelCloudPrepare(
        int cloudColor,
        CloudStatus cloudStatus,
        float cloudHeight,
        int cloudRange,
        Vec3 camPos,
        long ticks,
        float partialTick,
        CallbackInfo ci
    ) {
        if (OptimizerModule.INSTANCE.activeCloudMode() == OptimizerModule.CloudMode.OFF) {
            ci.cancel();
        }
    }

    @ModifyVariable(
        method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0,
        require = 0
    )
    private CloudStatus sixeyes$fastCloudPrepareStatus(CloudStatus cloudStatus) {
        if (OptimizerModule.INSTANCE.activeCloudMode() == OptimizerModule.CloudMode.FAST
            && cloudStatus == CloudStatus.FANCY) {
            return CloudStatus.FAST;
        }
        return cloudStatus;
    }

    @ModifyVariable(
        method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 1,
        require = 0
    )
    private int sixeyes$fastCloudPrepareRange(int cloudRange) {
        if (OptimizerModule.INSTANCE.activeCloudMode() == OptimizerModule.CloudMode.FAST) {
            return Math.min(cloudRange, OptimizerModule.INSTANCE.getFastCloudRangeLimit());
        }
        return cloudRange;
    }

    @Inject(
        method = "render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void sixeyes$cancelCloudRender(CloudStatus cloudStatus, RenderPass renderPass, CallbackInfo ci) {
        if (OptimizerModule.INSTANCE.activeCloudMode() == OptimizerModule.CloudMode.OFF) {
            ci.cancel();
        }
    }

    @ModifyVariable(
        method = "render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0,
        require = 0
    )
    private CloudStatus sixeyes$fastCloudRenderStatus(CloudStatus cloudStatus) {
        if (OptimizerModule.INSTANCE.activeCloudMode() == OptimizerModule.CloudMode.FAST
            && cloudStatus == CloudStatus.FANCY) {
            return CloudStatus.FAST;
        }
        return cloudStatus;
    }

    @Inject(
        method = "renderOit(Lnet/minecraft/client/CloudStatus;Lnet/minecraft/client/renderer/oit/OitStage;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lnet/minecraft/client/renderer/oit/OitRenderPassProvider$Parameters;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void sixeyes$cancelCloudRenderOit(
        CloudStatus cloudStatus,
        OitStage stage,
        GpuTextureView colorView,
        OitRenderPassProvider.Parameters params,
        CallbackInfo ci
    ) {
        if (OptimizerModule.INSTANCE.activeCloudMode() == OptimizerModule.CloudMode.OFF) {
            ci.cancel();
        }
    }

    @ModifyVariable(
        method = "renderOit(Lnet/minecraft/client/CloudStatus;Lnet/minecraft/client/renderer/oit/OitStage;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lnet/minecraft/client/renderer/oit/OitRenderPassProvider$Parameters;)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0,
        require = 0
    )
    private CloudStatus sixeyes$fastCloudRenderOitStatus(CloudStatus cloudStatus) {
        if (OptimizerModule.INSTANCE.activeCloudMode() == OptimizerModule.CloudMode.FAST
            && cloudStatus == CloudStatus.FANCY) {
            return CloudStatus.FAST;
        }
        return cloudStatus;
    }
}
