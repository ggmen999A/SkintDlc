package com.sixeyes.mixin;

import com.sixeyes.client.interfaces.ILivingEntityRenderStateAccess;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public class MixinLivingEntityRenderState implements ILivingEntityRenderStateAccess {
    @Unique
    private boolean sixeyes$seeInvisible = false;

    @Override
    public boolean sixeyes$isSeeInvisible() {
        return sixeyes$seeInvisible;
    }

    @Override
    public void sixeyes$setSeeInvisible(boolean value) {
        this.sixeyes$seeInvisible = value;
    }
}
